package com.zhushi.synthesis;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.IFluidTank;
import org.joml.Matrix4f;

/**
 * 流体储罐方块实体渲染器 — 在带窗的方块内部渲染实际流体内容。
 *
 * 使用 BLOCK_ATLAS（方块图集）+ TextureAtlasSprite 方案，
 * 与 Create 原版 FluidTankRenderer 的实现方式一致。
 * 流体纹理需在 assets/synthesis/atlases/blocks.json 中注册。
 *
 * 渲染条件：
 * - 方块为 DistillationTankBlock 或 LiquefierTankBlock
 * - BOTTOM=false（底部方块实心，不渲染）
 * - SHAPE != PLAIN（无窗方块不渲染）
 *
 * 渲染位置：储罐内部可见空间 Y≈[4.01, 4.01+fill*7.98]/16
 */
public class SynthesisTankRenderer implements BlockEntityRenderer<BlockEntity> {

    private static final float INSIDE_MIN = 1.01f / 16.0f;
    private static final float INSIDE_MAX = 14.99f / 16.0f;
    private static final float INSIDE_BOTTOM = 4.01f / 16.0f;
    private static final float INSIDE_HEIGHT = 7.98f / 16.0f;

    public SynthesisTankRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        // 只渲染实现了 IMultiBlockEntityContainer.Fluid 的方块实体
        if (!(be instanceof IMultiBlockEntityContainer.Fluid fluidContainer)) return;
        if (!fluidContainer.hasTank()) return;

        // === 窗检测：只渲染带窗的方块 ===
        BlockState state = be.getBlockState();
        Block block = state.getBlock();
        if (block instanceof SynthesisTankBlock) {
            if (state.getValue(SynthesisTankBlock.BOTTOM)) return;
            if (state.getValue(SynthesisTankBlock.SHAPE) == FluidTankBlock.Shape.PLAIN) return;
        } else {
            return;
        }

        IFluidTank tank = fluidContainer.getTank(0);
        if (tank == null) return;

        FluidStack fluidStack = tank.getFluid();
        if (fluidStack.isEmpty()) return;

        int capacity = tank.getCapacity();
        if (capacity <= 0) return;

        // 计算填充比例
        float fill = (float) fluidStack.getAmount() / (float) capacity;
        fill = Math.min(1.0f, Math.max(0.0f, fill));
        if (fill < 0.01f) return;

        float minY = INSIDE_BOTTOM;
        float maxY = INSIDE_BOTTOM + fill * INSIDE_HEIGHT;
        if (maxY <= minY + 0.001f) return;

        // === 通过 BLOCK_ATLAS 获取流体纹理精灵 ===
        FluidType ft = fluidStack.getFluid().getFluidType();
        IClientFluidTypeExtensions fluidTypeExt;
        if (ft instanceof IClientFluidTypeExtensions directExt) {
            fluidTypeExt = directExt;
        } else {
            fluidTypeExt = IClientFluidTypeExtensions.of(fluidStack.getFluid());
        }

        ResourceLocation stillTex = fluidTypeExt.getStillTexture(fluidStack);
        if (stillTex == null) return;

        // 从方块图集获取精灵
        TextureAtlasSprite sprite = Minecraft.getInstance()
                .getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(stillTex);
        if (sprite == null) return;

        int tintColor = fluidTypeExt.getTintColor(fluidStack);

        // 颜色分解（ARGB → float RGBA）
        float r = ((tintColor >> 16) & 0xFF) / 255.0f;
        float g = ((tintColor >> 8) & 0xFF) / 255.0f;
        float b = (tintColor & 0xFF) / 255.0f;
        float a = ((tintColor >> 24) & 0xFF) / 255.0f;
        if (a >= 0.95f) a = 0.75f;
        else if (a <= 0.0f) a = 0.5f;

        // === 使用方块图集渲染（与 Create 一致） ===
        VertexConsumer consumer = buffer.getBuffer(RenderType.translucent());
        Matrix4f mat = poseStack.last().pose();
        var pose = poseStack.last();

        // 使用精灵的 UV（平铺纹理）
        final float uMin = sprite.getU0();
        final float uMax = sprite.getU1();
        final float vMin = sprite.getV0();
        final float vMax = sprite.getV1();

        float x0 = INSIDE_MIN, x1 = INSIDE_MAX;
        float z0 = INSIDE_MIN, z1 = INSIDE_MAX;

        // === 渲染流体六面体 ===
        // 顶面（流体表面）
        putQuad(consumer, mat, pose,
            x0, maxY, z0,
            x1, maxY, z0,
            x1, maxY, z1,
            x0, maxY, z1,
            uMin, vMin, uMax, vMax,
            r, g, b, a, packedLight, packedOverlay,
            0, 1, 0);

        // 底面（流体内底）
        putQuad(consumer, mat, pose,
            x0, minY, z1,
            x1, minY, z1,
            x1, minY, z0,
            x0, minY, z0,
            uMin, vMin, uMax, vMax,
            r, g, b, a, packedLight, packedOverlay,
            0, -1, 0);

        // 北面（zMin）
        putQuad(consumer, mat, pose,
            x0, minY, z0,
            x1, minY, z0,
            x1, maxY, z0,
            x0, maxY, z0,
            uMin, vMin, uMax, vMax,
            r, g, b, a, packedLight, packedOverlay,
            0, 0, -1);

        // 南面（zMax）
        putQuad(consumer, mat, pose,
            x1, minY, z1,
            x0, minY, z1,
            x0, maxY, z1,
            x1, maxY, z1,
            uMin, vMin, uMax, vMax,
            r, g, b, a, packedLight, packedOverlay,
            0, 0, 1);

        // 东面（xMax）
        putQuad(consumer, mat, pose,
            x1, minY, z0,
            x1, minY, z1,
            x1, maxY, z1,
            x1, maxY, z0,
            uMin, vMin, uMax, vMax,
            r, g, b, a, packedLight, packedOverlay,
            1, 0, 0);

        // 西面（xMin）
        putQuad(consumer, mat, pose,
            x0, minY, z1,
            x0, minY, z0,
            x0, maxY, z0,
            x0, maxY, z1,
            uMin, vMin, uMax, vMax,
            r, g, b, a, packedLight, packedOverlay,
            -1, 0, 0);
    }

    /**
     * 渲染一个四边形（4 个顶点，逆时针顺序）。
     * RenderType.translucent() 需要完整的顶点格式：
     * Position + Color + UV0 + UV1(Overlay) + UV2(Lightmap) + Normal
     */
    private static void putQuad(VertexConsumer consumer, Matrix4f mat, PoseStack.Pose pose,
                                 float x0, float y0, float z0,
                                 float x1, float y1, float z1,
                                 float x2, float y2, float z2,
                                 float x3, float y3, float z3,
                                 float uMin, float vMin, float uMax, float vMax,
                                 float r, float g, float b, float a, int light, int overlay,
                                 float nx, float ny, float nz) {
        int lu = light & 0xFFFF;
        int lv = (light >> 16) & 0xFFFF;
        consumer.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(uMin, vMin).setOverlay(overlay).setUv2(lu, lv).setNormal(pose, nx, ny, nz);
        consumer.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(uMax, vMin).setOverlay(overlay).setUv2(lu, lv).setNormal(pose, nx, ny, nz);
        consumer.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(uMax, vMax).setOverlay(overlay).setUv2(lu, lv).setNormal(pose, nx, ny, nz);
        consumer.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(uMin, vMax).setOverlay(overlay).setUv2(lu, lv).setNormal(pose, nx, ny, nz);
    }
}
