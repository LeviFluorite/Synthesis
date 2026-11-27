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
 * 电解器方块实体渲染器 —— 在机壳<b>顶面凹槽内</b>画一根 Create 官方轴模型，
 * 并用 Create 标准动能旋转（{@link #standardKineticRotationTransform}）让它随
 * <b>自身动能网络转速</b>旋转。
 *
 * <p><b>1.0.89 用户反馈：电解器传动杆仍然凸出方块外（旧代码把 16px 长的轴整体上推 4px，
 * 轴占 y[4,20]，上面 4px 露在方块外）。</b>现在与加压阀同一套做法，把轴收进顶面凹槽：</p>
 * <ol>
 *   <li>先沿 +Y 平移 {@value #OUTWARD_SHIFT_PX}px（<b>必须在压缩之前</b>——PoseStack 右乘、
 *       顶点从右往左作用，先 translate 才不会被后面的 0.75 缩放压缩掉，否则外推量会变成 1.5px）；</li>
 *   <li>再绕方块中心把轴沿 Y 压缩到 {@value #AXIS_LENGTH_PX}px：16px → [2,14]。</li>
 * </ol>
 * <p>两者合成后顶点坐标 {@code a' = 2 + 8 + 0.75·(a - 8)}：轴占 <b>y∈[4,16]</b>，
 * <b>轴端面正好落在方块顶面（16px）</b>，不越界、也不留缝；方块内 y4-14 的那截被机壳遮住，
 * 凹槽（{@code electrolyzer.json} / {@code electrolyzer_on.json} 的顶面下沉 2px）里露出 2px 轴段。</p>
 *
 * <p>朝向依据：电解器是 {@code DirectionalKineticBlock}，{@code FACING} 恒为 {@code UP}
 * （{@link ElectrolyzerBlock#getStateForPlacement} / {@code onPlace} 强制），
 * {@code hasShaftTowards} 只在 {@code UP} 返回 true，{@code getRotationAxis} 恒为 Y ——
 * 所以这里轴固定沿 Y 轴、向上推到 [4,16]，与 {@code PressureValveRenderer} 的
 * 「轴沿 FACING 伸出、端面落在方块边界」是同一套写法。</p>
 */
public class ElectrolyzerRenderer extends KineticBlockEntityRenderer<ElectrolyzerBlockEntity> {

    /** 压缩后的轴长（px）：16px 原长会有一端穿出方块，缩到 12px 才能整根留在 16³ 内。 */
    private static final int AXIS_LENGTH_PX = 12;

    private static final float AXIS_COMPRESSION = AXIS_LENGTH_PX / 16f;

    /** 沿 +Y 外推的距离（px）：压缩后轴占 [2,14]，上推 2px → [4,16]，轴端与方块顶面齐平。 */
    private static final int OUTWARD_SHIFT_PX = 2;

    private static final float OUTWARD_SHIFT = OUTWARD_SHIFT_PX / 16f;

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
        // ① 先沿 +Y 外推 2px（必须放在压缩之前，否则会被缩放系数压缩成 1.5px）
        poseStack.translate(0.0, OUTWARD_SHIFT, 0.0);
        // ② 再绕方块中心压缩到 12px：y 从 [0,16] 收到 [2,14]，与 ① 合成后 y∈[4,16]
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.scale(1f, AXIS_COMPRESSION, 1f);
        poseStack.translate(-0.5, -0.5, -0.5);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }
}
