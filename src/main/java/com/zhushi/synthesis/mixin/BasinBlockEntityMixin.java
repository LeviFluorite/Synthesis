package com.zhushi.synthesis.mixin;

import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.foundation.item.SmartInventory;
import com.zhushi.synthesis.SynthesisItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Iterator;
import java.util.List;

/**
 * 搅拌盆「搅拌子不消耗」补丁 —— 让 {@code synthesis:stirring_rod} 在搅拌盆里表现为催化剂。
 *
 * <p><b>问题（2026-11-27 实机反馈）</b>：{@code synthesis:mixing/salt_from_water.json}
 * （100mB 水 + 1 搅拌子 → 盐 + 1 搅拌子）在搅拌盆里只能做一次，之后停住，必须把搅拌子从
 * 产物槽取出再丢回盆里才会继续。</p>
 *
 * <p><b>根因（javap/vineflower 取证 Create 6.0.10-280）</b>：
 * <ol>
 *   <li>{@code BasinRecipe.apply(basin, recipe, test)} 先走一遍 {@code simulate=true} 的预演，
 *       产物通过 {@link BasinBlockEntity#acceptOutputs} 的模拟插入校验能否放进
 *       {@code outputInventory}；</li>
 *   <li>产物里的「搅拌子 → 搅拌子」让搅拌子被写进 <b>产物槽</b>（outputInventory），
 *       而 Create 的 {@code BasinInventory.insertItem} 有一条「同一容器内不允许出现第二个同物品」
 *       的去重规则（{@code i != slot && isSameItemSameComponents(...) → 直接拒收}）；</li>
 *   <li>下一轮匹配时，预演插入「搅拌子产物」会被该去重规则拒收（预演不真的搬走产物槽里的搅拌子），
 *       {@code acceptOutputs} 返回 false → {@code BasinRecipe.match} 失败 →
 *       {@code MechanicalMixerBlockEntity.applyBasinRecipe} 里的
 *       {@code matchBasinRecipe(currentRecipe)} 为 false，搅拌器不再连续作业。</li>
 * </ol></p>
 *
 * <p><b>修法</b>：搅拌子作为催化剂，本就不该停在产物槽。在产物写入后（以及每个服务器 tick）
 * 把 {@code outputInventory} / 侧向输出的 {@code spoutputBuffer} 中的搅拌子<b>移动</b>（不是复制）
 * 回输入槽，等价于玩家手动放回。搅拌子回到输入槽后，下一轮预演能正常提取并匹配置盐配方，
 * 搅拌器即可一直作业到水耗尽；其它配方不含搅拌子，行为完全不变。</p>
 *
 * <p><b>注入点</b>（全部 javap 6.0.10-280 取证，均为 {@code BasinBlockEntity} 自身声明的成员）：
 * <ul>
 *   <li>{@code acceptOutputs(List, List, boolean)} RETURN —— 产物刚写进盆里，立刻搬回输入槽；
 *       只处理 {@code simulate == false}，不干扰 {@code BasinRecipe.match} 的预演。</li>
 *   <li>{@code tick()} TAIL —— 兜底：旧存档里已经卡在产物槽的搅拌子、或其它路径写进产物槽的
 *       搅拌子，也能在下一秒自动回槽（不需要玩家手动掏）。客户端不执行（物品搬运只在服务端做）。</li>
 * </ul></p>
 *
 * <p>Remap：注入的是 Create 自己的类（官方映射），因此 {@code remap = false}，与
 * {@link MechanicalMixerMixin} / {@link FluidTankBlockEntityMixin} 一致。</p>
 */
@Mixin(value = BasinBlockEntity.class, remap = false)
public abstract class BasinBlockEntityMixin {

    /**
     * 侧向输出时产物先进这个缓冲（{@code acceptOutputsInner} 里 direction != DOWN 的分支），
     * 再由 {@code tryClearingSpoutputOverflow} 推给相邻容器。字段由 {@code BasinBlockEntity}
     * 自身声明（不是父类），可以安全 {@code @Shadow}。
     */
    @Shadow
    protected List<ItemStack> spoutputBuffer;

