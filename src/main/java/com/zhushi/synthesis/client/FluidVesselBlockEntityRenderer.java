package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer.FluidLayer;
import com.zhushi.synthesis.content.vessel.FluidVesselBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 圆底烧瓶 / 烧杯<b>方块形态</b>的内容物渲染（#13 可视化 + #21 玻璃容器内容物）。
 *
 * <h2>渲染内容</h2>
 * <ul>
 *   <li><b>流体</b>：玻璃内腔里的液面高度 = {@code 流体量 / 容量}（几何沿用 #13 定的内腔 AABB，
 *       见本类的 {@code FLASK_FLUID_BOX} / {@code BEAKER_FLUID_BOX} 常量，不改变已有视觉）。
 *       <b>注意</b>：物品形态用的是另一套内腔盒（{@link FluidRenderUtil#vesselFluidBoxesInto}，
 *       对应 {@code models/item/*} 的 Blockbench 物品模型），两者互不影响；</li>
 *   <li><b>固体</b>：方块实体自带 8 格（烧瓶）/ 4 格（烧杯）固体槽，其中的物品以缩小模型摆在内腔里；
 *       <b>（#22）按密度决定浮沉</b>——物品密度小于所在液体密度时浮在液面，否则沉底，
 *       未知密度（没有物质数据的物品）默认沉底。判定用的液体剖面由
 *       {@link GlassContentsRenderer#liquidProfile} 按同一套几何算出。</li>
 * </ul>
 *
 * <p>绘制委托给通用 {@link GlassContentsRenderer}：它负责「液体在下、气体在上」的分层排序
 * （本方块只有一个流体槽，所以实际永远只有一层，但走同一套规则，以后加多罐不用改这里）。</p>
 *
 * <p>渲染层用标准 {@link net.minecraft.client.renderer.RenderType#translucent()}：方块模型
 * （chunk 的 translucent 层，玻璃贴图 alpha = 120/185 半透明）先渲染，BE 阶段再画内容物，
 * 半透明玻璃描边正常盖在流体前面。方块模型 JSON 里的 {@code "render_type": "translucent"}
 * 与这里配套。</p>
 */
public class FluidVesselBlockEntityRenderer implements BlockEntityRenderer<FluidVesselBlockEntity> {

    /**
     * 内腔几何常量（方块局部坐标）。这些值只由容器种类决定、每帧不变 —— 提成 static final 常量
     * 避免每帧 {@code new float[6]}（BER 每帧都跑，分配次数 × 可见容器数）。
     *
     * <p>流体盒顺序同 {@link FluidRenderUtil#drawFluidBox}：{x0, yTop, z0, x1, yBottom, z1}；
     * 固体盒顺序：{x0, y0, z0, x1, y1, z1}。见 {@link FluidRenderUtil#vesselFluidBox} 与
     * {@link #solidBox} 的几何说明。</p>
     */
    private static final float[] FLASK_FLUID_BOX = {
            4.6f / 16f, 9.4f / 16f, 4.6f / 16f,   // x0, yTop(满), z0
            11.4f / 16f, 2.6f / 16f, 11.4f / 16f  // x1, yBottom, z1
    };
    private static final float[] BEAKER_FLUID_BOX = {
            4.1f / 16f, 9.7f / 16f, 4.1f / 16f,
            11.9f / 16f, 1.1f / 16f, 11.9f / 16f
    };
    private static final float[] FLASK_SOLID_BOX = {
            5.6f / 16f, 3.0f / 16f, 5.6f / 16f,
            10.4f / 16f, 6.0f / 16f, 10.4f / 16f
    };
    private static final float[] BEAKER_SOLID_BOX = {
            4.4f / 16f, 1.2f / 16f, 4.4f / 16f,
            11.6f / 16f, 6.0f / 16f, 11.6f / 16f
    };

    public FluidVesselBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(FluidVesselBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        // ① 流体：沿用 #13 的玻璃内腔 AABB（fill=1 时的完整内腔）
        FluidStack fluid = be.tank().getFluid();
        int capacity = be.tank().getCapacity();
        FluidLayer layer = GlassContentsRenderer.layer(fluid, fluid.getAmount(), capacity);
        // 常量数组（只读，渲染时不会改它）—— 顺序 {x0, yTop, z0, x1, yBottom, z1}
        float[] box = fluidBox(be.kind());
        if (layer != null) {
            GlassContentsRenderer.renderFluidLayers(pose, buffer, packedLight,
                    box[0], box[4], box[2], box[3], box[1], box[5], List.of(layer));
        }

        // ② 固体：按密度浮沉（#22）。物品盒比流体盒窄一些，避免小物品从玻璃轮廓里穿出去。
        List<ItemStack> solids = collectSolids(be);
        if (!solids.isEmpty()) {
            float[] solidsBox = solidBox(be.kind());
            GlassContentsRenderer.LiquidProfile profile = GlassContentsRenderer.liquidProfile(
                    box[4], box[1], layer == null ? List.of() : List.of(layer));
            GlassContentsRenderer.renderSolids(pose, buffer, packedLight, packedOverlay,
                    be.getLevel(), solidsBox[0], solidsBox[1], solidsBox[2],
                    solidsBox[3], solidsBox[4], solidsBox[5], solids, profile);
        }
    }

    private static float[] fluidBox(com.zhushi.synthesis.content.vessel.VesselKind kind) {
        return kind == com.zhushi.synthesis.content.vessel.VesselKind.ROUND_BOTTOM_FLASK
                ? FLASK_FLUID_BOX : BEAKER_FLUID_BOX;
    }

    /** 收集内部固体槽里的非空物品（玻璃容器最多 8 / 4 格）。 */
    private static List<ItemStack> collectSolids(FluidVesselBlockEntity be) {
        var inventory = be.inventory();
        List<ItemStack> solids = new ArrayList<>(inventory.getSlots());
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                solids.add(stack);
            }
        }
        return solids;
    }

    /**
     * 固体物品的摆放盒 {x0, y0, z0, x1, y1, z1}（方块局部坐标）。
     *
     * <p>按 #25 新模型的玻璃内腔取（烧瓶内腔 x/z 4.5..11.5、y 2.5..9.5；烧杯内腔 4..12、y 1..10），
     * 物品盒再比内腔收一点，避免小物品从玻璃轮廓里穿出去。</p>
     */
    private static float[] solidBox(com.zhushi.synthesis.content.vessel.VesselKind kind) {
        return kind == com.zhushi.synthesis.content.vessel.VesselKind.ROUND_BOTTOM_FLASK
                ? FLASK_SOLID_BOX : BEAKER_SOLID_BOX;
    }

    @Override
    public boolean shouldRenderOffScreen(FluidVesselBlockEntity be) {
        return false;
    }
}
