package com.zhushi.synthesis.content.conveyor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 粘性传送带渲染器 — 连续位置货物 + 插入的传动杆。
 *
 * <p>货物：按连续位置渲染（prev→current 插值，平滑流动），平躺对齐运输方向。
 * 通道约定（格子长度 1.0，带面居中 y 10~14，pos 1 = 出口端）：
 * <ul>
 *   <li>水平带：正面通道在带面上方（y≈0.9），背面通道在带面下方（y≈0.55）</li>
 *   <li>竖直带：货物沿带面中轴上下排布，贴在带面外侧</li>
 * </ul>
 * 插入的传动杆（SHAFTED 段）：复用 Create 官方轴模型嵌入带面内部，随转速旋转。
 */
public class StickyConveyorRenderer implements BlockEntityRenderer<StickyConveyorBlockEntity> {

    /** 水平带：正面（上表面）货物高度 —— 带面 y 10~14，货物顶部约 y=14.5/16 */
    private static final float FRONT_LANE_Y = 0.90f;
    /** 水平带：背面（下表面）货物高度 —— 带面底 y=10/16，货物在下方 */
    private static final float BACK_LANE_Y = 0.55f;
    private static final float ITEM_SCALE = 0.42f;

    public StickyConveyorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(StickyConveyorBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        BlockState state = be.getBlockState();
        Direction facing = state.getValue(StickyConveyorBlock.FACING);

        // 1) 插入的传动杆（SHAFTED 段）：嵌入带面内，随转速旋转
        if (state.getValue(StickyConveyorBlock.SHAFTED)) {
            renderInsertedShaft(be, state, facing, poseStack, buffer, packedLight);
        }

        // 2) 货物
        renderLane(be, StickyConveyorBlockEntity.LANE_FRONT, partialTick, poseStack, buffer, packedLight);
        if (be.hasLane(StickyConveyorBlockEntity.LANE_BACK)) {
            renderLane(be, StickyConveyorBlockEntity.LANE_BACK, partialTick, poseStack, buffer, packedLight);
        }
    }

    /** 插入的传动杆：沿带轴贯穿带面，随网络转速旋转 */
    private void renderInsertedShaft(StickyConveyorBlockEntity be, BlockState state, Direction facing,
                                     PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        BlockState shaftState = AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, facing.getAxis());
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KineticBlockEntityRenderer.KINETIC_BLOCK, shaftState);
        KineticBlockEntityRenderer.standardKineticRotationTransform(shaftBuffer, be, packedLight);
        VertexConsumer consumer = buffer.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
    }

    private void renderLane(StickyConveyorBlockEntity be, int lane, float partialTick,
                            PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ItemRenderer itemRenderer = Minecraft.getInstance().getItemRenderer();
        Direction travel = be.travelDirection(lane);
        boolean vertical = be.isVertical();
        float laneY = lane == StickyConveyorBlockEntity.LANE_FRONT ? FRONT_LANE_Y : BACK_LANE_Y;

        for (TransportedStack ts : be.getLane(lane)) {
            if (ts.stack.isEmpty()) continue;

            // 插值：prev → current（pos 1 = 出口端）
            float pos = Mth.lerp(partialTick, ts.prevPosition, ts.position);
            float along = pos - 0.5f;

            poseStack.pushPose();
            double x = 0.5, y, z = 0.5;
            if (vertical) {
                y = 0.5 + along * (travel == Direction.UP ? 1f : -1f);
                z = 0.5 - 0.26;   // 贴在带面外侧（朝北）
            } else {
                y = laneY;
                x += travel.getStepX() * along;
                z += travel.getStepZ() * along;
            }
            poseStack.translate(x, y, z);

            // 平躺并沿运输方向对齐
            poseStack.mulPose(Axis.YP.rotationDegrees(-travel.toYRot()));
            poseStack.mulPose(Axis.XP.rotationDegrees(90f));
            poseStack.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);

            itemRenderer.renderStatic(ts.stack, ItemDisplayContext.FIXED, packedLight,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                    poseStack, buffer, be.getLevel(), 0);
            poseStack.popPose();
        }
    }
}
