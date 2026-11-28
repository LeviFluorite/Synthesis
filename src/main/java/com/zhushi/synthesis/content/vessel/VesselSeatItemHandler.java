package com.zhushi.synthesis.content.vessel;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 一格多容器方块的<b>物品能力</b>：把每个座位的固体物品槽摊平成一个大 {@link IItemHandler}
 * （槽位 = 座位 0 的 N 格 + 座位 1 的 N 格 + …，动态变化）。
 *
 * <p>漏斗 / 溜槽 / 机械臂往里塞东西时依次填满各个座位；取出时按摊平后的槽位下标定位。
 * 槽位数会随「往里放容器」变化——自动化设备每 tick 取一次 {@link #getSlots()}，动态没问题。</p>
 */
public class VesselSeatItemHandler implements IItemHandler {

    private final FluidVesselBlockEntity blockEntity;

    public VesselSeatItemHandler(FluidVesselBlockEntity blockEntity) {
        this.blockEntity = blockEntity;
    }

    /** 摊平后的槽位 → 座位下标。 */
    private int seatIndexForSlot(int slot) {
        int offset = 0;
        for (int i = 0; i < blockEntity.seatCount(); i++) {
            VesselSeat seat = blockEntity.seat(i);
            int slots = seat == null ? 0 : seat.inventory().getSlots();
            if (slot < offset + slots) {
                return i;
            }
            offset += slots;
        }
        return -1;
    }

    /** 摊平后的槽位 → 座位内的局部槽位。 */
    private int localSlot(int slot) {
        int offset = 0;
        for (int i = 0; i < blockEntity.seatCount(); i++) {
            VesselSeat seat = blockEntity.seat(i);
            int slots = seat == null ? 0 : seat.inventory().getSlots();
            if (slot < offset + slots) {
                return slot - offset;
            }
            offset += slots;
        }
        return -1;
    }

    @Override
    public int getSlots() {
        int total = 0;
        for (int i = 0; i < blockEntity.seatCount(); i++) {
            VesselSeat seat = blockEntity.seat(i);
            if (seat != null) {
                total += seat.inventory().getSlots();
            }
        }
        return total;
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        int seatIndex = seatIndexForSlot(slot);
        VesselSeat seat = blockEntity.seat(seatIndex);
        if (seat == null) {
            return ItemStack.EMPTY;
        }
        return seat.inventory().getStackInSlot(localSlot(slot));
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        int seatIndex = seatIndexForSlot(slot);
        VesselSeat seat = blockEntity.seat(seatIndex);
        if (seat == null) {
            return stack;
        }
        return seat.inventory().insertItem(localSlot(slot), stack, simulate);
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        int seatIndex = seatIndexForSlot(slot);
        VesselSeat seat = blockEntity.seat(seatIndex);
        if (seat == null) {
            return ItemStack.EMPTY;
        }
        return seat.inventory().extractItem(localSlot(slot), amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        int seatIndex = seatIndexForSlot(slot);
        VesselSeat seat = blockEntity.seat(seatIndex);
        if (seat == null) {
            return 0;
        }
        return seat.inventory().getSlotLimit(localSlot(slot));
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        int seatIndex = seatIndexForSlot(slot);
        VesselSeat seat = blockEntity.seat(seatIndex);
        if (seat == null) {
            return false;
        }
        return seat.inventory().isItemValid(localSlot(slot), stack);
    }
}
