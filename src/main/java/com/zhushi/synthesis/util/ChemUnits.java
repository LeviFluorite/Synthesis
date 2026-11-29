package com.zhushi.synthesis.util;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 化学计量常量表 —— 「体积 ↔ 物质的量」的唯一定义处。
 *
 * <p><b>口径：基准 B</b>（2026-11-27 定稿）——1 桶 = 1 L = 1000 mB，即 <b>1 mB = 1 mL</b>。</p>
 * <ul>
 *   <li>液体按真实密度/摩尔质量：每桶 mol = 1000 mL ÷ 摩尔体积（如水的 1 mol = 18 mB → 55.556 mol/桶）；</li>
 *   <li>气体按 STP 22.4 L/mol：每桶 mol = 1000 mL ÷ 22,400 mL = <b>0.0446429 mol/桶</b>
 *       （1 mol = 22,400 mB）；</li>
 *   <li>表内数值 = {@code docs/流体摩尔表.md} 的「每桶 mol」原值 ÷ 1000（旧表按 1 桶 = 1 m³ 定义）。</li>
 * </ul>
 *
 * <p>换算：{@code n(mol) = V(mB) / 1000 × molPerBucket}。</p>
 *
 * <p>固体物品沿用化学计量规范 §一/§五：1 个物品 = 1 mol，1 个方块 = 9 mol，
 * 工具/机器/容器不计入。</p>
 *
 * <p><b>注意</b>：本类必须保持「零 JEI / 零客户端 GUI 依赖」，因为它同时被 JEI 类目
 * （{@code compat/jei}）与客户端物品描述事件（{@code client}）使用；玩家不装 JEI 时
 * 物品描述功能仍要能工作，所以不能把 JEI API 引进来。</p>
 */
public final class ChemUnits {

    /** 1 桶 = 1000 mB（基准 B：1 mB = 1 mL） */
    public static final int MB_PER_BUCKET = 1000;

    /** 方块物品的默认物质的量（1 个方块 = 9 mol） */
    public static final int BLOCK_MOL = 9;

    /** 普通物品的默认物质的量（1 个物品 = 1 mol） */
    public static final int ITEM_MOL_DEFAULT = 1;

    /**
     * 基准 B 下气体的每桶 mol：STP 22.4 L/mol → 1000 mL ÷ 22,400 mL/mol。
     * 与旧表「45 mol/m³」÷1000 的差异来自旧表把 44.6429 取整成了 45，这里用精确值。
     */
    public static final double GAS_MOL_PER_BUCKET = 1000.0 / 22400.0;

    /** 表外流体的兜底：按水处理（1 mol = 18 mB → 55.556 mol/桶） */
    private static final double FALLBACK_LIQUID_MOL_PER_BUCKET = 1000.0 / 18.0;

    /**
     * 流体 id → 每桶 mol（基准 B：{@code docs/流体摩尔表.md} 的每桶 mol 值 ÷ 1000）。
     */
    private static final Map<ResourceLocation, Double> MOL_PER_BUCKET = createFluidTable();

    /**
     * 物品 id（synthesis 命名空间内的 path）→ 单个物品的 mol。
     *
     * <p>化学计量规范 §五 列出的「特殊物品」其实都等于默认值 1，这里显式写出来是作为后续调整的
     * 单一入口（例如以后把纤维素改成按「单元」计量，只改这张表即可）。</p>
     */
    private static final Map<String, Integer> ITEM_MOL = Map.of(
            "coke", 1,          // C，12.01 g/mol
            "salt", 1,          // NaCl，58.44 g/mol
            "urea", 1,          // CO(NH2)2，60.06 g/mol
            "cellulose", 1,     // (C6H10O5)n 单元，162.14 g/mol
            "iron_dust", 1      // Fe，55.85 g/mol
    );

