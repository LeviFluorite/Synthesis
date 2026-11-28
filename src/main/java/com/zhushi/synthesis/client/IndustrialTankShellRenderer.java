package com.zhushi.synthesis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankRenderer;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer;
import com.zhushi.synthesis.client.contents.GlassContentsRenderer.FluidLayer;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import com.zhushi.synthesis.content.liquefier.column.LiquefierData;
import com.zhushi.synthesis.content.liquefier.column.LiquefierDataHolder;
import com.zhushi.synthesis.content.liquefier.column.LiquefierLayerTanks;
import com.zhushi.synthesis.content.reactor.industrial.ReactorData;
import com.zhushi.synthesis.content.reactor.industrial.ReactorDataHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * 工业反应釜外壳渲染器 —— <b>纯客户端</b>给「就地激活的 Create 流体储罐」加一层银灰工业外壳，
 * 不改方块、不改机制（储罐保持 Create 原样：连续纹理 / 窗户 / 流体能力全部原生）。
 *
 * <p><b>为什么这么做</b>（1.0.83 用户反馈「工业反应釜材质换银灰/工业风」）：工业反应釜的实现是
 * 「Create 储罐 + 挂 {@link ReactorData}」，储罐本身还是 {@code create:fluid_tank}，
 * 没有自己的方块模型可以换贴图。唯一「只影响工业反应釜、不改 Create 原贴图」的办法就是
 * 在客户端给储罐的 BE 渲染器加一层<b>仅对已激活结构生效</b>的外壳。</p>
 *
 * <p><b>怎么做到不破坏原生外观</b>：</p>
 * <ol>
 *   <li>本类<b>代理</b> Create 原生 {@link FluidTankRenderer}：先调用它渲染，
 *       液面 / 燃烧室火焰 / 窗户全部原样；未激活的普通储罐走到这里就结束，<b>零变化</b>。</li>
 *   <li>只有 controller（或结构里任意一格）发现 {@link ReactorData} 已激活时，才叠加外壳。</li>
 *   <li>外壳模型是 Create 官方储罐模型的复制品（{@code synthesis:block/industrial_tank/*}），
 *       <b>删掉了所有 "Window" 玻璃面</b>、钢制部件换成银灰贴图 —— 所以窗户区域完全透明，
 *       液面和窗户照旧透出来，只是四周钢壳变成银灰。</li>
 *   <li>外壳整体放大 {@value #OUTSET} 倍（约 0.05px），避免和 Create 原模型共面 z-fighting。</li>
 * </ol>
 *
 * <p><b>#21 追加：窗户里的内容物。</b>Create 原生渲染器只读储罐自己的 {@code tankInventory}；
 * 而「就地激活」的两种机器都把 {@code tankInventory} 清空、内容改放到别处（液化柱每格的层罐、
 * 工业反应釜的 4 罐），于是窗户会看不出东西。这里补上两路只读渲染：</p>
 * <ul>
 *   <li><b>液化精馏柱</b>（{@link LiquefierLayerTanks}）：每格自己的气罐 + 液罐，画在本格窗户里，
 *       液体在下、气体浮在隔层顶部（{@link GlassContentsRenderer} 的分层规则）；</li>
 *   <li><b>工业反应釜</b>（{@link ReactorData} 的 2 进 2 出罐）：整座结构只由 controller 画一次，
 *       几何复刻 Create 原生渲染器（内腔 x/z 收 1.125px、y 从 5px 到「高度-4px」），
 *       4 种流体按密度从下往上分层，总容量 = 4 罐容量之和（全满时正好填满内腔）。</li>
 * </ul>
 * <p>普通（未激活）储罐不受影响：内容物渲染只在前述两种激活数据存在时才生效。</p>
 *
 * <p><b>注册方式</b>：{@code SynthesisClientEvents#onRegisterRenderers} 里用 Create 的
 * {@code AllBlockEntityTypes.FLUID_TANK} 覆盖注册本渲染器（NeoForge 的渲染器表是普通 Map put，
 * 后注册者生效；本模组依赖 Create，监听器注册顺序在后 → 能稳定覆盖）。
 * 如果哪天 Create 换了注册方式导致顺序反过来，表现是「外壳不显示」而不是崩溃。</p>
 */
public class IndustrialTankShellRenderer implements BlockEntityRenderer<FluidTankBlockEntity> {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 内容物渲染异常只记一次日志，避免每帧刷屏（渲染层异常不该把整帧打崩）。 */
    private static boolean contentsErrorLogged = false;

    /** 外壳相对原储罐模型的放大比：外扩约 0.05px，足以避免 z-fighting 又看不出来 */
    private static final float OUTSET = 1.006f;

    /** Create 原生流体盒的内缩量：1.125px（= 0.25 + 0.0625 再加 0.07… 的取整，与 Create 一致）。 */
    private static final float FLUID_INSET = 1.125f / 16f;
    /** Create 原生流体盒的竖直范围：底部 5px（0.3125）、顶部「结构高度 - 4px」。 */
    private static final float FLUID_BOTTOM = 5.0f / 16f;
    private static final float FLUID_TOP_MARGIN = 4.0f / 16f;

    private final FluidTankRenderer delegate;

    public IndustrialTankShellRenderer(BlockEntityRendererProvider.Context context) {
        this.delegate = new FluidTankRenderer(context);
    }

    @Override
    public void render(FluidTankBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int light, int overlay) {
        // #18 渲染层防御：BE 已从世界移除 / 方块已经不是 Create 储罐时，渲染器可能还会被
        // 排进本帧（Create 的 SafeBlockEntityRenderer 只挡 AIR，且我们是代理渲染器）——
        // 这里统一兜底，避免在"已经拆掉的位置"画出任何储罐内容物/外壳。
        if (be == null || be.isRemoved()) return;
        if (!(be.getBlockState().getBlock() instanceof FluidTankBlock)) return;

        // ① Create 原生渲染（液面 / 火焰 / 窗户）—— 普通储罐到此结束，行为与不装本模组完全一致
        delegate.render(be, partialTick, poseStack, bufferSource, light, overlay);

        // ② #21：激活机器的内容物（Create 原生渲染器看不到它们，因为 tankInventory 已被清空）
        try {
            renderActivatedContents(be, poseStack, bufferSource, light, overlay);
        } catch (RuntimeException exception) {
            // 渲染层防御：内容物只是视觉增强，任何异常都不该把整帧渲染打崩；首次出错记一次日志
            if (!contentsErrorLogged) {
                contentsErrorLogged = true;
                LOGGER.error("渲染储罐内容物时出错（后续同类错误不再打印）", exception);
            }
        }

        if (!isActiveIndustrialReactor(be)) return;

        // ③ 已激活的工业反应釜：叠加银灰工业外壳
        BlockState shellState = shellStateFor(be.getBlockState());
        if (shellState == null) return;

        SuperByteBuffer shell = CachedBuffers.block(shellState);
        shell.light(light);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.cutout());

        poseStack.pushPose();
        // 绕方块中心外扩：外壳面稍微探出原模型，避免共面闪烁
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.scale(OUTSET, OUTSET, OUTSET);
        poseStack.translate(-0.5, -0.5, -0.5);
        shell.renderInto(poseStack, consumer);
        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(FluidTankBlockEntity be) {
        if (be == null || be.isRemoved()) return false;
        return delegate.shouldRenderOffScreen(be);
    }

    // ==================== #21 内容物 ====================

    /**
     * 只读地画「就地激活」机器的窗户内容物。
     *
     * <p>两路互斥（液化柱 / 工业反应釜在数据层面就互斥，见 {@code FluidTankBlockEntityMixin}）：</p>
     * <ol>
     *   <li>液化精馏柱：本格有层罐就画本格（每格独立，不需要 controller）；</li>
     *   <li>工业反应釜：整结构只在 controller 上画一次（与 Create 原生液面同样的做法）。</li>
     * </ol>
     */
    private static void renderActivatedContents(FluidTankBlockEntity be, PoseStack poseStack,
                                                MultiBufferSource bufferSource, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof FluidTankBlock)) return;
        if (!state.hasProperty(FluidTankBlock.SHAPE)) return;
        // 扳成实心（没有窗户）时不画
        if (state.getValue(FluidTankBlock.SHAPE) == FluidTankBlock.Shape.PLAIN) return;

        // ---------- ① 液化精馏柱：本格自己的气罐 + 液罐 ----------
        // 注意：mixin 让**所有** Create 储罐 BE 都实现了 LiquefierLayerTanks（普通储罐返回 null 罐），
        // 所以这里不能用 instanceof 就 return —— 必须真的拿到非空层罐才算「属于激活中的精馏柱」，
        // 否则工业反应釜会永远走不到下面的分支。
        if (be instanceof LiquefierLayerTanks layerTanks) {
            FluidTank gas = layerTanks.synthesis$getLayerGasTank();
            FluidTank liquid = layerTanks.synthesis$getLayerLiquidTank();
            boolean hasGas = gas != null && !gas.isEmpty();
            boolean hasLiquid = liquid != null && !liquid.isEmpty();
            if (hasGas || hasLiquid) {
                // #18 渲染层根因修复（2026-11-28 第二轮）：光凭「层罐非空」不能画。
                // 拆结构 / 停用 controller 时，服务端清空层罐靠的是给每格补发 BE 数据包；
                // 只要有一个包没到（拆得太快、控制器的包还没发、客户端区块里是旧 NBT），
                // 这一格客户端层罐就会永远留着旧液体 —— 视觉上就是"方块拆掉了，窗户里/方块上
                // 还显示着东西"。这里强制以 controller 上同步下来的**激活中数据**为准：
                // 数据没了 / 不活跃 / 本格已不属于该柱 → 一律不画内容物。
                if (activeLiquefierData(be) == null) {
                    return;
                }
                List<FluidLayer> layers = new ArrayList<>(2);
                if (hasLiquid) {
                    FluidLayer layer = GlassContentsRenderer.layer(liquid.getFluid(),
                            liquid.getFluidAmount(), liquid.getCapacity());
                    if (layer != null) layers.add(layer);
                }
                if (hasGas) {
                    FluidLayer layer = GlassContentsRenderer.layer(gas.getFluid(),
                            gas.getFluidAmount(), gas.getCapacity());
                    if (layer != null) layers.add(layer);
                }
                if (!layers.isEmpty()) {
                    float[] box = windowBox(state);
                    GlassContentsRenderer.renderFluidLayers(poseStack, bufferSource, light,
                            box[0], box[1], box[2], box[3], box[4], box[5], layers);
                }
                // 激活中的精馏柱：tankInventory 已被清空，Content 只存在于层罐里，
                // 与本格的工业反应釜数据互斥 —— 画完可以提前返回。
                return;
            }
        }

        // ---------- ② 工业反应釜：整座结构只由 controller 画一次 ----------
        if (!be.isController()) return;
        ReactorData data = activeReactorData(be);
        if (data == null) return;

        int width = Math.max(1, data.getWidth());
        int height = Math.max(1, data.getHeight());
        float xzMin = FLUID_INSET;
        float xzMax = width - FLUID_INSET;
        float yMin = FLUID_BOTTOM;
        float yMax = height - FLUID_TOP_MARGIN;
        if (yMax <= yMin || xzMax <= xzMin) return;

        // ① 流体（4 罐共享同一块内腔，按密度分层）—— 先算，固体浮沉要用这份液体剖面
        IFluidHandler handler = data.getFluidHandler();
        List<FluidLayer> layers = List.of();
        if (handler != null) {
            int totalCapacity = 0;
            for (int i = 0; i < handler.getTanks(); i++) {
                totalCapacity += Math.max(0, handler.getTankCapacity(i));
            }
            if (totalCapacity > 0) {
                layers = GlassContentsRenderer.layersOf(handler, totalCapacity);
            }
        }

        // ② 固体（输入物品 / 催化剂 / 产物）：按密度浮沉（#22），未知密度沉底。
        //   物品盒只贴底部一小段（0.22 高），所以浮起来的物品最多停在这一段的顶部，
        //   不会飘到结构中间；与流体共用同一套「先固体、后流体」的绘制顺序。
        List<ItemStack> solids = collectReactorSolids(data);
        if (!solids.isEmpty()) {
            GlassContentsRenderer.LiquidProfile profile = GlassContentsRenderer.liquidProfile(
                    yMin, yMax, layers);
            GlassContentsRenderer.renderSolids(poseStack, bufferSource, light, overlay, be.getLevel(),
                    xzMin, yMin, xzMin, xzMax, yMin + 0.22f, xzMax, solids, profile);
        }

        // ③ 流体（不透明液体自然盖住沉底 / 半浸的物品）
        if (layers.isEmpty()) return;
        GlassContentsRenderer.renderFluidLayers(poseStack, bufferSource, light,
                xzMin, yMin, xzMin, xzMax, yMax, xzMax, layers);
    }

    /** 工业反应釜的 3 个固体槽（输入 / 催化剂 / 产物）里的非空物品。 */
    private static List<ItemStack> collectReactorSolids(ReactorData data) {
        var inventory = data.getItemHandler();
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
     * 本格窗户在方块局部坐标里的内腔 AABB {x0, y0, z0, x1, y1, z1}。
     *
     * <p>Create 储罐模型分四种高度形态（{@code block_*_window}）：</p>
     * <ul>
     *   <li>单格 / 底层：模型 y4..12 是窗（上盖 12..16、下行底板 0..4）；</li>
     *   <li>中层：全高 y0..16 都是窗；</li>
     *   <li>顶层：y0..12 是窗（上盖 12..16）。</li>
     * </ul>
     * <p>由 blockstate 的 {@code TOP/BOTTOM} 反推本格窗洞的竖直范围；x/z 取内壁 1..15px。</p>
     */
    private static float[] windowBox(BlockState state) {
        boolean top = state.getValue(FluidTankBlock.TOP);
        boolean bottom = state.getValue(FluidTankBlock.BOTTOM);
        float y0;
        float y1;
        if (top && bottom) {
            // 单格（液化精馏柱每层都被写成 TOP=BOTTOM=true）
            y0 = 4.0f / 16f;
            y1 = 12.0f / 16f;
        } else if (bottom) {
            // 底层：往下是底板、往上是连续窗户
            y0 = 4.0f / 16f;
            y1 = 1.0f;
        } else if (top) {
            // 顶层：往上是上盖
            y0 = 0.0f;
            y1 = 12.0f / 16f;
        } else {
            y0 = 0.0f;
            y1 = 1.0f;
        }
        float inset = 0.02f / 16f;
        return new float[]{
                1.01f / 16f, y0 + inset, 1.01f / 16f,
                14.99f / 16f, y1 - inset, 14.99f / 16f
        };
    }

    /**
     * 本格是否仍属于某根<b>激活中</b>的液化精馏柱。
     *
     * <p>判定来源是 controller BE 上随同步包下发的 {@link LiquefierData}（客户端也有），
     * 而不是本格 BE 自己的 {SynthesisGasTank/SynthesisLiquidTank} 字段 —— 后者只是"曾经装过什么"，
     * 拆/停用后要靠服务端补发包才会清，包没到就会残留。以 controller 数据为准可以从根上
     * 保证「柱已经没了 → 客户端一个字都不画」。</p>
     *
     * @return 激活中的精馏柱数据；本格不属于它 / controller 不在客户端 / 已停用 → {@code null}
     */
    @Nullable
    private static LiquefierData activeLiquefierData(FluidTankBlockEntity be) {
        FluidTankBlockEntity controller = be.getControllerBE();
        if (controller == null || controller.isRemoved()) return null;
        if (!(controller instanceof LiquefierDataHolder holder)) return null;
        LiquefierData data = holder.synthesis$getLiquefierData();
        if (data == null || !data.isActive()) return null;
        if (!data.isPartOfStructure(be)) return null;
        return data;
    }

    /** 从结构任意一格解析 controller 上已激活的工业反应釜数据；未激活返回 {@code null}。 */
    private static ReactorData activeReactorData(FluidTankBlockEntity be) {
        FluidTankBlockEntity controller = be.getControllerBE();
        if (controller == null) controller = be;
        if (controller.isRemoved()) return null;
        if (!(controller instanceof ReactorDataHolder holder)) return null;
        ReactorData data = holder.synthesis$getReactorData();
        return data != null && data.isActive() ? data : null;
    }

    /**
     * 整座储罐结构里任意一格都算：拿 controller 上的 {@link ReactorData}，
     * 激活状态由同步包下发到客户端（{@code FluidTankBlockEntityMixin#read} 的 clientPacket 分支），
     * 所以客户端渲染端能直接判断。
     */
    private static boolean isActiveIndustrialReactor(FluidTankBlockEntity be) {
        return activeReactorData(be) != null;
    }

    /**
     * 把 Create 储罐的 {@code bottom/top/shape} 镜像到 {@code synthesis:reactor_tank} 的同名属性上
     * —— 该方块的 blockstate 已指向本模组新增的银灰外壳模型（见 {@code blockstates/reactor_tank.json}）。
     */
    private static BlockState shellStateFor(BlockState tank) {
        if (!(tank.getBlock() instanceof FluidTankBlock)) return null;
        if (!(tank.hasProperty(FluidTankBlock.BOTTOM)
                && tank.hasProperty(FluidTankBlock.TOP)
                && tank.hasProperty(FluidTankBlock.SHAPE))) {
            return null;
        }
        return SynthesisBlocks.REACTOR_TANK.get().defaultBlockState()
                .setValue(SynthesisTankBlock.BOTTOM, tank.getValue(FluidTankBlock.BOTTOM))
                .setValue(SynthesisTankBlock.TOP, tank.getValue(FluidTankBlock.TOP))
                .setValue(SynthesisTankBlock.SHAPE, tank.getValue(FluidTankBlock.SHAPE));
    }
}
