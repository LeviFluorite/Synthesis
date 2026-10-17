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
    public static final ModConfigSpec.ConfigValue<Integer> REACTOR_TANK_CAPACITY;
    public static final ModConfigSpec.ConfigValue<Integer> REACTOR_STRESS;

    // ========== 粘性传送带配置 ==========
    public static final ModConfigSpec.ConfigValue<Integer> STICKY_CONVEYOR_RPM_DIVISOR;

    static {
        BUILDER.push("general");

        DISTILLATION_COLUMN_HEIGHT = BUILDER
                .comment("分馏塔/液化器最大高度（层数）")
                .defineInRange("distillationColumnHeight", 8, 3, 16);

        BUILDER.pop();

        BUILDER.push("electrolysis");

        ELECTROLYSIS_TANK_CAPACITY = BUILDER
                .comment("电解槽每个储罐的容量（mB）")
                .defineInRange("electrolysisTankCapacity", 2000, 100, 16000);

        ELECTROLYSIS_STRESS = BUILDER
                .comment("电解器占用的应力影响值")
                .defineInRange("electrolysisStress", 4, 0, 512);

        ELECTROLYSIS_LIGHTNING = BUILDER
                .comment("电解批次完成时是否生成仅视觉的闪电（不造成伤害、不引燃）")
                .define("electrolysisLightning", true);

        BUILDER.pop();

        BUILDER.push("reactor");

        REACTOR_TANK_CAPACITY = BUILDER
                .comment("反应器每个内部储罐的容量（mB，2 输入 + 2 产物）")
                .defineInRange("reactorTankCapacity", 4000, 100, 32000);

        REACTOR_STRESS = BUILDER
                .comment("反应器占用的应力影响值")
                .defineInRange("reactorStress", 8, 0, 512);

        BUILDER.pop();

        BUILDER.push("sticky_conveyor");

        STICKY_CONVEYOR_RPM_DIVISOR = BUILDER
                .comment("粘性传送带速度除数：速度(格/秒) = RPM / 该值（默认 32 → 256 RPM 约 8 格/秒，贴近机械动力皮带手感）")
                .defineInRange("stickyConveyorRpmDivisor", 32, 1, 1024);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
