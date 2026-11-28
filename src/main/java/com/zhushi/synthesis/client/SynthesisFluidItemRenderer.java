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
 *   <li>{@link FluidVesselItem}：Blockbench 自定义物品模型（{@code models/item/beaker.json} /
 *       {@code models/item/round_bottom_flask.json}，不再 parent 方块模型），流体画在玻璃内腔，
 *       液面按填充率抬升，几何见 {@link FluidRenderUtil#vesselFluidBoxesInto}。</li>
 * </ul>
 *
 * <p>和 {@code SyringeRenderer} 一样，进入 {@code renderByItem} 前 ItemRenderer 已经应用好相机
 * 变换并做了 −0.5 居中平移，这里<b>不要</b>再调 {@code itemRenderer.render(...)}（会重复变换 + 递归）。</p>
 */
public class SynthesisFluidItemRenderer extends BlockEntityWithoutLevelRenderer {

    /**
     * 渲染线程复用的临时数组：物品每帧都渲染，几何 {x0,yTop,z0,x1,yBottom,z1} / tint {r,g,b,a} /
     * 平面四边形 {x0,yTop,z,x1,yBottom} 一直在变，但没必要每帧 new float[]（GC 压力 + 分配抖动）。
     * 只在渲染线程使用，不跨线程共享。
     */
    private static final float[] TINT_SCRATCH = new float[4];
    private static final float[] BOX_SCRATCH = new float[6];
    /** 烧瓶的第二段内腔（球腹），见 {@link FluidRenderUtil#vesselFluidBoxesInto}。 */
    private static final float[] BOX_SCRATCH_B = new float[6];
    private static final float[] QUAD_SCRATCH = new float[5];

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
                    // #24：平铺物品只画一个平面四边形，3D 盒会从 1px 厚的贴图边上穿出来
                    drawFlatFluid(fluid, fill, pose, consumer, light);
                }
            } else if (stack.getItem() instanceof FluidVesselItem vessel) {
                FluidStack fluid = FluidVesselItem.getFluid(stack, registries);
                if (!fluid.isEmpty()) {
                    float fill = Math.min(1f, (float) fluid.getAmount() / vessel.capacity());
                    drawFluid(fluid, vessel.kind(), fill, pose, consumer, light);
                }
            }
            // 玻璃模型最后画：透明像素不挡流体，玻璃/描边像素盖住流体边缘
            itemRenderer.renderModelLists(model, stack, light, overlay, pose, consumer);
        } finally {
            pose.popPose();
        }
    }

    /** 3D 玻璃容器：几何 / tint 都写进复用数组，不每帧 new float[]。 */
    private static void drawFluid(FluidStack fluid, com.zhushi.synthesis.content.vessel.VesselKind kind,
                                  float fill, PoseStack pose, VertexConsumer consumer, int light) {
        TextureAtlasSprite sprite = FluidRenderUtil.stillSprite(fluid);
        if (sprite == null) {
            return;
        }
        FluidRenderUtil.unpackTint(FluidRenderUtil.tintColor(fluid), 0.8f, TINT_SCRATCH);
        int boxes = FluidRenderUtil.vesselFluidBoxesInto(kind, fill, BOX_SCRATCH, BOX_SCRATCH_B);
        FluidRenderUtil.drawFluidBox(consumer, pose.last().pose(), BOX_SCRATCH, sprite,
                TINT_SCRATCH[0], TINT_SCRATCH[1], TINT_SCRATCH[2], TINT_SCRATCH[3], light);
        if (boxes > 1) {
            FluidRenderUtil.drawFluidBox(consumer, pose.last().pose(), BOX_SCRATCH_B, sprite,
                    TINT_SCRATCH[0], TINT_SCRATCH[1], TINT_SCRATCH[2], TINT_SCRATCH[3], light);
        }
    }

    /** #24：平铺模型（样品瓶）只画一个平面四边形，不画 6 面盒。 */
    private static void drawFlatFluid(FluidStack fluid, float fill, PoseStack pose,
                                      VertexConsumer consumer, int light) {
        TextureAtlasSprite sprite = FluidRenderUtil.stillSprite(fluid);
        if (sprite == null) {
            return;
        }
        FluidRenderUtil.unpackTint(FluidRenderUtil.tintColor(fluid), 0.8f, TINT_SCRATCH);
        FluidRenderUtil.vialFluidQuadInto(fill, QUAD_SCRATCH);
        FluidRenderUtil.drawFluidQuad(consumer, pose.last().pose(), QUAD_SCRATCH, sprite,
                TINT_SCRATCH[0], TINT_SCRATCH[1], TINT_SCRATCH[2], TINT_SCRATCH[3], light);
    }
}