    /**
     * 不计入物质的量的物品（工具 / 机器 / 容器）：化学计量规范 §五 明确「工具，不计入」，
     * 机器方块与手持容器同理，给它们标「物质的量：9 mol」没有化学意义。
     */
    private static final Set<String> ITEM_EXEMPT = Set.of(
            "stirring_rod",             // 玻璃搅拌棒（工具，耗耐久）
            "gas_collector",            // 集气瓶（容器）
            "syringe",                  // 注射器（容器/工具）
            "distillation_controller",  // 控制器类（机器构件）
            "liquefier_controller",
            "reactor_controller",
            "distillation_tank",        // 多方块机器方块
            "liquefier_tank",
            "reactor",
            "pressure_valve",
            "electrolysis_cell",
            "electrolyzer",
            "kerosene_lamp",            // 灯具（机器）
            "sample_vial",              // 样品瓶（容器）
            "mass_spec_note",           // 研究笔记（数据载体）
            "nmr_note",
                        "beaker",                   // 烧杯（容器，mol 由内容物决定）
            "round_bottom_flask",       // 圆底烧瓶（容器）
            "mass_spectrometer",        // 质谱仪（机器）
            "nmr_spectrometer",         // 氢谱仪（机器）
            "reactor_tank",             // 反应釜储罐段（多方块）
"academic_journal"          // 学术期刊（工具/GUI 物品）
    );

    private ChemUnits() {
    }

    // ================= 流体 =================

    /** 该流体每桶（1000 mB）的 mol 数（基准 B）。 */
    public static double molPerBucket(Fluid fluid) {
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        Double known = id == null ? null : MOL_PER_BUCKET.get(id);
        if (known != null) return known;
        // 表外流体：气体按 STP 22.4 L/mol，其余按水的摩尔体积兜底
        return fluid.getFluidType().getDensity() < 0 ? GAS_MOL_PER_BUCKET : FALLBACK_LIQUID_MOL_PER_BUCKET;
    }

    /**
     * 该流体是否在摩尔表内（有真实化学计量意义）。
     *
     * <p>注意：{@link #molPerBucket} 对表外流体有密度兜底，所以「能算出 mol」不等于
     * 「该显示 mol」。药水（{@code create:potion}）这类「流体 + 数据组件」没有物质的量概念，
     * 物品 tooltip 应先问本方法再决定是否显示 mol 行。</p>
     */
    public static boolean hasMolTableEntry(Fluid fluid) {
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        return id != null && MOL_PER_BUCKET.containsKey(id);
    }

    /** mB 体积 → mol（基准 B：mol = mB / 1000 × 每桶 mol）。 */
    public static double molOf(Fluid fluid, long amountMb) {
        return amountMb / (double) MB_PER_BUCKET * molPerBucket(fluid);
    }

    /** FluidStack 的物质的量（mol）。 */
    public static double molOf(FluidStack stack) {
        if (stack == null || stack.isEmpty()) return 0.0;
        return molOf(stack.getFluid(), stack.getAmount());
    }

    /**
     * mol → mB（按<b>实际流体物态</b>换算）。
     *
     * <p>mol 配方（{@code synthesis:reactor} 的 {@code input_mols} / {@code output_mols}）
     * 声明的量是物质的量；机器在匹配 / 消耗 / 产出时用本方法折算成实际要搬运的 mB。
     * 同一种物质在气体态与液化态下折算出的 mB 相差 2~3 个数量级
     * （例：0.1 mol 氮气 = 2,240 mB，0.1 mol 液氮 ≈ 3 mB）——这正是「按 mol 声明、物态无关」
     * 方案要的效果。</p>
     *
     * <p>取整：四舍五入到最近 mB；任何 {@code mol > 0} 的条目至少取 <b>1 mB</b>，
     * 避免「需求被舍成 0 mB → 白嫖反应」。</p>
     */
    public static int mBForMol(Fluid fluid, double mol) {
        if (!(mol > 0.0) || !Double.isFinite(mol)) return 0;
        double perBucket = molPerBucket(fluid);
        if (!(perBucket > 0.0)) return 0;
        return Math.max(1, (int) Math.round(mol * MB_PER_BUCKET / perBucket));
    }

    // ================= 物品 =================

    /**
     * 单个物品的物质的量（mol）。
     *
     * @return {@code null} 表示该物品不计入物质的量（非本模组物品 / 工具 / 机器 / 容器）
     */
    public static Double molPerItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Item item = stack.getItem();
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        // 只对本模组命名空间生效 —— 绝不改动其他模组的物品描述
        if (id == null || !SynthesisMod.MOD_ID.equals(id.getNamespace())) return null;

        String path = id.getPath();
        if (ITEM_EXEMPT.contains(path)) return null;

