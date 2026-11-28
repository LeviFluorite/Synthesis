package com.zhushi.synthesis.content.reactor;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.content.reactor.industrial.ReactorData;
import com.zhushi.synthesis.recipe.ReactorRecipe;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * 反应釜速率方程（需求 #32）—— 实验室 {@link ReactorBlockEntity} 与工业 {@link ReactorData}
 * 两处处理循环<b>共用这一份</b>，避免两份逻辑各写一套后漂移。
 *
 * <h2>公式</h2>
 * <pre>
 *   f_heat     : NONE → 0.001        KINDLED → 1.0        SEETHING → 2.5
 *   f_pressure : 配方无压力要求（min_pressure = idle） → 1.0
 *                有要求（阈值见 {@link ReactorRecipe#minRpm()}：加压缺省 32 RPM，高压缺省 65 RPM）：
 *                  转速 &lt; 阈值 → 0.001
 *                  转速 ≥ 阈值 → 1.0 + min(1.5, (转速 - 阈值) / 256 × 1.5)   // 上限 2.5
 *   f = f_heat × f_pressure
 *   每 tick 进度 += f / max(1, processing_time)
 *   实际完成时间 = processing_time / f，并保底 {@link #MIN_TICKS} tick（保证永不完全瞬发）
 * </pre>
 *
 * <h2>为什么「条件不符」不再是硬闸门</h2>
 * <p>旧实现把热源 / 压力当作开工硬条件（{@code canContinue}），一旦不满足就整批清零；同时又把
 * 转速按 {@code processing_time / speedLevel} 线性折算，高转速下 100 tick 的配方十几 tick 就完成，
 * 看起来像瞬发。现在改为：<b>热源 / 压力只决定速率</b>（不满足 → 0.001 倍「极慢」，进度仍在动），
 * 只有<b>硬条件</b>（输入物品 / 输入流体 / 转速归零）才中断整批。</p>
 *
 * <p>完成瞬间仍要求配方的热源 / 压力条件有效（沿用原来的中断逻辑：条件失效 → 整批作废、不扣输入），
 * 所以「极慢」只是让玩家看到进度在爬，并不能绕过配方要求白嫖产物。</p>
 *
 * <h2>数值上的两个保护</h2>
 * <ul>
 *   <li><b>下限</b> {@link #MIN_TICKS}：哪怕 f 拉满（2.5 × 2.5 = 6.25，搅拌子再 ×2），
 *       一炉也至少 10 tick，不会瞬发；</li>
 *   <li><b>极慢下限</b> {@link #SLOW}：两个 0.001 同时不满足时按公式会变成 1e-6（一炉几十天，
 *       等于冻结），统一夹到 0.001 —— 与需求里「条件不符 = 0.001 倍」的口径一致。</li>
 * </ul>
 *
 * <h2>搅拌子</h2>
 * <p>旧行为「催化剂槽放搅拌子 → 反应时间减半」，在速率方程里等价于 {@link #STIRRING_MULTIPLIER}
 * 倍速率（同样受 {@link #MIN_TICKS} 下限约束）。</p>
 */
public final class ReactorRate {

    /** 条件不符（无热 / 热等级不够 / 转速不足）时的统一极慢倍率。 */
    public static final float SLOW = 0.001f;

    /** 燃烧中的普通加热（KINDLED / FADING 归入普通加热）。 */
    public static final float HEAT_KINDLED = 1.0f;
    /** 超级加热（SEETHING）。 */
    public static final float HEAT_SEETHING = 2.5f;

    /** 转速超过阈值后的额外加速上限。 */
    public static final float PRESSURE_BONUS_MAX = 1.5f;
    /** 转速加成从 0 拉满所需的额外转速（RPM）。 */
    public static final float PRESSURE_BONUS_RPM_SPAN = 256.0f;

    /** 理论最高速率：2.5（超级加热）× 2.5（满转速加成）。 */
    public static final float MAX_FACTOR = HEAT_SEETHING * (1.0f + PRESSURE_BONUS_MAX);

    /** 单炉保底耗时（tick）：保证任何条件下都不会「一 tick 完成」。 */
    public static final int MIN_TICKS = 10;

    /** 搅拌子加速倍数（等价于旧的「反应时间减半」）。 */
    public static final float STIRRING_MULTIPLIER = 2.0f;

    private ReactorRate() {}

    // ========== 热源 / 压力分项 ==========

    /**
     * 热源系数：NONE（含被动热 / 无热）→ 0.001；KINDLED → 1.0；SEETHING → 2.5。
     *
     * <p>反应釜热等级只会是这三档（见 {@code ReactorBlockEntity#detectHeat()} 与
     * {@code ReactorData#detectHeat()}），其余枚举值（SMOULDERING / FADING）理论上不会传进来，
     * 按最保守的「极慢」处理。</p>
     */
    public static float heatFactor(BlazeBurnerBlock.HeatLevel heat) {
        if (heat == null) return SLOW;
        return switch (heat) {
            case KINDLED -> HEAT_KINDLED;
            case SEETHING -> HEAT_SEETHING;
            default -> SLOW;
        };
    }

    /**
     * 压力系数：
     * <ul>
     *   <li>配方无压力要求（{@link ReactorRecipe#minRpm()} ≤ 0）→ 恒 1.0（转速只用于判定「有没有在转」）；</li>
     *   <li>转速 &lt; 阈值 → 0.001（加压不足，反应极慢）；</li>
     *   <li>转速 ≥ 阈值 → 1.0 + min(1.5, (转速 - 阈值) / 256 × 1.5)，即最高 2.5。</li>
     * </ul>
     * 转速取绝对值：加压阀反向转也能建立压力（与压力等级 / 结构速度的既有 {@code Math.abs} 口径一致）。
     */
    public static float pressureFactor(float rpm, ReactorRecipe recipe) {
        float minRpm = recipe.minRpm();
        if (minRpm <= 0f) return 1.0f;
        float speed = Math.abs(rpm);
        if (speed < minRpm) return SLOW;
        float bonus = (speed - minRpm) / PRESSURE_BONUS_RPM_SPAN * PRESSURE_BONUS_MAX;
        return 1.0f + Math.min(PRESSURE_BONUS_MAX, bonus);
    }

    // ========== 总速率 ==========

    /**
     * 总速率因子 f = f_heat × f_pressure（再乘搅拌子加速、并夹到 {@link #SLOW} 下限）。
     *
     * <p>配方要求的热等级没达到（例如配方要超级加热、当前只是普通加热）时同样属于「条件不符」，
     * 这里把 f_heat 压低到 {@link #SLOW}；压力不足由 {@link #pressureFactor} 处理。</p>
     *
     * @param heat     当前有效热等级（只会是 NONE / KINDLED / SEETHING）
     * @param rpm      结构速度（加压阀上报转速，保留符号）
     * @param recipe   当前处理的配方
     * @param stirring 催化剂槽是否为搅拌子
     */
    public static float factor(BlazeBurnerBlock.HeatLevel heat, float rpm, ReactorRecipe recipe, boolean stirring) {
        float heatFactor = heatFactor(heat);
        if (!recipe.heatMatches(heat)) heatFactor = Math.min(heatFactor, SLOW);
        // 两个 0.001 同时命中时公式会给 1e-6（一炉几十天 = 冻结），按「极慢 = 0.001」统一夹住
        float factor = Math.max(SLOW, heatFactor * pressureFactor(rpm, recipe));
        return stirring ? factor * STIRRING_MULTIPLIER : factor;
    }

    /** 一炉的总耗时（tick）= max({@link #MIN_TICKS}, 配方基准 tick / f)。 */
    public static float ticksForRound(ReactorRecipe recipe, float factor) {
        int baseTicks = Math.max(1, recipe.processingTime());
        return Math.max(MIN_TICKS, baseTicks / Math.max(SLOW, factor));
    }

    /** 每 tick 进度增量 = 1 / 本炉总耗时（等价于「f / 基准 tick」并带保底下限）。 */
    public static float progressPerTick(ReactorRecipe recipe, float factor) {
        return 1.0f / ticksForRound(recipe, factor);
    }

    /** 剩余耗时估计（tick，向上取整、至少 1）：护目镜的「预估剩余」与同步包里的剩余时间都用它。 */
    public static int remainingTicks(float progress, ReactorRecipe recipe, float factor) {
        float remaining = (1.0f - Math.max(0.0f, Math.min(1.0f, progress))) * ticksForRound(recipe, factor);
        return Math.max(1, (int) Math.ceil(remaining));
    }

    // ========== 显示工具 ==========

    /** 速率因子显示：极慢时保留 3 位小数（0.001），正常时 2 位（1.00 / 2.50）。 */
    public static String formatFactor(float factor) {
        if (factor < 0.01f) return String.format(Locale.ROOT, "%.3f", factor);
        if (factor < 10.0f) return String.format(Locale.ROOT, "%.2f", factor);
        return String.format(Locale.ROOT, "%.1f", factor);
    }

    /**
     * 剩余时间显示（tick → 「X 分 Y 秒」/「Y 秒」）。
     *
     * <p>极慢时最长约 {@code 120 tick / 0.001 ≈ 100 分钟}，所以不需要小时档；文案键见
     * {@code info.synthesis.reactor.time.mmss} / {@code info.synthesis.reactor.time.ss}。</p>
     */
    public static Component formatDuration(int ticks) {
        int totalSeconds = Math.max(0, (int) Math.ceil(ticks / 20.0));
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        if (minutes > 0) {
            return Component.translatable("info.synthesis.reactor.time.mmss", minutes, seconds);
        }
        return Component.translatable("info.synthesis.reactor.time.ss", seconds);
    }
}
