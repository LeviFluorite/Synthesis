package com.zhushi.synthesis.content.reactor;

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
 * 加压阀传动杆渲染器 —— 机壳 / 法兰 / 轴孔由方块模型（{@code pressure_valve.json}）提供，
 * <b>传动杆由本渲染器动态绘制</b>：按 {@code FACING} 方向摆一根 Create 官方 shaft 模型，
 * 再用 Create 标准动能旋转（{@link #standardKineticRotationTransform}）让它随
 * <b>阀所在动能网络的转速</b>旋转。
 *
 * <p><b>1.0.83 用户反馈：轴要凹进机壳内部，不突出方块边界。</b>
 * 旧版把 16px 长的轴沿朝外方向平移 4px（轴有 4px 伸到方块外）；现在改成：</p>
 * <ol>
 *   <li>轴长沿轴向压缩到 {@value #AXIS_LENGTH_PX}px（(16/16) × {@link #AXIS_COMPRESSION}），
 *       整根轴永远落在 16³ 立方体内；</li>
 *   <li>沿「朝内」方向再平移 {@value #INWARD_SHIFT_PX}px，让轴的<b>前端凹进机壳 {@value #RECESS_PX}px</b>、
 *       后端正好贴在机壳背面。</li>
 * </ol>
 * <p>配合模型里新挖的 6×6×8 轴孔（方块模型只在前/背面留开口），从外面看到的是一截<b>凹进法兰孔里的轴端</b>，
 * 旋转动画保留（旋转绕轴心，前后平移压缩都不影响角度）。</p>
 *
 * <p>为什么轴不从模型里画：方块模型里的元素是静态几何，没法跟着转速转；机壳挡住的轴段也看不见。
 * 所以模型只留机壳 + 法兰 + 轴孔，轴交给 BlockEntityRenderer（与 Create 自己的
 * {@code ShaftRenderer} 完全同源：{@code shaft(axis)} + 标准旋转）。</p>
 *
 * <p>旋转轴 = {@code FACING} 的轴（{@link PressureValveBlock#getRotationAxis}），转速 =
 * {@code KineticBlockEntity#getSpeed()}（客户端已同步的网络转速）。没有转速 = 静止。</p>
 */
public class PressureValveRenderer extends KineticBlockEntityRenderer<PressureValveBlockEntity> {

    /** 轴端面凹进机壳外表面的深度（px）—— 用户要求「凹进机壳内部」 */
    private static final int RECESS_PX = 4;

    /** 轴向压缩后的轴长（px）。16px 原长无论怎么往内平移都会从背面穿出，所以先缩到 12px。 */
    private static final int AXIS_LENGTH_PX = 12;

    private static final float AXIS_COMPRESSION = AXIS_LENGTH_PX / 16f;

    /**
     * 缩放后还需往「朝内」方向平移的距离（px）：
     * 压缩把轴从 [0,16] 收到 [2,14]（两端各收 2px），此时前端在 2px；
     * 目标前端是 {@link #RECESS_PX}=4px，所以再朝内平移 {@code 4 - 2 = 2}px，
     * 后端正好落到 16px（贴住机壳背面）。
     */
    private static final int INWARD_SHIFT_PX = RECESS_PX - (16 - AXIS_LENGTH_PX) / 2;

    private static final float INWARD_SHIFT = INWARD_SHIFT_PX / 16f;

    public PressureValveRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(PressureValveBlockEntity be, float partialTicks, PoseStack poseStack,
                              MultiBufferSource bufferSource, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof PressureValveBlock)) return;

        Direction facing = state.getValue(PressureValveBlock.FACING);
        // Create 官方轴模型（axis 按法兰朝向；侧面 create:block/axis、端面 create:block/axis_top）
        BlockState shaftState = shaft(facing.getAxis());
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KINETIC_BLOCK, shaftState);

        // Create 标准动能旋转变换：绕 FACING 轴、按阀门自身网络转速（RPM）旋转
        standardKineticRotationTransform(shaftBuffer, be, light);

        poseStack.pushPose();

        // ① 绕方块中心把轴沿其轴向压缩到 12px：轴两端从 [0,16] 收到 [2,14]，整根轴留在 16³ 立方体内
        poseStack.translate(0.5, 0.5, 0.5);
        switch (facing.getAxis()) {
            case X -> poseStack.scale(AXIS_COMPRESSION, 1f, 1f);
            case Y -> poseStack.scale(1f, AXIS_COMPRESSION, 1f);
            case Z -> poseStack.scale(1f, 1f, AXIS_COMPRESSION);
        }
        poseStack.translate(-0.5, -0.5, -0.5);

        // ② 沿「朝内」方向平移 2px（= -FACING）：缩放后前端在 2px，再往里 2px → 凹进 4px；
        //    后端随之落到 16px = 正好贴住机壳背面，不穿出方块。
        poseStack.translate(-facing.getStepX() * INWARD_SHIFT,
                -facing.getStepY() * INWARD_SHIFT,
                -facing.getStepZ() * INWARD_SHIFT);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }
}
