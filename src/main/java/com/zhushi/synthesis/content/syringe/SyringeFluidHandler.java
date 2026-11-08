package com.zhushi.synthesis.content.syringe;

import com.simibubi.create.content.fluids.potion.PotionFluid;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

/**
 * 注射器的物品流体能力（{@code docs/syringe.md} §5）。
 *
 * <p>只接受 {@code create:potion}（= Create 的药水类型），容量 {@link SyringeItem#CAPACITY} = 250 mB。</p>
 *
 * <p>本类直接改写传入的 {@link ItemStack}（NeoForge 物品能力的标准做法，参考 {@code FluidBucketWrapper}）：
 * 能力提供者在每次查询时都会新建一个 handler，{@code stack} 就是查询时的那一份，
 * 因此 {@link #getContainer()} 直接返回同一个实例即可（Create 的注液机靠它把改完的 stack 写回置物台）。</p>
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
    public FluidStack getFluidInTank(int tank) {
        int amount = SyringeItem.getAmount(container);
        if (amount <= 0) {
            return FluidStack.EMPTY;
        }
        // 必须用 Create 的工厂还原，否则下游拿到的是"不带 POTION_CONTENTS 的无色无效果药水"
        return PotionFluid.of(amount, SyringeItem.getContents(container), PotionFluid.BottleType.REGULAR);
    }

    @Override
    public int getTankCapacity(int tank) {
        return SyringeItem.CAPACITY;
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return isPotionFluid(stack);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (!isPotionFluid(resource)) {
            return 0;                                       // 水/油/其它模组流体：一律拒收
        }
        PotionContents incoming = resource.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!incoming.hasEffects()) {
            return 0;                                       // 水瓶/无效果药水：拒收
        }

        int current = SyringeItem.getAmount(container);
        if (current > 0 && !SyringeItem.samePotion(SyringeItem.getContents(container), incoming)) {
            return 0;                                       // 不混装：半针只续同一种药水
        }
        int accepted = Math.min(resource.getAmount(), SyringeItem.CAPACITY - current);
        if (accepted <= 0) {
            return 0;                                       // 已满
        }

        if (action.execute()) {
            SyringeItem.setPotion(container, incoming, current + accepted);
        }
        return accepted;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (!isPotionFluid(resource)) {
            return FluidStack.EMPTY;
        }
        // 标准契约：抽出的东西必须和要求的对得上，所以只肯抽"同一种药水"
        PotionContents requested = resource.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!SyringeItem.samePotion(SyringeItem.getContents(container), requested)) {
            return FluidStack.EMPTY;
        }
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        int current = SyringeItem.getAmount(container);
        if (current <= 0 || maxDrain <= 0) {
            return FluidStack.EMPTY;
        }

        int drained = Math.min(maxDrain, current);
        FluidStack out = PotionFluid.of(drained, SyringeItem.getContents(container),
                PotionFluid.BottleType.REGULAR);
        if (action.execute()) {
            // setPotion 在 <= 0 时自动 clear()，等价于抽干后变回空针
            SyringeItem.setPotion(container, SyringeItem.getContents(container), current - drained);
        }
        return out;
    }

    /**
     * 只认 {@code create:potion}：流体类型是 Create 的药水类型（主判定），
     * 或流体自带 {@code POTION_CONTENTS} 组件（退路，防 Create 改内部类后 {@code instanceof} 失效）。
     */
    private static boolean isPotionFluid(FluidStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.getFluid().getFluidType() instanceof PotionFluid.PotionFluidType
                || stack.get(DataComponents.POTION_CONTENTS) != null;
    }
}
