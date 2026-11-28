package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.zhushi.synthesis.content.vessel.VesselKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import org.joml.Matrix4f;

/**
 * 样品瓶 / 圆底烧瓶 / 烧杯共用的流体绘制工具（#12 / #13）。
 *
 * <p>物品形态（{@code BlockEntityWithoutLevelRenderer}）用 {@link #ITEM_RENDER_TYPE}：
 * 不排序（sortOnUpload=false）、<b>不写深度</b>（COLOR_WRITE）、不剔除（NO_CULL）。
 * 一次渲染里先提交流体、后提交玻璃模型 —— 没有深度写入时覆盖关系只由提交顺序决定，
 * 于是玻璃的不透明/半透明像素稳定盖住流体，贴图上的透明窗口露出流体。
 * 若用标准 {@code RenderType.translucent()}，深度排序会反过来，流体直接被玻璃挡住看不见。
 * （与 {@code SyringeRenderer} / {@code GasCollectorRenderer} 同一套做法。）</p>
 *
 * <p>方块形态（世界里的 BE）用标准 {@link RenderType#translucent()} 即可：方块模型
 * 自己先画（transparent 像素被 shader discard、不写深度），BE 再画流体。</p>
 */
public final class FluidRenderUtil {

    private FluidRenderUtil() {
    }

    /** 物品形态 + 玻璃共用渲染层（先流体后模型，按提交顺序覆盖）。 */
    public static final RenderType ITEM_RENDER_TYPE = RenderType.create(
            "synthesis_fluid_vessel_item",
            DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS, 256, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_TRANSLUCENT_SHADER)
                    .setTextureState(RenderStateShard.BLOCK_SHEET_MIPPED)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    // ==================== 几何区域 ====================

    /**
     * 样品瓶（平铺 item/generated 模型）内部空腔：
     * 贴图里透明像素区域是第 5..12 行（0 在最上），映射到模型 y ∈ [0.1875, 0.6875]；
     * x ∈ [5/16, 11/16]，z 平面在 item/generated 的 7.5/16 ~ 8.5/16 之间。
     */
    public static float[] vialFluidBox(float fill) {
        return new float[]{5 / 16f, 0.1875f + fill * 0.5f, 7.5f / 16f - 0.001f,
                11 / 16f, 0.1875f, 8.5f / 16f + 0.001f};
    }

    /** 方块空间（0..1）里容器内部空腔：不同容器用不同近似几何，液面按 fill 从底部抬升。 */
    public static float[] vesselFluidBox(VesselKind kind, float fill) {
        float clamped = Math.min(1f, Math.max(0f, fill));
        if (kind == VesselKind.ROUND_BOTTOM_FLASK) {
            // 圆底球体近似：内径 x/z ∈ [5/16, 11/16]，底部从 1.5/16 起，最高到 11.5/16
            float bottom = 1.5f / 16f;
            float top = bottom + clamped * (10f / 16f);
            return new float[]{5 / 16f, top, 5 / 16f, 11 / 16f, bottom, 11 / 16f};
        }
        // 烧杯：内径 x/z ∈ [4/16, 12/16]，底部 1/16，最高 9/16
        float bottom = 1 / 16f;
        float top = bottom + clamped * (8f / 16f);
        return new float[]{4 / 16f, top, 4 / 16f, 12 / 16f, bottom, 12 / 16f};
    }

    // ==================== 流体贴图 ====================

