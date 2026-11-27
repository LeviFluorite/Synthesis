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
 * 加压阀传动杆渲染器 —— 机壳 / 凹槽由方块模型（{@code pressure_valve.json}）提供，
 * <b>传动杆由本渲染器动态绘制</b>：按 {@code FACING} 方向摆一根 Create 官方 shaft 模型，
 * 再用 Create 标准动能旋转（{@link #standardKineticRotationTransform}）让它随
 * <b>阀所在动能网络的转速</b>旋转。
 *
 * <p><b>1.0.87 用户反馈：方块「顶面凹槽 + 轴端在其中露出」，整块不超过 16³。</b>
 * 模型侧把 FACING 那一面做成「四周凸起的黄铜边框 + 中心下沉 2px 的方形凹槽」
 * （{@code pressure_valve.json} 的 Casing 北面就是凹槽底、z=2）。渲染器这边：</p>
 * <ol>
 *   <li>轴向压缩：整根 16px 长的轴以方块中心为基准压到 {@value #AXIS_LENGTH_PX}px
 *       （{@code [2,14]}），保证任何朝向下整根轴都落在 16³ 立方体内；</li>
 *   <li>再把轴沿 <b>+FACING</b>（朝外）平移 {@value #OUTWARD_SHIFT_PX}px：
 *       压缩后的轴变成 {@code [4,16]}（或镜像的 {@code [0,12]}），
 *       <b>轴端正好与方块外表面齐平</b> —— 不会伸出方块，凹槽内露出 2px 轴段。</li>
 * </ol>
 * <p>当阀放在反应器<b>顶面</b>（{@code FACING=UP}）时，方块状态把模型北面转到世界顶面，
 * 于是从上方看到的就是「四周凸、中间凹、轴端在槽里」的造型；贴侧壁放置时同一面朝向侧面，
 * 轴端同样落在凹槽内。</p>
 *
 * <p>为什么轴不从模型里画：方块模型里的元素是静态几何，没法跟着转速转；机壳挡住的轴段也看不见。
 * 所以模型只留机壳 + 凹槽，轴交给 BlockEntityRenderer（与 Create 自己的
 * {@code ShaftRenderer} 完全同源：{@code shaft(axis)} + 标准旋转）。</p>
 *
 * <p>旋转轴 = {@code FACING} 的轴（{@link PressureValveBlock#getRotationAxis}），转速 =
 * {@code KineticBlockEntity#getSpeed()}（客户端已同步的网络转速）。没有转速 = 静止。</p>
 */
public class PressureValveRenderer extends KineticBlockEntityRenderer<PressureValveBlockEntity> {

    /** 轴向压缩后的轴长（px）。16px 原长无论怎么平移都会有一端穿出方块，所以先缩到 12px。 */
    private static final int AXIS_LENGTH_PX = 12;

    private static final float AXIS_COMPRESSION = AXIS_LENGTH_PX / 16f;

    /**
     * 压缩后沿「朝外」方向再平移的距离（px）。
     * 压缩把轴从 {@code [0,16]} 收到 {@code [2,14]}（两端各收 2px）；
     * 朝外再推 2px → 外端落到 16px = 正好贴住方块外表面（不超出），
     * 内端在 4px；对 {@code FACING=DOWN/NORTH} 这类负方向则是 {@code [0,12]}，同样贴住外表面。
     */
    private static final int OUTWARD_SHIFT_PX = 2;

    private static final float OUTWARD_SHIFT = OUTWARD_SHIFT_PX / 16f;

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

        // ② 沿「朝外」方向（+FACING）平移 2px：压缩后轴向占 [2,14]，外推到 [4,16] / 镜像的 [0,12]，
        //    轴端与方块外表面齐平 —— 凹槽（模型里中心下沉 2px）内正好露出 2px 轴段，且不超出 16³。
        poseStack.translate(facing.getStepX() * OUTWARD_SHIFT,
                facing.getStepY() * OUTWARD_SHIFT,
                facing.getStepZ() * OUTWARD_SHIFT);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }
}