    // ========== 注入：产物写入后立刻回槽 ==========

    @Inject(method = "acceptOutputs", at = @At("RETURN"))
    private void synthesis$returnRodAfterOutputs(List<ItemStack> outputItems, List<FluidStack> outputFluids,
                                                 boolean simulate, CallbackInfoReturnable<Boolean> cir) {
        if (simulate) {
            // 预演阶段（BasinRecipe.match / apply 的模拟校验）不搬物品，否则会干扰配方匹配
            return;
        }
        synthesis$moveRodsBackToInput((BasinBlockEntity) (Object) this);
    }

    // ========== 注入：每 tick 兜底 ==========

    @Inject(method = "tick", at = @At("TAIL"))
    private void synthesis$rescueRodFromOutputs(CallbackInfo ci) {
        BasinBlockEntity self = (BasinBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || level.isClientSide) {
            return;
        }
        synthesis$moveRodsBackToInput(self);
    }

    // ========== 实现 ==========

    /**
     * 把搅拌盆「产物」里的 {@code synthesis:stirring_rod} 搬回输入槽。
     *
     * <p>只搬搅拌子（不碰任何其它物品），只往<b>空</b>输入槽里放，输入槽满时留在原处等下一轮，
     * 因此不会复制物品、不会覆盖已有物品、也不会无限循环。</p>
     */
    @Unique
    private void synthesis$moveRodsBackToInput(BasinBlockEntity basin) {
        Item rod = SynthesisItems.STIRRING_ROD.get();
        SmartInventory input = basin.getInputInventory();
        SmartInventory output = basin.getOutputInventory();
        if (input == null || output == null) {
            return;
        }

        boolean moved = false;

        // 1) 盆朝下（没有侧面输出）时，产物留在 outputInventory 的 9 个产物槽里
        for (int outSlot = 0; outSlot < output.getSlots(); outSlot++) {
            ItemStack stack = output.getStackInSlot(outSlot);
            if (stack.isEmpty() || !stack.is(rod)) {
                continue;
            }
            int inSlot = synthesis$firstEmptySlot(input);
            if (inSlot < 0) {
                break; // 输入槽满：留在产物槽，下一 tick 再试
            }
            // 先复制再清空原槽、再写入空槽 = 移动；顺序保证不会出现两份
            ItemStack movedStack = stack.copy();
            output.setStackInSlot(outSlot, ItemStack.EMPTY);
            input.setStackInSlot(inSlot, movedStack);
            moved = true;
        }

        // 2) 盆朝侧面（有侧面输出）时，产物会先进入 spoutputBuffer 再推给相邻容器；
        //    搅拌子是催化剂，不应被推出去，这里同样捞回输入槽
        if (spoutputBuffer != null && !spoutputBuffer.isEmpty()) {
            for (Iterator<ItemStack> it = spoutputBuffer.iterator(); it.hasNext(); ) {
                ItemStack stack = it.next();
                if (stack.isEmpty() || !stack.is(rod)) {
                    continue;
                }
                int inSlot = synthesis$firstEmptySlot(input);
                if (inSlot < 0) {
                    break;
                }
                ItemStack movedStack = stack.copy();
                it.remove();
                input.setStackInSlot(inSlot, movedStack);
                moved = true;
            }
        }

        if (moved) {
            // 通知搅拌器重新匹配配方（BasinBlockEntity.tick 会把 contentsChanged 转成 mixer 的 scheduleUpdate）
            basin.notifyChangeOfContents();
        }
    }

    @Unique
    private static int synthesis$firstEmptySlot(SmartInventory inventory) {
        for (int i = 0; i < inventory.getSlots(); i++) {
            if (inventory.getStackInSlot(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }
}
