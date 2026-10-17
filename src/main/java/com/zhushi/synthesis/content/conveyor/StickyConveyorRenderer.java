package com.zhushi.synthesis.content.conveyor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 粘性传送带渲染器 —— 双面贴附货物 + 滚动带面 + 插入的传动杆。
 *
 * <p><b>货物贴附面</b>（position 0 = 入口端，1 = 出口端）：</p>
 * <ul>
 *   <li><b>水平带</b>：正面贴在带上表面（y≈0.945，物品平放）；背面贴在带<b>下表面</b>
 *       （y≈0.545，物品 180° 倒挂）—— 这就是「背面与正面同模式运输」的视觉表现</li>
 *   <li><b>竖直带</b>：正面/背面分别贴在带体两侧面（沿 {@link StickyConveyorBlock#SIDE}
 *       轴偏移 ±0.26），货物沿 Y 轴按进度上下移动，贴在侧面上</li>
 * </ul>
 *
 * <p><b>滚动带面</b>：用自绘 quad 覆盖在带面外侧（比模型高 2‰ 避免 z-fighting），
 * 按转速把纹理逐行偏移，形成机械动力皮带那种滚动观感。模型本身保留静态带面作为兜底，
 * 即使 quad 渲染异常也仍然是正常的带子外观。</p>
 */
public class StickyConveyorRenderer implements BlockEntityRenderer<StickyConveyorBlockEntity> {

    /** 水平带正面（上表面）货物中心高度 */
    private static final float FRONT_TOP_Y = 0.945f;
    /** 水平带背面（下表面，倒挂）货物中心高度 */
    private static final float BACK_BOTTOM_Y = 0.545f;
    /** 竖直带带体侧面相对方块中心的偏移（带体 x/z 6~10 → 面在 0.375 / 0.625） */
    private static final float VERTICAL_SURFACE_OFFSET = 0.128f;
    /** 竖直带货物中心相对方块中心的偏移（贴在侧面之外，避免嵌进带体） */
    private static final float VERTICAL_ITEM_OFFSET = 0.215f;
    private static final float ITEM_SCALE = 0.42f;

    /** 带面 quad 所在高度（模型带面 0.625~0.875，外扩 2‰） */
    private static final float SURFACE_TOP = 0.878f;
    private static final float SURFACE_BOTTOM = 0.622f;
    /** 带面切片数：每片对应纹理的一行，滚动时逐片换行 */
    private static final int SURFACE_SLICES = 16;

    private static final ResourceLocation BELT_TEXTURE = ResourceLocation.parse("create:block/belt");

    public StickyConveyorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(StickyConveyorBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        BlockState state = be.getBlockState();
        Direction facing = state.getValue(StickyConveyorBlock.FACING);

        // 1) 插入的传动杆（SHAFTED 段）
        if (state.getValue(StickyConveyorBlock.SHAFTED)) {
            renderInsertedShaft(be, state, facing, poseStack, buffer, packedLight);
        }

        // 2) 滚动带面
        renderBeltSurface(be, state, partialTick, poseStack, buffer, packedLight);

        // 3) 货物（正反两面都渲染）
        renderLane(be, state, StickyConveyorBlockEntity.LANE_FRONT, partialTick, poseStack, buffer, packedLight);
        renderLane(be, state, StickyConveyorBlockEntity.LANE_BACK, partialTick, poseStack, buffer, packedLight);
    }

    // ========== 插入的传动杆 ==========

    private void renderInsertedShaft(StickyConveyorBlockEntity be, BlockState state, Direction facing,
                                     PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        BlockState shaftState = AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, facing.getAxis());
        SuperByteBuffer shaftBuffer = CachedBuffers.block(KineticBlockEntityRenderer.KINETIC_BLOCK, shaftState);
        KineticBlockEntityRenderer.standardKineticRotationTransform(shaftBuffer, be, packedLight);
        VertexConsumer consumer = buffer.getBuffer(RenderType.cutoutMipped());
        shaftBuffer.renderInto(poseStack, consumer);
    }

    // ========== 货物 ==========

    private void renderLane(StickyConveyorBlockEntity be, BlockState state, int lane, float partialTick,
                            PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ItemRenderer itemRenderer = Minecraft.getInstance().getItemRenderer();
        Direction travel = be.travelDirection(lane);
        boolean vertical = StickyConveyorBlock.isVertical(state);

        for (TransportedStack ts : be.getLane(lane)) {
            if (ts.stack.isEmpty()) continue;

            // 插值：prev → current（pos 1 = 出口端）
            float pos = Mth.lerp(partialTick, ts.prevPosition, ts.position);
            poseStack.pushPose();

            if (vertical) {
                // —— 竖直带：贴在侧面，沿 Y 按进度移动 ——
                Direction.Axis side = StickyConveyorBlock.getSideAxis(state);
                float y = travel == Direction.UP ? 0.05f + pos * 0.9f : 0.95f - pos * 0.9f;
                float sign = lane == StickyConveyorBlockEntity.LANE_FRONT ? 1f : -1f;
                float off = sign * VERTICAL_ITEM_OFFSET;
                double x = side == Direction.Axis.X ? 0.5 + off : 0.5;
                double z = side == Direction.Axis.Z ? 0.5 + off : 0.5;
                poseStack.translate(x, y, z);
                // 物品平面朝向带外
                float yaw = side == Direction.Axis.Z
                        ? (off > 0 ? 0f : 180f)
                        : (off > 0 ? 90f : -90f);
                poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            } else {
                // —— 水平带：正面贴上面，背面贴下表面（倒挂） ——
                float along = pos - 0.5f;
                double x = 0.5 + travel.getStepX() * along;
                double z = 0.5 + travel.getStepZ() * along;
                float y = lane == StickyConveyorBlockEntity.LANE_FRONT ? FRONT_TOP_Y : BACK_BOTTOM_Y;
                poseStack.translate(x, y, z);
                poseStack.mulPose(Axis.YP.rotationDegrees(-travel.toYRot()));
                poseStack.mulPose(Axis.XP.rotationDegrees(
                        lane == StickyConveyorBlockEntity.LANE_FRONT ? 90f : -90f));
            }

            poseStack.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
            itemRenderer.renderStatic(ts.stack, ItemDisplayContext.FIXED, packedLight,
                    OverlayTexture.NO_OVERLAY, poseStack, buffer, be.getLevel(), 0);
            poseStack.popPose();
        }
    }

    // ========== 滚动带面 ==========

    private void renderBeltSurface(StickyConveyorBlockEntity be, BlockState state, float partialTick,
                                   PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        if (be.getLevel() == null) return;
        TextureAtlasSprite sprite = Minecraft.getInstance()
                .getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                .apply(BELT_TEXTURE);

        float speed = be.movementSpeed();
        float dir = be.getSpeed() < 0 ? -1f : 1f;
        float progress = (be.getLevel().getGameTime() + partialTick) * speed * dir;

        VertexConsumer vc = buffer.getBuffer(RenderType.cutoutMipped());
        PoseStack.Pose pose = poseStack.last();

        if (!StickyConveyorBlock.isVertical(state)) {
            boolean alongX = be.travelDirection(StickyConveyorBlockEntity.LANE_FRONT).getAxis() == Direction.Axis.X;
            // 正面朝上：纹理向行进方向滚动
            drawHorizontalStrip(vc, pose, sprite, packedLight, progress, alongX, SURFACE_TOP, 1f);
            // 背面朝下：反向滚动（回程方向与正面相反）
            drawHorizontalStrip(vc, pose, sprite, packedLight, -progress, alongX, SURFACE_BOTTOM, -1f);
        } else {
            Direction.Axis side = StickyConveyorBlock.getSideAxis(state);
            drawVerticalStrip(vc, pose, sprite, packedLight, progress, side, VERTICAL_SURFACE_OFFSET, 1f);
            drawVerticalStrip(vc, pose, sprite, packedLight, -progress, side, -VERTICAL_SURFACE_OFFSET, -1f);
        }
    }

    /** 水平带面：沿行进轴切片，逐片取纹理行，按 progress 滚动 */
    private static void drawHorizontalStrip(VertexConsumer vc, PoseStack.Pose pose, TextureAtlasSprite sprite,
                                           int light, float progress, boolean alongX, float y, float normalY) {
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        float rowH = (v1 - v0) / SURFACE_SLICES;
        int scrollRows = Mth.floor(progress * SURFACE_SLICES);

        for (int i = 0; i < SURFACE_SLICES; i++) {
            float a = (float) i / SURFACE_SLICES;
            float b = (float) (i + 1) / SURFACE_SLICES;
            int row = Math.floorMod(i + scrollRows, SURFACE_SLICES);
            float va = v0 + row * rowH;
            float vb = va + rowH;

            if (alongX) {
                // 沿 X 切片；Z 为宽度方向
                quadBothWindings(vc, pose, light, 0, normalY, 0,
                        a, y, 0f, b, y, 0f, b, y, 1f, a, y, 1f,
                        u0, va, u0, vb, u1, vb, u1, va);
            } else {
                quadBothWindings(vc, pose, light, normalY, 0, 0,
                        0f, y, a, 0f, y, b, 1f, y, b, 1f, y, a,
                        u0, va, u0, vb, u1, vb, u1, va);
            }
        }
    }

    /** 竖直带面：沿 Y 切片 */
    private static void drawVerticalStrip(VertexConsumer vc, PoseStack.Pose pose, TextureAtlasSprite sprite,
                                          int light, float progress, Direction.Axis side, float offset, float normalSign) {
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        float rowH = (v1 - v0) / SURFACE_SLICES;
        int scrollRows = Mth.floor(progress * SURFACE_SLICES);

        for (int i = 0; i < SURFACE_SLICES; i++) {
            float a = (float) i / SURFACE_SLICES;         // 下
            float b = (float) (i + 1) / SURFACE_SLICES;   // 上
            int row = Math.floorMod(i + scrollRows, SURFACE_SLICES);
            float va = v0 + row * rowH;
            float vb = va + rowH;

            if (side == Direction.Axis.X) {
                float x = 0.5f + offset;
                quadBothWindings(vc, pose, light, normalSign, 0, 0,
                        x, a, 0f, x, b, 0f, x, b, 1f, x, a, 1f,
                        u0, vb, u0, va, u1, va, u1, vb);
            } else {
                float z = 0.5f + offset;
                quadBothWindings(vc, pose, light, 0, 0, normalSign,
                        0f, a, z, 0f, b, z, 1f, b, z, 1f, a, z,
                        u0, vb, u0, va, u1, va, u1, vb);
            }
        }
    }

    /**
     * 画一个双面 quad（正反两种绕序各画一遍）：不依赖绕序推断，
     * 被剔除的那一遍不写深度，因此不会 z-fighting —— 只要求至少一遍可见。
     */
    private static void quadBothWindings(VertexConsumer vc, PoseStack.Pose pose, int light,
                                         float nx, float ny, float nz,
                                         float x0, float y0, float z0,
                                         float x1, float y1, float z1,
                                         float x2, float y2, float z2,
                                         float x3, float y3, float z3,
                                         float u0, float v0, float u1, float v1,
                                         float u2, float v2, float u3, float v3) {
        // 正向
        vertex(vc, pose, light, nx, ny, nz, x0, y0, z0, u0, v0);
        vertex(vc, pose, light, nx, ny, nz, x1, y1, z1, u1, v1);
        vertex(vc, pose, light, nx, ny, nz, x2, y2, z2, u2, v2);
        vertex(vc, pose, light, nx, ny, nz, x3, y3, z3, u3, v3);
        // 反向
        vertex(vc, pose, light, nx, ny, nz, x3, y3, z3, u3, v3);
        vertex(vc, pose, light, nx, ny, nz, x2, y2, z2, u2, v2);
        vertex(vc, pose, light, nx, ny, nz, x1, y1, z1, u1, v1);
        vertex(vc, pose, light, nx, ny, nz, x0, y0, z0, u0, v0);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, int light,
                               float nx, float ny, float nz,
                               float x, float y, float z, float u, float v) {
        vc.addVertex(pose, x, y, z)
                .setColor(0xFFFFFFFF)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
    }
}
