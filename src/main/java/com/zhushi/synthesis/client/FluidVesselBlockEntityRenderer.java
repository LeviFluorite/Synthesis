package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer.FluidLayer;
import com.zhushi.synthesis.content.vessel.FluidVesselBlockEntity;
import com.zhushi.synthesis.content.vessel.VesselClusterLayout;
import com.zhushi.synthesis.content.vessel.VesselKind;
import com.zhushi.synthesis.content.vessel.VesselSeat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 圆底烧瓶 / 烧杯<b>方块形态</b>的内容物渲染（#13 / #33）：一格最多 4 只，逐只画。
 *
 * <p><b>几何来源</b>：方块自身的模型（{@code models/block/beaker.json} /
 * {@code round_bottom_flask.json}）是<b>空模型</b>，因为一格里的种类/数量/流体都是运行时的。
 * 每只容器直接用<b>物品模型</b>的几何来画（作者在 Blockbench 里画的那套，32×32 贴图），
 * 平移到 {@link VesselClusterLayout} 算出的座位中心即可——物品模型与方块模型用的是同一套
 * 0..16 坐标，所以流体盒（{@link FluidRenderUtil#vesselFluidBoxesInto}）直接复用，
 * 「抽出来的物品」和「放在方块里的容器」液体位置完全一致。</p>
 *
 * <p><b>提交顺序</b>（世界内半透明层，深度写入有效）：</p>
 * <ol>
 *   <li>流体盒（{@link FluidRenderUtil#drawFluidBox}）——先写深度；</li>
 *   <li>固体物品（{@link GlassContentsRenderer#renderSolids}，按密度浮沉）；</li>
 *   <li>玻璃模型（{@link ItemRenderer#renderModelLists}，{@link ItemDisplayContext 无显示变换}）——
 *       玻璃正面比内容物近，深度测试通过后盖上去；背面的描边被内容物/玻璃挡住，不会重复叠色。</li>
 * </ol>
 *
 * <p>全部走 {@link FluidRenderUtil#WORLD_FLUID_RENDER_TYPE}（{@code RenderType.translucent()} 单例），
 * 不在渲染路径上新建 RenderType（Iris 光影下的硬性要求）。</p>
 */
public class FluidVesselBlockEntityRenderer implements BlockEntityRenderer<FluidVesselBlockEntity> {

    /** 物品模型（含贴图 key）→ 方块里用的几何；只读缓存，资源重载由 ModelManager 自己换。 */
    private static final ItemStack BEAKER_ICON = new ItemStack(SynthesisItems.BEAKER.get());
    private static final ItemStack FLASK_ICON = new ItemStack(SynthesisItems.ROUND_BOTTOM_FLASK.get());

    /** 渲染线程复用的临时数组（不每帧 new）。 */
    private static final float[] TINT_SCRATCH = new float[4];
    private static final float[] BOX_A = new float[6];
    private static final float[] BOX_B = new float[6];

    /** 固体摆放盒（模型坐标 /16）：烧杯内腔矮一点，烧瓶只到瓶身顶。 */
    private static final float[] BEAKER_SOLID_BOX = {
            -0.45f / 16f, 1.40f / 16f, -0.45f / 16f,
            4.45f / 16f, 7.40f / 16f, 4.45f / 16f
    };
    private static final float[] FLASK_SOLID_BOX = {
            -0.45f / 16f, 1.40f / 16f, -0.45f / 16f,
            4.45f / 16f, 5.90f / 16f, 4.45f / 16f
    };

    private final ItemRenderer itemRenderer;

    public FluidVesselBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.itemRenderer = Minecraft.getInstance().getItemRenderer();
    }

    @Override
    public void render(FluidVesselBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        int count = be.seatCount();
        if (count <= 0) {
            return;
        }
        VertexConsumer consumer = buffer.getBuffer(FluidRenderUtil.WORLD_FLUID_RENDER_TYPE);
        for (int i = 0; i < count; i++) {
            VesselSeat seat = be.seat(i);
            if (seat == null) {
                continue;
            }
            pose.pushPose();
            try {
                // 座位中心：容器模型几何中心在 (2, 2)，平移到座位中心
                pose.translate(VesselClusterLayout.offsetX(count, i), 0f, VesselClusterLayout.offsetZ(count, i));
                renderSeat(be, seat, pose, buffer, consumer, packedLight, packedOverlay);
            } finally {
                pose.popPose();
            }
        }
    }

    private void renderSeat(FluidVesselBlockEntity be, VesselSeat seat, PoseStack pose, MultiBufferSource buffer,
                            VertexConsumer consumer, int packedLight, int packedOverlay) {
        int capacity = seat.capacity();
        FluidStack fluid = seat.fluid();
        float fill = capacity <= 0 ? 0f : Math.min(1f, (float) fluid.getAmount() / capacity);
        FluidLayer layer = GlassContentsRenderer.layer(fluid, fluid.getAmount(), capacity);

        // ① 流体
        int boxes = FluidRenderUtil.vesselFluidBoxesInto(seat.kind(), fill, BOX_A, BOX_B);
        if (layer != null) {
            TextureAtlasSprite sprite = FluidRenderUtil.stillSprite(fluid);
            if (sprite != null) {
                FluidRenderUtil.unpackTint(FluidRenderUtil.tintColor(fluid), 0.8f, TINT_SCRATCH);
                FluidRenderUtil.drawFluidBox(consumer, pose.last().pose(), BOX_A, sprite,
                        TINT_SCRATCH[0], TINT_SCRATCH[1], TINT_SCRATCH[2], TINT_SCRATCH[3], packedLight);
                if (boxes > 1) {
                    FluidRenderUtil.drawFluidBox(consumer, pose.last().pose(), BOX_B, sprite,
                            TINT_SCRATCH[0], TINT_SCRATCH[1], TINT_SCRATCH[2], TINT_SCRATCH[3], packedLight);
                }
            }
        }

        // ② 固体（按密度浮沉）
        List<ItemStack> solids = collectSolids(seat);
        if (!solids.isEmpty()) {
            float[] solidsBox = seat.kind() == VesselKind.BEAKER ? BEAKER_SOLID_BOX : FLASK_SOLID_BOX;
            GlassContentsRenderer.LiquidProfile profile = GlassContentsRenderer.liquidProfile(
                    BOX_A[4], BOX_A[1], layer == null ? List.of() : List.of(layer));
            GlassContentsRenderer.renderSolids(pose, buffer, packedLight, packedOverlay, be.getLevel(),
                    solidsBox[0], solidsBox[1], solidsBox[2], solidsBox[3], solidsBox[4], solidsBox[5],
                    solids, profile);
        }

        // ③ 玻璃（物品模型本体，无显示变换）
        BakedModel model = glassModel(seat.kind());
        if (model != null) {
            itemRenderer.renderModelLists(model, icon(seat.kind()), packedLight, packedOverlay, pose, consumer);
        }
    }

    /** 物品模型 → 玻璃几何。MOD 的 {@link FluidItemModel} 只是「自定义物品渲染」标志，脱壳后才是真几何。 */
    private BakedModel glassModel(VesselKind kind) {
        ItemStack icon = icon(kind);
        BakedModel baked = itemRenderer.getModel(icon, null, null, 0);
        return baked instanceof FluidItemModel wrapped ? wrapped.getOriginalModel() : baked;
    }

    private static ItemStack icon(VesselKind kind) {
        return kind == VesselKind.BEAKER ? BEAKER_ICON : FLASK_ICON;
    }

    /** 收集一只容器固体槽里的非空物品。 */
    private static List<ItemStack> collectSolids(VesselSeat seat) {
        var inventory = seat.inventory();
        List<ItemStack> solids = new ArrayList<>(inventory.getSlots());
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                solids.add(stack);
            }
        }
        return solids;
    }

    @Override
    public boolean shouldRenderOffScreen(FluidVesselBlockEntity be) {
        return false;
    }
}
