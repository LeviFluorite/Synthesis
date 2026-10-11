package com.zhushi.synthesis.mixin;

import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinInventory;
import com.zhushi.synthesis.SynthesisItems;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/**
 * 搅拌子加速搅拌：机械搅拌器（工作盆）执行搅拌配方时，
 * 若盆内放有搅拌子，则配方时长按一半计算 —— 与反应釜的搅拌子加速保持一致。
 *
 * <p>注入点：{@code MechanicalMixerBlockEntity.tick()} 中读取
 * {@code StandardProcessingRecipe.getProcessingDuration()} 的位置
 * （{@code processingTicks = log2(512/转速) × ceil(时长/100×15) + 1}，
 * 时长减半 → 搅拌时间近似减半）。</p>
 *
 * <p>纯 Create 类名注入（remap = false），不依赖混淆映射，无需 refmap。</p>
 */
@Mixin(value = MechanicalMixerBlockEntity.class, remap = false)
public abstract class MechanicalMixerMixin {

    @Shadow
    protected abstract Optional<BasinBlockEntity> getBasin();

    @ModifyExpressionValue(
            method = "tick()V",
            at = @At(value = "INVOKE",
                    target = "Lcom/simibubi/create/content/processing/recipe/StandardProcessingRecipe;getProcessingDuration()I"))
    private int synthesis$stirringRodHalvesMixingTime(int original) {
        Optional<BasinBlockEntity> basin = this.getBasin();
        if (basin.isEmpty()) {
            return original;
        }
        BasinInventory inventory = basin.get().inputInventory;
        for (int i = 0; i < inventory.getSlots(); i++) {
            if (inventory.getStackInSlot(i).is(SynthesisItems.STIRRING_ROD.get())) {
                return Math.max(1, original / 2);
            }
        }
        return original;
    }
}
