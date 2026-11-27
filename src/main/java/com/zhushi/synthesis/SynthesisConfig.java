package com.zhushi.synthesis;

import net.neoforged.neoforge.common.ModConfigSpec;

public class SynthesisConfig {

    public static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec SPEC;

    // ========== 通用配置 ==========
    public static final ModConfigSpec.ConfigValue<Integer> DISTILLATION_COLUMN_HEIGHT;

    // ========== 氯碱电解配置 ==========
    public static final ModConfigSpec.ConfigValue<Integer> ELECTROLYSIS_TANK_CAPACITY;
    public static final ModConfigSpec.ConfigValue<Integer> ELECTROLYSIS_STRESS;
    public static final ModConfigSpec.BooleanValue ELECTROLYSIS_LIGHTNING;

    // ========== 反应器配置 ==========
    /** 反应器每块方块提供的单罐容量（mB） */
    public static final ModConfigSpec.ConfigValue<Integer> REACTOR_TANK_CAPACITY_PER_BLOCK;
    /** 反应器单罐容量上限（mB） */
    public static final ModConfigSpec.ConfigValue<Integer> REACTOR_TANK_CAPACITY_MAX;
    public static final ModConfigSpec.ConfigValue<Integer> REACTOR_STRESS;

    static {
        BUILDER.push("general");

        DISTILLATION_COLUMN_HEIGHT = BUILDER
                .comment("分馏塔/液化器最大高度（层数）")
                .defineInRange("distillationColumnHeight", 8, 3, 16);

        BUILDER.pop();

        BUILDER.push("electrolysis");

        ELECTROLYSIS_TANK_CAPACITY = BUILDER
                .comment("电解槽每个储罐的容量（mB）",
                        "必须 >= 单批最大产物量：当前最大配方（水电解）产出氢 9,956 mB / 氧 4,978 mB。",
                        "0.82 旧配置文件里的 2,000 小于单批产物量，会把产物截断到 2,000（JEI 与实际不符）；",
                        "因此下限抬到 16,000 —— 旧配置的 2,000 会因越界被自动修正为默认值 16,000。")
                .defineInRange("electrolysisTankCapacity", 16000, 16000, 64000);

        ELECTROLYSIS_STRESS = BUILDER
                .comment("电解器占用的应力影响值")
                .defineInRange("electrolysisStress", 4, 0, 512);

        ELECTROLYSIS_LIGHTNING = BUILDER
                .comment("电解批次完成时是否生成仅视觉的闪电（不造成伤害、不引燃）")
                .define("electrolysisLightning", true);

        BUILDER.pop();

        BUILDER.push("reactor");

        REACTOR_TANK_CAPACITY_PER_BLOCK = BUILDER
                .comment("反应器每块方块提供的单罐容量（mB，2 输入 + 2 产物各一份）",
                        "单罐容量 = min(上限, 本值 × 结构方块数)，结构方块数 = 宽² × 高",
                        "1×1×1 实验室级 = 4000 mB；3×3×4（36 块）= 144000 → 按上限封顶 64000 mB")
                .defineInRange("reactorTankCapacityPerBlock", 4000, 100, 32000);

        REACTOR_TANK_CAPACITY_MAX = BUILDER
                .comment("反应器单罐容量上限（mB），结构再大也不会超过它")
                .defineInRange("reactorTankCapacityMax", 64000, 1000, 256000);

        REACTOR_STRESS = BUILDER
                .comment("反应器占用的应力影响值")
                .defineInRange("reactorStress", 8, 0, 512);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
