package com.zhushi.synthesis.content.electrolysis;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer.FluidLayer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.theme.Color;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/**
 * 电解槽方块实体渲染器 —— 在槽体<b>顶面凹槽内</b>渲染一根 Create 官方传动杆（轴），
 * <b>随正上方电解器的转速旋转</b>；没有电解器 / 电解器不转时静止。
 *
 * <p><b>1.0.89：槽体模型恢复成「敞口槽 + 两根电极板」的上一版结构</b>（见
 * {@code electrolysis_cell.json} 的 credit），轴改成<b>立在槽底、顶到方块边界</b>的写法：</p>
 * <ol>
 *   <li>轴长 16px 沿 Y 轴压缩到 {@value #AXIS_LENGTH_PX}px（{@code [1,15]}）；
 *       压缩前先上推 {@value #LIFT_PX}px —— PoseStack 右乘、顶点从右往左作用，先 translate
 *       才不会被缩放系数吃掉（旧代码把平移放在 scale 之后，实际只上推了 0.875px，
 *       轴端停在 15.5px，比方块顶面差 0.5px）；</li>
 *   <li>合成后顶点坐标 {@code a' = 1 + 8 + 0.875·(a - 8)}：轴占 {@code y∈[2,16]} ——
 *       底端正好坐在槽底（底板顶面 y2），<b>顶端与方块顶面（16px）齐平</b>；</li>
 *   <li>轴从敞口槽里立起来，夹在两根电极板之间（x6-10 / z6-10），顶面不越界。</li>
 * </ol>
 *
 * <p>旋转角度的取法与 {@link com.zhushi.synthesis.content.reactor.ReactorRenderer} 同源：
 * 用 Create 的 {@code getAngleForBe(be, pos, axis)}，但传入的是<b>上方电解器</b>的方块实体
 * —— 这样角度直接由电解器的网络转速驱动，且与电解器自身的动画共用同一套渲染时间/相位
 * （{@code AnimationTickHolder} 渲染时间 + 位置偏移），不会一快一慢。</p>
 *
 * <p>注意电解槽的方块实体是 {@code SmartBlockEntity}（不是 KineticBlockEntity）：它不在任何
 * 动能网络里，转速只能从上方电解器读，因此这里实现的是普通 {@link BlockEntityRenderer}
 * 而不是 {@code KineticBlockEntityRenderer}。</p>
 */
public class ElectrolysisCellRenderer implements BlockEntityRenderer<ElectrolysisCellBlockEntity> {

    /** 压缩后的轴长（px）：14px = 底板顶面 y2 到方块顶面 y16 之间那一段。 */
    private static final int AXIS_LENGTH_PX = 14;

    private static final float AXIS_COMPRESSION = AXIS_LENGTH_PX / 16f;

    /**
     * 整体上推的距离（px）：压缩后轴占 {@code [1,15]}，上推 1px → {@code [2,16]}，
     * 底端坐在槽底（y2）、顶端与方块顶面（y16）齐平。必须先于压缩 translate（见类注释）。
     */
    private static final int LIFT_PX = 1;

    private static final float LIFT = LIFT_PX / 16f;

    public ElectrolysisCellRenderer(BlockEntityRendererProvider.Context context) {
        // 无需 context：轴模型从已烘焙的 blockstate 模型缓存里拿（CachedBuffers.block）
    }

    @Override
    public void render(ElectrolysisCellBlockEntity be, float partialTicks, PoseStack poseStack,
                       MultiBufferSource bufferSource, int light, int overlay) {
        if (!be.hasLevel()) return;

        // ① 先把槽里的三罐内容物画出来（#21）；再画轴，轴的 cutout 面会正常盖在流体上
        renderCellContents(be, poseStack, bufferSource, light, overlay);

        // Create 官方轴方块模型（竖直轴；侧面 create:block/axis、端面 create:block/axis_top）
        SuperByteBuffer shaftBuffer = CachedBuffers.block(
                KineticBlockEntityRenderer.KINETIC_BLOCK, KineticBlockEntityRenderer.shaft(Direction.Axis.Y));

        shaftBuffer.light(light);
        shaftBuffer.color(Color.WHITE);
        shaftBuffer.rotateCentered(angleFor(be), Direction.UP);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        poseStack.pushPose();
        // ① 先上推 1px（必须放在压缩之前，否则会被 0.875 缩放压缩成 0.875px，轴端停在 15.5px）
        poseStack.translate(0.0, LIFT, 0.0);
        // ② 再绕方块中心把轴沿 Y 压到 14px：16px → [1,15]；与 ① 合成后 y∈[2,16]
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.scale(1f, AXIS_COMPRESSION, 1f);
        poseStack.translate(-0.5, -0.5, -0.5);
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }

