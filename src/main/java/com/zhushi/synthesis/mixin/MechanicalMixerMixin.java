package com.zhushi.synthesis.mixin;

import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinInventory;
import com.zhushi.synthesis.SynthesisItems;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 搅拌子加速搅拌：机械搅拌器（工作盆）执行搅拌配方时，
 * 若盆内放有搅拌子，则配方时长按一半计算 —— 与反应釜的搅拌子加速保持一致。
 *
 * <p>注入点：{@code MechanicalMixerBlockEntity.tick()} 中读取
 * {@code StandardProcessingRecipe.getProcessingDuration()} 的位置
 * （{@code processingTicks = log2(512/转速) × ceil(时长/100×15) + 1}，
 * 时长减半 → 搅拌时间近似减半）。</p>
 *
 * <p>注意：
 * <ul>
 *   <li>纯 Create 类名注入（remap = false），不依赖混淆映射，无需 refmap；</li>
 *   <li>不要用 @Shadow 引用父类（{@code BasinOperatingBlockEntity}）声明的成员 ——
 *       Mixin 只在目标类自身声明里查找，找不到会让 Create 整个加载失败
 *       （2026-10-11 崩溃事故）。找盆的逻辑按 Create 的 {@code getBasin()}
 *       原样实现：盆在搅拌器下方 2 格。</li>
 * </ul></p>
 */
@Mixin(value = MechanicalMixerBlockEntity.class, remap = false)
public abstract class MechanicalMixerMixin {

    @ModifyExpressionValue(
            method = "tick()V",
            at = @At(value = "INVOKE",
                    target = "Lcom/simibubi/create/content/processing/recipe/StandardProcessingRecipe;getProcessingDuration()I"))
    private int synthesis$stirringRodHalvesMixingTime(int original) {
        BlockEntity self = (BlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null) {
            return original;
        }
        // 与 Create 的 getBasin() 一致：盆在搅拌器下方 2 格
        BlockPos basinPos = self.getBlockPos().below(2);
        if (!(level.getBlockEntity(basinPos) instanceof BasinBlockEntity basin)) {
            return original;
        }
        // 搅拌子可停在输入栏，也可能被配方的"产出"送回输出栏（盐用"搅拌子 → 搅拌子"往返保持不消耗），
        // 因此输入与输出两栏都要检查
        if (containsRod(basin.inputInventory) || containsRod(basin.getOutputInventory())) {
            return Math.max(1, original / 2);
        }
        return original;
    }

    private static boolean containsRod(com.simibubi.create.foundation.item.SmartInventory inventory) {
        if (inventory == null) {
            return false;
        }
        for (int i = 0; i < inventory.getSlots(); i++) {
            if (inventory.getStackInSlot(i).is(SynthesisItems.STIRRING_ROD.get())) {
                return true;
            }
        }
        return false;
    }
}
