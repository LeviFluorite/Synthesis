package com.zhushi.synthesis;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer.FluidLayer;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import com.zhushi.synthesis.content.common.SynthesisTankBlockEntity;
import com.zhushi.synthesis.content.distillation.DistillationTankBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 流体储罐方块实体渲染器 — 在带窗的方块内部渲染实际内容物（#21 重写）。
 *
 * <p>覆盖三类方块：分馏塔储罐（{@code synthesis:distillation_tank}）/
 * 液化塔旧储罐（{@code synthesis:liquefier_tank}）/ 反应釜储罐外壳（{@code synthesis:reactor_tank}），
 * 它们共用 {@link SynthesisTankBlockEntity} 与同一套窗户模型。</p>
 *
 * <h2>渲染条件（沿用旧版，避免视觉回归）</h2>
 * <ul>
 *   <li>方块是 {@link SynthesisTankBlock}；</li>
 *   <li>不是结构底层（{@code BOTTOM=true} 的模型是实心底座，没有窗户）；</li>
 *   <li>{@code SHAPE != PLAIN}（扳成实心的那面不画，与「只对窗口 SHAPE 生效」一致）。</li>
 * </ul>
 *
 * <h2>渲染内容</h2>
 * <ul>
 *   <li><b>流体</b>：每个窗口格按 {@code 流体量 / 容量} 画液面，几何与旧版完全一致
 *       （x/z 1.01..14.99 px、y 4.01..12.0 px）。多格结构的每一格都显示同一比例 ——
 *       这是旧版行为，本次不改变语义（容量的语义与高度无关，改成「按整柱高度折算」会与
 *       现存存档/护目镜读数不一致，列为未验证风险）。</li>
 *   <li><b>固体</b>：分馏塔的 2 个内部物品槽（催化剂/助剂），只在<b>最低一层带窗的格子</b>
 *       画一次（沉到内腔底部），避免每个窗口都复制一份。</li>
 * </ul>
 *
 * <p>与旧版的差别：旧版直接拿本格 {@code getTank(0)}（非控制器的部件格永远是空罐，看不出内容），
 * 现在先解析 controller 再取 {@code tankInventory}，所以<b>多格储罐的每个窗户都能看到液面</b>。</p>
 */
public class SynthesisTankRenderer implements BlockEntityRenderer<BlockEntity> {

    /** 内腔 x/z：模型侧面 4..12 px 窗洞后面的整个内腔（1..15 px），留 0.01 防共面。 */
    private static final float INSIDE_MIN = 1.01f / 16.0f;
    private static final float INSIDE_MAX = 14.99f / 16.0f;
    /** 内腔底部/高度：窗户竖直开口 4..12 px。 */
    private static final float INSIDE_BOTTOM = 4.01f / 16.0f;
    private static final float INSIDE_HEIGHT = 7.98f / 16.0f;

