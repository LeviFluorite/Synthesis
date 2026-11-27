package com.zhushi.synthesis.content.gas_collector;

import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.util.ChemUnits;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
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

import java.util.List;

/**
 * 集气瓶 — 手持式气体/流体储罐（类似通用机械的储罐）。
 *
 * 容量 100mB。右键流体储罐自动装填/倒出，右键空气（或地面）释放瓶内流体。
 * 内部流体以 NBT（Fluid + Amount）保存在物品的 CUSTOM_DATA 中，
 * 不依赖 RegistryAccess，tooltip 可直接解析。
 */
public class GasCollectorItem extends Item {

    public static final int CAPACITY = 100;

    private static final String NBT_FLUID = "Fluid";
    private static final String NBT_AMOUNT = "Amount";

    public GasCollectorItem(Properties properties) {
        super(properties);
    }

    // ========== 流体存取 ==========

    public static FluidStack getFluid(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag tag = data.copyTag();
            String fluidId = tag.getString(NBT_FLUID);
            if (!fluidId.isEmpty()) {
                Fluid fluid = BuiltInRegistries.FLUID.get(ResourceLocation.tryParse(fluidId));
                if (fluid != null) {
                    return new FluidStack(fluid, tag.getInt(NBT_AMOUNT));
                }
            }
        }
        return FluidStack.EMPTY;
    }

    public static void setFluid(ItemStack stack, FluidStack fluid) {
        CompoundTag tag = new CompoundTag();
        if (!fluid.isEmpty()) {
            tag.putString(NBT_FLUID, BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString());
            tag.putInt(NBT_AMOUNT, fluid.getAmount());
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    // ========== 交互 ==========

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        ItemStack stack = context.getItemInHand();
        FluidStack current = getFluid(stack);

        if (level.isClientSide) return InteractionResult.SUCCESS;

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
                        setFluid(stack, new FluidStack(actual.getFluid(), actual.getAmount()));
                        level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1f, 1f);
                        return InteractionResult.SUCCESS;
                    }
                }
            } else {
                // 瓶内有流体 → 倒入储罐
                int filled = handler.fill(current, IFluidHandler.FluidAction.EXECUTE);
                if (filled > 0) {
                    FluidStack remaining = current.copy();
                    remaining.shrink(filled);
                    setFluid(stack, remaining);
                    level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1f, 1f);
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.PASS;
        }

        // 目标无流体能力 → 释放瓶内流体（气体消散）
        if (!current.isEmpty()) {
            setFluid(stack, FluidStack.EMPTY);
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
        FluidStack current = getFluid(stack);

        // 客户端先返回 success，告知服务端也执行本方法
        if (level.isClientSide) return InteractionResultHolder.success(stack);

        // 潜行 + 右键 → 清除瓶内流体
        if (player.isShiftKeyDown()) {
            if (!current.isEmpty()) {
                setFluid(stack, FluidStack.EMPTY);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1f, 1f);
                return InteractionResultHolder.success(stack);
            }
            return InteractionResultHolder.pass(stack);
        }

        // 非潜行 + 空瓶 → 装入空气
        if (current.isEmpty()) {
            setFluid(stack, new FluidStack(SynthesisFluids.AIR.get(), CAPACITY));
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1f, 1f);
            return InteractionResultHolder.success(stack);
        }

        // 瓶内有流体 → 释放
        setFluid(stack, FluidStack.EMPTY);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1f, 1f);
        return InteractionResultHolder.success(stack);
    }

    // ========== Tooltip ==========

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        FluidStack fluid = getFluid(stack);
        if (fluid.isEmpty()) {
            tooltip.add(Component.literal("空 (0/" + CAPACITY + " mB)").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid))
                    .withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(" " + fluid.getAmount() + "/" + CAPACITY + " mB")
                            .withStyle(ChatFormatting.WHITE)));
            // 物质的量：基准 B（1 mB = 1 mL；气体 1 mol = 22,400 mB，水 1 mol = 18 mB），
            // 换算与格式化统一走 ChemUnits，与 JEI 槽位 / 物品描述用的是同一套口径。
            tooltip.add(Component.translatable("tooltip.synthesis.gas_collector.content",
                            ChemUnits.formatMb(fluid.getAmount()),
                            fluid.getHoverName(),
                            ChemUnits.formatMol(ChemUnits.molOf(fluid)))
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