        Integer fixed = ITEM_MOL.get(path);
        if (fixed != null) return fixed.doubleValue();

        // 本模组的流体桶：1 桶 = 1000 mB，直接取该流体每桶 mol
        if (item instanceof BucketItem bucket) return molPerBucket(bucket.content);

        // 方块物品：1 个方块 = 9 mol
        if (item instanceof BlockItem) return (double) BLOCK_MOL;

        return (double) ITEM_MOL_DEFAULT;
    }

    // ================= 格式化 =================

    /** mB 体积的显示格式：千位分隔（如 {@code 44800 → "44,800"}）。 */
    public static String formatMb(long amountMb) {
        return String.format(Locale.ROOT, "%,d", amountMb);
    }

    /**
     * 流体物质的量显示格式（JEI 槽位 / 旁注）：统一保留 2 位小数，保证 JEI 列宽稳定。
     *
     * <p>例：{@code 2.7 → "2.70"}、{@code 27.7778 → "27.78"}、{@code 0.0446 → "0.04"}。</p>
     *
     * <p>物品 / 流体 tooltip 不要直接用本方法 —— 用 {@link #formatMolTooltip}（小量保留有效位）。</p>
     */
    public static String formatMol(double value) {
        if (!Double.isFinite(value)) return "0.00";
        return String.format(Locale.ROOT, "%.2f", value);
    }

    /**
     * 物品 / 流体 tooltip 的物质的量显示格式：微量样品不丢精度。
     *
     * <p>规则：0 或 {@code |value| >= 0.01} 时与 {@link #formatMol} 一致（2 位小数）；
     * {@code |value| < 0.01} 时改用 <b>3 位有效数字</b>（如 100 mB 气体的
     * 0.00446 mol → {@code "0.00446"}），避免「0.00」把有意义的微量样品显示成零。
     * 不使用科学计数法（不显示成 {@code "4.46E-3"}）。
     *
     * <p><b>注意</b>：JEI 配方页仍用 {@link #formatMol}（统一 2 位小数，列宽稳定），
     * 只有样品瓶 / 集气瓶 / 煤油灯 / 流体桶等 tooltip 用本方法。
     */
    public static String formatMolTooltip(double value) {
        if (!Double.isFinite(value) || value == 0.0) return "0.00";
        if (Math.abs(value) >= 0.01) {
            return String.format(Locale.ROOT, "%.2f", value);
        }
        // <0.01：3 位有效数字的十进制写法；stripTrailingZeros 去掉补位的 0
        BigDecimal rounded = BigDecimal.valueOf(value).round(new MathContext(3, RoundingMode.HALF_UP));
        return rounded.stripTrailingZeros().toPlainString();
    }

    /**
     * 物品物质的量显示格式：整数时不带小数（{@code 1 → "1"}、{@code 9 → "9"}），
     * 非整数按 {@link #formatMolTooltip} 输出（如 1 桶水 = {@code "55.56"}、1 桶气体 = {@code "0.04"}）。
     */
    public static String formatMolCompact(double value) {
        if (!Double.isFinite(value)) return "0";
        double rounded = Math.rint(value * 1000.0) / 1000.0;
        if (rounded == Math.rint(rounded)) return Long.toString((long) rounded);
        return formatMolTooltip(value);
    }

    // ================= 表格 =================

    private static Map<ResourceLocation, Double> createFluidTable() {
        double gas = GAS_MOL_PER_BUCKET;
        return Map.ofEntries(
                // ---- 原版水：1 mol = 18 mB → 55.556 mol/桶 ----
                entry("minecraft", "water", 1000.0 / 18.0),

                // ---- 气体：STP 22.4 L/mol → 0.0446429 mol/桶 ----
                entry("synthesis", "air", gas),
                entry("synthesis", "ammonia", gas),
                entry("synthesis", "carbon_dioxide", gas),
                entry("synthesis", "chlorine", gas),
                entry("synthesis", "chloromethane", gas),
                entry("synthesis", "coal_gas", gas),
                entry("synthesis", "crude_coal_gas", gas),
                entry("synthesis", "ethylene", gas),
                entry("synthesis", "hydrogen", gas),
                entry("synthesis", "mixed_c3", gas),
                entry("synthesis", "mixed_c4", gas),
                entry("synthesis", "nitrogen", gas),
                entry("synthesis", "oxygen", gas),
                entry("synthesis", "petroleum_gas", gas),
                entry("synthesis", "water_gas", gas),

                // ---- 有机液体：旧表每桶 mol ÷ 1000 ----
                entry("synthesis", "asphalt", 3.7),
                entry("synthesis", "coal_tar", 4.4),
                entry("synthesis", "crude_benzene", 11.25),
                entry("synthesis", "crude_oil", 4.35),
                entry("synthesis", "diesel", 4.9),
                entry("synthesis", "gasoline", 7.4),
                entry("synthesis", "heavy_oil", 2.4),
                entry("synthesis", "kerosene", 4.75),
                entry("synthesis", "light_oil", 5.35),
                entry("synthesis", "lubricating_oil", 1.8),
                entry("synthesis", "naphtha", 6.25),
                entry("synthesis", "viscose", 7.4),
                entry("synthesis", "wax_oil", 2.85),

                // ---- 有机合成常温液体（检测系统采样用）：每桶 mol = 密度×1000/M ----
                entry("synthesis", "acetone", 13.5),        // 0.784 kg/L，M=58.08 → 13500
                entry("synthesis", "benzene", 11.25),       // 0.876 kg/L，M=78.11 → 11250（与粗苯同口径）
                entry("synthesis", "ethanol", 17.1),        // 0.789 kg/L，M=46.07 → 17100
                entry("synthesis", "ethyl_acetate", 10.2),  // 0.902 kg/L，M=88.11 → 10200
                entry("synthesis", "methanol", 24.7),       // 0.792 kg/L，M=32.04 → 24700
                entry("synthesis", "toluene", 9.4),         // 0.867 kg/L，M=92.14 → 9400

                // ---- 有机合成检测：其余液体（每桶 mol = 密度×1000/M）----
                entry("synthesis", "acetaldehyde", 17.9),       // 0.788 kg/L，M=44.05 → 17900
                entry("synthesis", "acetic_acid", 17.5),        // 1.049 kg/L，M=60.05 → 17500
                entry("synthesis", "chloroform", 12.5),         // 1.489 kg/L，M=119.38 → 12500
                entry("synthesis", "ethylene_glycol", 17.9),    // 1.113 kg/L，M=62.07 → 17900
                entry("synthesis", "glycerol", 13.7),           // 1.261 kg/L，M=92.09 → 13700
                entry("synthesis", "cumene", 7.17),             // 0.862 kg/L，M=120.19 → 7170
                entry("synthesis", "phenol", 11.4),             // 1.070 kg/L（熔融），M=94.11 → 11400

                // ---- 液化气体：旧表每桶 mol ÷ 1000 ----
                entry("synthesis", "liquefied_air", 34.5),
                entry("synthesis", "liquefied_ammonia", 40.0),
                entry("synthesis", "liquefied_carbon_dioxide", 25.0),
                entry("synthesis", "liquefied_coal_gas", 33.333),
                entry("synthesis", "liquefied_ethylene", 20.2),
                entry("synthesis", "liquefied_nitrogen", 28.8),
                entry("synthesis", "liquefied_oxygen", 35.6),
                entry("synthesis", "liquefied_petroleum_gas", 12.5),
                entry("synthesis", "liquefied_hydrogen", 35.1),
                entry("synthesis", "liquefied_chlorine", 20.5),
                entry("synthesis", "liquefied_chloromethane", 19.8),
                entry("synthesis", "liquefied_water_gas", 25.0),
                entry("synthesis", "liquefied_crude_coal_gas", 25.0),
                entry("synthesis", "liquefied_mixed_c3", 12.5),
                entry("synthesis", "liquefied_mixed_c4", 10.3),

                // ---- 无机溶液：旧表每桶 mol ÷ 1000 ----
                entry("synthesis", "bleach", 14.8),
                entry("synthesis", "brine", 5.4),
                entry("synthesis", "hydrochloric_acid", 12.0),
                entry("synthesis", "naoh_solution", 9.0),
                entry("synthesis", "nitric_acid", 14.4)
        );
    }

    private static Map.Entry<ResourceLocation, Double> entry(String namespace, String path, double molPerBucket) {
        return Map.entry(ResourceLocation.fromNamespaceAndPath(namespace, path), molPerBucket);
    }
}
