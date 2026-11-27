package com.zhushi.synthesis.content.electrolysis;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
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
 * 电解槽方块实体渲染器 — 在槽体顶面渲染一根 Create 式传动杆（轴），
 * <b>随正上方电解器的转速旋转</b>；没有电解器 / 电解器不转时静止。
 *
 * <p>为什么电解槽自己不出现在方块模型里：模型里的元素是静态几何，不会转。所以轴由本
 * 渲染器动态绘制 —— 直接复用 Create 官方 shaft 方块模型
 * （{@link KineticBlockEntityRenderer#shaft}，贴图 {@code create:block/axis} /
 * {@code create:block/axis_top}），竖直嵌入槽体中心（x6-10/z6-10，正好夹在两根电极之间）。
 * 轴底端坐在槽底（y2 = 底板顶面），顶端露出槽体顶面 2px —— 从上方看就是"机壳中间露出
 * 的一截短轴"，与 Create 套壳传动杆的观感一致；轴底端与底板不共面，避免 z-fighting。
 *
 * <p>旋转角度的取法与 {@link com.zhushi.synthesis.content.reactor.ReactorRenderer} 同源：
 * 用 Create 的 {@code getAngleForBe(be, pos, axis)}，但传入的是<b>上方电解器</b>的方块实体
 * —— 这样角度直接由电解器的网络转速驱动，且与电解器自身的动画共用同一套渲染时间/相位
 * （{@code AnimationTickHolder} 渲染时间 + 位置偏移），不会一快一慢。
 *
 * <p>注意电解槽的方块实体是 {@code SmartBlockEntity}（不是 KineticBlockEntity）：它不在任何
 * 动能网络里，转速只能从上方电解器读，因此这里实现的是普通 {@link BlockEntityRenderer}
 * 而不是 {@code KineticBlockEntityRenderer}。
 */
public class ElectrolysisCellRenderer implements BlockEntityRenderer<ElectrolysisCellBlockEntity> {

    /** 轴向上抬起的距离（px）：2px = 电解槽底板顶面（y2），轴坐在槽底上、顶端露出槽顶 2px。 */
    private static final float SHAFT_LIFT = 2f / 16f;

    public ElectrolysisCellRenderer(BlockEntityRendererProvider.Context context) {
        // 无需 context：轴模型从 blockstate 烘焙模型缓存里拿（CachedBuffers.block）
    }

    @Override
    public void render(ElectrolysisCellBlockEntity be, float partialTicks, PoseStack poseStack,
                       MultiBufferSource bufferSource, int light, int overlay) {
        if (!be.hasLevel()) return;

        // Create 官方轴方块模型（竖直轴；侧面 create:block/axis、端面 create:block/axis_top）
        SuperByteBuffer shaftBuffer = CachedBuffers.block(
                KineticBlockEntityRenderer.KINETIC_BLOCK, KineticBlockEntityRenderer.shaft(Direction.Axis.Y));

        shaftBuffer.light(light);
        shaftBuffer.color(Color.WHITE);
        shaftBuffer.rotateCentered(angleFor(be), Direction.UP);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        poseStack.pushPose();
        poseStack.translate(0.0, SHAFT_LIFT, 0.0);
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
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