    /** 取流体 still 贴图（方块图集）。 */
    public static TextureAtlasSprite stillSprite(FluidStack fluid) {
        if (fluid.isEmpty()) {
            return null;
        }
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid());
        ResourceLocation still = ext.getStillTexture(fluid);   // 取贴图必须传 FluidStack（药水 tint 在栈上）
        if (still == null) {
            return null;
        }
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
    }

    /** 流体 ARGB tint → {r, g, b, a}（水等 alpha 位为 0 的按不透明处理）。 */
    public static float[] tint(FluidStack fluid, float defaultAlpha) {
        int tint = IClientFluidTypeExtensions.of(fluid.getFluid()).getTintColor(fluid);
        float r = ((tint >> 16) & 0xFF) / 255f;
        float g = ((tint >> 8) & 0xFF) / 255f;
        float b = (tint & 0xFF) / 255f;
        int a8 = (tint >>> 24) & 0xFF;
        float a = a8 == 0 ? defaultAlpha : a8 / 255f;
        return new float[]{r, g, b, a};
    }

    // ==================== 绘制 ====================

    /**
     * 画一个流体长方体（6 面）。box 顺序：{x0, yTop, z0, x1, yBottom, z1}（与
     * {@link #vialFluidBox} / {@link #vesselFluidBox} 一致；yTop &gt; yBottom）。
     */
    public static void drawFluidBox(VertexConsumer consumer, Matrix4f matrix, float[] box,
                                    TextureAtlasSprite sprite, float r, float g, float b, float a,
                                    int light) {
        if (sprite == null || box == null || box[1] <= box[4] + 0.0001f) {
            return;
        }
        float x0 = box[0], yTop = box[1], z0 = box[2];
        float x1 = box[3], yBottom = box[4], z1 = box[5];

        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        int lu = light & 0xFFFF;
        int lv = (light >>> 16) & 0xFFFF;

        // 顶面（液面）
        quad(consumer, matrix, x0, yTop, z0, x0, yTop, z1, x1, yTop, z1, x1, yTop, z0,
                u0, v0, u0, v1, u1, v1, u1, v0, r, g, b, a, lu, lv, 0, 1, 0);
        // 底面
        quad(consumer, matrix, x0, yBottom, z1, x0, yBottom, z0, x1, yBottom, z0, x1, yBottom, z1,
                u0, v0, u0, v1, u1, v1, u1, v0, r, g, b, a, lu, lv, 0, -1, 0);
        // 北（−Z）
        quad(consumer, matrix, x0, yBottom, z0, x0, yTop, z0, x1, yTop, z0, x1, yBottom, z0,
                u0, v1, u0, v1, u1, v1, u1, v0, r, g, b, a, lu, lv, 0, 0, -1);
        // 南（+Z）
        quad(consumer, matrix, x1, yBottom, z1, x1, yTop, z1, x0, yTop, z1, x0, yBottom, z1,
                u0, v0, u0, v0, u1, v0, u1, v1, r, g, b, a, lu, lv, 0, 0, 1);
        // 东（+X）
        quad(consumer, matrix, x1, yBottom, z0, x1, yTop, z0, x1, yTop, z1, x1, yBottom, z1,
                u0, v1, u0, v1, u1, v1, u1, v0, r, g, b, a, lu, lv, 1, 0, 0);
        // 西（−X）
        quad(consumer, matrix, x0, yBottom, z1, x0, yTop, z1, x0, yTop, z0, x0, yBottom, z0,
                u0, v0, u0, v0, u1, v0, u1, v1, r, g, b, a, lu, lv, -1, 0, 0);
    }

    /** 一个四边形；顶点格式 {@link DefaultVertexFormat#BLOCK}（pos / color / uv0 / uv2 / normal）。 */
    public static void quad(VertexConsumer c, Matrix4f mat,
                            float x0, float y0, float z0, float u0, float v0,
                            float x1, float y1, float z1, float u1, float v1,
                            float x2, float y2, float z2, float u2, float v2,
                            float x3, float y3, float z3, float u3, float v3,
                            float r, float g, float b, float a, int lu, int lv,
                            float nx, float ny, float nz) {
        c.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv2(lu, lv).setNormal(nx, ny, nz);
        c.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv2(lu, lv).setNormal(nx, ny, nz);
        c.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv2(lu, lv).setNormal(nx, ny, nz);
        c.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3).setUv2(lu, lv).setNormal(nx, ny, nz);
    }
}
