package com.zhushi.synthesis.content.detection.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.zhushi.synthesis.content.detection.spectrometer.AbstractSpectrometerBlock;
import com.zhushi.synthesis.content.detection.spectrometer.AbstractSpectrometerBlockEntity;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 检测仪（质谱仪 / 氢谱仪）共用的「背面凹槽 + Create 轴」渲染逻辑。
 *
 * <p>两台机器都是 {@link AbstractSpectrometerBlock}：{@code FACING} 是<b>正面（屏幕面）</b>，
 * 传动轴接在<b>背面</b>（{@code FACING.getOpposite()}，见
 * {@link AbstractSpectrometerBlock#hasShaftTowards}）。因此这里画的轴要朝
 * {@code FACING.getOpposite()} 方向伸出 —— 这是与加压阀（轴朝 {@code FACING} 伸出）唯一的差别。
 * 其余数值与 {@code PressureValveRenderer} / {@code ElectrolyzerRenderer} 完全一致：</p>
 *
 * <ol>
 *   <li><b>模型侧</b>（{@code mass_spectrometer.json} / {@code nmr_spectrometer.json}）：
 *       接轴面是「四周凸起 3px 边框（伸出到方块边界）+ 中心 10x10 下沉 2px 的凹槽（槽底 z=14）」
 *       —— 与电解器的顶面凹槽同款造型，槽底贴 socket 板贴图；</li>
 *   <li><b>轴侧</b>（本类）：先沿 {@code FACING.getOpposite()} 外推 {@value #OUTWARD_SHIFT_PX}px，
 *       再绕方块中心把 16px 长的 Create 轴模型压缩到 {@value #AXIS_LENGTH_PX}px。
 *       顶点坐标 {@code a' = 外推 + 8 + 0.75·(a - 8)}：朝外一端落到方块外表面的 16px（或负方向的 0px），
 *       <b>轴端面严格与方块边界齐平</b>，不凸出、不留缝；另一端缩在方块内部被机壳挡住，
 *       凹槽（深 2px）里露出 2px 轴段。</li>
 * </ol>
 *
 * <p>⚠ 变换顺序不能反：{@link PoseStack} 是右乘、顶点从右往左作用，必须先 translate 再 scale，
 * 否则外推量会被 0.75 的缩放压缩成 1.5px，轴端停在 15.5px，与相邻 Create 轴之间出现 0.5px 的缝
 * （1.0.89 修过一次的坑，见 {@code PressureValveRenderer} 类注释）。</p>
 *
 * <p>轴用 Create 官方 shaft 模型（{@code KineticBlockEntityRenderer#shaft} +
 * {@code create:block/axis} / {@code axis_top}），并用
 * {@link #standardKineticRotationTransform} 按<b>自身动能网络转速</b>旋转，
 * 与 Create 自己的 {@code ShaftRenderer} 同源。静态机壳仍由方块模型渲染（{@code RenderShape.MODEL}），
 * 这里只画会转的轴。</p>
 *
 * <p>朝向依据：{@link AbstractSpectrometerBlock#getRotationAxis} 返回 {@code FACING} 的轴，
 * 所以 Create 标准旋转会绕正确的轴转；轴端方向用世界坐标 {@code FACING.getOpposite()}。</p>
 */
public abstract class AbstractSpectrometerRenderer<T extends AbstractSpectrometerBlockEntity>
        extends KineticBlockEntityRenderer<T> {

    /**
     * 压缩后的轴长（px）：16px 原长无论怎么平移都会有一端穿出方块，缩到 12px
     * 才能整根留在 16³ 立方体内（两端各收 2px → [2,14]）。
     */
    private static final int AXIS_LENGTH_PX = 12;

    private static final float AXIS_COMPRESSION = AXIS_LENGTH_PX / 16f;

    /**
     * 压缩后沿「朝外」方向（{@code FACING.getOpposite()}）再平移的距离（px）。
     * 压缩把轴从 [0,16] 收到 [2,14]，再外推 2px → 朝外端面落在 16px（负方向则是 0px），
     * 正好贴住方块外表面；另一端停在 4px（负方向 12px），缩在方块内部。
     */
    private static final int OUTWARD_SHIFT_PX = 2;

    private static final float OUTWARD_SHIFT = OUTWARD_SHIFT_PX / 16f;

    protected AbstractSpectrometerRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    /**
     * 在方块实体渲染器里画「背面凹槽中的传动杆」。
     *
     * @param be           检测仪方块实体（自身即动能方块，转速已同步到客户端）
     * @param poseStack    当前渲染变换栈
     * @param bufferSource 渲染缓冲
     * @param light        打包光照
     */
    protected final void renderFacingShaft(T be, PoseStack poseStack,
                                           MultiBufferSource bufferSource, int light) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof AbstractSpectrometerBlock<?>)) return;

        Direction facing = state.getValue(DirectionalKineticBlock.FACING);
        // 接轴面 = 正面（屏幕）的背面：轴朝 FACING 的反方向伸出
        Direction shaftDirection = facing.getOpposite();

        // Create 官方轴模型（axis 按 FACING 的轴；侧面 create:block/axis、端面 create:block/axis_top）
        BlockState shaftState = shaft(facing.getAxis());
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KINETIC_BLOCK, shaftState);

        // Create 标准动能旋转变换：绕 FACING 的轴、按检测仪自身网络转速（RPM）旋转
        standardKineticRotationTransform(shaftBuffer, be, light);

        poseStack.pushPose();

        // ① 先沿「朝外」方向（FACING.getOpposite()）平移 2px。
        //    ⚠ 必须在压缩之前 translate，否则这 2px 会被后面的 0.75 缩放压缩掉。
        poseStack.translate(shaftDirection.getStepX() * OUTWARD_SHIFT,
                shaftDirection.getStepY() * OUTWARD_SHIFT,
                shaftDirection.getStepZ() * OUTWARD_SHIFT);

        // ② 再绕方块中心把轴沿其轴向压缩到 12px：轴两端从 [0,16] 收到 [2,14]。
        //    与 ① 合成后：朝外端面 2 + 14 = 16px（负方向 2 - 2 = 0px），严格落在方块边界上。
        poseStack.translate(0.5, 0.5, 0.5);
        switch (facing.getAxis()) {
            case X -> poseStack.scale(AXIS_COMPRESSION, 1f, 1f);
            case Y -> poseStack.scale(1f, AXIS_COMPRESSION, 1f);
            case Z -> poseStack.scale(1f, 1f, AXIS_COMPRESSION);
        }
        poseStack.translate(-0.5, -0.5, -0.5);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }
}
