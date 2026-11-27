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
 * 避免管道把未反应的电解液或错误产物抽走。</p>
 *
 * <p><b>输出方向绑定（1.0.83 用户反馈）</b>：同一个产物<b>只能从同一个方向输出</b>，
 * 不能同时向各个方向输出。规则与输入面同源、按「第一次使用」固化：</p>
 * <ul>
 *   <li>输入面：第一次从某个面灌入原料 → 该面成为原料面，只有它能抽回原料；</li>
 *   <li>产物 A / B：各自<b>第一个成功抽走它的面</b>成为该产物的唯一输出面，
 *       之后其它面的管道抽不到它（返回空）。两个产物槽独立绑定，所以两根接在不同面的
 *       输出管会自然各拿一种产物。</li>
 *   <li>玩家手动交互（倒桶 / 取液，无面上下文）不受方向限制 —— 与输入面规则一致。</li>
 * </ul>
 * <p>想换输出方向：拆掉电解槽重新放置（掉落物正常，绑定只存在 BE 的 NBT 里，不放方块状态）。</p>
 *
 * <p>本方块自身不处理配方——由正上方的 {@link ElectrolyzerBlockEntity} 驱动。</p>
 */
public class ElectrolysisCellBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    public static final int INPUT_TANK = 0;
    public static final int OUTPUT_A_TANK = 1;
    public static final int OUTPUT_B_TANK = 2;
    public static final int TANK_COUNT = 3;

    private static final String SPACING = "    ";

    private final SmartFluidTank[] tanks = new SmartFluidTank[TANK_COUNT];
    protected IFluidHandler fluidCapability;

    /**
     * 最近一次「原料从哪个面灌进来」。方向绑定规则：
     * <b>从某个面输入的反应物，只能从同一个面抽回去</b>，其它面的管道只能抽产物罐。
     * 玩家手动倒桶（无 side 上下文）不受此限制。
     */
    @Nullable
    private Direction lastInputSide;

    /**
     * 产物槽 A / B 各自绑定的输出面（1.0.83 用户反馈）：
     * <b>同一个产物只能从同一个方向输出，不能同时向各个方向输出。</b>
     *
     * <p>绑定规则与输入面同源 —— <b>第一个成功抽走该产物槽的面</b>即成为它的唯一输出面；
     * 之后其它面的管道无论怎么抽都只能得到空（该槽的产物只能从绑定面抽出）。
     * 两个产物槽各自独立绑定，所以两根分别接在不同面的输出管会自然各拿到一种产物。
     * {@code null} = 尚未绑定（任意面第一次抽取时绑定）。</p>
     */
    @Nullable
    private Direction outputSideA;
    @Nullable
    private Direction outputSideB;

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
                // 按「面」构造 handler：管道/漏斗从哪个面接，就只按那个面的规则进/出
                (ElectrolysisCellBlockEntity be, @Nullable Direction ctx) -> be.getFluidHandler(ctx)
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
        // 保留字段兼容旧调用；实际注册给管道的 handler 由 getFluidHandler(Direction) 按面新建
        this.fluidCapability = new CellFluidHandler(null);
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

    /** 玩家手动交互（倒桶/取液）使用的流体能力：不受方向绑定限制 */
    public IFluidHandler getFluidHandler() {
        return new CellFluidHandler(null);
    }

    /**
     * 管道/漏斗使用的能力：按接入面应用「方向绑定」规则。
     * 传 {@code null}（无面上下文）等价于玩家手动交互。
     */
    public IFluidHandler getFluidHandler(@Nullable Direction side) {
        return new CellFluidHandler(side);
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

    // ========== 产物输出方向绑定 ==========

    /** 该产物槽绑定的输出面；{@code null} = 尚未绑定（任意面都能成为第一个输出面） */
    @Nullable
    private Direction getOutputSide(int tank) {
        if (tank == OUTPUT_A_TANK) return outputSideA;
        if (tank == OUTPUT_B_TANK) return outputSideB;
        return null;
    }

    /** 该面能否抽这个产物槽（未绑定 → 可以；已绑定 → 只有绑定面可以） */
    private boolean canOutputFrom(int tank, Direction side) {
        Direction bound = getOutputSide(tank);
        return bound == null || bound == side;
    }

    /**
     * 第一次成功抽走某种产物时，把「抽取面」固化为该产物槽的唯一输出方向。
     * 只在 {@link IFluidHandler.FluidAction#EXECUTE} 时调用（模拟抽取不该改状态）。
     */
    private void bindOutputSideIfNeeded(int tank, Direction side) {
        if (getOutputSide(tank) != null) return;
        if (tank == OUTPUT_A_TANK) {
            outputSideA = side;
        } else if (tank == OUTPUT_B_TANK) {
            outputSideB = side;
        } else {
            return;
        }
        setChanged();
        if (hasLevel() && !level.isClientSide) sendData();
    }

    // ========== 受限流体能力 ==========

    private class CellFluidHandler implements IFluidHandler {

        /** 接入面；null = 玩家手动交互（不受方向限制） */
        @Nullable
        private final Direction side;

        CellFluidHandler(@Nullable Direction side) {
            this.side = side;
        }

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
            int filled = tanks[INPUT_TANK].fill(resource, action);
            // 第一次有原料从某个面灌入时，把「输入面」固定下来；
            // 之后该面的管道才能把原料抽回，其它面只能抽产物。
            if (filled > 0 && action.execute() && side != null && lastInputSide == null) {
                lastInputSide = side;
                setChanged();
            }
            return filled;
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return FluidStack.EMPTY;
            if (side == null) {
                // 玩家手动交互：任意罐都可抽（与旧行为一致）
                for (int i = 0; i < TANK_COUNT; i++) {
                    FluidStack drained = tanks[i].drain(resource, action);
                    if (!drained.isEmpty()) return drained;
                }
                return FluidStack.EMPTY;
            }
            // 管道：只有「输入面」能抽回原料；其它面只能抽产物罐
            if (side.equals(lastInputSide)) {
                return tanks[INPUT_TANK].drain(resource, action);
            }
            // 产物：只能从「本槽绑定的唯一输出面」抽；未绑定的槽在被抽走时绑定到当前面
            for (int i = OUTPUT_A_TANK; i < TANK_COUNT; i++) {
                if (!canOutputFrom(i, side)) continue;
                FluidStack drained = tanks[i].drain(resource, action);
                if (!drained.isEmpty()) {
                    if (action.execute()) bindOutputSideIfNeeded(i, side);
                    return drained;
                }
            }
            return FluidStack.EMPTY;
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            if (side == null) {
                // 玩家手动交互：优先产物槽，产物为空时再抽输入槽
                for (int i = OUTPUT_A_TANK; i < TANK_COUNT; i++) {
                    FluidStack drained = tanks[i].drain(maxDrain, action);
                    if (!drained.isEmpty()) return drained;
                }
                return tanks[INPUT_TANK].drain(maxDrain, action);
            }
            if (side.equals(lastInputSide)) {
                return tanks[INPUT_TANK].drain(maxDrain, action);
            }
            for (int i = OUTPUT_A_TANK; i < TANK_COUNT; i++) {
                if (!canOutputFrom(i, side)) continue;
                FluidStack drained = tanks[i].drain(maxDrain, action);
                if (!drained.isEmpty()) {
                    if (action.execute()) bindOutputSideIfNeeded(i, side);
                    return drained;
                }
            }
            return FluidStack.EMPTY;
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
        lastInputSide = null;
        if (tag.contains("LastInputSide")) {
            try {
                lastInputSide = Direction.byName(tag.getString("LastInputSide"));
            } catch (Exception ignored) {
                // 非法/旧数据：视为尚未绑定输入面
            }
        }
        // 产物输出方向绑定
        outputSideA = null;
        outputSideB = null;
        if (tag.contains("OutputSideA")) {
            try {
                outputSideA = Direction.byName(tag.getString("OutputSideA"));
            } catch (Exception ignored) {
                // 非法/旧数据：视为尚未绑定
            }
        }
        if (tag.contains("OutputSideB")) {
            try {
                outputSideB = Direction.byName(tag.getString("OutputSideB"));
            } catch (Exception ignored) {
                // 非法/旧数据：视为尚未绑定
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
        if (lastInputSide != null) {
            tag.putString("LastInputSide", lastInputSide.getName());
        }
        if (outputSideA != null) {
            tag.putString("OutputSideA", outputSideA.getName());
        }
        if (outputSideB != null) {
            tag.putString("OutputSideB", outputSideB.getName());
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
