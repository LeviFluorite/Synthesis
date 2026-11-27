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
 * <p><b>1.0.89 用户反馈：传动杆与外接 Create 轴之间有缝隙，轴端必须严格落在方块边界上。</b>
 * 根因不在数值本身，而在 PoseStack 的<b>变换顺序</b>：</p>
 * <ul>
 *   <li>PoseStack 的操作是<b>右乘</b>（{@code M = operation₁ · operation₂ · …}），顶点按
 *       <b>从右到左</b>依次作用；所以「先 translate 再 scale」在顶点看来是「先 scale 再 translate」，
 *       平移量会被缩放系数吃掉。</li>
 *   <li>旧代码 {@code T(0.5)·S(0.75)·T(-0.5)·T(+2px)}：那个 +2px 外推被 0.75 压缩成 1.5px，
 *       轴实际只到 <b>15.5px</b>，外端面离方块边界差 <b>0.5px</b> —— 与相邻轴之间就出现一条缝。</li>
 * </ul>
 *
 * <p>现在改成先外推、再绕中心压缩（{@code T(+2px)·T(0.5)·S(0.75)·T(-0.5)}），顶点坐标：</p>
 * <pre>
 *   a' = 外推 + 8 + 0.75·(a - 8)      (a/16 为模型轴向像素坐标，a∈[0,16])
 *   FACING 正方向：+2px  → [-4?]… a=0 ⇒ 4px，a=16 ⇒ <b>16px</b>   → 轴占 [4,16]，外端面在 16
 *   FACING 负方向：-2px  → a=0 ⇒ <b>0px</b>，a=16 ⇒ 12px          → 轴占 [0,12]，外端面在 0
 * </pre>
 * <p>即朝外那一端的端面<b>正好落在方块外表面（16 或 0）</b>，与相邻 Create 轴严丝合缝；
 * 轴只朝外露出一截、另一端缩在方块内部（方块内那截被机壳遮住）。</p>
 *
 * <p>凹槽（模型侧）：{@code pressure_valve.json} 的 FACING 面是「四周凸起的黄铜边框（z=0..2）
 * + 中心下沉 2px 的凹槽（槽底 z=2）」。轴从这个凹槽里穿出，槽内露出 2px 轴段，
 * 轴端面与边框外表面（= 方块边界）共面。整根轴变换后始终在 16³ 立方体内，不越界。</p>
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
     * 朝外再推 2px → 外端落到 16px = 正好贴住方块外表面（不超出），内端在 4px；
     * 对 {@code FACING=DOWN/NORTH} 这类负方向则是 {@code [0,12]}，同样贴住外表面。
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

        // ① 先沿「朝外」方向（+FACING）平移 2px。
        //    ⚠ 必须在压缩之前 translate：PoseStack 右乘、顶点从右往左作用，
        //    先 translate 才能保证这 2px 不被后面的 0.75 缩放压缩掉（旧代码就是踩了这个坑，
        //    实际只外推了 1.5px，轴端停在 15.5px，和相邻轴差了 0.5px）。
        poseStack.translate(facing.getStepX() * OUTWARD_SHIFT,
                facing.getStepY() * OUTWARD_SHIFT,
                facing.getStepZ() * OUTWARD_SHIFT);

        // ② 再绕方块中心把轴沿其轴向压缩到 12px：轴两端从 [0,16] 收到 [2,14]，整根轴留在 16³ 立方体内。
        //    与 ① 合成后：a' = 外推 + 8 + 0.75·(a - 8)，外推 +2px ⇒ [4,16]（外端面在 16），
        //    外推 -2px ⇒ [0,12]（外端面在 0）—— 朝外端面严格落在方块边界上。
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
