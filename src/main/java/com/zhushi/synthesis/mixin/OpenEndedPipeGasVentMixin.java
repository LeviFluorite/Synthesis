package com.zhushi.synthesis.mixin;

import com.simibubi.create.content.fluids.OpenEndedPipe;
import com.zhushi.synthesis.util.GasVentUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * #31：机械泵 / 流体管网把<b>气体</b>从开口管道排到空气时，不生成流体方块，直接消散。
 *
 * <h2>Create 6.0.10 的落地路径（反编译核对）</h2>
 * <ol>
 *   <li>{@code FluidNetwork}（泵/管网）→ 找到 endpoint {@code OpenEndedPipe}
 *       （{@code PipeConnection.determineSource} 里由 {@code FluidPropagator.isOpenEnd()} 判定）；</li>
 *   <li>{@code FluidNetwork} 把流体灌进 {@code OpenEndedPipe.OpenEndFluidHandler.fill(...)}；</li>
 *   <li>{@code fill} 先 {@code provideFluidToSpace(fluid, true)} 做模拟，
 *       再 {@code super.fill} 存进 1000mB 内部缓冲，缓冲满时调用
 *       {@code provideFluidToSpace(fluid, false)}；</li>
 *   <li>{@code provideFluidToSpace(...)} 的最后一行：
 *       {@code world.setBlock(outputPos, fluid.getFluid().defaultFluidState().createLegacyBlock(), 3)}
 *       —— 这正是气体在管口变成一格流体方块的唯一来源（Create 里没有别的「管道倒流体进世界」路径，
 *       {@code FluidFillingBehaviour} 那条是软管滑轮，见 {@link FluidFillingGasVentMixin}）。</li>
 * </ol>
 *
 * <h2>为什么不直接删气体 LiquidBlock</h2>
 * <p>按需求修正，气体方块的注册与<b>桶倒出</b>路径都要保留（气体桶是玩法需要）。
 * 因此只在「Create 管网把气体灌进世界」这一个点上按流体类型拦截：
 * {@link GasVentUtil#isGaseous} 为真且管口前方是一格能消散的空位时，返回 {@code true}
 * （= 泵认为流体已被接收/消耗），但不写任何方块；液体与原版/其它模组流体行为完全不变。</p>
 *
 * <p>拦截点选在方法 HEAD 而不是 {@code setBlock} 调用点，是为了不依赖 Create 内部局部变量表；
 * HEAD 只需要目标方法的两个参数 + 两个 public getter（{@code getWorld()} /
 * {@code getOutputPos()}），版本迁移时更稳。前置条件只做「能否消散进空气」的最小子集，
 * 不满足就原样交回 Create（流体反应、水化方块、被堵住等情况全走原逻辑）。</p>
 */
@Mixin(value = OpenEndedPipe.class, remap = false)
public abstract class OpenEndedPipeGasVentMixin {

    @Inject(
            method = "provideFluidToSpace(Lnet/neoforged/neoforge/fluids/FluidStack;Z)Z",
            at = @At("HEAD"),
            cancellable = true)
    private void synthesis$dissipateGasInsteadOfPlacingBlock(FluidStack fluid, boolean simulate,
                                                             CallbackInfoReturnable<Boolean> cir) {
        if (fluid.isEmpty() || !GasVentUtil.isGaseous(fluid.getFluid())) {
            return;
        }
        OpenEndedPipe self = (OpenEndedPipe) (Object) this;
        Level level = self.getWorld();
        BlockPos outputPos = self.getOutputPos();
        if (!GasVentUtil.canDissipateInto(level, outputPos)) {
            // 管口前方不是「能消散的空位」：交回 Create 原逻辑（堵住 → false；水/其它流体 → 反应等）。
            return;
        }
        if (!simulate) {
            GasVentUtil.playVentEffects(level, outputPos, fluid.getFluid());
        }
        // true = 流体已被空间「接收」，但这里一格方块都不放，气体直接消散进空气。
        cir.setReturnValue(Boolean.TRUE);
    }
}
