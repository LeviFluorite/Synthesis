package com.zhushi.synthesis.content.electrolysis;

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
 * 电解器方块实体渲染器 — 传动杆自机壳底部下探一格，在"放电格"中随 RPM 旋转。
 *
 * <p>电解器与电解槽之间刻意留一格空气（类似搅拌器的搅拌头悬在盆上方）：
 * 传动杆模型向下平移一格填补该空间，旋转仍绕其自身中轴，故视觉上是一根由电机
 * 驱动、浸向电解槽的搅拌轴。渲染方案与 {@code ReactorRenderer} 一致，
 * 复用 Create 官方轴模型以避免 Flywheel PartialModel 懒加载导致的紫黑方块。
 */
public class ElectrolyzerRenderer extends KineticBlockEntityRenderer<ElectrolyzerBlockEntity> {

    public ElectrolyzerRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(ElectrolyzerBlockEntity be, float partialTicks, PoseStack poseStack,
                              MultiBufferSource bufferSource, int light, int overlay) {
        BlockState shaftState = AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KINETIC_BLOCK, shaftState);

        standardKineticRotationTransform(shaftBuffer, be, light);

        // 向下平移一格：轴填满电解器与电解槽之间的放电格
        poseStack.pushPose();
        poseStack.translate(0.0, -(ElectrolyzerBlockEntity.CELL_GAP + 1) + 1.0, 0.0);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
        poseStack.popPose();
    }
}