    // ==================== 内容物（#21） ====================

    /**
     * 槽内三罐的腔体（模型坐标，单位 px；见 {@code electrolysis_cell.json}）：
     * 底板顶面 y2、四壁顶 y15、北/南壁 z0..3 与 z13..16，
     * 两块电极板 x5..6 / x10..11、z4..12、y2..13 把槽分成西 / 中 / 东三个隔间。
     *
     * <p>映射：<b>中间</b>（两块电极之间）= 电解液输入罐（槽 0，两电极间是通电的电解液）；
     * <b>西侧</b> = 产物罐 A（槽 1）；<b>东侧</b> = 产物罐 B（槽 2）。
     * 三个隔间各自按 {@code 量 / 容量} 画液面；气体按 {@link GlassContentsRenderer} 的规则浮在隔间顶部。</p>
     */
    private static final float FLOOR_Y = 2.1f / 16f;
    private static final float WALL_TOP_Y = 14.9f / 16f;
    /** 隔间 z 范围（电极板只到 z4..12，隔间在 z3..13 内取内缩后的范围）。 */
    private static final float CHAMBER_Z0 = 3.25f / 16f;
    private static final float CHAMBER_Z1 = 12.75f / 16f;

    private static void renderCellContents(ElectrolysisCellBlockEntity be, PoseStack poseStack,
                                           MultiBufferSource bufferSource, int light, int overlay) {
        // 中间隔间：电解液输入罐
        renderChamber(be, ElectrolysisCellBlockEntity.INPUT_TANK, 6.15f, 9.85f,
                poseStack, bufferSource, light, overlay);
        // 西侧隔间：产物 A
        renderChamber(be, ElectrolysisCellBlockEntity.OUTPUT_A_TANK, 3.15f, 4.85f,
                poseStack, bufferSource, light, overlay);
        // 东侧隔间：产物 B
        renderChamber(be, ElectrolysisCellBlockEntity.OUTPUT_B_TANK, 11.15f, 12.85f,
                poseStack, bufferSource, light, overlay);
    }

    private static void renderChamber(ElectrolysisCellBlockEntity be, int tankIndex,
                                      float xMinPx, float xMaxPx,
                                      PoseStack poseStack, MultiBufferSource bufferSource, int light, int overlay) {
        SmartFluidTank tank = be.getTank(tankIndex);
        if (tank == null || tank.isEmpty()) {
            return;
        }
        FluidLayer layer = GlassContentsRenderer.layer(tank.getFluid(), tank.getFluidAmount(), tank.getCapacity());
        if (layer == null) {
            return;
        }
        GlassContentsRenderer.renderFluidLayers(poseStack, bufferSource, light,
                xMinPx / 16f, FLOOR_Y, CHAMBER_Z0,
                xMaxPx / 16f, WALL_TOP_Y, CHAMBER_Z1,
                java.util.List.of(layer));
    }

    /**
     * 轴的角度：由正上方电解器的转速驱动（电解器在客户端已同步过网络转速）。
     *
     * <p>没有电解器（或电解器 chunk 未加载）→ 0（静止）；电解器有但转速为 0 时，
     * {@code getAngleForBe} 返回一个固定相位 → 看起来也是静止。
     */
    private static float angleFor(ElectrolysisCellBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) return 0f;
        // 电解器与电解槽之间隔一格空气（与 ElectrolysisCellBlockEntity#hasElectrolyzerAbove 一致）
        BlockPos electrolyzerPos = be.getBlockPos().above(ElectrolyzerBlockEntity.CELL_GAP + 1);
        if (!level.isLoaded(electrolyzerPos)) return 0f;
        if (!(level.getBlockEntity(electrolyzerPos) instanceof ElectrolyzerBlockEntity electrolyzer)) return 0f;
        return KineticBlockEntityRenderer.getAngleForBe(electrolyzer, electrolyzerPos, Direction.Axis.Y);
    }
}
