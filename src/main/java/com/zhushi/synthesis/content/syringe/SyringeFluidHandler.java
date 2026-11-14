package com.zhushi.synthesis.content.syringe;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

/**
 * 注射器的物品流体能力（{@code docs/syringe-fluid.md} §5）：<b>接受任意流体</b>，
 * 容量 {@link SyringeItem#CAPACITY} = 250 mB。
 *
 * <p>本类直接改写传入的 {@link ItemStack}（NeoForge 物品能力的标准做法，参考 {@code FluidBucketWrapper}）：
 * 能力提供者在每次查询时都会新建一个 handler，{@code stack} 就是查询时的那一份，
 * 因此 {@link #getContainer()} 直接返回同一个实例即可（Create 的注液机 / 物品排水口靠它把改完的 stack 写回置物台）。</p>
 *
 * <p>fill / drain 规则见 §5.1、§5.2 的表格：</p>
 * <ul>
 *   <li>空针：接受 {@code min(量, 250)}，写入来液（<b>保留其组件补丁</b>）；</li>
 *   <li>同种同组件（未满）：接受 {@code min(量, 250 - 当前)}，只累加量；</li>
 *   <li>已满 / 异种 / 异组件 / 空栈：返回 0（不混装，也不自动倒掉重灌）；</li>
 *   <li>drain：{@code min(maxDrain, 存量)}，抽干则变回空针（调用方给足 250 时即一次抽干）。</li>
 * </ul>
 *
 * <p>能力注册在 {@code SynthesisMod#registerCapabilities}，<b>只给注射器注册</b>。</p>
 */
public class SyringeFluidHandler implements IFluidHandlerItem {

    private final ItemStack container;

    public SyringeFluidHandler(ItemStack container) {
        this.container = container;
    }

    /** 关键：调用方（Create 的注液机 / 物品排水口）靠它拿回"改完之后的容器"。 */
    @Override
    public ItemStack getContainer() {
        return container;
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public int getTankCapacity(int tank) {
        return SyringeItem.CAPACITY;
    }

    /** 任意流体都合法（空栈除外）。 */
    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return stack != null && !stack.isEmpty();
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return SyringeItem.getFluid(container);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return 0;
        }
        if (action.execute()) {
            // 旧存档的针第一次被注液机碰到时先落盘成新组件，再按新格式读写（§10 配套改动）
            SyringeItem.migrateLegacy(container);
        }
        FluidStack stored = SyringeItem.getFluid(container);
        int current = stored.getAmount();
        if (current >= SyringeItem.CAPACITY) {
            return 0;                                                     // 满针：拒绝
        }
        if (current > 0 && !FluidStack.isSameFluidSameComponents(stored, resource)) {
            return 0;                                                     // 异种（含异组件药水）：拒绝
        }
        int accepted = Math.min(resource.getAmount(), SyringeItem.CAPACITY - current);
        if (accepted <= 0) {
            return 0;
        }
        if (action.execute()) {
            // 空针用来液（保留其组件补丁），续灌用存量（保留原组件），只改量
            FluidStack merged = current > 0 ? stored : resource.copy();
            merged.setAmount(current + accepted);
            SyringeItem.setFluid(container, merged);
        }
        return accepted;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource == null || resource.isEmpty()) {
            return FluidStack.EMPTY;
        }
        FluidStack stored = SyringeItem.getFluid(container);
        // 标准契约：抽出的东西必须和要求的对得上（同种 + 同组件）
        if (stored.isEmpty() || !FluidStack.isSameFluidSameComponents(stored, resource)) {
            return FluidStack.EMPTY;
        }
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        if (action.execute()) {
            SyringeItem.migrateLegacy(container);      // §10 配套改动
        }
        FluidStack stored = SyringeItem.getFluid(container);
        if (stored.isEmpty() || maxDrain <= 0) {
            return FluidStack.EMPTY;
        }
        int drained = Math.min(maxDrain, stored.getAmount());
        FluidStack out = stored.copyWithAmount(drained);         // 带组件，下游才认得出是哪瓶药水
        if (action.execute()) {
            if (drained >= stored.getAmount()) {
                SyringeItem.clear(container);                    // 抽干 → 空针
            } else {
                SyringeItem.setFluid(container, stored.copyWithAmount(stored.getAmount() - drained));
            }
        }
        return out;
    }
}
