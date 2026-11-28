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

    /**
     * 世界内（方块实体）流体内容物的<b>唯一</b>共享渲染层。
     *
     * <p>值就是 {@link RenderType#translucent()} 的静态单例（1.21.1 里
     * {@code RenderType.TRANSLUCENT} 是 {@code public static final} 字段，
     * {@code translucent()} 只是 return 它，不会新建对象），这里提升为常量纯粹是为了
     * <b>统一调用点</b>：半透明 RenderType 在 Iris 光影下每个 RenderType 对应一套
     * shader program / 缓冲状态，<b>任何 {@code RenderType.create(...)} 或
     * {@code RenderType.translucent()} 的新建都绝不能出现在每帧路径上</b>。
     * 新增的世界内流体渲染请一律用这个常量（或复用已有静态常量），不要就地 {@code create}。</p>
     */
    public static final RenderType WORLD_FLUID_RENDER_TYPE = RenderType.translucent();

    // ==================== 几何区域 ====================

    /**
     * 样品瓶（平铺 {@code item/generated} 模型）的透明窗口（#24）。
     *
     * <p>贴图 {@code textures/item/sample_vial.png} 的瓶身内腔是第 5..12 行、第 5..10 列的
     * <b>完全透明</b>像素；映射到物品模型空间就是 x ∈ [5/16, 11/16]、y ∈ [3/16, 11/16]
     * （y 轴向上，行号从上往下）。流体<b>只画成这个窗口里的一整块平面四边形</b>（不再画 3D
     * 长方体）：平铺物品只有 1px 厚，画 3D 盒会在斜视角度露出顶/底/侧面，正是 #24 里
     * 「流体从瓶子边上穿出来」的来源。</p>
     *
     * @param fill 0..1 充盈率，液面从窗口底部（3/16）往上抬，满液正好到 11/16
     * @return {x0, yTop, z, x1, yBottom}（z 取物品平面中心 8/16）
     */
    public static float[] vialFluidQuad(float fill) {
        float[] quad = new float[5];
        vialFluidQuadInto(fill, quad);
        return quad;
    }

    /**
     * {@link #vialFluidQuad} 的<b>零分配</b>版本：结果写进调用方复用的数组（长度 &gt;= 5）。
     * 物品渲染每帧都跑，热路径请用这个，别每帧 {@code new float[]}。
     */
    public static void vialFluidQuadInto(float fill, float[] out) {
        float bottom = 3 / 16f;
        float top = bottom + Math.min(1f, Math.max(0f, fill)) * (8f / 16f);
        out[0] = 5 / 16f;
        out[1] = top;
        out[2] = 8 / 16f;
        out[3] = 11 / 16f;
        out[4] = bottom;
    }

    /**
     * <b>物品形态</b>容器内腔：不同容器用不同近似几何，液面按 fill 从底部抬升。
     *
     * <p>这里的数值对应 {@code models/item/beaker.json} 与
     * {@code models/item/round_bottom_flask.json} 这两个 Blockbench 自定义物品模型的
     * <b>玻璃内腔</b>（模型坐标 0..16；物品烘出来的 quad 也是 0..1 = 模型坐标/16，
     * 因此这里除以 16 即可与模型严格共面）。改动这两个物品模型的壁厚/直径/高度时，
     * 必须同步改这里，否则流体会穿出玻璃。</p>
     *
     * <p><b>坐标就是 Blockbench 导出的原始坐标</b>：这两个模型没有把几何挪到方块中心
     * （模型的 x/z 轴心在 2,2），居中/缩放/朝向全部由模型 JSON 的 {@code display} 变换负责
     * （作者在 Blockbench 里调好导出的，别在几何上再做偏移，否则手持/掉落物的位置会整体跑掉）。</p>
     *
     * <p><b>服务两种形态</b>：物品形态（{@link SynthesisFluidItemRenderer}）和方块形态
     * （{@link FluidVesselBlockEntityRenderer}）都用这套盒子——方块形态一格最多 4 只容器，
     * 每只直接拿物品模型的几何来画，所以坐标完全共用，改模型时只需要改这里。</p>
     */
    public static float[][] vesselFluidBoxes(VesselKind kind, float fill) {
        float[][] boxes = new float[2][6];
        int n = vesselFluidBoxesInto(kind, fill, boxes[0], boxes[1]);
        return n == 1 ? new float[][]{boxes[0]} : boxes;
    }

    /**
     * {@link #vesselFluidBoxes} 的<b>零分配</b>版本：把要画的流体盒（1..2 个）写进调用方复用的
     * {@code outA} / {@code outB}，返回实际盒数。两个数组顺序同 {@link #drawFluidBox}：
     * {x0, yTop, z0, x1, yBottom, z1}；只返回 1 时 {@code outB} 不会被写。</p>
     *
     * <p>烧瓶的玻璃分两段（下瓶身 6px 宽 + 上球腹 3px 宽），单个长方体不管怎么取都会从球腹侧面
     * 穿出去，所以流体也分两段；液面跨段时下段画满、上段从分界处接着画。</p>
     */
    public static int vesselFluidBoxesInto(VesselKind kind, float fill, float[] outA, float[] outB) {
        float clamped = Math.min(1f, Math.max(0f, fill));
        if (kind == VesselKind.ROUND_BOTTOM_FLASK) {
            // 圆底烧瓶物品模型（models/item/round_bottom_flask.json，Blockbench 原始坐标）：
            //   金属托板 y 0..1；玻璃瓶身 y 1..6、外径 -1..5；
            //   球腹 y 6.5..9.5、外径 0.5..3.5；颈部卡箍 y 9..10、颈口 y 10..11。
            // 内腔两段：下段 x/z -0.45..4.45、y 1.25..5.95；上段 x/z 0.75..3.25、y 5.95..8.85。
            // （5.95..6.5 这段被 4px 宽的金属卡箍挡住，看不见，正好当过渡。）
            final float bottom = 1.25f / 16f;
            final float mid = 5.95f / 16f;
            final float top = 8.85f / 16f;
            float level = bottom + clamped * (top - bottom);
            outA[0] = -0.45f / 16f;
            outA[1] = Math.min(level, mid);
            outA[2] = -0.45f / 16f;
            outA[3] = 4.45f / 16f;
            outA[4] = bottom;
            outA[5] = 4.45f / 16f;
            if (level <= mid + 1e-4f) {
                return 1;
            }
            outB[0] = 0.75f / 16f;
            outB[1] = level;
            outB[2] = 0.75f / 16f;
            outB[3] = 3.25f / 16f;
            outB[4] = mid;
            outB[5] = 3.25f / 16f;
            return 2;
        }
        // 烧杯物品模型（models/item/beaker.json，Blockbench 原始坐标）：金属底圈 y 0..1；
        // 玻璃筒 y 1..8、外径 -1..5；杯沿/倒嘴 y 8..9。流体盒 x/z -0.45..4.45，竖直 1.25..7.85。
        final float bottom = 1.25f / 16f;
        float top = bottom + clamped * ((7.85f - 1.25f) / 16f);
        outA[0] = -0.45f / 16f;
        outA[1] = top;
        outA[2] = -0.45f / 16f;
        outA[3] = 4.45f / 16f;
        outA[4] = bottom;
        outA[5] = 4.45f / 16f;
        return 1;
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

    /** 流体 ARGB tint（只查询、不拆包、不分配）。 */
    public static int tintColor(FluidStack fluid) {
        return IClientFluidTypeExtensions.of(fluid.getFluid()).getTintColor(fluid);
    }

    /**
     * 把 {@link #tintColor} 的 ARGB 拆成 {r, g, b, a} 写进调用方复用的数组（长度 &gt;= 4）。
     * <b>渲染热路径用这个，别每帧 {@code new float[4]}</b>。
     */
    public static void unpackTint(int tint, float defaultAlpha, float[] out) {
        out[0] = ((tint >> 16) & 0xFF) / 255f;
        out[1] = ((tint >> 8) & 0xFF) / 255f;
        out[2] = (tint & 0xFF) / 255f;
        int a8 = (tint >>> 24) & 0xFF;
        out[3] = a8 == 0 ? defaultAlpha : a8 / 255f;
    }

    /** 流体 ARGB tint → {r, g, b, a}（水等 alpha 位为 0 的按不透明处理）。非热路径便捷方法。 */
    public static float[] tint(FluidStack fluid, float defaultAlpha) {
        float[] out = new float[4];
        unpackTint(tintColor(fluid), defaultAlpha, out);
        return out;
    }

    // ==================== 绘制 ====================

    /**
     * 画一个流体长方体（6 面）。box 顺序：{x0, yTop, z0, x1, yBottom, z1}（与
     * {@link #vesselFluidBox} 一致；yTop &gt; yBottom）。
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

    /**
     * 画一个<b>平铺</b>的流体四边形（#24 样品瓶）：只占一个竖直平面，不画顶/底/侧面，
     * 因此在物品平面（{@code item/generated} 只有 1px 厚）里不会露出任何侧边。
     *
     * @param quad {@link #vialFluidQuad} 返回的 {@code {x0, yTop, z, x1, yBottom}}
     */
    public static void drawFluidQuad(VertexConsumer consumer, Matrix4f matrix, float[] quad,
                                     TextureAtlasSprite sprite, float r, float g, float b, float a,
                                     int light) {
        if (sprite == null || quad == null || quad[1] <= quad[4] + 0.0001f) {
            return;
        }
        float x0 = quad[0], yTop = quad[1], z = quad[2];
        float x1 = quad[3], yBottom = quad[4];
        int lu = light & 0xFFFF;
        int lv = (light >>> 16) & 0xFFFF;
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        // 单面即可：ITEM_RENDER_TYPE 是 NO_CULL，正反都可见（不写深度，也不会和玻璃抢排序）
        quad(consumer, matrix, x0, yBottom, z, x0, yTop, z, x1, yTop, z, x1, yBottom, z,
                u0, v1, u0, v0, u1, v0, u1, v1, r, g, b, a, lu, lv, 0, 0, 1);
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