    public SynthesisTankRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        // #18 渲染层防御：方块实体已从世界移除时不要再画任何内容物
        //（旧版液化塔/分馏塔方块仍保留注册，老存档里的塔还会走到这个渲染器）
        if (be == null || be.isRemoved()) return;
        if (!(be instanceof SynthesisTankBlockEntity tank)) return;

        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof SynthesisTankBlock)) return;
        // 底层是实心模型（distillation_tank_bottom），没有窗户
        if (state.getValue(SynthesisTankBlock.BOTTOM)) return;
        // 扳成实心的面不画
        if (state.getValue(SynthesisTankBlock.SHAPE) == FluidTankBlock.Shape.PLAIN) return;

        // 部件格自己不带流体数据（applyFluidStrategy 只往 controller 灌），统一从控制器读。
        // ★ 兜底：刚被控制器物品转换过来时，部件的 "Controller" 字段还没同步到客户端
        //   （item 里 setController 只写服务端；方块更新包只带 blockstate、不带 BE 数据），
        //   此时部件会误以为自己是 controller。这里沿同种储罐往下找到真正的底层 controller，
        //   保证「刚转换完不用重载区块就能看到液面」。
        SynthesisTankBlockEntity controller = resolveController(tank);

        FluidStack fluid = controller.tankInventory.getFluid();
        int capacity = controller.tankInventory.getCapacity();
        FluidLayer layer = GlassContentsRenderer.layer(fluid, fluid.getAmount(), capacity);

        // 固体：只有分馏塔有内部物品槽，且只在最低一层带窗格子上画一次
        List<ItemStack> solids = collectSolids(be, controller, state);

        if (layer == null && solids.isEmpty()) return;

        // 固体 + 流体共用同一内腔：先算液体剖面，固体按密度浮沉（#22）
        List<FluidLayer> layers = layer == null ? List.of() : List.of(layer);
        if (layer != null) {
            GlassContentsRenderer.renderFluidLayers(poseStack, buffer, packedLight,
                    INSIDE_MIN, INSIDE_BOTTOM, INSIDE_MIN,
                    INSIDE_MAX, INSIDE_BOTTOM + INSIDE_HEIGHT, INSIDE_MAX,
                    layers);
        }
        if (!solids.isEmpty()) {
            GlassContentsRenderer.LiquidProfile profile = GlassContentsRenderer.liquidProfile(
                    INSIDE_BOTTOM, INSIDE_BOTTOM + INSIDE_HEIGHT, layers);
            GlassContentsRenderer.renderSolids(poseStack, buffer, packedLight, packedOverlay,
                    be.getLevel(),
                    INSIDE_MIN, INSIDE_BOTTOM, INSIDE_MIN,
                    INSIDE_MAX, INSIDE_BOTTOM + INSIDE_HEIGHT, INSIDE_MAX,
                    solids, profile);
        }
    }

    /** 解析真正的 controller：优先用 BE 自己的 controller 链接，失效时沿竖列往下找底层方块。 */
    private static SynthesisTankBlockEntity resolveController(SynthesisTankBlockEntity self) {
        SynthesisTankBlockEntity controller = self.getControllerBE();
        if (controller == null) {
            controller = self;
        }
        // 已经是「别的方块」的 controller，或者自己就是底层 → 直接用
        if (controller != self || self.getLevel() == null) {
            return controller;
        }
        if (!self.getBlockState().getValue(SynthesisTankBlock.BOTTOM)) {
            // 自己不是底层，但 controller 字段还没同步过来：往下走找底层（= 真正的 controller）
            BlockPos below = self.getBlockPos().below();
            SynthesisTankBlockEntity bottom = self;
            while (self.getLevel().getBlockState(below).getBlock() instanceof SynthesisTankBlock) {
                BlockEntity be = self.getLevel().getBlockEntity(below);
                if (be instanceof SynthesisTankBlockEntity part) {
                    bottom = part;
                }
                below = below.below();
            }
            return bottom;
        }
        return controller;
    }

    /**
     * 分馏塔的内部固体（2 个槽位）。只有「最低一层带窗格」负责画，避免整柱每个窗口都出现一份。
     */
    private static List<ItemStack> collectSolids(BlockEntity be, SynthesisTankBlockEntity controller,
                                                 BlockState state) {
        if (!(controller instanceof DistillationTankBlockEntity distillation)) {
            return List.of();
        }
        if (!isLowestWindowBlock(be, state)) {
            return List.of();
        }
        var inventory = distillation.itemInventory;
        if (inventory == null) {
            return List.of();
        }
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
     * 当前格是否是最低一层带窗格：它下面那一格是储罐底层（{@code BOTTOM=true}）或不是储罐。
     */
    private static boolean isLowestWindowBlock(BlockEntity be, BlockState state) {
        if (be.getLevel() == null) return false;
        if (state.getValue(SynthesisTankBlock.BOTTOM)) return false;
        BlockState below = be.getLevel().getBlockState(be.getBlockPos().below());
        if (!(below.getBlock() instanceof SynthesisTankBlock)) {
            return true;
        }
        return below.getValue(SynthesisTankBlock.BOTTOM);
    }
}
