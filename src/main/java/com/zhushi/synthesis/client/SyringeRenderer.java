package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.zhushi.synthesis.content.syringe.SyringeItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import org.joml.Matrix4f;

/**
 * 注射器的自定义物品渲染器（{@code docs/syringe-fluid.md} §8.4）。
 *
 * <p>一次 {@link #renderByItem} 里画两样东西（<b>同一个 buffer、严格按提交顺序</b>）：</p>
 * <ol>
 *   <li><b>流体</b>：取物品上 {@code synthesis:syringe_fluid} 里的 {@link FluidStack}，
 *       用<b>该流体自己的 still 贴图 + tint 色</b>，在筒身窗口矩形里画前、后两个四边形；</li>
 *   <li><b>筒身</b>：把基础模型（{@code item/generated}，layer0 = {@code synthesis:item/syringe_body}
 *       的开窗贴图）原样画出来。</li>
 * </ol>
 *
 * <p><b>为什么是"先流体、后筒身"</b>（§8.4.1）：{@link #SYRINGE_TYPE} 为了不让后画的筒身被先画的流体挡掉，
 * 关掉了深度写入（{@code COLOR_WRITE}，不写 depth）并关掉排序（{@code sortOnUpload = false}）。
 * 没有深度写入时覆盖关系只能由提交顺序决定 —— 流体先提交、筒身后提交，于是筒身的不透明像素稳定盖住流体，
 * 只有贴图上的透明窗口才露出流体。这是我们要的"从窗口看到流体"，而不是"流体糊在筒壁上"。</p>
 *
 * <p><b>为什么这里不做任何平移 / 不调用 itemRenderer.render(...)</b>（§1.3 坑 ③）：
 * 进 {@code renderByItem} 之前 {@code ItemRenderer#render} 已经 ① 调
 * {@code ClientHooks#handleCameraTransforms} 应用好显示变换（GUI/手持/掉落/展示框…）、
 * ② 平移了 {@code (-0.5, -0.5, -0.5)}。再调 {@code render(...)} 会重复做一遍变换，
 * 而且模型是 customRenderer 时会<b>无限递归</b>。所以这里只画流体 + {@code renderModelLists}，
 * 显示变换、{@link ItemDisplayContext}、{@code packedLight}、{@code overlay} 全部原样透传。</p>
 */
public final class SyringeRenderer extends BlockEntityWithoutLevelRenderer {

    // ===================== 流体像素掩码 =====================
    // 新贴图（16×16，斜置）的筒身内部是天然透明空腔；用"从边界洪水填充后仍封闭的透明像素"
    // 算出可装液体的区域，逐像素画流体（不再假设矩形窗口）。
    // 位顺序：第 x 位 = 贴图第 x 列（0 在最低位），数组下标 = 贴图行（0 在最上）。
    // 该掩码由 2026-11-15 新注射器贴图实测生成（16 像素，行 5..9），换贴图时必须重算。

    private static final int[] FLUID_MASK = {
            0b0000000000000000,   // row 0
            0b0000000000000000,   // row 1
            0b0000000000000000,   // row 2
            0b0000000000000000,   // row 3
            0b0000000000000000,   // row 4
            0b0000011000000000,   // row 5  → 第 9..10 列
            0b0000011100000000,   // row 6  → 第 8..10 列
            0b0000001110000000,   // row 7  → 第 7..9 列
            0b0000000111000000,   // row 8  → 第 6..8 列
            0b0000000010000000,   // row 9  → 第 6 列
            0b0000000000000000,   // row 10
            0b0000000000000000,   // row 11
            0b0000000000000000,   // row 12
            0b0000000000000000,   // row 13
            0b0000000000000000,   // row 14
            0b0000000000000000,   // row 15
    };

    /**
     * item/generated 的模型平面：{@code ItemModelGenerator} 的 {@code MIN_Z = 7.5F} / {@code MAX_Z = 8.5F}
     * （单位 1/16 方块）。流体四边形各外推 0.001，避免和筒身平面 z-fighting。
     */
    private static final float Z_FRONT = 8.5f / 16f + 0.001f;   // ≈0.53225（+Z 面外侧）
    private static final float Z_BACK = 7.5f / 16f - 0.001f;    // ≈0.46775（−Z 面外侧）

