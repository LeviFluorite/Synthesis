package com.zhushi.synthesis.content.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 反应器方块实体渲染器 — 在反应器机壳顶部凹槽内渲染传动杆（轴），随转速旋转。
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
