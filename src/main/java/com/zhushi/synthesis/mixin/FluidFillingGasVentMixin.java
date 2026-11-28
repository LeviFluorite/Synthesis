package com.zhushi.synthesis.mixin;

import com.simibubi.create.content.fluids.transfer.FluidFillingBehaviour;
import com.zhushi.synthesis.util.GasVentUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * #31 补充路径：软管滑轮（Hose Pulley）把<b>气体</b>往世界空间里注时，同样不落地方块、直接消散。
 *
 * <h2>为什么这条也要拦</h2>
 * <p>{@code OpenEndedPipeGasVentMixin} 只覆盖「开口管道」这一个管口端点；软管滑轮是 Create
 * 的另一个「把管网里的流体放进世界」的端点：
 * {@code HosePulleyFluidHandler.fill(...)} → {@code FluidFillingBehaviour.tryDeposit(...)}，
 * 后者在 {@code FluidFillingBehaviour.java} 里执行
 * {@code world.setBlock(currentPos, FluidHelper.convertToStill(fluid).defaultFluidState().createLegacyBlock(), 18)}
 * —— 气体同样会变成一格流体方块（而且气体方块会像水一样蔓延）。
 *
 * <p>所以把拦截点放在 {@code tryDeposit} 的 HEAD：本模组气体直接返回 {@code true}
 * （软管滑轮认为「已经注进去了」，从而消耗 1000mB），但一个方块都不放；
 * 液体/原版流体完全不经过这个分支。</p>
 *
 * <p>只在服务端播放嘶声/白雾（{@link GasVentUtil#playVentEffects}），客户端与模拟调用不播。</p>
 */
@Mixin(value = FluidFillingBehaviour.class, remap = false)
public abstract class FluidFillingGasVentMixin {

    @Inject(
            method = "tryDeposit(Lnet/minecraft/world/level/material/Fluid;Lnet/minecraft/core/BlockPos;Z)Z",
            at = @At("HEAD"),
            cancellable = true)
    private void synthesis$dissipateGasInsteadOfFillingBlock(Fluid fluid, BlockPos root, boolean simulate,
                                                             CallbackInfoReturnable<Boolean> cir) {
        if (!GasVentUtil.isGaseous(fluid)) {
            return;
        }
        FluidFillingBehaviour self = (FluidFillingBehaviour) (Object) this;
        if (!simulate) {
            GasVentUtil.playVentEffects(self.getWorld(), root, fluid);
        }
        // true = 软管滑轮认为这次「注入世界」成功 → 从内部缓冲里扣掉 1000mB，但方块不落地。
        cir.setReturnValue(Boolean.TRUE);
    }
}
