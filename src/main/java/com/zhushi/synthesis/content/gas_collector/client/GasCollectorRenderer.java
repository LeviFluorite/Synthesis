package com.zhushi.synthesis.content.gas_collector.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.zhushi.synthesis.BaseFluidType;
import com.zhushi.synthesis.content.gas_collector.GasCollectorItem;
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
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.fluids.FluidStack;
import org.joml.Matrix4f;

/**
 * 集气瓶自定义渲染器 — 在瓶内绘制流体（气体上浮/液体下沉）。
 *
 * 渲染顺序：流体先提交、瓶模型后提交，两者使用同一个自定义 RenderType
 * （sortOnUpload=false，不按深度排序）——同一 buffer 内严格按提交顺序绘制：
 * 流体先画（不写深度），瓶后画覆盖流体外侧；瓶壁透明处露出内部流体。
 * 若用标准 RenderType.translucent()，sortOnUpload 的深度排序会使瓶壁（近）后画
 * 覆盖流体（远），导致流体不可见。
 */
public class GasCollectorRenderer extends BlockEntityWithoutLevelRenderer {

    public static final GasCollectorRenderer INSTANCE = new GasCollectorRenderer();

    /** 瓶 + 流体共用渲染层：translucent 着色、不排序、不写深度、depth test 开启 */
    private static final RenderType COLLECTOR_RENDER_TYPE = RenderType.create(
            "synthesis_collector",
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

    private GasCollectorRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext transformType,
                             PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        ItemRenderer itemRenderer = mc.getItemRenderer();

        // 注意：进入 renderByItem 前，ItemRenderer 已应用好相机变换（handleCameraTransforms）
        // 并做了 -0.5 居中平移，这里不要再调用 model.applyTransform，否则会重复变换。
        pose.pushPose();
        BakedModel model = itemRenderer.getModel(stack, mc.level, mc.player, 0);

        // 1) 瓶内流体（先提交先画，不写深度）
        // 完整 FluidStack（含药水组件）反序列化需要注册表访问；渲染时客户端 level 一般存在，缺失时退回旧格式。
        FluidStack fluid = GasCollectorItem.getFluid(stack,
                mc.level != null ? mc.level.registryAccess() : null);
        if (!fluid.isEmpty()) {
            renderGas(fluid, pose, buffer, light, overlay);
        }

        // 2) 瓶模型（后提交，覆盖流体外侧；透明玻璃处露出内部流体）
        VertexConsumer consumer = buffer.getBuffer(COLLECTOR_RENDER_TYPE);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), consumer, null, model,
                1f, 1f, 1f, light, overlay, ModelData.EMPTY, null);

        pose.popPose();
    }

    // ========== 瓶内气体 ==========

    private void renderGas(FluidStack fluid, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        float fill = Math.min(1f, (float) fluid.getAmount() / GasCollectorItem.CAPACITY);
        if (fill < 0.01f) return;

        Minecraft mc = Minecraft.getInstance();
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid());
        ResourceLocation still = ext.getStillTexture(fluid);
        if (still == null) return;
        TextureAtlasSprite sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
        if (sprite == null) return;

        int tint = ext.getTintColor(fluid);
        float r = ((tint >> 16) & 0xFF) / 255f;
        float g = ((tint >> 8) & 0xFF) / 255f;
        float b = (tint & 0xFF) / 255f;
        float a = 0.65f;

        // 气体（负密度，如水煤气）浮在瓶内上半部分，从瓶口向下按 fill 填充；
        // 液体（水、油等）沉在瓶体下半，从瓶底向上按 fill 填充
        boolean gaseous = fluid.getFluid().getFluidType() instanceof BaseFluidType bft && bft.isGaseousFluid();
        float x0, x1, z0, z1, top, bottom;
        if (gaseous) {
            // 气体：居中窄条（适配瓶颈），y 13/16 向下延伸
            x0 = 6f / 16f; x1 = 10f / 16f;
            z0 = 6f / 16f; z1 = 10f / 16f;
            top = 13f / 16f;
            bottom = top - fill * (6f / 16f);
        } else {
            // 液体：瓶体宽度，y 1/16 向上延伸（液面最高 9/16）
            x0 = 5f / 16f; x1 = 11f / 16f;
            z0 = 5f / 16f; z1 = 11f / 16f;
            bottom = 1f / 16f;
            top = bottom + fill * (8f / 16f);
        }
        if (top <= bottom + 0.001f) return;

        VertexConsumer consumer = buffer.getBuffer(COLLECTOR_RENDER_TYPE);
        Matrix4f mat = pose.last().pose();
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        int lu = light & 0xFFFF, lv = (light >> 16) & 0xFFFF;

        // 顶面（气体液面）
        quad(consumer, mat, x0, top, z0, x1, top, z0, x1, top, z1, x0, top, z1,
                u0, v0, u1, v1, r, g, b, a, lu, lv);
        // 底面
        quad(consumer, mat, x0, bottom, z1, x1, bottom, z1, x1, bottom, z0, x0, bottom, z0,
                u0, v0, u1, v1, r, g, b, a, lu, lv);
        // 北
        quad(consumer, mat, x0, bottom, z0, x1, bottom, z0, x1, top, z0, x0, top, z0,
                u0, v0, u1, v1, r, g, b, a, lu, lv);
        // 南
        quad(consumer, mat, x1, bottom, z1, x0, bottom, z1, x0, top, z1, x1, top, z1,
                u0, v0, u1, v1, r, g, b, a, lu, lv);
        // 东
        quad(consumer, mat, x1, bottom, z0, x1, bottom, z1, x1, top, z1, x1, top, z0,
                u0, v0, u1, v1, r, g, b, a, lu, lv);
        // 西
        quad(consumer, mat, x0, bottom, z1, x0, bottom, z0, x0, top, z0, x0, top, z1,
                u0, v0, u1, v1, r, g, b, a, lu, lv);
    }

    private static void quad(VertexConsumer consumer, Matrix4f mat,
                             float x0, float y0, float z0,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float u0, float v0, float u1, float v1,
                             float r, float g, float b, float a, int lu, int lv) {
        consumer.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv2(lu, lv).setNormal(0f, 1f, 0f);
        consumer.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(u1, v0).setUv2(lu, lv).setNormal(0f, 1f, 0f);
        consumer.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(u1, v1).setUv2(lu, lv).setNormal(0f, 1f, 0f);
        consumer.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(u0, v1).setUv2(lu, lv).setNormal(0f, 1f, 0f);
    }
}
