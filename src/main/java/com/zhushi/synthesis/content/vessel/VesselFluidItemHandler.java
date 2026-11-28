package com.zhushi.synthesis.content.vessel;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

/**
 * 圆底烧瓶 / 烧杯<b>物品形态</b>的流体能力（{@code Capabilities.FluidHandler.ITEM}）。
 *
 * <p>规则与注射器（{@code SyringeFluidHandler}）一致：接受任意流体，不混装；
 * 数据写进 {@link VesselFluidComponents#VESSEL_FLUID}（{@code SimpleFluidContent} 自带 codec，
 * 这里拿不到 {@code HolderLookup.Provider} 也能深拷完整 FluidStack、保留组件补丁）。</p>
 *
 * <p>直接改写传入的 {@link ItemStack}（NeoForge 物品能力标准做法）：Create 的注液机 /
 * 物品排水口靠 {@link #getContainer()} 把改完的容器写回置物台 / 背包。</p>
 */
public class VesselFluidItemHandler implements IFluidHandlerItem {

    private final ItemStack container;

    public VesselFluidItemHandler(ItemStack container) {
        this.container = container;
    }

    @Override
    public ItemStack getContainer() {
        return container;
    }

    private int capacity() {
        return container.getItem() instanceof FluidVesselItem item
                ? item.capacity() : VesselKind.ROUND_BOTTOM_FLASK.capacity();
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public int getTankCapacity(int tank) {
        return capacity();
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return stack != null && !stack.isEmpty();
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return FluidVesselItem.getFluid(container);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return 0;
        }
        FluidStack stored = FluidVesselItem.getFluid(container);
        int current = stored.getAmount();
        int capacity = capacity();
        if (current >= capacity) {
            return 0;
        }
        if (current > 0 && !FluidStack.isSameFluidSameComponents(stored, resource)) {
            return 0;   // 不混装
        }
        int accepted = Math.min(resource.getAmount(), capacity - current);
        if (accepted <= 0) {
            return 0;
        }
        if (action.execute()) {
            FluidStack merged = current > 0 ? stored : resource.copy();
            merged.setAmount(current + accepted);
            FluidVesselItem.setFluid(container, merged);
        }
        return accepted;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return FluidStack.EMPTY;
        }
        FluidStack stored = FluidVesselItem.getFluid(container);
        if (stored.isEmpty() || !FluidStack.isSameFluidSameComponents(stored, resource)) {
            return FluidStack.EMPTY;
        }
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        FluidStack stored = FluidVesselItem.getFluid(container);
        if (stored.isEmpty() || maxDrain <= 0) {
            return FluidStack.EMPTY;
        }
        int drained = Math.min(maxDrain, stored.getAmount());
        FluidStack out = stored.copyWithAmount(drained);
        if (action.execute()) {
            FluidVesselItem.setFluid(container, stored.copyWithAmount(stored.getAmount() - drained));
        }
        return out;
    }
}
