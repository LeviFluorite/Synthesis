package com.zhushi.synthesis.content.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer.FluidLayer;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * 反应器方块实体渲染器 — 在反应器机壳顶部凹槽内渲染传动杆（轴），随转速旋转；
 * 另外画机壳顶部开口里的内容物（#21）。
 *
 * ★ 渲染方案：直接复用 Create 官方的轴方块模型（{@code KineticBlockEntityRenderer#shaft}，
 *   axis=Y，贴图 {@code create:block/axis} / {@code create:block/axis_top}），
 *   <b>嵌入机壳内部</b>（x6-10/z6-10 位于机壳顶部凹槽 4-12 范围内）。轴 y0-12 被机壳
 *   侧壁遮挡，仅顶部凹槽开口（y12-16）处露出轴段，不冒出机壳顶面；再用 Create
 *   标准动能旋转变换 {@code kineticRotationTransform} 绕 Y 轴旋转。
 *
 * ★ 旋转来源 = <b>结构速度</b>（{@link ReactorBlockEntity#getStructureSpeed()}）：
 *   反应器 v3 起去轴（{@code ReactorBlock#hasShaftTowards} 恒 false），本格所在动能网络的
 *   {@code getSpeed()} 恒为 0，真正驱动结构的是外挂加压阀上报的转速。该值已经由
 *   {@code ReactorBlockEntity#write} 随同步包下发到客户端（键 {@code StructureSpeed}），
 *   所以渲染端直接读就行，不用自己扫相邻阀。没有阀 / 阀不转 = 轴静止。
 *
 * ★ 为什么不用 Flywheel PartialModel（曾导致"完整的紫黑立方体在旋转"）：
 *   Flywheel 1.0.6 的 PartialModel 只在每次资源重载的 ModelEvent.RegisterAdditional
 *   事件中注册进 ModelBakery。本渲染器类是懒加载的——首次渲染方块时才创建静态
 *   PartialModel 字段，此时模型从未注册，getBakedModel 回退 missing model。
 *   本方案改用 blockstate 已烘焙模型（CachedBuffers.block），无此问题。
 *
 * ★ #21 内容物：反应器模型是<b>实心</b>机壳（{@code reactor.json}：0..16×0..14×0..16 的实心壳
 *   + 顶面 4..12 的方形围沿），没有可以透视的玻璃观察窗。唯一能看到内部的位置是
 *   <b>顶面 4..12 px 的开口浅槽（y14..16）</b>，所以内容物只画在这个浅槽里：
 *   4 个共享罐（2 进 2 出）按密度分层（液体在下、气体在上），从结构任意一格调用都能画，
 *   但只有 controller 那一格真正提交顶点（避免多格重复）。要真正「隔着玻璃看内部」
 *   需要给 reactor.json 开窗，超出本次渲染改动范围（已在交接说明中列为未验证风险）。
 */
public class ReactorRenderer extends KineticBlockEntityRenderer<ReactorBlockEntity> {

    public ReactorRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(ReactorBlockEntity be, float partialTicks, PoseStack poseStack,
                              MultiBufferSource bufferSource, int light, int overlay) {
        // Create 官方轴方块模型（竖直轴），嵌入机壳内部（x6-10/z6-10 位于顶部凹槽 4-12 范围内）
        // 轴 y0-12 被机壳侧壁遮挡，仅凹槽开口（y12-16）处露出轴段，不冒出机壳顶面
        BlockState shaftState = shaft(Direction.Axis.Y);
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KINETIC_BLOCK, shaftState);

        // 结构速度（加压阀上报、随同步包下发到客户端）→ 复刻 Create 的 getAngleForBe 公式
        float angle = angleForSpeed(be, be.getStructureSpeed(), Direction.Axis.Y);
        // Create 标准动能旋转变换（设置光照/颜色 + 绕轴中心旋转）
        kineticRotationTransform(shaftBuffer, be, Direction.Axis.Y, angle, light);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);

        // #21：顶部开口浅槽里的内容物（流体分层）
        renderTopBasinContents(be, poseStack, bufferSource, light);
    }

    // ==================== #21 内容物 ====================

    /**
     * 顶面开口浅槽的内腔（方块局部坐标 / 16 px）：模型元素在顶面 4..12 px 处围出 2px 深的方槽。
     * x/z 内缩 0.05px 防共面，竖直从槽底 14.05 到槽口 15.95。
     */
    private static final float BASIN_MIN_XZ = 4.05f / 16f;
    private static final float BASIN_MAX_XZ = 11.95f / 16f;
    private static final float BASIN_BOTTOM = 14.05f / 16f;
    private static final float BASIN_TOP = 15.95f / 16f;

    /**
     * 把整座结构的 4 个共享罐（2 输入 + 2 产物）按密度分层画进顶部浅槽。
     *
     * <p>只由 controller 提交（结构里每一格 BE 都会跑一次 renderSafe，但只有 controller
     * 的那次真正画，避免同一位置重复顶点）。</p>
     */
    private static void renderTopBasinContents(ReactorBlockEntity be, PoseStack poseStack,
                                               MultiBufferSource bufferSource, int light) {
        ReactorBlockEntity controller = be.getControllerBE();
        if (controller == null || controller != be) {
            return;
        }
        // 顶部浅槽只在「凹槽朝上」的机壳上成立；blockstate 的 FACING 会整体旋转模型
        // （见 blockstates/reactor.json 的 x/y），非 UP 时坐标系对不上，直接不画。
        // 正常放置/转换恒为 UP（ReactorBlock#getStateForPlacement 固定 UP），这里只是防御。
        if (controller.getBlockState().getValue(ReactorBlock.FACING) != Direction.UP) {
            return;
        }

        // 4 个罐的容量相同，总容量 = 各罐容量之和：全满时 4 层正好铺满槽深
        int totalCapacity = 0;
        for (int i = 0; i < ReactorBlockEntity.INPUT_TANKS; i++) {
            SmartFluidTank tank = controller.getInputTank(i);
            if (tank != null) totalCapacity += tank.getCapacity();
        }
        for (int i = 0; i < ReactorBlockEntity.OUTPUT_TANKS; i++) {
            SmartFluidTank tank = controller.getOutputTank(i);
            if (tank != null) totalCapacity += tank.getCapacity();
        }
        if (totalCapacity <= 0) {
            return;
        }

        List<FluidLayer> layers = new ArrayList<>(ReactorBlockEntity.INPUT_TANKS + ReactorBlockEntity.OUTPUT_TANKS);
        for (int i = 0; i < ReactorBlockEntity.INPUT_TANKS; i++) {
            addLayer(layers, controller.getInputTank(i), totalCapacity);
        }
        for (int i = 0; i < ReactorBlockEntity.OUTPUT_TANKS; i++) {
            addLayer(layers, controller.getOutputTank(i), totalCapacity);
        }
        if (layers.isEmpty()) {
            return;
        }

        GlassContentsRenderer.renderFluidLayers(poseStack, bufferSource, light,
                BASIN_MIN_XZ, BASIN_BOTTOM, BASIN_MIN_XZ,
                BASIN_MAX_XZ, BASIN_TOP, BASIN_MAX_XZ,
                layers);
    }

    private static void addLayer(List<FluidLayer> layers, SmartFluidTank tank, int sharedCapacity) {
        if (tank == null || tank.isEmpty()) {
            return;
        }
        FluidLayer layer = GlassContentsRenderer.layer(tank.getFluid(), tank.getFluidAmount(), sharedCapacity);
        if (layer != null) {
            layers.add(layer);
        }
    }

    /**
     * 复刻 {@link KineticBlockEntityRenderer#getAngleForBe} 的角度公式，
     * 但把速度换成调用方给的值 —— 反应器要按<b>结构速度</b>转，而不是本格动能网络的
     * {@code getSpeed()}（去轴后恒 0）。
     *
     * <p>原公式（javap 取证 {@code getAngleForBe}）：
     * {@code ((renderTime * speed * 3 / 10) + rotationOffset) % 360 / 180 * PI}。
     *
     * @param speed 结构速度（RPM，保留符号）；0 表示不转 → 角度固定（静止）
     */
    private static float angleForSpeed(KineticBlockEntity be, float speed, Direction.Axis axis) {
        if (speed == 0f || be.getLevel() == null) return 0f;
        float renderTime = AnimationTickHolder.getRenderTime(be.getLevel());
        float offset = getRotationOffsetForPosition(be, be.getBlockPos(), axis);
        return (((renderTime * speed * 3f / 10f) + offset) % 360f) / 180f * (float) Math.PI;
    }
}
