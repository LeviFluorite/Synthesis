package com.zhushi.synthesis.content.detection;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.content.common.SynthesisTankBlockEntity;
import com.zhushi.synthesis.util.ChemUnits;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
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
import com.zhushi.synthesis.client.TooltipExpansion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;

/**
 * 样品瓶 —— 100 mB 手持采样容器（道具，不是方块）。
 *
 * <p>玩法：对着任意带流体能力的方块（反应釜 / 储罐 / 分馏塔……）右键，抽 100 mB，
 * 瓶子里记：<b>完整 FluidStack NBT</b>（沿用 {@code GasCollectorItem} 的 {@code "FluidStack"}
 * 写法，药水等带组件的流体也能原样取回）+ <b>来源结构方块数</b>（{@code sourceSize}）
 * + <b>批次号</b>（{@code batch}，取采样时的游戏时间，供后续比较不同批次 / 不同结构的产率）。
 *
 * <p>潜行 + 右键清空。瓶子可堆叠 16（每瓶 NBT 不同，实际很难叠在一起）。
 *
 * <p>{@code sourceSize} 的含义：Creat 流体储罐（含激活的工业反应釜）取
 * {@code 宽² × 高}（底面 width×width、高 height 的柱体方块数，与 ReactorData 口径一致）；
 * 分馏塔 / 液化塔取同样口径；单方块（如 1×1×1 实验室反应釜）按 1 记。
 * 后续质谱 / 氢谱仪按它计算纯度（企划口径：{@code sourceSize >= 8} 视为工业级 100%，
 * 否则实验室级 90%）。
 */
public class SampleVialItem extends Item {

    /** 单瓶容量（mB）。 */
    public static final int CAPACITY = 100;

    /** 完整 FluidStack NBT（id + amount + components），与集气瓶保持同一格式。 */
    private static final String NBT_FLUID_STACK = "FluidStack";
    /** 1.0.88 及更早集气瓶的旧格式；这里同时写一份镜像，NBT 工具可直接读。 */
    private static final String NBT_FLUID = "Fluid";
    private static final String NBT_AMOUNT = "Amount";
    /** 来源结构方块数。 */
    private static final String NBT_SOURCE_SIZE = "sourceSize";
    /** 批次号。 */
    private static final String NBT_BATCH = "batch";

    private static final int DEFAULT_SOURCE_SIZE = 1;
    /** 结构方块数上限，防止异常多方块算出离谱值。 */
    private static final int MAX_SOURCE_SIZE = 64;

    private static final Logger LOGGER = LogUtils.getLogger();

    public SampleVialItem(Properties properties) {
        super(properties);
    }

    // ==================== 数据读写 ====================

    /**
     * 读取瓶内流体（完整 FluidStack，含数据组件）。
     *
     * @param registries 组件反序列化所需的注册表访问；传 {@code null} 时只能走旧格式兜底
     */
    public static FluidStack getFluid(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return FluidStack.EMPTY;
        CompoundTag tag = data.copyTag();

        if (registries != null) {
            Tag saved = tag.get(NBT_FLUID_STACK);
            if (saved instanceof CompoundTag savedCompound) {
                FluidStack parsed = FluidStack.parseOptional(registries, savedCompound);
                if (!parsed.isEmpty()) return parsed;
            }
        }

        String fluidId = tag.getString(NBT_FLUID);
        if (!fluidId.isEmpty()) {
            Fluid fluid = BuiltInRegistries.FLUID.get(ResourceLocation.tryParse(fluidId));
            if (fluid != null) {
                return new FluidStack(fluid, tag.getInt(NBT_AMOUNT));
            }
        }
        return FluidStack.EMPTY;
    }

    /** 来源结构方块数（0 = 空瓶 / 未记录）。 */
    public static int getSourceSize(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return 0;
        return data.copyTag().getInt(NBT_SOURCE_SIZE);
    }

    /** 批次号（0 = 空瓶 / 未记录）。 */
    public static int getBatch(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return 0;
        return data.copyTag().getInt(NBT_BATCH);
    }

    /** 一次性写入流体 + 来源 + 批次（整份 CUSTOM_DATA 重写，空瓶会清空所有字段）。 */
    private static void write(ItemStack stack, FluidStack fluid, int sourceSize, int batch,
                              @Nullable HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (!fluid.isEmpty()) {
            if (registries != null) {
                try {
                    // 2 参 save(provider) 返回含 components 的完整 NBT，parseOptional 能原样还原（药水等）
                    tag.put(NBT_FLUID_STACK, fluid.save(registries));
                } catch (RuntimeException e) {
                    LOGGER.warn("样品瓶：无法完整保存流体 {}，退回 id+amount 旧格式", fluid, e);
                }
            }
            // 旧格式镜像 / 兜底
            tag.putString(NBT_FLUID, BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString());
            tag.putInt(NBT_AMOUNT, fluid.getAmount());
            tag.putInt(NBT_SOURCE_SIZE, Math.max(1, Math.min(MAX_SOURCE_SIZE, sourceSize)));
            tag.putInt(NBT_BATCH, batch);
        }
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private static boolean clear(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (tag.isEmpty()) return false;
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(new CompoundTag()));
        return true;
    }

