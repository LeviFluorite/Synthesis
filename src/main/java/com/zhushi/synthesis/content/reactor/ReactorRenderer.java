package com.zhushi.synthesis.content.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 反应器方块实体渲染器 — 在反应器机壳顶部凹槽内渲染传动杆（轴），随 RPM 旋转。
 *
 * ★ 渲染方案：直接复用 Create 官方的轴方块模型（{@code create:block/shaft}，axis=Y），
 *   **嵌入机壳内部**（x6-10/z6-10 位于机壳顶部凹槽 4-12 范围内）。轴 y0-12 被机壳
 *   侧壁遮挡，仅顶部凹槽开口（y12-16）处露出轴段，不冒出机壳顶面；再用 Create
 *   标准动能旋转变换 {@code standardKineticRotationTransform} 绕 Y 轴旋转。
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
        BlockState shaftState = AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KINETIC_BLOCK, shaftState);

        // Create 标准动能旋转变换（角度由 getAngleForBe 按 RPM 驱动，绕轴中心旋转）
        standardKineticRotationTransform(shaftBuffer, be, light);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
    }
}
