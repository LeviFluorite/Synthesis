package com.zhushi.synthesis.content.liquefier.column;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 一层（一个 Y 高度的 width×width 格）的聚合视图 —— 把该层每一格 BE 上的
 * 「气罐 + 液罐」（{@link LiquefierLayerTanks}）聚合成一个只读/可操作的层视图。
 *
 * <p>层罐物理上分散在每格 BE（#15），但机器逻辑与护目镜仍按「层」思考：
 * <ul>
 *   <li>顶层（layer = height-1）：气体终点（最顶上排不掉的余气留在这里等管道抽）；</li>
 *   <li>底层（layer = 0）：气体入口（管道往任意一格打气即可）；</li>
 *   <li>中间层：气体向上穿过、冷凝液留在本层。</li>
 * </ul>
 * 因此本类把「一层的 width² 个气罐」当成一个总容量 8000×width² 的虚拟罐来填/抽
 * （逐个罐 first-fit），这样无论管道插在层内哪一格，机器结算口径都一致。
 *
 * <p><b>成员校验</b>：只接受 {@code be.getController()} 等于本柱 controller 坐标的 BE，
 * 避免把旁边另一座独立储罐/另一根柱子的层罐当成自己的（结构拆分后的错配是幽灵数据的来源之一）。
 */
public final class LiquefierLayerStorage {

    private final List<FluidTank> gasTanks;
    private final List<FluidTank> liquidTanks;

    private LiquefierLayerStorage(List<FluidTank> gasTanks, List<FluidTank> liquidTanks) {
        this.gasTanks = gasTanks;
        this.liquidTanks = liquidTanks;
    }

