package com.zhushi.synthesis.content.gas_collector;

import com.mojang.logging.LogUtils;
import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.util.ChemUnits;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;

/**
 * 集气瓶 — 手持式气体/流体储罐（类似通用机械的储罐）。
 *
 * 容量 100mB。右键流体储罐自动装填/倒出，右键空气（或地面）释放瓶内流体。
 *
 * <p>内部流体以 <b>完整 FluidStack NBT</b>（id + amount + data components）序列化后
 * 保存在物品的 CUSTOM_DATA 中，因此药水等「流体 + 组件」才能原样取出（1.0.88 只存
 * 流体 id + 体积，药水的 POTION_CONTENTS 组件被丢掉，取回后变成「不可合成的药水」）。
 * 读取完整 NBT 需要 {@link HolderLookup.Provider}（组件里的药水 id 要走注册表序列化），
 * 所以 getFluid/setFluid 都带一个 registries 参数。</p>
 */
public class GasCollectorItem extends Item {

    public static final int CAPACITY = 100;

    /** 完整 FluidStack NBT（id + amount + components），组件按原样保留 */
    private static final String NBT_FLUID_STACK = "FluidStack";
    /** 1.0.88 及更早的旧格式（只有 id + 体积，组件已丢），仅作向下兼容读取 + 兜底镜像 */
    private static final String NBT_FLUID = "Fluid";
    private static final String NBT_AMOUNT = "Amount";

    private static final Logger LOGGER = LogUtils.getLogger();

    public GasCollectorItem(Properties properties) {
        super(properties);
    }

    // ========== 流体存取 ==========

    /**
     * 读取瓶内流体。
     *
     * @param registries 组件反序列化所需的注册表访问；传 {@code null} 时只能走旧格式兜底
     *                   （药水会退化成「不可合成的药水」），正常游戏内调用都应传非 null。
     */
    public static FluidStack getFluid(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return FluidStack.EMPTY;
        CompoundTag tag = data.copyTag();

        // 新格式：完整 FluidStack（含 components）
        if (registries != null) {
            Tag saved = tag.get(NBT_FLUID_STACK);
            if (saved instanceof CompoundTag savedCompound) {
                FluidStack parsed = FluidStack.parseOptional(registries, savedCompound);
                if (!parsed.isEmpty()) return parsed;
            }
        }

        // 旧格式兜底：只有 Fluid + Amount，组件无法恢复
        String fluidId = tag.getString(NBT_FLUID);
        if (!fluidId.isEmpty()) {
            Fluid fluid = BuiltInRegistries.FLUID.get(ResourceLocation.tryParse(fluidId));
            if (fluid != null) {
                return new FluidStack(fluid, tag.getInt(NBT_AMOUNT));
            }
        }
        return FluidStack.EMPTY;
    }

