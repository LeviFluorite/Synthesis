package com.zhushi.synthesis.content.kerosene_lamp;

import net.neoforged.neoforge.fluids.FluidStack;

/**
 * 煤油灯的光照分档——<b>方块版（{@link KeroseneLampBlockEntity} 的 minecraft:light）与
 * 手持版（{@code KeroseneLampHeldLight} 的客户端动态光源）共用同一套口径</b>，
 * 避免两处各写一份阈值后越改越不一致。
 *
 * <p>液量分档：</p>
 * <ul>
 *   <li>≥1500 mB（满油 2000 的 3/4 以上）→ 15 级</li>
 *   <li>≥1000 mB → 12 级</li>
 *   <li>≥500 mB → 9 级</li>
 *   <li>&gt;0 mB → 6 级（灯本体的基础微光也正好是 6，光源方块没地方放时至少还有这点光）</li>
 *   <li>0 mB 或未点亮 → 0（不发光）</li>
 * </ul>
 */
public final class KeroseneLampLight {

    public static final int LEVEL_NONE = 0;
    /** 基础微光：与 {@code SynthesisBlocks.KEROSENE_LAMP} 注册时写死的 6 保持一致 */
    public static final int LEVEL_BASE = 6;
    public static final int LEVEL_LOW = 9;
    public static final int LEVEL_MID = 12;
    public static final int LEVEL_HIGH = 15;

    /** 液量阈值（mB） */
    public static final int AMOUNT_LOW = 500;
    public static final int AMOUNT_MID = 1000;
    public static final int AMOUNT_HIGH = 1500;

    private KeroseneLampLight() {
    }

    /** 液量（mB）→ 光照等级 */
    public static int levelForAmount(int amountMb) {
        if (amountMb <= 0) return LEVEL_NONE;
        if (amountMb >= AMOUNT_HIGH) return LEVEL_HIGH;
        if (amountMb >= AMOUNT_MID) return LEVEL_MID;
        if (amountMb >= AMOUNT_LOW) return LEVEL_LOW;
        return LEVEL_BASE;
    }

    /** 点亮状态 + 灯内液体 → 光照等级（熄灭或空灯 = 0） */
    public static int levelFor(FluidStack fluid, boolean lit) {
        if (!lit || fluid.isEmpty()) return LEVEL_NONE;
        return levelForAmount(fluid.getAmount());
    }
}