    // ==================== 交互 ====================

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (level.isClientSide) return InteractionResult.SUCCESS;

        ItemStack stack = context.getItemInHand();
        Player player = context.getPlayer();
        HolderLookup.Provider registries = level.registryAccess();

        // 潜行 + 右键：清空（对任何方块都生效，不抽液）
        if (player != null && player.isShiftKeyDown()) {
            if (clear(stack)) {
                level.playSound(null, context.getClickedPos(), SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1f, 1f);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }

        // 瓶内已有流体：不混装，交给别的交互
        if (!getFluid(stack, registries).isEmpty()) return InteractionResult.PASS;

        BlockPos pos = context.getClickedPos();
        IFluidHandler handler = level.getCapability(Capabilities.FluidHandler.BLOCK, pos, context.getClickedFace());
        if (handler == null) return InteractionResult.PASS;

        FluidStack simulated = handler.drain(CAPACITY, IFluidHandler.FluidAction.SIMULATE);
        if (simulated.isEmpty()) return InteractionResult.PASS;

        int amount = Math.min(simulated.getAmount(), CAPACITY);
        FluidStack drained = handler.drain(amount, IFluidHandler.FluidAction.EXECUTE);
        if (drained.isEmpty()) return InteractionResult.PASS;

        write(stack, drained, sourceSizeAt(level, pos), batchAt(level), registries);
        level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1f, 1f);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);

        // 潜行 + 右键空气：同样清空
        if (player.isShiftKeyDown() && clear(stack)) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1f, 1f);
            return InteractionResultHolder.success(stack);
        }
        return InteractionResultHolder.pass(stack);
    }

    // ==================== 来源结构 / 批次 ====================

    /**
     * 采样来源的方块数。
     *
     * <p>Create 流体储罐（含激活的工业反应釜）与分馏塔 / 液化塔都是「底面 width×width、
     * 高 height」的柱体，方块数 = {@code width² × height}（与 {@code ReactorData} 的
     * 结构方块数口径一致）；单方块（如 1×1×1 实验室反应釜）按 1 记。
     */
    private static int sourceSizeAt(Level level, BlockPos pos) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity instanceof FluidTankBlockEntity tank) {
            FluidTankBlockEntity controller = tank.getControllerBE();
            if (controller != null) {
                return clampSize(controller.getWidth() * controller.getWidth() * controller.getHeight());
            }
        } else if (blockEntity instanceof SynthesisTankBlockEntity tank) {
            SynthesisTankBlockEntity controller = tank.getControllerBE();
            if (controller != null) {
                return clampSize(controller.getWidth() * controller.getWidth() * controller.getHeight());
            }
        }
        return DEFAULT_SOURCE_SIZE;
    }

    private static int clampSize(int size) {
        return Math.max(1, Math.min(MAX_SOURCE_SIZE, size));
    }

    /** 批次号：取采样时的游戏时间（同一时刻从同一结构取的样号一致，便于后续对照产率）。 */
    private static int batchAt(Level level) {
        return (int) (level.getGameTime() & 0x7FFFFFFFL);
    }

    // ==================== Tooltip ====================

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        FluidStack fluid = getFluid(stack, context.registries());
        if (fluid.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.synthesis.sample_vial.empty", CAPACITY)
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(fluid.getHoverName().copy()
                    .withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(" " + ChemUnits.formatMb(fluid.getAmount()) + "/" + CAPACITY + " mB")
                            .withStyle(ChatFormatting.WHITE)));

            // 物质的量：复用 ChemUnits（与集气瓶 / JEI 同一口径）；表外流体（药水等）不显示假 mol。
            // tooltip 用小量友好的 formatMolTooltip：100 mB 气体 = 0.00446 mol 不会显示成 0.00
            String amountMb = ChemUnits.formatMb(fluid.getAmount());
            if (ChemUnits.hasMolTableEntry(fluid.getFluid())) {
                tooltip.add(Component.translatable("tooltip.synthesis.sample_vial.content",
                                amountMb,
                                fluid.getHoverName(),
                                ChemUnits.formatMolTooltip(ChemUnits.molOf(fluid)))
                        .withStyle(ChatFormatting.GRAY));
            } else {
                tooltip.add(Component.translatable("tooltip.synthesis.sample_vial.content_no_mol",
                                amountMb,
                                fluid.getHoverName())
                        .withStyle(ChatFormatting.GRAY));
            }

            int sourceSize = getSourceSize(stack);
            if (sourceSize > 0) {
                tooltip.add(Component.translatable("tooltip.synthesis.sample_vial.source", sourceSize)
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            int batch = getBatch(stack);
            if (batch > 0) {
                tooltip.add(Component.translatable("tooltip.synthesis.sample_vial.batch", batch)
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        // #38：默认只给一句「按住展开」，详细用法按住 Shift / Ctrl 才列出
        if (TooltipExpansion.expanded()) {
            tooltip.add(Component.translatable("tooltip.synthesis.sample_vial.usage.take")
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.synthesis.sample_vial.usage.analyze")
                    .withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.synthesis.usage.hold")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