    /**
     * 取某一层的聚合视图。
     *
     * @param level   世界（客户端也行——护目镜要读客户端的层罐）
     * @param base    本柱 controller 坐标（最小角）
     * @param width   结构宽（1..3）
     * @param layer   层索引（0 = 底层，height-1 = 顶层）
     * @return 该层至少有一个层罐时返回视图，否则 {@code null}（结构在这个高度不存在）
     */
    @Nullable
    public static LiquefierLayerStorage of(Level level, BlockPos base, int width, int layer) {
        if (level == null || base == null) return null;
        int w = Math.max(1, width);
        List<FluidTank> gas = new ArrayList<>(w * w);
        List<FluidTank> liquid = new ArrayList<>(w * w);
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < w; z++) {
                BlockPos pos = base.offset(x, layer, z);
                BlockEntity be = level.getBlockEntity(pos);
                if (!(be instanceof FluidTankBlockEntity tank)) continue;
                if (!tank.getController().equals(base)) continue;
                if (!(tank instanceof LiquefierLayerTanks layerTanks)) continue;
                FluidTank gasTank = layerTanks.synthesis$getLayerGasTank();
                FluidTank liquidTank = layerTanks.synthesis$getLayerLiquidTank();
                if (gasTank != null) gas.add(gasTank);
                if (liquidTank != null) liquid.add(liquidTank);
            }
        }
        if (gas.isEmpty() && liquid.isEmpty()) return null;
        return new LiquefierLayerStorage(gas, liquid);
    }

    public boolean hasGas() {
        return !firstGas().isEmpty();
    }

    /** 本层第一种非空气体（机器按「一层一种气」处理；混合气请用管道分路）。 */
    public FluidStack firstGas() {
        for (FluidTank tank : gasTanks) {
            if (!tank.isEmpty()) return tank.getFluid();
        }
        return FluidStack.EMPTY;
    }

    /** 本层气体总量（mB）。 */
    public int gasAmount() {
        int total = 0;
        for (FluidTank tank : gasTanks) total += tank.getFluidAmount();
        return total;
    }

    /** 本层指定气体的总量（mB）。 */
    public int gasAmountOf(FluidStack kind) {
        if (kind.isEmpty()) return 0;
        int total = 0;
        for (FluidTank tank : gasTanks) {
            if (!tank.isEmpty() && FluidStack.isSameFluidSameComponents(tank.getFluid(), kind)) {
                total += tank.getFluidAmount();
            }
        }
        return total;
    }

    /** 从本层抽走指定气体，返回实际抽走的量。 */
    public int drainGas(FluidStack kind, int max) {
        if (kind.isEmpty() || max <= 0) return 0;
        int remaining = max;
        int total = 0;
        for (FluidTank tank : gasTanks) {
            if (remaining <= 0) break;
            if (tank.isEmpty() || !FluidStack.isSameFluidSameComponents(tank.getFluid(), kind)) continue;
            int drained = tank.drain(Math.min(remaining, tank.getFluidAmount()),
                    IFluidHandler.FluidAction.EXECUTE).getAmount();
            remaining -= drained;
            total += drained;
        }
        return total;
    }

    /** 往本层气罐充指定气体（first-fit），返回实际接收量。 */
    public int fillGas(FluidStack stack) {
        return fillInto(gasTanks, stack);
    }

    /** 本层还能接多少这种气体：空罐算满容量、同种算剩余空间、异种算 0。 */
    public int spaceForGas(FluidStack stack) {
        return spaceFor(gasTanks, stack);
    }

    /** 本层气体快照（合并成一种流体，数量为全层总量）；空层返回 {@link FluidStack#EMPTY}。 */
    public FluidStack snapshotGas() {
        for (FluidTank tank : gasTanks) {
            if (!tank.isEmpty()) {
                return new FluidStack(tank.getFluid().getFluid(), gasAmountOf(tank.getFluid()));
            }
        }
        return FluidStack.EMPTY;
    }

    /** 抽干本层气体并按流体种类合并返回（结构变化时按 Y 重新分配用）。 */
    public List<FluidStack> drainAllGas() {
        return drainAll(gasTanks);
    }

    /** 本层液体罐总容量（mB）。 */
    public int liquidCapacity() {
        int total = 0;
        for (FluidTank tank : liquidTanks) total += tank.getCapacity();
        return total;
    }

    /** 本层液体总量（mB）。 */
    public int liquidAmount() {
        int total = 0;
        for (FluidTank tank : liquidTanks) total += tank.getFluidAmount();
        return total;
    }

    /** 本层液体快照（合并成一种流体）。 */
    public FluidStack snapshotLiquid() {
        for (FluidTank tank : liquidTanks) {
            if (!tank.isEmpty()) {
                return new FluidStack(tank.getFluid().getFluid(), liquidAmountOf(tank.getFluid()));
            }
        }
        return FluidStack.EMPTY;
    }

    public int liquidAmountOf(FluidStack kind) {
        int total = 0;
        for (FluidTank tank : liquidTanks) {
            if (!tank.isEmpty() && FluidStack.isSameFluidSameComponents(tank.getFluid(), kind)) {
                total += tank.getFluidAmount();
            }
        }
        return total;
    }

    /** 本层还能接多少这种液体。 */
    /** 抽走指定液体（最多 {@code max} mB），返回实际抽走量：反向气化用。 */
    public int drainLiquid(FluidStack kind, int max) {
        if (kind.isEmpty() || max <= 0) return 0;
        int drained = 0;
        for (FluidTank tank : liquidTanks) {
            if (drained >= max) break;
            if (tank.isEmpty() || !FluidStack.isSameFluid(tank.getFluid(), kind)) continue;
            drained += tank.drain(max - drained, IFluidHandler.FluidAction.EXECUTE).getAmount();
        }
        return drained;
    }

    public int liquidSpaceFor(FluidStack stack) {
        return spaceFor(liquidTanks, stack);
    }

    /** 往本层液罐充指定液体（first-fit），返回实际接收量。 */
    public int fillLiquid(FluidStack stack) {
        return fillInto(liquidTanks, stack);
    }

    /** 抽干本层液体并按流体种类合并返回。 */
    public List<FluidStack> drainAllLiquid() {
        return drainAll(liquidTanks);
    }

    /**
     * 把本层气体尽量往上一层挪（气相：自下而上）。
     *
     * @return 实际移动量
     */
    public int moveGasTo(@Nullable LiquefierLayerStorage target) {
        if (target == null) return 0;
        int moved = 0;
        for (FluidTank tank : gasTanks) {
            if (tank.isEmpty()) continue;
            FluidStack fluid = tank.getFluid();
            int canMove = Math.min(tank.getFluidAmount(), target.spaceForGas(fluid));
            if (canMove <= 0) continue;
            FluidStack drained = tank.drain(canMove, IFluidHandler.FluidAction.EXECUTE);
            if (drained.isEmpty()) continue;
            int accepted = target.fillGas(drained);
            if (accepted < drained.getAmount()) {
                tank.fill(drained.copyWithAmount(drained.getAmount() - accepted),
                        IFluidHandler.FluidAction.EXECUTE);
            }
            moved += accepted;
        }
        return moved;
    }

    /**
     * 把本层「超过保留量」的液体往下一层溢流（液相：自上而下）。
     *
     * @param keep 本层要保留的液体总量（mB），按液罐数平均分摊到每个罐
     * @return 实际移动量
     */
    public int moveLiquidExcessTo(@Nullable LiquefierLayerStorage target, int keep) {
        if (target == null || liquidTanks.isEmpty()) return 0;
        int keepPerTank = Math.max(1, keep / liquidTanks.size());
        int moved = 0;
        for (FluidTank tank : liquidTanks) {
            if (tank.isEmpty()) continue;
            int excess = tank.getFluidAmount() - keepPerTank;
            if (excess <= 0) continue;
            FluidStack drained = tank.drain(excess, IFluidHandler.FluidAction.EXECUTE);
            if (drained.isEmpty()) continue;
            int accepted = target.fillLiquid(drained);
            if (accepted < drained.getAmount()) {
                tank.fill(drained.copyWithAmount(drained.getAmount() - accepted),
                        IFluidHandler.FluidAction.EXECUTE);
            }
            moved += accepted;
        }
        return moved;
    }

    // ========== 内部工具 ==========

    private static int fillInto(List<FluidTank> tanks, FluidStack stack) {
        if (stack.isEmpty()) return 0;
        int remaining = stack.getAmount();
        int total = 0;
        for (FluidTank tank : tanks) {
            if (remaining <= 0) break;
            int accepted = tank.fill(stack.copyWithAmount(remaining), IFluidHandler.FluidAction.EXECUTE);
            remaining -= accepted;
            total += accepted;
        }
        return total;
    }

    private static int spaceFor(List<FluidTank> tanks, FluidStack stack) {
        if (stack.isEmpty()) return 0;
        int space = 0;
        for (FluidTank tank : tanks) {
            if (tank.isEmpty()) space += tank.getCapacity();
            else if (FluidStack.isSameFluidSameComponents(tank.getFluid(), stack)) space += tank.getSpace();
        }
        return space;
    }

    private static List<FluidStack> drainAll(List<FluidTank> tanks) {
        List<FluidStack> result = new ArrayList<>(1);
        for (FluidTank tank : tanks) {
            if (tank.isEmpty()) continue;
            FluidStack drained = tank.drain(tank.getFluidAmount(), IFluidHandler.FluidAction.EXECUTE);
            if (drained.isEmpty()) continue;
            mergeInto(result, drained);
        }
        return result;
    }

    private static void mergeInto(List<FluidStack> list, FluidStack stack) {
        for (FluidStack existing : list) {
            if (FluidStack.isSameFluidSameComponents(existing, stack)) {
                existing.grow(stack.getAmount());
                return;
            }
        }
        list.add(stack.copy());
    }
}