    /**
     * 写入瓶内流体，<b>完整保存 FluidStack</b>（含数据组件）。
     *
     * @param registries 组件序列化所需的注册表访问；传 {@code null} 时退化为旧格式（仅 id + 体积）
     */
    public static void setFluid(ItemStack stack, FluidStack fluid, @Nullable HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (!fluid.isEmpty()) {
            if (registries != null) {
                try {
                    // 2 参 save(provider) 返回全新的 CompoundTag（id + amount + components 补丁），
                    // 之后 parseOptional(provider, ...) 能原样还原，包括药水的 POTION_CONTENTS。
                    tag.put(NBT_FLUID_STACK, fluid.save(registries));
                } catch (RuntimeException e) {
                    // 极少数第三方流体组件无法编码时不让交互崩掉：退回旧格式（只丢组件，不丢流体）
                    LOGGER.warn("集气瓶：无法完整保存流体 {}，退回 id+amount 旧格式", fluid, e);
                }
            }
            // 旧格式镜像：老版本/NBT 工具仍可读，也作为完整 NBT 缺失时的兜底
            tag.putString(NBT_FLUID, BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString());
            tag.putInt(NBT_AMOUNT, fluid.getAmount());
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    // ========== 交互 ==========

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();

        if (level.isClientSide) return InteractionResult.SUCCESS;

        BlockPos pos = context.getClickedPos();
        ItemStack stack = context.getItemInHand();
        HolderLookup.Provider registries = level.registryAccess();
        FluidStack current = getFluid(stack, registries);

        IFluidHandler handler = level.getCapability(
                Capabilities.FluidHandler.BLOCK, pos, context.getClickedFace());

        if (handler != null) {
            if (current.isEmpty()) {
                // 空瓶 → 从储罐装填（最多 CAPACITY）
                FluidStack drained = handler.drain(CAPACITY, IFluidHandler.FluidAction.SIMULATE);
                if (!drained.isEmpty()) {
                    int amount = Math.min(drained.getAmount(), CAPACITY);
                    FluidStack actual = handler.drain(amount, IFluidHandler.FluidAction.EXECUTE);
                    if (!actual.isEmpty()) {
                        // 关键：直接存入 drain 出来的完整 FluidStack，不能只取 getFluid()（药水组件会丢）
                        setFluid(stack, actual, registries);
                        level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1f, 1f);
                        return InteractionResult.SUCCESS;
                    }
                }
            } else {
                // 瓶内有流体 → 倒入储罐（带上组件，储罐才能认出是同一种药水）
                int filled = handler.fill(current, IFluidHandler.FluidAction.EXECUTE);
                if (filled > 0) {
                    FluidStack remaining = current.copy();
                    remaining.shrink(filled);
                    setFluid(stack, remaining, registries);
                    level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1f, 1f);
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.PASS;
        }

        // 目标无流体能力 → 释放瓶内流体（气体消散）
        if (!current.isEmpty()) {
            setFluid(stack, FluidStack.EMPTY, registries);
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1f, 1f);
            for (int i = 0; i < 8; i++) {
                level.addParticle(ParticleTypes.CLOUD,
                        pos.getX() + 0.2 + level.random.nextDouble() * 0.6,
                        pos.getY() + 0.8,
                        pos.getZ() + 0.2 + level.random.nextDouble() * 0.6,
                        0, 0.05, 0);
            }
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // 客户端先返回 success，告知服务端也执行本方法
        if (level.isClientSide) return InteractionResultHolder.success(stack);

        HolderLookup.Provider registries = level.registryAccess();
        FluidStack current = getFluid(stack, registries);

        // 潜行 + 右键 → 清除瓶内流体
        if (player.isShiftKeyDown()) {
            if (!current.isEmpty()) {
                setFluid(stack, FluidStack.EMPTY, registries);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1f, 1f);
                return InteractionResultHolder.success(stack);
            }
            return InteractionResultHolder.pass(stack);
        }

        // 非潜行 + 空瓶 → 装入空气
        if (current.isEmpty()) {
            setFluid(stack, new FluidStack(SynthesisFluids.AIR.get(), CAPACITY), registries);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1f, 1f);
            return InteractionResultHolder.success(stack);
        }

        // 瓶内有流体 → 释放
        setFluid(stack, FluidStack.EMPTY, registries);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1f, 1f);
        return InteractionResultHolder.success(stack);
    }

    // ========== Tooltip ==========

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        FluidStack fluid = getFluid(stack, context.registries());
        if (fluid.isEmpty()) {
            tooltip.add(Component.literal("空 (0/" + CAPACITY + " mB)").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(fluid.getHoverName().copy()
                    .withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(" " + fluid.getAmount() + "/" + CAPACITY + " mB")
                            .withStyle(ChatFormatting.WHITE)));
            // 物质的量：基准 B（1 mB = 1 mL；气体 1 mol = 22,400 mB，水 1 mol = 18 mB），
            // 换算与格式化统一走 ChemUnits，与 JEI 槽位 / 物品描述用的是同一套口径。
            // 只对 ChemUnits 表内的流体显示 mol —— 药水等表外流体没有化学计量意义，
            // 不能拿密度兜底算出一个假 mol（1.0.88 把药水显示成「≈ 5.556 mol」就是这个问题）。
            String amountMb = ChemUnits.formatMb(fluid.getAmount());
            if (ChemUnits.hasMolTableEntry(fluid.getFluid())) {
                tooltip.add(Component.translatable("tooltip.synthesis.gas_collector.content",
                                amountMb,
                                fluid.getHoverName(),
                                ChemUnits.formatMolTooltip(ChemUnits.molOf(fluid)))
                        .withStyle(ChatFormatting.GRAY));
            } else {
                tooltip.add(Component.translatable("tooltip.synthesis.gas_collector.content_no_mol",
                                amountMb,
                                fluid.getHoverName())
                        .withStyle(ChatFormatting.GRAY));
            }
        }
    }
}
