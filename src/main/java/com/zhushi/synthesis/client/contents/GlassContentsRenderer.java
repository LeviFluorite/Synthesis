package com.zhushi.synthesis.client.contents;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zhushi.synthesis.client.FluidRenderUtil;
import com.zhushi.synthesis.util.SubstanceDensity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 通用「玻璃容器 / 观察窗内容物」渲染工具（#21，密度扩展 #22）。
 *
 * <h2>能画什么</h2>
 * <ul>
 *   <li><b>流体分层</b>：一个内腔里可以同时有多层流体。排序规则严格按需求：
 *       <b>液体总在气体之下</b>；液体内部按密度<b>重的在下</b>；气体内部按密度
 *       <b>密度大的靠下、密度小的靠上</b>。
 *       <b>（#22）密度取法</b>：优先用物质表（{@code data/synthesis/substance/*.json} 的
 *       {@code density}，g/cm³，见 {@link SubstanceDensity}），查不到才退回
 *       {@link net.neoforged.neoforge.fluids.FluidType#getDensity()}（kg/m³）或安全兜底。
 *       「是气是液」仍按全工程统一口径 {@code FluidType.density < 0} 判——物质表里气体填的是
 *       真实气态密度（正数，如氯甲烷 0.0021），<b>不会</b>把气体误判成液体。</li>
 *   <li><b>高度分配</b>：每层高度 = {@code fraction × 内腔高度}，{@code fraction} 由调用方按
 *       {@code mB / 容量} 算好传进来（{@link #layer(FluidStack, int, int)} 代劳）。
 *       若所有层加起来超过 1（例如液化塔里同一格气罐、液罐各自满载），按比例整体压缩到 1，
 *       保证流体永远不会溢出到方块外。</li>
 *   <li><b>固体物品</b>：以缩小模型摆在内腔里（3×3 网格排列、最多 9 个），
 *       <b>（#22）按密度决定浮沉</b>：物品密度 &lt; 所在液体密度 → 浮在液面；≥ → 沉到底部；
 *       <b>未知密度默认沉底</b>。物品密度来自物质表按 {@code item} 反查
 *       （{@link SubstanceDensity#densityOfItem}），液体密度来自液体分层剖面
 *       {@link LiquidProfile}（与流体渲染同一套高度分配）。
 *       方块物品显示成小方块、普通物品显示成小卡面（{@link ItemDisplayContext#NONE}，
 *       即不套用任何物品模型 display 变换，尺寸完全由这里控制）。</li>
 * </ul>
 *
 * <h2>几何约定</h2>
 * <p>所有坐标都是<b>方块局部坐标</b>（0..1，BER 的 PoseStack 原点已经在方块角上）。
 * 调用方给内腔 AABB（x0/y0/z0 为最小角、x1/y1/z1 为最大角），流体从 y0 往上堆。</p>
 *
 * <h2>绘制顺序 / 深度</h2>
 * <p>先用物品自己的 RenderType 画固体，再用 {@link RenderType#translucent()} 画流体：
 * 流体面会写深度，因此「固体被不透明液体挡住」是正常物理表现（液面下降后自然露出来）。
 * 同一叠流体的相邻层之间不画封口面（只画最底层的底面和最顶层的顶面），避免共面 z-fighting。</p>
 *
 * <h2>性能约束（#26 渲染/显存审计）</h2>
 * <ul>
 *   <li><b>渲染层</b>：世界内流体统一用 {@link FluidRenderUtil#WORLD_FLUID_RENDER_TYPE} 静态常量，
 *       本类不做任何 {@code RenderType} / {@code VertexFormat} / {@code BufferBuilder} 的新建；</li>
 *   <li><b>数量硬上限</b>：单次渲染最多 {@value #MAX_FLUID_LAYERS} 层流体、{@value #MAX_SOLIDS} 个固体，
 *       超出按体积合并 / 截断（见各常量注释）；</li>
 *   <li><b>零分配热路径</b>：tint 拆包用 {@link #TINT_SCRATCH} 复用数组，不每层 new float[4]；</li>
 *   <li><b>不该缓存的东西</b>：流体贴图 / tint 依赖 FluidStack（药水色在栈上），这里每帧按栈查询，
 *       不做跨帧缓存（缓存的正确性风险远大于这点查询开销）。</li>
 * </ul>
 *
 * <p>本类只做绘制，不做任何状态判断：调用方负责「没有内容就直接 return」的性能优化。</p>
 */
public final class GlassContentsRenderer {

    private GlassContentsRenderer() {
    }

    /** 低于这个比例的层视为「空」，跳过（避免 0 高度面片产生 NaN 法线 / 无意义顶点）。 */
    private static final float MIN_FRACTION = 1.0e-4f;

    /**
     * 单次 {@code renderFluidLayers} 最多绘制的流体层数（<b>硬上限</b>）。
     *
     * <p>每层 = 6 个面 = 24 个顶点。正常机器最多 4 个罐（工业反应釜 2 进 2 出，按密度分层后
     * 液体 + 气体合计 ≤ 4 层；精馏柱每格 1 液 + 1 气 = 2 层），所以这个上限对现有内容
     * <b>永不触发</b>。它的作用是防止未来出现「一个内腔挂几十个罐」时无限制提交半透明几何
     * （Iris 下每层都要做混合 + 排序，顶点/带宽会线性涨）。</p>
     *
     * <p>超出时保留体积最大的前 {@code N-1} 层，把被裁掉各层的体积<b>合并进第 N 层</b>
     * （只借用第 N 层的流体贴图），因此总液面高度、压缩系数都不变，只是被合并那几层看不出
     * 各自的颜色 —— 属于极端情况下「按比例合并」的近似，正常机器不会看到。</p>
     */
    private static final int MAX_FLUID_LAYERS = 8;

    /** 内腔里最多同时展示的固体物品数量（3×3 网格；硬上限，超出直接截断）。 */
    private static final int MAX_SOLIDS = 9;

    /** 渲染线程复用的 tint 拆包数组（{@link FluidRenderUtil#unpackTint} 写入，避免每层每帧 new float[4]）。 */
    private static final float[] TINT_SCRATCH = new float[4];

    /**
     * 一层流体。
     *
     * @param stack    流体栈（只读，渲染不修改）
     * @param fraction 占内腔高度的比例（0..1）。1 = 这一层独自填满整个内腔高度
     */
    public record FluidLayer(FluidStack stack, float fraction) {
    }

    // ==================== 数据构造 ====================

    /**
     * 由「流体栈 + 当前量 + 该罐容量」构造一层；空栈 / 量为 0 / 容量非法时返回 {@code null}。
     *
     * @param amount   当前流体量（mB）
     * @param capacity 该罐容量（mB），&lt;= 0 时返回 {@code null}
     */
    @Nullable
    public static FluidLayer layer(FluidStack stack, int amount, int capacity) {
        if (stack == null || stack.isEmpty() || amount <= 0 || capacity <= 0) {
            return null;
        }
        float fraction = (float) amount / (float) capacity;
        if (fraction <= MIN_FRACTION) {
            return null;
        }
        return new FluidLayer(stack, Math.min(1f, fraction));
    }

    /**
     * 把 {@link net.neoforged.neoforge.fluids.capability.IFluidHandler} 的若干槽位转成层列表
     * （常用便捷方法；空槽自动跳过，容量用 handler 自己报的值）。
     */
    public static List<FluidLayer> layersOf(net.neoforged.neoforge.fluids.capability.IFluidHandler handler) {
        if (handler == null) {
            return List.of();
        }
        int tanks = handler.getTanks();
        List<FluidLayer> layers = new ArrayList<>(Math.max(0, tanks));
        for (int i = 0; i < tanks; i++) {
            FluidStack stack = handler.getFluidInTank(i);
            FluidLayer layer = layer(stack, stack.getAmount(), handler.getTankCapacity(i));
            if (layer != null) {
                layers.add(layer);
            }
        }
        return layers;
    }

    /**
     * 同上，但每层的分母统一换成 {@code sharedCapacity} —— 用于「多个罐共享同一块物理内腔」的
     * 结构（实验室反应釜 / 工业反应釜的 2 进 2 出罐）：总容量 = 各罐容量之和，流体按各自
     * 体积占比分配高度，四罐全满时正好填满内腔。
     */
    public static List<FluidLayer> layersOf(net.neoforged.neoforge.fluids.capability.IFluidHandler handler,
                                            int sharedCapacity) {
        if (handler == null || sharedCapacity <= 0) {
            return List.of();
        }
        int tanks = handler.getTanks();
        List<FluidLayer> layers = new ArrayList<>(Math.max(0, tanks));
        for (int i = 0; i < tanks; i++) {
            FluidStack stack = handler.getFluidInTank(i);
            FluidLayer layer = layer(stack, stack.getAmount(), sharedCapacity);
            if (layer != null) {
                layers.add(layer);
            }
        }
        return layers;
    }

    // ==================== 液体剖面（固体浮沉判定用， #22） ====================

    /**
     * 一层液体在内腔里的竖直区间（方块局部坐标）+ 该层密度（g/cm³）。
     *
     * <p>{@code bottomY}..{@code topY} 与 {@link #renderFluidLayers} 实际画出来的层完全一致。</p>
     */
    public record LiquidSlice(float bottomY, float topY, double density) {
    }

    /**
     * 液体组的分层剖面（方块局部坐标，自下而上），供固体浮沉判定使用。
     *
     * <p><b>只含液体</b>：气体不参与固体浮沉（气体层永远画在液体之上，物品不会「浮进」气体里）。</p>
     *
     * <p><b>多层液体口径（#22 定稿）</b>：固体从液面往下逐层比较，停在第一个<b>比它重</b>的
     * 液体层的上表面；比所有液体都重则沉到液体最底层底面。单种液体时自然退化成
     * 「比液体轻 → 浮在液面，比液体重 → 沉底」。与「用最上层液体」的口径相比，
     * 这种做法在「水（上）／三氯甲烷（下）」这类分层里更贴近真实（密度 1.2 的固体会停在
     * 水/三氯甲烷界面，而不是直接到底或浮在水面），且单层时两种口径结果相同。</p>
     */
    public record LiquidProfile(float liquidBottom, float liquidTop, List<LiquidSlice> slices) {

        public LiquidProfile {
            slices = List.copyOf(slices);
        }

        /** 没有液体时也返回有效对象，但 {@link #slices()} 为空 → 固体一律沉底。 */
        public boolean isEmpty() {
            return slices.isEmpty();
        }

        /**
         * 该密度的固体最终停靠的「液面」y（物品<b>重心</b>所在高度）。
         *
         * @param density 固体密度（g/cm³，必须 {@code > 0}；未知密度不要调用本方法）
         */
        public float restingYFor(double density) {
            // 从最上层往下找第一个「比固体重」的液层，停在它的上表面
            for (int i = slices.size() - 1; i >= 0; i--) {
                LiquidSlice slice = slices.get(i);
                if (SubstanceDensity.floatsIn(density, slice.density())) {
                    return slice.topY();
                }
            }
            // 比所有液体都重 → 沉到液体最底层底面（没有液体时用内腔底兜底）
            return slices.isEmpty() ? liquidBottom : slices.get(0).bottomY();
        }
    }

    /**
     * 计算液体组的分层剖面 —— <b>与 {@link #renderFluidLayers} 完全同一套高度分配</b>
     * （同样的压缩系数 {@code scale}、同样的排序），保证「浮在液面」的物品正好贴在
     * 实际渲染出来的液面上，而不是差一截。
     *
     * @param fluids 调用方给的流体层（顺序无所谓，本方法自己按密度排；空 / null 也安全）
     */
    public static LiquidProfile liquidProfile(float y0, float y1, @Nullable List<FluidLayer> fluids) {
        Partition partition = partition(fluids);
        float height = y1 - y0;
        float liquidTop = y0 + partition.liquidTotal() * partition.scale() * height;
        List<LiquidSlice> slices = new ArrayList<>(partition.liquids().size());
        float cursor = y0;
        for (FluidLayer layer : partition.liquids()) {
            float top = Math.min(liquidTop, cursor + layer.fraction() * partition.scale() * height);
            if (top > cursor + MIN_FRACTION) {
                slices.add(new LiquidSlice(cursor, top, SubstanceDensity.densityOfFluid(layer.stack())));
            }
            cursor = top;
        }
        return new LiquidProfile(y0, liquidTop, slices);
    }

    /**
     * 把调用方给的层分成「液体 / 气体」两组并排好序，同时算出压缩系数 ——
     * {@link #renderFluidLayers} 与 {@link #liquidProfile} 共用，保证几何口径一致。
     */
    private static Partition partition(@Nullable List<FluidLayer> fluids) {
        if (fluids == null || fluids.isEmpty()) {
            return new Partition(List.of(), List.of(), 0f, 0f, 1f);
        }
        List<FluidLayer> liquids = new ArrayList<>(fluids.size());
        List<FluidLayer> gases = new ArrayList<>(fluids.size());
        float liquidTotal = 0f;
        float gasTotal = 0f;
        for (FluidLayer layer : fluids) {
            if (layer == null || layer.stack() == null || layer.stack().isEmpty()
                    || layer.fraction() <= MIN_FRACTION) {
                continue;
            }
            // 气/液判定用全工程统一口径（FluidType.density < 0），与物质表里填的正数气态密度无关
            if (SubstanceDensity.isGas(layer.stack().getFluid())) {
                gases.add(layer);
                gasTotal += layer.fraction();
            } else {
                liquids.add(layer);
                liquidTotal += layer.fraction();
            }
        }
        liquids.sort(LAYER_ORDER);
        gases.sort(LAYER_ORDER);
        // ★ 硬上限：单次渲染最多 MAX_FLUID_LAYERS 层流体（液体优先占预算，剩下的给气体）。
        //   只在理论上的「超大混罐」触发；合并后各组 fraction 之和不变，故总高度/压缩系数不变。
        liquids = capLayers(liquids, MAX_FLUID_LAYERS);
        gases = capLayers(gases, Math.max(0, MAX_FLUID_LAYERS - liquids.size()));
        float scale = (liquidTotal + gasTotal) > 1f ? 1f / (liquidTotal + gasTotal) : 1f;
        return new Partition(liquids, gases, liquidTotal, gasTotal, scale);
    }

    /**
     * 把已排序的层列表压到 {@code budget} 层以内（{@link #MAX_FLUID_LAYERS} 的落地实现）。
     *
     * <p>保留前 {@code budget-1} 层，最后第 {@code budget} 层吃掉被裁掉所有层的体积之和
     * （{@code fraction} 相加）—— 这样总高度不变，液面位置与 {@link #liquidProfile} 仍一致。</p>
     */
    private static List<FluidLayer> capLayers(List<FluidLayer> sorted, int budget) {
        if (budget <= 0) {
            return List.of();
        }
        if (sorted.size() <= budget) {
            return sorted;
        }
        List<FluidLayer> capped = new ArrayList<>(budget);
        capped.addAll(sorted.subList(0, budget - 1));
        float rest = 0f;
        for (int i = budget - 1; i < sorted.size(); i++) {
            rest += sorted.get(i).fraction();
        }
        capped.add(new FluidLayer(sorted.get(budget - 1).stack(), rest));
        return capped;
    }

    /** 分层结果：两组层（已排序：重→轻）+ 各自体积占比 + 溢出压缩系数。 */
    private record Partition(List<FluidLayer> liquids, List<FluidLayer> gases,
                             float liquidTotal, float gasTotal, float scale) {

        boolean isEmpty() {
            return liquids.isEmpty() && gases.isEmpty();
        }
    }

    // ==================== 总入口 ====================

    /** 同时画固体 + 流体分层（先固体、后流体；两者共用同一个内腔 AABB）。 */
    public static void render(PoseStack pose, MultiBufferSource buffer, int packedLight, int packedOverlay,
                              @Nullable Level level,
                              float x0, float y0, float z0, float x1, float y1, float z1,
                              List<FluidLayer> fluids, List<ItemStack> solids) {
        // 固体浮沉要用液体剖面；这里内腔 AABB 与流体盒是同一个，直接算
        LiquidProfile profile = liquidProfile(y0, y1, fluids);
        renderSolids(pose, buffer, packedLight, packedOverlay, level, x0, y0, z0, x1, y1, z1, solids, profile);
        renderFluidLayers(pose, buffer, packedLight, x0, y0, z0, x1, y1, z1, fluids);
    }

    // ==================== 流体分层 ====================

    /**
     * 画流体分层。
     *
     * <p><b>堆叠规则（#21 的验收核心）</b>：</p>
     * <ul>
     *   <li><b>液体</b>从内腔<b>底部</b>（{@code y0}）往上堆，组内密度大的在下面；</li>
     *   <li><b>气体</b>从内腔<b>顶部</b>（{@code y1}）往下堆，组内密度大的在下面（也就是轻的浮在最高处）；</li>
     *   <li>两组各自按体积占比分配高度；如果两组加起来超过内腔高度（例如液化塔同一格气罐 +
     *       液罐都接近满），按比例整体压缩到 1，保证液体永远在气体之下、不会溢出方块。</li>
     * </ul>
     * <p>「气体锚在顶部」是为了满足「轻的气浮在上」：容器里只有气体时也能看出它浮在顶部，
     * 而不是像液体一样沉在底部。</p>
     *
     * <p><b>（#22）密度来源</b>：液体按物质表 / FluidType 换算的真实密度（g/cm³）排；
     * 气体优先用物质表里的气态密度，没有则把 FluidType 的负数量级归一（见
     * {@link SubstanceDensity#orderingDensityOfGas}）。分层几何由 {@link #partition} 统一计算，
     * {@link #liquidProfile} 与这里共用同一套结果，所以「浮在液面」的物品不会对不上液面。</p>
     *
     * @param fluids 调用方给的流体层（顺序无所谓，本方法自己按密度排）
     */
    public static void renderFluidLayers(PoseStack pose, MultiBufferSource buffer, int packedLight,
                                         float x0, float y0, float z0, float x1, float y1, float z1,
                                         List<FluidLayer> fluids) {
        if (fluids == null || fluids.isEmpty()) {
            return;
        }
        float height = y1 - y0;
        if (height <= MIN_FRACTION || x1 - x0 <= MIN_FRACTION || z1 - z0 <= MIN_FRACTION) {
            return;
        }

        // 过滤空层、拆成「液体 / 气体」两组并按密度排好（与 liquidProfile 同一套逻辑）
        Partition partition = partition(fluids);
        if (partition.isEmpty()) {
            return;
        }
        List<FluidLayer> liquids = partition.liquids();
        List<FluidLayer> gases = partition.gases();
        float scale = partition.scale();

        // 两组加起来超过内腔时按比例压缩（保持两组的相对体积）
        float liquidHeight = partition.liquidTotal() * scale * height;
        float gasHeight = partition.gasTotal() * scale * height;

        float liquidTop = y0 + liquidHeight;
        float gasBottom = y1 - gasHeight;
        // 两组之间是否有空隙：有缝隙时两组的水平封口面都要画；正好接上时不画（避免共面 z-fighting）
        boolean gap = gasBottom > liquidTop + 0.001f;

        // 世界内流体统一走 FluidRenderUtil 的共享半透明 RenderType 常量：
        // 绝不在 render 里 RenderType.create / 新建 RenderType（Iris 下每个 RenderType 对应一套
        // shader program / 缓冲状态，每帧新建会持续泄漏 GPU 资源；常量本身只是 static 单例）。
        VertexConsumer consumer = buffer.getBuffer(FluidRenderUtil.WORLD_FLUID_RENDER_TYPE);
        Matrix4f mat = pose.last().pose();

        // ① 液体：从底往上
        float cursor = y0;
        for (int i = 0; i < liquids.size(); i++) {
            FluidLayer layer = liquids.get(i);
            float top = Math.min(liquidTop, cursor + layer.fraction() * scale * height);
            if (top > cursor + MIN_FRACTION) {
                drawFluidSlice(consumer, mat, x0, cursor, z0, x1, top, z1, layer.stack(),
                        packedLight, i == liquids.size() - 1 && (gap || gases.isEmpty()), i == 0);
            }
            cursor = top;
        }

        // ② 气体：从顶往下（gasBottom 起往上画，最上面一层是密度最小的）
        cursor = gasBottom;
        for (int i = 0; i < gases.size(); i++) {
            FluidLayer layer = gases.get(i);
            float top = Math.min(y1, cursor + layer.fraction() * scale * height);
            if (top > cursor + MIN_FRACTION) {
                drawFluidSlice(consumer, mat, x0, cursor, z0, x1, top, z1, layer.stack(),
                        packedLight, i == gases.size() - 1, i == 0 && (gap || liquids.isEmpty()));
            }
            cursor = top;
        }
    }

    /** 取贴图 + tint 后画一层（贴图缺失时静默跳过，不让渲染崩）。 */
    private static void drawFluidSlice(VertexConsumer consumer, Matrix4f mat,
                                       float x0, float yBottom, float z0, float x1, float yTop, float z1,
                                       FluidStack stack, int light, boolean drawTop, boolean drawBottom) {
        TextureAtlasSprite sprite = FluidRenderUtil.stillSprite(stack);
        if (sprite == null) {
            return;
        }
        // 复用静态数组拆 tint，避免每层每帧 new float[4]（渲染热路径，见 TINT_SCRATCH）
        FluidRenderUtil.unpackTint(FluidRenderUtil.tintColor(stack), 0.8f, TINT_SCRATCH);
        drawLayerBox(consumer, mat, x0, yBottom, z0, x1, yTop, z1, sprite,
                TINT_SCRATCH[0], TINT_SCRATCH[1], TINT_SCRATCH[2], TINT_SCRATCH[3], light,
                drawTop, drawBottom);
    }

    /**
     * 层排序：液体（在下面）在前，气体（在上面）在后；组内按密度降序 —— 密度大的先被画在下面。
     *
     * <p>（#22）组内密度的取法：液体用 {@link SubstanceDensity#densityOfFluid(Fluid)}（g/cm³，物质表优先），
     * 气体用 {@link SubstanceDensity#orderingDensityOfGas(Fluid)}（气态密度 / 归一量级）。
     * 「是气是液」仍按 {@code FluidType.density < 0} 判，不受物质表里气体填正数密度影响。</p>
     */
    private static final Comparator<FluidLayer> LAYER_ORDER = (a, b) -> {
        boolean gasA = SubstanceDensity.isGas(a.stack().getFluid());
        boolean gasB = SubstanceDensity.isGas(b.stack().getFluid());
        if (gasA != gasB) {
            // 液体在下（gas=false 排前），气体在上
            return gasA ? 1 : -1;
        }
        // 两组内部：密度大的靠下
        return Double.compare(orderingDensity(b.stack(), gasB), orderingDensity(a.stack(), gasA));
    };

    /** 组内排序用的密度（g/cm³ 口径）：液体用真实密度，气体用归一后的气态密度。 */
    private static double orderingDensity(FluidStack stack, boolean gas) {
        return gas
                ? SubstanceDensity.orderingDensityOfGas(stack.getFluid())
                : SubstanceDensity.densityOfFluid(stack.getFluid());
    }

    /**
     * 画一层流体长方体（4 个侧面 + 可选顶面 / 底面）。
     * 顶点顺序与 {@link FluidRenderUtil#drawFluidBox} 完全一致，只是把顶/底面做成可选项，
     * 免得相邻层共面闪烁。
     */
    private static void drawLayerBox(VertexConsumer c, Matrix4f mat,
                                     float x0, float yBottom, float z0, float x1, float yTop, float z1,
                                     TextureAtlasSprite sprite,
                                     float r, float g, float b, float a, int light,
                                     boolean drawTop, boolean drawBottom) {
        if (sprite == null || yTop <= yBottom + MIN_FRACTION) {
            return;
        }
        float u0 = sprite.getU0(), u1 = sprite.getU1();
        float v0 = sprite.getV0(), v1 = sprite.getV1();
        int lu = light & 0xFFFF;
        int lv = (light >>> 16) & 0xFFFF;

        if (drawTop) {
            // 顶面（液面）
            FluidRenderUtil.quad(c, mat, x0, yTop, z0, u0, v0, x0, yTop, z1, u0, v1,
                    x1, yTop, z1, u1, v1, x1, yTop, z0, u1, v0, r, g, b, a, lu, lv, 0, 1, 0);
        }
        if (drawBottom) {
            // 底面
            FluidRenderUtil.quad(c, mat, x0, yBottom, z1, u0, v0, x0, yBottom, z0, u0, v1,
                    x1, yBottom, z0, u1, v1, x1, yBottom, z1, u1, v0, r, g, b, a, lu, lv, 0, -1, 0);
        }
        // 北（−Z）——UV 必须与 FluidRenderUtil#drawFluidBox 完全一致：
        // 每个侧面都是 (u0,v1) (u0,v0) (u1,v0) (u1,v1)，四个顶点各用不同 v。
        // 旧代码把侧面的 v 传成 (v1,v1,v1,v0)/(v0,v0,v0,v1)，UV 退化 → 液体侧面被拉成斜三角/条纹
        FluidRenderUtil.quad(c, mat, x0, yBottom, z0, u0, v1, x0, yTop, z0, u0, v0,
                x1, yTop, z0, u1, v0, x1, yBottom, z0, u1, v1, r, g, b, a, lu, lv, 0, 0, -1);
        // 南（+Z）
        FluidRenderUtil.quad(c, mat, x1, yBottom, z1, u0, v1, x1, yTop, z1, u0, v0,
                x0, yTop, z1, u1, v0, x0, yBottom, z1, u1, v1, r, g, b, a, lu, lv, 0, 0, 1);
        // 东（+X）
        FluidRenderUtil.quad(c, mat, x1, yBottom, z0, u0, v1, x1, yTop, z0, u0, v0,
                x1, yTop, z1, u1, v0, x1, yBottom, z1, u1, v1, r, g, b, a, lu, lv, 1, 0, 0);
        // 西（−X）
        FluidRenderUtil.quad(c, mat, x0, yBottom, z1, u0, v1, x0, yTop, z1, u0, v0,
                x0, yTop, z0, u1, v0, x0, yBottom, z0, u1, v1, r, g, b, a, lu, lv, -1, 0, 0);
    }

    // ==================== 固体物品 ====================

    /**
     * 旧签名（#21）：不带液体信息 → 全部沉底。
     *
     * <p>保留它是为了让「拿不到液体数据」的调用方行为不变（未知环境 = 保守沉底）；
     * 能拿到液体的调用方请用 {@link #renderSolids(PoseStack, MultiBufferSource, int, int, Level,
     * float, float, float, float, float, float, List, LiquidProfile)} 以获得 #22 的浮沉效果。</p>
     */
    public static void renderSolids(PoseStack pose, MultiBufferSource buffer, int packedLight, int packedOverlay,
                                    @Nullable Level level,
                                    float x0, float y0, float z0, float x1, float y1, float z1,
                                    List<ItemStack> solids) {
        renderSolids(pose, buffer, packedLight, packedOverlay, level, x0, y0, z0, x1, y1, z1, solids, null);
    }

    /**
     * 把固体物品以缩小模型摆在内腔里（最多 3×3 网格），<b>（#22）按密度决定浮沉</b>。
     *
     * <ul>
     *   <li><b>物品密度</b>：{@link SubstanceDensity#densityOfItem(ItemStack)}（物质表按 {@code item}
     *       反查，g/cm³）。<b>未知密度（0）→ 沉底</b>。</li>
     *   <li><b>液体密度</b>：来自 {@code liquidProfile}（只含液体层；气体不参与固体浮沉）。</li>
     *   <li><b>判定</b>：从液面往下逐层比较，停在第一个比自己重的液体层<b>上表面</b>
     *       （物品一半浸在下层液体里、一半露出来，读起来就是「浮在界面 / 液面」）；
     *       比所有液体都重 → 沉到内腔底部。单种液体时就是「比液体轻 → 浮在液面，重 → 沉底」。
     *       多层液体口径的取舍见 {@link LiquidProfile} 的注释。</li>
     * </ul>
     *
     * <p>物品用 {@link ItemDisplayContext#NONE} 渲染 —— 该上下文不套用物品模型自带的
     * display 变换，模型空间就是 0..1 的立方体（方块）或 0..1 的卡面（普通物品），
     * 最终尺寸完全由这里给的 {@code scale} 决定，便于精确放进内腔。</p>
     *
     * @param liquidProfile 液体分层剖面（方块局部坐标，应由 {@link #liquidProfile} 用<b>流体盒</b>算）；
     *                      {@code null} / 空 → 全部沉底（旧行为）。剖面的 y 会被夹进本方法的物品盒
     *                      {@code [y0, y1]}，因此物品盒比流体盒矮的容器（如圆底烧瓶）也不会把物品画出方块。
     */
    public static void renderSolids(PoseStack pose, MultiBufferSource buffer, int packedLight, int packedOverlay,
                                    @Nullable Level level,
                                    float x0, float y0, float z0, float x1, float y1, float z1,
                                    List<ItemStack> solids, @Nullable LiquidProfile liquidProfile) {
        if (solids == null || solids.isEmpty()) {
            return;
        }
        List<ItemStack> visible = new ArrayList<>(Math.min(solids.size(), MAX_SOLIDS));
        for (ItemStack stack : solids) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            visible.add(stack);
            if (visible.size() >= MAX_SOLIDS) {
                break;
            }
        }
        if (visible.isEmpty()) {
            return;
        }

        float spanX = x1 - x0;
        float spanZ = z1 - z0;
        if (spanX <= MIN_FRACTION || spanZ <= MIN_FRACTION) {
            return;
        }

        int count = visible.size();
        int cols = Math.min(count, 3);
        int rows = (count + cols - 1) / cols;
        float cellX = spanX / cols;
        float cellZ = spanZ / rows;
        float size = Math.min(0.22f, Math.min(cellX, cellZ) * 0.8f);
        if (size <= 1e-3f) {
            return;
        }
        // 物品盒底/顶的合法范围：底面抬 0.002 与内腔底脱开、防止共面闪烁；顶面不超出内腔
        float minBottomY = y0 + 0.002f;
        float maxBottomY = Math.max(minBottomY, y1 - size);

        var itemRenderer = Minecraft.getInstance().getItemRenderer();
        for (int i = 0; i < count; i++) {
            int col = i % cols;
            int row = i / cols;
            float centerX = x0 + cellX * (col + 0.5f);
            float centerZ = z0 + cellZ * (row + 0.5f);
            float bottomY = restingBottomY(visible.get(i), liquidProfile, size, minBottomY, maxBottomY);
            pose.pushPose();
            pose.translate(centerX - size * 0.5f, bottomY, centerZ - size * 0.5f);
            pose.scale(size, size, size);
            itemRenderer.renderStatic(visible.get(i), ItemDisplayContext.NONE,
                    packedLight, packedOverlay, pose, buffer, level, i);
            pose.popPose();
        }
    }

    /**
     * 单个物品的落位 y（物品盒底面）—— #22 浮沉规则的核心。
     *
     * <p>流程：取物品密度（未知 → {@code minBottomY} 沉底）→ 用 {@link LiquidProfile#restingYFor}
     * 找到它被哪层液体托住 → 物品<b>一半</b>浸在下面那层里（{@code 停靠 y − size/2}），
     * 最后夹进 {@code [minBottomY, maxBottomY]}，保证不超出内腔。</p>
     */
    private static float restingBottomY(ItemStack stack, @Nullable LiquidProfile liquidProfile,
                                        float size, float minBottomY, float maxBottomY) {
        double density = SubstanceDensity.densityOfItem(stack);
        if (liquidProfile == null || liquidProfile.isEmpty() || !(density > 0.0)) {
            // 未知密度 / 没有液体 → 沉底（保守口径）
            return minBottomY;
        }
        float restingY = liquidProfile.restingYFor(density);
        float bottomY = restingY - size * 0.5f;
        // 剖面是「流体盒」坐标，物品盒可能更矮：夹到物品盒范围内（液面很高的容器里物品就停在物品盒顶部）
        return Math.max(minBottomY, Math.min(maxBottomY, bottomY));
    }
}
