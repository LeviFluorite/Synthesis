package com.zhushi.synthesis.content.vessel;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * 一个「座位」= 放在同一个方块里的一只容器（烧杯 / 圆底烧瓶）。
 *
 * <p>方块形态从 1.1.12 起支持<b>一格放多只</b>：{@code FluidVesselBlockEntity} 里最多 4 个
 * {@link VesselSeat}，每只容器有自己的种类（决定容量 / 固体槽位数）、自己的流体槽和自己的
 * 固体物品槽。摆放位置由「这一格里放了几只」决定，见 {@link VesselClusterLayout}。</p>
 *
 * <p>NBT 结构（单个 seat 一个 compound）：</p>
 * <pre>
 * { Kind: "beaker" | "round_bottom_flask",
 *   Tank: &lt;FluidTank.writeToNBT&gt;,
 *   Inventory: &lt;ItemStackHandler.serializeNBT&gt; }
 * </pre>
 *
 * <p>旧版（1.1.11 及以前）一格只放一只，方块实体根上的 {@code TankContent / FluidStack /
 * Inventory} 会被 {@link FluidVesselBlockEntity#loadAdditional} 当成「第 0 个座位」读进来，
 * 老存档不会丢内容。</p>
 */
public final class VesselSeat {

    public static final String TAG_KIND = "Kind";
    public static final String TAG_TANK = "Tank";
    public static final String TAG_INVENTORY = "Inventory";

    private final VesselKind kind;
    private final VesselTank tank;
    private final ItemStackHandler inventory;

    VesselSeat(VesselKind kind, Runnable onChanged) {
        this.kind = kind;
        this.tank = new VesselTank(kind.capacity(), onChanged);
        this.inventory = new ItemStackHandler(kind.slots()) {
            @Override
            protected void onContentsChanged(int slot) {
                onChanged.run();
            }
        };
    }

    // ==================== 访问器 ====================

    public VesselKind kind() {
        return kind;
    }

    public FluidTank tank() {
        return tank;
    }

    public ItemStackHandler inventory() {
        return inventory;
    }

    public int capacity() {
        return kind.capacity();
    }

    public FluidStack fluid() {
        return tank.getFluid();
    }

    public boolean isEmpty() {
        return tank.isEmpty() && !hasAnyItem();
    }

    public boolean hasAnyItem() {
        for (int i = 0; i < inventory.getSlots(); i++) {
            if (!inventory.getStackInSlot(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    // ==================== NBT ====================

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString(TAG_KIND, kind.id());
        if (!tank.isEmpty()) {
            tag.put(TAG_TANK, tank.writeToNBT(registries, new CompoundTag()));
        }
        tag.put(TAG_INVENTORY, inventory.serializeNBT(registries));
        return tag;
    }

    static VesselSeat load(CompoundTag tag, HolderLookup.Provider registries, Runnable onChanged) {
        VesselKind kind = VesselKind.byId(tag.getString(TAG_KIND));
        VesselSeat seat = new VesselSeat(kind, onChanged);
        if (tag.contains(TAG_TANK, Tag.TAG_COMPOUND)) {
            seat.tank.readFromNBT(registries, tag.getCompound(TAG_TANK));
        }
        if (tag.contains(TAG_INVENTORY, Tag.TAG_COMPOUND)) {
            seat.inventory.deserializeNBT(registries, tag.getCompound(TAG_INVENTORY));
        }
        return seat;
    }

    /** 内容一变就通知宿主方块实体标脏 + 同步。 */
    private static final class VesselTank extends FluidTank {

        private final Runnable onChanged;

        private VesselTank(int capacity, Runnable onChanged) {
            super(capacity);
            this.onChanged = onChanged;
        }

        @Override
        protected void onContentsChanged() {
            onChanged.run();
        }
    }
}
