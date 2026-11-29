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

    // ==================== 样品瓶（平铺物品）的流体 ====================

    /**
     * 样品瓶内腔掩码（#24 重写）—— 位顺序与注射器的 {@code SyringeRenderer#FLUID_MASK} 一致：
     * 第 x 位 = 贴图第 x 列（0 在最低位），数组下标 = 贴图行（0 在最上）。
     *
     * <p>贴图 {@code textures/item/sample_vial.png}（16×16）是竖直瓶身：瓶盖 0..2 行、瓶颈 3 行、
     * 瓶身 4..13 行；瓶身内部「从边界洪水填充后仍然封闭的透明像素」= <b>第 4..12 行的第 5..10 列</b>
     * （6×9 像素），就是这个掩码。换贴图时必须重新算（和注射器同一条硬性约定）。</p>
     */
    private static final int[] VIAL_CAVITY_MASK = {
            0b0000000000000000,   // row 0  瓶盖
            0b0000000000000000,   // row 1
            0b0000000000000000,   // row 2
            0b0000000000000000,   // row 3  瓶颈（半透明，不算空腔）
            0b0000011111100000,   // row 4  第 5..10 列
            0b0000011111100000,   // row 5
            0b0000011111100000,   // row 6
            0b0000011111100000,   // row 7
            0b0000011111100000,   // row 8
            0b0000011111100000,   // row 9
            0b0000011111100000,   // row 10
            0b0000011111100000,   // row 11
            0b0000011111100000,   // row 12
            0b0000000000000000,   // row 13 瓶底
            0b0000000000000000,   // row 14
            0b0000000000000000,   // row 15
    };

    /** 空腔在模型 y 方向的底 / 顶：行 12 的底 = 3/16，行 4 的顶 = 12/16。 */
    private static final float VIAL_CAVITY_BOTTOM = 3f / 16f;
    private static final float VIAL_CAVITY_TOP = 12f / 16f;

    /**
     * {@code item/generated} 的模型平面：{@code ItemModelGenerator} 的 {@code MIN_Z = 7.5F} /
     * {@code MAX_Z = 8.5F}（单位 1/16 方块）。流体四边形各外推 0.001，避免和瓶身平面 z-fighting。
     */
    private static final float VIAL_Z_FRONT = 8.5f / 16f + 0.001f;
    private static final float VIAL_Z_BACK = 7.5f / 16f - 0.001f;

    /**
     * 样品瓶流体：<b>逐像素</b>画在瓶身透明空腔里（蓝本 = {@code SyringeRenderer#drawFluid}）。
     *
     * <p>为什么不用「一整块矩形四边形」（#24 的旧做法，1.1.15 废弃）：</p>
     * <ul>
     *   <li>矩形会盖到瓶身的半透明描边上，口径一变就显得「流体糊在瓶壁外」；</li>
     *   <li>z 取平面中心（8/16）时，在掉落物/展示框/斜视角度下会和瓶身正面抢排序，出现拉丝、
     *       花纹糊成一片的观感——注射器那边就是因为这个改成「前、后各一层 + 外推 0.001」；</li>
     *   <li>逐像素画才能让<b>液面停在一个像素边界上</b>（最后一行按高度截断），而不是一个粗矩形。</li>
     * </ul>
     *
     * <p>每个被掩码选中的像素：先画背面（−Z，x 方向 UV 镜像，从背后看才是正的），再画正面（+Z）。
     * 两者都带 {@code NO_CULL} 的 RenderType，所以手里/地上怎么转都能看到正确朝向的液体。</p>
     *
     * @param fill 0..1 充盈率（液面从空腔底部 3/16 往上抬到 12/16）
     */
    public static void drawVialFluid(VertexConsumer consumer, Matrix4f matrix, TextureAtlasSprite sprite,
                                     float r, float g, float b, float a, int light, float fill) {
        if (sprite == null) {
            return;
        }
        float clamped = Math.min(1f, Math.max(0f, fill));
        if (clamped <= 0f) {
            return;
        }
        float level = VIAL_CAVITY_BOTTOM + clamped * (VIAL_CAVITY_TOP - VIAL_CAVITY_BOTTOM);

        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        float du = (u1 - u0) / 16f;
        float dv = (v1 - v0) / 16f;
        int lu = light & 0xFFFF;
        int lv = (light >>> 16) & 0xFFFF;

        for (int row = 0; row < 16; row++) {
            int bits = VIAL_CAVITY_MASK[row];
            if (bits == 0) {
                continue;
            }
            float rowTop = 1f - row / 16f;             // 该像素行的上边（模型 y）
            float rowBottom = 1f - (row + 1) / 16f;    // 下边
            float yHi = Math.min(rowTop, level);
            float yLo = Math.max(rowBottom, VIAL_CAVITY_BOTTOM);
            if (yHi <= yLo + 1e-5f) {
                continue;
            }
            // 贴图 v 向下增大：行 r 的上边 = v0 + dv*r，越往下越 +
            float vTop = v0 + dv * row + dv * ((rowTop - yHi) * 16f);
            float vBottom = v0 + dv * row + dv * ((rowTop - yLo) * 16f);

            for (int col = 0; col < 16; col++) {
                if ((bits & (1 << col)) == 0) {
                    continue;
                }
                float xLeft = col / 16f;
                float xRight = (col + 1) / 16f;
                float uLeft = u0 + du * col;
                float uRight = u0 + du * (col + 1);

                // 背面（先画）：x 方向 UV 镜像
                quad(consumer, matrix,
                        xRight, yLo, VIAL_Z_BACK, uRight, vBottom,
                        xLeft, yLo, VIAL_Z_BACK, uLeft, vBottom,
                        xLeft, yHi, VIAL_Z_BACK, uLeft, vTop,
                        xRight, yHi, VIAL_Z_BACK, uRight, vTop,
                        r, g, b, a, lu, lv, 0f, 0f, 1f);

                // 正面（后画）：正常 UV
                quad(consumer, matrix,
                        xLeft, yLo, VIAL_Z_FRONT, uLeft, vBottom,
                        xRight, yLo, VIAL_Z_FRONT, uRight, vBottom,
                        xRight, yHi, VIAL_Z_FRONT, uRight, vTop,
                        xLeft, yHi, VIAL_Z_FRONT, uLeft, vTop,
                        r, g, b, a, lu, lv, 0f, 0f, 1f);
            }
        }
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
     * {@link #vesselFluidBoxesInto} 一致；yTop &gt; yBottom）。
     *
     * <p><b>注意参数顺序</b>：{@link #quad} 是「每个顶点 5 个参数：x,y,z,u,v」交替，
     * 不是「先 12 个坐标、再 8 个 UV」。（1.1.12~1.1.17 这里传成了“坐标组 + UV 组”，
     * 编译能过但坐标和 UV 全串位，游戏里表现为液体被拉成一条条彩色长条/扇形——
     * 容器玻璃模型不走这条路径，所以只有“装满液体后”才看得出来。）</p>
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
        quad(consumer, matrix,
                x0, yTop, z0, u0, v0,
                x0, yTop, z1, u0, v1,
                x1, yTop, z1, u1, v1,
                x1, yTop, z0, u1, v0,
                r, g, b, a, lu, lv, 0, 1, 0);
        // 底面
        quad(consumer, matrix,
                x0, yBottom, z1, u0, v0,
                x0, yBottom, z0, u0, v1,
                x1, yBottom, z0, u1, v1,
                x1, yBottom, z1, u1, v0,
                r, g, b, a, lu, lv, 0, -1, 0);
        // 北（−Z）
        quad(consumer, matrix,
                x0, yBottom, z0, u0, v1,
                x0, yTop, z0, u0, v0,
                x1, yTop, z0, u1, v0,
                x1, yBottom, z0, u1, v1,
                r, g, b, a, lu, lv, 0, 0, -1);
        // 南（+Z）
        quad(consumer, matrix,
                x1, yBottom, z1, u0, v1,
                x1, yTop, z1, u0, v0,
                x0, yTop, z1, u1, v0,
                x0, yBottom, z1, u1, v1,
                r, g, b, a, lu, lv, 0, 0, 1);
        // 东（+X）
        quad(consumer, matrix,
                x1, yBottom, z0, u0, v1,
                x1, yTop, z0, u0, v0,
                x1, yTop, z1, u1, v0,
                x1, yBottom, z1, u1, v1,
                r, g, b, a, lu, lv, 1, 0, 0);
        // 西（−X）
        quad(consumer, matrix,
                x0, yBottom, z1, u0, v1,
                x0, yTop, z1, u0, v0,
                x0, yTop, z0, u1, v0,
                x0, yBottom, z0, u1, v1,
                r, g, b, a, lu, lv, -1, 0, 0);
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
