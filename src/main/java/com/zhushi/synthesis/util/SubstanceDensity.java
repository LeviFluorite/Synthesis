package com.zhushi.synthesis.util;

import com.zhushi.synthesis.content.detection.Substance;
import com.zhushi.synthesis.content.detection.SynthesisSubstances;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 物质密度查询 —— 「密度」这件事的<b>唯一口径</b>（#22）。
 *
 * <p><b>单位统一 {@code g/cm³}</b>（= kg/L）。数据来源两层：</p>
 * <ol>
 *   <li><b>物质表</b>：{@code data/synthesis/substance/*.json} 的 {@code density} 字段
 *       （常温真实值；见 {@link Substance#density()}）。值得优先使用——它按「物质」而不是
 *       「流体」给密度，同一物质的气 / 液两态不会互相污染。</li>
 *   <li><b>兜底</b>：物质表查不到时，液体退回 {@link net.neoforged.neoforge.fluids.FluidType#getDensity()}
 *       （kg/m³，除以 1000 换算）；再不可信就按水 {@link #FALLBACK_DENSITY} 处理。</li>
 * </ol>
 *
 * <p><b>本模组的气体约定</b>（全工程统一，见 {@link FluidEquivalence#isGaseous}）：
 * {@code FluidType.density < 0} 即气体，其数值是「相对量级」而<b>不是</b> kg/m³ ——
 * 约定区间约 {@code -200（相对最轻）~ -50（相对最重）}，也就是说<b>越负越轻</b>。
 * 所以气体分层排序不能直接拿绝对值比大小（那会让 N₂/H₂ 这种最常见的合成气组合上下颠倒），
 * 必须走 {@link #orderingDensityOfGas(Fluid)}：它把这个约定区间<b>线性映射</b>到真实气体密度区间
 * （{@link #GAS_UNKNOWN_MIN} ~ {@link #GAS_UNKNOWN_MAX} g/cm³），于是
 * <ol>
 *   <li>没有 substance 数据的气体之间，相对顺序与 #21 完全一致（不变）；</li>
 *   <li>有物质表密度的气体（目前是氯甲烷 0.0021）能和它们放在同一标尺上比较。</li>
 * </ol></p>
 *
 * <p><b>浮沉判定口径</b>：固体密度 {@code <} 所在液体密度 → 浮；{@code >=} → 沉。
 * <b>未知密度（0）一律当沉底</b>，不参与比较。气体不参与固体浮沉（只与气体分层有关）。</p>
 *
 * <p>本类无客户端 / JEI 依赖，服务端（机器逻辑）与客户端（渲染、tooltip）共用。</p>
 */
public final class SubstanceDensity {

    /** 未知流体的兜底密度：按水 1.0 g/cm³（密度量级最稳的「中性」值）。 */
    public static final double FALLBACK_DENSITY = 1.0;

    /** 未知物品密度（{@code 0} = 未知，调用方按「沉底」处理）。 */
    public static final double UNKNOWN = 0.0;

    /**
     * 本模组气体 {@code FluidType.density} 的约定区间：<b>-200 = 相对最轻，-50 = 相对最重</b>。
     *
     * <p>见 {@code SynthesisFluids}：本模组所有气态流体都写成负数，绝对值越大表示越轻。
     * 这个约定只在气体内部有意义，不能和液体的 kg/m³ 混用。</p>
     */
    private static final int GAS_TYPE_LIGHTEST = -200;
    private static final int GAS_TYPE_HEAVIEST = -50;

    /**
     * 没有物质表数据的气体 → 真实气体密度区间的映射下限 / 上限（g/cm³）。
     *
     * <p>把 {@code [-200, -50]} 线性映射到 {@code [0.0005, 0.0025]}：真实气体密度大体在
     * 0.0005（接近氮/氧/空气）~ 0.0025（重气）之间，这样映射后的值与物质表里的气态密度
     * （如氯甲烷 0.0021）可以直接比大小，且<b>不改变</b>原有气体之间的相对顺序。</p>
     */
    public static final double GAS_UNKNOWN_MIN = 0.0005;
    public static final double GAS_UNKNOWN_MAX = 0.0025;

    /** 换算后低于此值的液体密度视为不可信（最小的液化气约 0.07）。 */
    private static final double MIN_PLAUSIBLE_LIQUID = 0.02;
    /** 换算后高于此值的液体密度视为不可信（最重的「液体」沥青 1.5 / 汞 13.6）。 */
    private static final double MAX_PLAUSIBLE_LIQUID = 30.0;

    private SubstanceDensity() {
    }

    // ==================== 渲染热路径缓存（#26 渲染/显存审计） ====================

    /**
     * 物质表反查缓存。
     *
     * <p><b>为什么需要</b>：{@link SynthesisSubstances#byFluid} / {@code byItem} 是
     * 「registry 反查 + 对全部物质线性扫描 + {@code Optional} 装箱」，而
     * {@code GlassContentsRenderer} 的<b>每帧</b>密度排序里，每次比较都要查 2~4 次密度
     * （液/气判定 + 排序键），一个 4 罐的反应釜一帧就要查几十次、每次扫十几条物质。
     * 这里按「流体 / 物品对象」缓存查表结果（Fluid / Item 没有重写 equals，等于按实例缓存），
     * 命中后一次 ConcurrentHashMap.get 即可。</p>
     *
     * <p><b>失效</b>：{@link SynthesisSubstances#applyServer} 每次整体替换物质表的 Map 实例，
     * 这里用 {@code all() != cachedTable} 判定并整体清空缓存 —— 资源重载 / 客户端同步后自动失效，
     * 不需要额外的版本号字段。</p>
     *
     * <p><b>注意</b>：只缓存「物质表反查」这一步（只取决于 registry 对象 + 表内容），
     * 不缓存 FluidType 密度等其它来源的组合结果之外的任何可变东西。</p>
     */
    private static volatile Map<ResourceLocation, Substance> cachedTable = Map.of();
    private static final Map<Fluid, Double> TABLE_FLUID_CACHE = new ConcurrentHashMap<>();
    private static final Map<Fluid, Double> GAS_ORDER_CACHE = new ConcurrentHashMap<>();
    private static final Map<Item, Double> TABLE_ITEM_CACHE = new ConcurrentHashMap<>();

    /** 物质表换了（资源重载 / 客户端同步）就清空缓存。双检锁：热路径只有一次 volatile 读 + 引用比较。 */
    private static void ensureTableCache() {
        Map<ResourceLocation, Substance> table = SynthesisSubstances.all();
        if (table == cachedTable) {
            return;
        }
        synchronized (SubstanceDensity.class) {
            if (table == cachedTable) {
                return;
            }
            TABLE_FLUID_CACHE.clear();
            GAS_ORDER_CACHE.clear();
            TABLE_ITEM_CACHE.clear();
            cachedTable = table;
        }
    }

    // ==================== 物质表（无兜底） ====================

    /**
     * 物质表里的<b>流体</b>密度（g/cm³）。
     *
     * @return {@code 0} 表示未知（物质表里没这条 / 该条没填 density / density 非正数）
     */
    public static double tableDensityOfFluid(@Nullable Fluid fluid) {
        if (fluid == null) return UNKNOWN;
        ensureTableCache();
        Double cached = TABLE_FLUID_CACHE.get(fluid);
        if (cached != null) return cached;
        double value = SynthesisSubstances.byFluid(fluid).map(SubstanceDensity::validDensity).orElse(UNKNOWN);
        TABLE_FLUID_CACHE.put(fluid, value);
        return value;
    }

    /** {@link #tableDensityOfFluid(Fluid)} 的 {@link FluidStack} 便捷重载。 */
    public static double tableDensityOfFluid(@Nullable FluidStack stack) {
        if (stack == null || stack.isEmpty()) return UNKNOWN;
        return tableDensityOfFluid(stack.getFluid());
    }

    /**
     * 物质表里的<b>物品</b>密度（g/cm³），按 {@code item} 字段反查（如苯甲酸固体 1.32）。
     *
     * @return {@code 0} 表示未知（该物品没有对应物质，或物质没填 density）
     */
    public static double tableDensityOfItem(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return UNKNOWN;
        Item item = stack.getItem();
        ensureTableCache();
        Double cached = TABLE_ITEM_CACHE.get(item);
        if (cached != null) return cached;
        double value = SynthesisSubstances.byItem(item).map(SubstanceDensity::validDensity).orElse(UNKNOWN);
        TABLE_ITEM_CACHE.put(item, value);
        return value;
    }

    /** 物质表是否给了该流体的有效密度（{@code > 0}）。 */
    public static boolean hasTableDensity(@Nullable Fluid fluid) {
        return tableDensityOfFluid(fluid) > 0.0;
    }

    // ==================== 查询（带兜底，适合直接参与判断） ====================

    /**
     * 流体密度（g/cm³），<b>永远返回正数</b>。
     *
     * <p>优先级：物质表 {@code density} → {@code FluidType.getDensity()/1000}（kg/m³→g/cm³）
     * → {@link #FALLBACK_DENSITY}（水）。气体若物质表没填，退回的是一样是 1.0 的兜底——
     * 但气体不参与固体浮沉，只有气体分层用 {@link #orderingDensityOfGas(Fluid)}。</p>
     */
    public static double densityOfFluid(@Nullable Fluid fluid) {
        double known = tableDensityOfFluid(fluid);
        if (known > 0.0) return known;
        if (fluid == null) return FALLBACK_DENSITY;
        int raw = fluid.getFluidType().getDensity();
        if (raw > 0) {
            double converted = raw / 1000.0;
            if (converted >= MIN_PLAUSIBLE_LIQUID && converted <= MAX_PLAUSIBLE_LIQUID) {
                return converted;
            }
        }
        return FALLBACK_DENSITY;
    }

    /** {@link #densityOfFluid(Fluid)} 的 {@link FluidStack} 便捷重载。 */
    public static double densityOfFluid(@Nullable FluidStack stack) {
        return densityOfFluid(stack == null || stack.isEmpty() ? null : stack.getFluid());
    }

    /**
     * 物品（固体）密度（g/cm³）。
     *
     * @return {@code 0} = 未知 —— 调用方<b>必须</b>当「未知」处理（默认沉底），
     *         不能拿 0 去和液体密度比较（那会让一切物品都浮起来）
     */
    public static double densityOfItem(@Nullable ItemStack stack) {
        return tableDensityOfItem(stack);
    }

    /**
     * 气体分层的排序键（g/cm³ 口径，正数；<b>越大越重、越靠下</b>）。
     *
     * <p>优先用物质表里的真实气态密度（如氯甲烷 0.0021）；没有物质数据的气体则把
     * {@code FluidType.density} 的约定区间 {@code [-200(最轻), -50(最重)]} <b>线性映射</b>
     * 到 {@link #GAS_UNKNOWN_MIN} ~ {@link #GAS_UNKNOWN_MAX}（g/cm³），见常量注释。</p>
     *
     * <p><b>为什么是线性映射而不是取绝对值</b>：本模组气体密度「越负越轻」，
     * 取绝对值会把这个方向反过来——最常见的 N₂（-100）/ H₂（-150）合成气会变成 H₂ 沉底，
     * 与 #21 的既有表现相反。线性映射保持「{@code -200} → 最轻、{@code -50} → 最重」不变，
     * 两头的气体相对顺序与 #21 完全一致，同时数值落在真实气体密度量级，
     * 可以和物质表里的真实气态密度直接比较。</p>
     *
     * <p><b>注意</b>：FluidType 的负数量级只是「相对轻重」的游戏约定，并不严格对应真实密度
     * （例如按约定空气是最轻的一档，物理上并非如此）。映射只为「同容器混排时不被单位差异
     * 压扁排序」，不要指望它等于真实密度；要真实值请给气体补 substance 表的 {@code density}。</p>
     */
    public static double orderingDensityOfGas(@Nullable Fluid fluid) {
        if (fluid == null) return 0.0;
        ensureTableCache();
        Double cached = GAS_ORDER_CACHE.get(fluid);
        if (cached != null) return cached;
        double known = tableDensityOfFluid(fluid);
        double value = known > 0.0 ? known : mapGasTypeDensity(fluid.getFluidType().getDensity());
        GAS_ORDER_CACHE.put(fluid, value);
        return value;
    }

    /**
     * 把本模组气体 {@code FluidType.density}（约定的负数）映射成排序用的真实气体密度（g/cm³）。
     *
     * <p>线性映射 {@code [-200, -50] → [0.0005, 0.0025]}，严格单调递增（越负越轻）；
     * 区间外的异常数据夹到两端。公开是为了单测 / 调试，渲染路径请用
     * {@link #orderingDensityOfGas(Fluid)}（它会优先取物质表）。</p>
     */
    public static double mapGasTypeDensity(int fluidTypeDensity) {
        double t = (fluidTypeDensity - (double) GAS_TYPE_LIGHTEST)
                / (double) (GAS_TYPE_HEAVIEST - GAS_TYPE_LIGHTEST);
        t = Math.max(0.0, Math.min(1.0, t));
        return GAS_UNKNOWN_MIN + t * (GAS_UNKNOWN_MAX - GAS_UNKNOWN_MIN);
    }

    /** 是否气体 —— 沿用全工程统一口径（{@code FluidType.density < 0}）。 */
    public static boolean isGas(@Nullable Fluid fluid) {
        return FluidEquivalence.isGaseous(fluid);
    }

    /**
     * 固体在该液体里是否浮起来：已知密度且严格小于液体密度。
     *
     * <p>未知密度（{@code solidDensity <= 0}）返回 {@code false}（= 沉底）。</p>
     */
    public static boolean floatsIn(double solidDensity, double fluidDensity) {
        return solidDensity > 0.0 && fluidDensity > 0.0 && solidDensity < fluidDensity;
    }

    /** 统一的「有效密度」清洗：{@code > 0} 且有限，否则 0（未知）。 */
    private static double validDensity(Substance substance) {
        double density = substance.density();
        return Double.isFinite(density) && density > 0.0 ? density : UNKNOWN;
    }
}
