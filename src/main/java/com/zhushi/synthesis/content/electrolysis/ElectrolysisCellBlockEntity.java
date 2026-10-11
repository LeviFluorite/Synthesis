package com.zhushi.synthesis.content.electrolysis;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 电解槽方块实体 — 氯碱工艺的电解池。
 *
 * <p>持有 3 个流体储罐：1 个电解液输入槽（槽 0）+ 2 个产物槽（槽 1、槽 2）。
 * 对外暴露的流体能力做了方向限制：<b>只能向槽 0 注入</b>，<b>只能从槽 1/2 抽取</b>，
 * 避免管道把未反应的电解液或错误产物抽走。
 *
 * <p>本方块自身不处理配方——由正上方的 {@link ElectrolyzerBlockEntity} 驱动。
 */
public class ElectrolysisCellBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int INPUT_TANK = 0;
    public static final int OUTPUT_A_TANK = 1;
    public static final int OUTPUT_B_TANK = 2;
    public static final int TANK_COUNT = 3;

    private static final String SPACING = "    ";

    private final SmartFluidTank[] tanks = new SmartFluidTank[TANK_COUNT];
    protected IFluidHandler fluidCapability;

    public ElectrolysisCellBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.ELECTROLYSIS_CELL.get(), pos, state);
        for (int i = 0; i < TANK_COUNT; i++) {
            tanks[i] = createTank();
        }
        refreshCapability();
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.ELECTROLYSIS_CELL.get(),
                (ElectrolysisCellBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
    }

    // ========== 储罐 ==========

    protected SmartFluidTank createTank() {
        return new SmartFluidTank(SynthesisConfig.ELECTROLYSIS_TANK_CAPACITY.get(), this::onFluidStackChanged);
    }

    protected void onFluidStackChanged(FluidStack newStack) {
        setChanged();
        if (hasLevel() && !level.isClientSide) sendData();
    }

    protected void refreshCapability() {
        this.fluidCapability = new CellFluidHandler();
    }

    /** 直接访问储罐（电解器内部逻辑使用，绕过能力的方向限制） */
    public SmartFluidTank getTank(int index) {
        return index >= 0 && index < TANK_COUNT ? tanks[index] : null;
    }

    public SmartFluidTank getInputTank() {
        return tanks[INPUT_TANK];
    }

    /** 产物槽（index 从 0 开始，对应槽 1、槽 2） */
    @Nullable
    public SmartFluidTank getOutputTank(int index) {
        int slot = OUTPUT_A_TANK + index;
        return slot < TANK_COUNT ? tanks[slot] : null;
    }

    public boolean hasElectrolyzerAbove() {
        if (!hasLevel()) return false;
        // 电解器与电解槽之间隔一格空气
        return level.getBlockState(worldPosition.above(ElectrolyzerBlockEntity.CELL_GAP + 1))
                .getBlock() instanceof ElectrolyzerBlock;
    }

    /** 对方块交互（玩家倒桶/取液）使用的流体能力 */
    public IFluidHandler getFluidHandler() {
        return fluidCapability;
    }

    /** 预览第一个非空输入罐（空桶手动排出用） */
    public FluidStack peekInputFluid() {
        return tanks[INPUT_TANK].isEmpty() ? FluidStack.EMPTY : tanks[INPUT_TANK].getFluid();
    }

    /**
     * 手动排出电解液（空桶交互用）。
     * 外部流体能力只允许抽取产物槽——输入罐的原料无法被管道抽走。
     */
    public FluidStack drainInputManually(int maxAmount) {
        if (tanks[INPUT_TANK].isEmpty()) return FluidStack.EMPTY;
        return tanks[INPUT_TANK].drain(maxAmount, IFluidHandler.FluidAction.EXECUTE);
    }

    // ========== 受限流体能力 ==========

    private class CellFluidHandler implements IFluidHandler {

        @Override
        public int getTanks() {
            return TANK_COUNT;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int tank) {
            return tanks[tank].getFluid();
        }

        @Override
        public int getTankCapacity(int tank) {
            return tanks[tank].getCapacity();
        }

        @Override
        public boolean isFluidValid(int tank, @NotNull FluidStack stack) {
            return tank == INPUT_TANK;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return tanks[INPUT_TANK].fill(resource, action);
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return FluidStack.EMPTY;
            // 输入罐也允许抽出（喂错流体时可用管道/桶取回）
            for (int i = 0; i < TANK_COUNT; i++) {
                FluidStack drained = tanks[i].drain(resource, action);
                if (!drained.isEmpty()) return drained;
            }
            return FluidStack.EMPTY;
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            // 优先抽产物槽，产物为空时再抽输入槽
            for (int i = OUTPUT_A_TANK; i < TANK_COUNT; i++) {
                FluidStack drained = tanks[i].drain(maxDrain, action);
                if (!drained.isEmpty()) return drained;
            }
            return tanks[INPUT_TANK].drain(maxDrain, action);
        }
    }

    // ========== NBT ==========

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        for (int i = 0; i < TANK_COUNT; i++) {
            tanks[i] = createTank();
            if (tag.contains("Tank" + i)) {
                tanks[i].readFromNBT(registries, tag.getCompound("Tank" + i));
            }
        }
        refreshCapability();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        for (int i = 0; i < TANK_COUNT; i++) {
            if (!tanks[i].isEmpty()) {
                tag.put("Tank" + i, tanks[i].writeToNBT(registries, new CompoundTag()));
            }
        }
    }

    // ========== 网络同步 ==========

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection,
                             ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        read(packet.getTag(), registries, true);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    // ========== 护目镜信息 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        addTankLine(tooltip, Component.translatable("info.synthesis.cell.electrolyte").getString(), tanks[INPUT_TANK]);
        addTankLine(tooltip, Component.translatable("info.synthesis.cell.output_a").getString(), tanks[OUTPUT_A_TANK]);
        addTankLine(tooltip, Component.translatable("info.synthesis.cell.output_b").getString(), tanks[OUTPUT_B_TANK]);

        if (!hasElectrolyzerAbove()) {
            tooltip.add(Component.translatable("info.synthesis.cell.no_electrolyzer").withStyle(ChatFormatting.DARK_GRAY));
        }
        return true;
    }

    private void addTankLine(List<Component> tooltip, String label, SmartFluidTank tank) {
        FluidStack fluid = tank.getFluid();
        if (fluid.isEmpty()) {
            tooltip.add(Component.literal(SPACING + label + ": ")
                    .append(Component.literal("空")
                            .withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(" / " + tank.getCapacity() + "mB")
                            .withStyle(ChatFormatting.DARK_GRAY)));
        } else {
            tooltip.add(Component.literal(SPACING + label + ": ")
                    .append(Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid))
                            .withStyle(ChatFormatting.AQUA))
                    .append(Component.literal(" " + fluid.getAmount() + "mB / " + tank.getCapacity() + "mB")
                            .withStyle(ChatFormatting.GRAY)));
        }
    }

    // ========== BE 行为 ==========

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}
}
