package com.zhushi.synthesis.content.electrolysis;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 电解器方块实体渲染器 —— 在机壳<b>顶面</b>画一根 Create 官方轴模型（套壳轴），
 * 沿 UP 方向伸出 {@value #PROTRUSION_PX}px，并用 Create 标准动能旋转
 * （{@link #standardKineticRotationTransform}）让它随<b>自身动能网络转速</b>旋转。
 *
 * <p><b>1.0.83 用户反馈</b>：「synthesis:electrolyzer 顶面应出现 Create 套壳轴（截图看不到轴）」。
 * 旧版本本类画的是「向下伸进放电格」的外部轴，而 1.0.82 起该类干脆没被注册
 * （{@code SynthesisClientEvents} 注释写着「保留但未注册」），方块模型里内嵌的短轴又被机壳完全挡住
 * —— 于是实机顶面一根轴都看不到。现在改成与玩家直觉一致的「轴口朝上」：轴从顶面伸出 4px。</p>
 *
 * <p>朝向依据：电解器是 {@code DirectionalKineticBlock}，{@code FACING} 恒为 {@code UP}
 * （{@link ElectrolyzerBlock#getStateForPlacement} / {@code onPlace} 强制），
 * {@code hasShaftTowards} 只在 {@code UP} 返回 true，{@code getRotationAxis} 恒为 Y ——
 * 所以这里轴固定沿 Y 轴、向上平移 4px，与 {@code PressureValveRenderer} 的「轴沿 FACING 伸出」
 * 是同一套写法。</p>
 */
public class ElectrolyzerRenderer extends KineticBlockEntityRenderer<ElectrolyzerBlockEntity> {

    /** 轴从顶面伸出的长度（px）—— 用户要求「沿 UP 方向出 4px」 */
    private static final int PROTRUSION_PX = 4;

    /** 同上，换算成格（pose 平移单位是格） */
    private static final float PROTRUSION = PROTRUSION_PX / 16f;

    public ElectrolyzerRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(ElectrolyzerBlockEntity be, float partialTicks, PoseStack poseStack,
                              MultiBufferSource bufferSource, int light, int overlay) {
        // Create 官方轴方块模型（axis=Y：侧面 create:block/axis、端面 create:block/axis_top）
        BlockState shaftState = shaft(Direction.Axis.Y);
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KINETIC_BLOCK, shaftState);

        // Create 标准动能旋转变换：绕 Y 轴、按电解器自身网络转速（RPM）旋转
        standardKineticRotationTransform(shaftBuffer, be, light);

        poseStack.pushPose();
        // 向上平移 4px：轴 y 覆盖 [4,20]，其中 y16-20 露在机壳顶面之上（顶板 y12-16 是不透明实心，
        // 轴的下半段被机壳挡住）—— 观感就是「机壳顶面伸出一截套壳传动杆」。
        poseStack.translate(0.0, PROTRUSION, 0.0);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }
}