    /**
     * 筒身与流体共用的 RenderType：不排序（sortOnUpload = false）、不写深度（COLOR_WRITE）、不剔除（NO_CULL）。
     * 同一 buffer 内严格按提交顺序画：先流体、后筒身 → 筒身的不透明像素覆盖流体，透明窗口处露出流体。
     * 写深度会让"后画的筒身"被"先画的流体"挡掉，必须关掉。
     */
    private static final RenderType SYRINGE_TYPE = RenderType.create(
            "synthesis_syringe",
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
     * 由 {@link SyringeItemExtensions#getCustomRenderer()} 懒加载构造（不要在静态初始化/注册阶段 new）。
     */
    public SyringeRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    /**
     * 渲染入口。<b>必须</b>由 {@code ItemRenderer#render} 的 customRenderer 分支调用 ——
     * 也就是说：{@code assets/synthesis/models/item/syringe.json} 烘出来的模型必须经过
     * {@link SyringeItemModel} 包装（{@code isCustomRenderer() → true}），
     * 否则这个方法永远不会执行（§14 头号风险）。
     *
     * @param ctx     显示上下文，<b>完全透传</b>，不 switch、不写死 GUI/手持
     * @param light   packedLight（&amp;0xFFFF = u，&gt;&gt;16 &amp;0xFFFF = v），原样写进 {@code setUv2}
     * @param overlay 受伤闪红用的 overlay，原样透传给基础模型（BLOCK 顶点格式没有独立 overlay 通道）
     */
    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        ItemRenderer itemRenderer = mc.getItemRenderer();

        // ① 取出真正带 quad 的基础模型。我们自己包了一层（ModifyBakingResult 干的），这里解开；
        //    万一没被包（例如别的 mixin 替换了模型），也照样能用原模型把筒身画出来。
        BakedModel model = itemRenderer.getModel(stack, mc.level, mc.player, 0);
        if (model instanceof SyringeItemModel wrapped) {
            model = wrapped.getOriginalModel();
        }

        // ② 同一个 buffer：先流体、后筒身（原因见类注释）
        VertexConsumer consumer = buffer.getBuffer(SYRINGE_TYPE);
        pose.pushPose();
        try {
            // SyringeItem#getFluid 是只读的：旧存档也只会现算一份，不会在客户端写组件（§10.1）
            FluidStack fluid = SyringeItem.getFluid(stack);
            if (!fluid.isEmpty()) {
                drawFluid(fluid, pose, consumer, light);
            }

            // ③ 基础模型：绝对不要调 itemRenderer.render(...)（重复变换 + 对 customRenderer 无限递归）。
            //    renderModelLists 只把 quad 顶点写进我们给的 consumer，并顺带处理 tint / 受伤闪红。
            itemRenderer.renderModelLists(model, stack, light, overlay, pose, consumer);
        } finally {
            pose.popPose();
        }
    }

    // ===================== 流体 =====================

    /**
     * 在筒身内部空腔里画流体：<b>逐像素</b>（掩码见 {@link #FLUID_MASK}），每个像素先背面再正面，
     * UV 取该流体 still 贴图里与之 1:1 对应的像素。
     *
     * @see IClientFluidTypeExtensions
     */
    private static void drawFluid(FluidStack fluid, PoseStack pose, VertexConsumer consumer, int light) {
        // ★ 取扩展实例只能传 Fluid / FluidState / FluidType（没有 of(FluidStack) 这个重载，§1.3 坑 ①）
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid());
        // ★ 但取贴图与颜色必须传 FluidStack：create:potion 的 tint 来自 FluidStack 上的 POTION_CONTENTS
        ResourceLocation still = ext.getStillTexture(fluid);
        if (still == null) {
            return;                                 // 没定义 still 贴图的流体（正常注册的流体不该发生）
        }
        TextureAtlasSprite sprite = Minecraft.getInstance()
                .getTextureAtlas(InventoryMenu.BLOCK_ATLAS)    // 方块图集；返回 Function<ResourceLocation, Sprite>
                .apply(still);
        if (sprite == null) {
            return;
        }

        // ---- tint：ARGB（高 8 位 alpha，其次 R / G / B）----
        int tint = ext.getTintColor(fluid);
        float r = ((tint >> 16) & 0xFF) / 255f;
        float g = ((tint >> 8) & 0xFF) / 255f;
        float b = (tint & 0xFF) / 255f;
        int a8 = (tint >>> 24) & 0xFF;
        float a = (a8 == 0) ? 1f : (a8 / 255f);     // 水等流体把 alpha 位留成 0，按不透明处理

        // ---- UV：sprite 内与贴图 16×16 一一对应的坐标 ----
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        float du = (u1 - u0) / 16f;
        float dv = (v1 - v0) / 16f;

        int lu = light & 0xFFFF;
        int lv = (light >>> 16) & 0xFFFF;
        Matrix4f mat = pose.last().pose();

        // 逐像素画：每个被掩码选中的像素各画 1/16 × 1/16 的小四边形（背面 + 正面）。
        // 贴图行 row（0 在最上）→ 模型 y 区间 [1 - (row+1)/16, 1 - row/16]。
        for (int row = 0; row < 16; row++) {
            int bits = FLUID_MASK[row];
            if (bits == 0) {
                continue;
            }
            float yTop = 1f - row / 16f;
            float yBottom = 1f - (row + 1) / 16f;
            float vTop = v0 + dv * row;
            float vBottom = v0 + dv * (row + 1);
            for (int col = 0; col < 16; col++) {
                if ((bits & (1 << col)) == 0) {
                    continue;
                }
                float xLeft = col / 16f;
                float xRight = (col + 1) / 16f;
                float uLeft = u0 + du * col;
                float uRight = u0 + du * (col + 1);

                // 背面（−Z 侧）：先画，x 方向 UV 镜像，从背后看才是正的
                quad(consumer, mat,
                        xRight, yBottom, Z_BACK, uRight, vBottom,
                        xLeft, yBottom, Z_BACK, uLeft, vBottom,
                        xLeft, yTop, Z_BACK, uLeft, vTop,
                        xRight, yTop, Z_BACK, uRight, vTop,
                        r, g, b, a, lu, lv);

                // 正面（+Z 侧）：后画 → 正面视角看到的是它
                quad(consumer, mat,
                        xLeft, yBottom, Z_FRONT, uLeft, vBottom,
                        xRight, yBottom, Z_FRONT, uRight, vBottom,
                        xRight, yTop, Z_FRONT, uRight, vTop,
                        xLeft, yTop, Z_FRONT, uLeft, vTop,
                        r, g, b, a, lu, lv);
            }
        }
    }

    /**
     * 一个四边形。顶点格式 {@link DefaultVertexFormat#BLOCK}：pos / color / uv0 / uv2(lightmap) / normal。
     *
     * <p>两个四边形都要画：{@code NO_CULL} 下每片本身双面可见，但手里/地上会从背面看到物品
     * （第一人称换手、掉落物旋转），前、后各一片才能让 UV 在 x 方向镜像对称，不出现"镜面"感。</p>
     */
    private static void quad(VertexConsumer c, Matrix4f mat,
                             float x0, float y0, float z0, float u0, float v0,
                             float x1, float y1, float z1, float u1, float v1,
                             float x2, float y2, float z2, float u2, float v2,
                             float x3, float y3, float z3, float u3, float v3,
                             float r, float g, float b, float a, int lu, int lv) {
        c.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv2(lu, lv).setNormal(0f, 0f, 1f);
        c.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv2(lu, lv).setNormal(0f, 0f, 1f);
        c.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv2(lu, lv).setNormal(0f, 0f, 1f);
        c.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(u3, v3).setUv2(lu, lv).setNormal(0f, 0f, 1f);
    }
}
