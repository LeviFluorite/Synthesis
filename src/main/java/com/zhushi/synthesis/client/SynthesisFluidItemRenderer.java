package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zhushi.synthesis.content.detection.SampleVialItem;
import com.zhushi.synthesis.content.vessel.FluidVesselItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/**
 * 样品瓶（#12）/ 圆底烧瓶 / 烧杯（#13）<b>物品形态</b>的通用渲染器：
 * 先按库存量画内藏流体，再画玻璃模型（提交顺序见 {@link FluidRenderUtil}）。
 *
 * <p>三个物品共用同一个渲染器类、靠物品类型分派：</p>
 * <ul>
 *   <li>{@link SampleVialItem}：平铺 {@code item/generated} 模型，流体画在贴图透明窗口里；</li>
 *   <li>{@link FluidVesselItem}：3D 玻璃模型（方块模型 parent），流体画在玻璃内腔，液面按填充率抬升。</li>
 * </ul>
 *
 * <p>和 {@code SyringeRenderer} 一样，进入 {@code renderByItem} 前 ItemRenderer 已经应用好相机
 * 变换并做了 −0.5 居中平移，这里<b>不要</b>再调 {@code itemRenderer.render(...)}（会重复变换 + 递归）。</p>
 */
public class SynthesisFluidItemRenderer extends BlockEntityWithoutLevelRenderer {

    public SynthesisFluidItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
                             MultiBufferSource buffer, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        ItemRenderer itemRenderer = mc.getItemRenderer();

        // 解开我们自己的包装（ModifyBakingResult 包的），拿到真正带 quad 的模型
        BakedModel model = itemRenderer.getModel(stack, mc.level, mc.player, 0);
        if (model instanceof FluidItemModel wrapped) {
            model = wrapped.getOriginalModel();
        }

        VertexConsumer consumer = buffer.getBuffer(FluidRenderUtil.ITEM_RENDER_TYPE);
        pose.pushPose();
        try {
            @Nullable HolderLookup.Provider registries = mc.level != null ? mc.level.registryAccess() : null;
            if (stack.getItem() instanceof SampleVialItem) {
                FluidStack fluid = SampleVialItem.getFluid(stack, registries);
                if (!fluid.isEmpty()) {
                    float fill = Math.min(1f, (float) fluid.getAmount() / SampleVialItem.CAPACITY);
                    drawFluid(fluid, FluidRenderUtil.vialFluidBox(fill), pose, consumer, light);
                }
            } else if (stack.getItem() instanceof FluidVesselItem vessel) {
                FluidStack fluid = FluidVesselItem.getFluid(stack, registries);
                if (!fluid.isEmpty()) {
                    float fill = Math.min(1f, (float) fluid.getAmount() / vessel.capacity());
                    drawFluid(fluid, FluidRenderUtil.vesselFluidBox(vessel.kind(), fill), pose, consumer, light);
                }
            }
            // 玻璃模型最后画：透明像素不挡流体，玻璃/描边像素盖住流体边缘
            itemRenderer.renderModelLists(model, stack, light, overlay, pose, consumer);
        } finally {
            pose.popPose();
        }
    }

    private static void drawFluid(FluidStack fluid, float[] box, PoseStack pose,
                                  VertexConsumer consumer, int light) {
        TextureAtlasSprite sprite = FluidRenderUtil.stillSprite(fluid);
        if (sprite == null) {
            return;
        }
        float[] tint = FluidRenderUtil.tint(fluid, 0.8f);
        FluidRenderUtil.drawFluidBox(consumer, pose.last().pose(), box, sprite,
                tint[0], tint[1], tint[2], tint[3], light);
    }
}
