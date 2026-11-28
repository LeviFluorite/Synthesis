package com.zhushi.synthesis.content.vessel;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * 一格多容器方块的<b>流体能力</b>：把方块实体里每个座位的流体槽摊平成多槽 {@link IFluidHandler}
 * （槽位顺序 = 座位顺序，动态变化）。
 *
 * <p>管道 / 泵 / 注液机接上来时：</p>
 * <ul>
 *   <li><b>注入</b>：从第 0 个座位开始找第一个能装的；不混装由 {@code FluidTank} 自己管；</li>
 *   <li><b>抽出</b>：从第一个非空座位抽。</li>
 * </ul>
 *
 * <p>单个容器之间的精确取 / 倒（手持桶、另一个容器）走
 * {@link FluidVesselBlock} 的命中座位逻辑，不经过这里。</p>
 */
public class VesselSeatFluidHandler implements IFluidHandler {

    private final FluidVesselBlockEntity blockEntity;

    public VesselSeatFluidHandler(FluidVesselBlockEntity blockEntity) {
        this.blockEntity = blockEntity;
    }

    @Override
    public int getTanks() {
        return blockEntity.seatCount();
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        VesselSeat seat = blockEntity.seat(tank);
        return seat == null ? FluidStack.EMPTY : seat.tank().getFluid();
    }

    @Override
    public int getTankCapacity(int tank) {
        VesselSeat seat = blockEntity.seat(tank);
        return seat == null ? 0 : seat.tank().getCapacity();
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        VesselSeat seat = blockEntity.seat(tank);
        return seat != null && seat.tank().isFluidValid(stack);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return 0;
        }
        for (int i = 0; i < blockEntity.seatCount(); i++) {
            VesselSeat seat = blockEntity.seat(i);
            if (seat == null) {
                continue;
            }
            int accepted = seat.tank().fill(resource, action);
            if (accepted > 0) {
                return accepted;
            }
        }
        return 0;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return FluidStack.EMPTY;
        }
        for (int i = 0; i < blockEntity.seatCount(); i++) {
            VesselSeat seat = blockEntity.seat(i);
            if (seat == null) {
                continue;
            }
            FluidStack drained = seat.tank().drain(resource, action);
            if (!drained.isEmpty()) {
                return drained;
            }
        }
        return FluidStack.EMPTY;
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        for (int i = 0; i < blockEntity.seatCount(); i++) {
            VesselSeat seat = blockEntity.seat(i);
            if (seat == null) {
                continue;
            }
            FluidStack drained = seat.tank().drain(maxDrain, action);
            if (!drained.isEmpty()) {
                return drained;
            }
        }
        return FluidStack.EMPTY;
    }
}
