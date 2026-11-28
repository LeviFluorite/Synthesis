package com.zhushi.synthesis.content.liquefier.column;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.NotNull;

/**
 * 单格精馏柱储罐的对外流体能力 —— <b>两个槽位</b>：0 = 气体罐、1 = 液体罐。
 *
 * <p>（#16 流向反转 / 2026-11-28）同一层可能同时有「向上穿过的气体」与「本层冷凝出的液体」，
 * 一个 {@link FluidTank} 只能存一种流体，所以每格拆成两个罐。槽位语义对管道不友好
 * （Create 管道只按流体本身匹配），因此：
 * <ul>
 *   <li>{@link #fill}：按<b>流体种类</b>路由 —— 密度 &lt; 0（气体）进 0 槽，其余进 1 槽；</li>
 *   <li>{@link #drain(FluidStack, FluidAction)}：按流体种类找到对应的罐；</li>
 *   <li>{@link #drain(int, FluidAction)}（无指定流体）：<b>先抽液体</b>（产物优先，与反应釜
 *       「产物罐优先」一致），再抽气体。</li>
 * </ul>
 * 这样「管道接哪格就存取哪格」的语义保持不变：往格子打气 → 气罐；从格子抽液 → 液罐。
 */
public final class LiquefierLayerFluidHandler implements IFluidHandler {

    /** 气体槽位 */
    public static final int GAS_SLOT = 0;
    /** 液体槽位 */
    public static final int LIQUID_SLOT = 1;

    private final FluidTank gasTank;
    private final FluidTank liquidTank;

    public LiquefierLayerFluidHandler(FluidTank gasTank, FluidTank liquidTank) {
        this.gasTank = gasTank;
        this.liquidTank = liquidTank;
    }

    /**
     * 是否为气体：沿用全工程统一口径 {@code FluidType#getDensity() < 0} 判气
     * （见 {@code ChemUnits} / {@code FluidEquivalence} / 旧 {@code LiquefierData}）。
     */
    public static boolean isGas(FluidStack stack) {
        return !stack.isEmpty() && stack.getFluid().getFluidType().getDensity() < 0;
    }

    private FluidTank tankFor(FluidStack stack) {
        return isGas(stack) ? gasTank : liquidTank;
    }

    @Override
    public int getTanks() {
        return 2;
    }

    @Override
    public @NotNull FluidStack getFluidInTank(int tank) {
        return switch (tank) {
            case GAS_SLOT -> gasTank.getFluid();
            case LIQUID_SLOT -> liquidTank.getFluid();
            default -> FluidStack.EMPTY;
        };
    }

    @Override
    public int getTankCapacity(int tank) {
        return switch (tank) {
            case GAS_SLOT -> gasTank.getCapacity();
            case LIQUID_SLOT -> liquidTank.getCapacity();
            default -> 0;
        };
    }

    @Override
    public boolean isFluidValid(int tank, @NotNull FluidStack stack) {
        if (stack.isEmpty()) return false;
        if (tank == GAS_SLOT) return isGas(stack);
        if (tank == LIQUID_SLOT) return !isGas(stack);
        return false;
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource.isEmpty()) return 0;
        // 按流体种类路由：气体进气罐、液体进液罐（不互相挤占，避免气体把产物槽堵死）
        return tankFor(resource).fill(resource, action);
    }

    @Override
    public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource.isEmpty()) return FluidStack.EMPTY;
        FluidTank preferred = tankFor(resource);
        FluidStack drained = preferred.drain(resource, action);
        if (!drained.isEmpty()) return drained;
        // 兜底：NBT/旧数据里流体可能被写进「不该在的罐」，按种类再试另一罐
        FluidTank other = preferred == gasTank ? liquidTank : gasTank;
        return other.drain(resource, action);
    }

    @Override
    public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
        if (maxDrain <= 0) return FluidStack.EMPTY;
        // 产物优先：先抽液体，再抽气体
        FluidStack drained = liquidTank.drain(maxDrain, action);
        if (!drained.isEmpty()) return drained;
        return gasTank.drain(maxDrain, action);
    }
}
