package com.zhushi.synthesis.worldgen;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 合成模组的世界生成注册。
 * <p>
 * <ul>
 *   <li><b>自定义 Feature</b> — 通过 {@link #FEATURES} 注册 {@link OilSandFeature}，
 *       替换原版 {@code minecraft:ore}，为后续自定义逻辑留入口</li>
 *   <li><b>ConfiguredFeature / PlacedFeature</b> — 保留 JSON 数据驱动，
 *       仅将 {@code type} 从 {@code minecraft:ore} 改为 {@code synthesis:ore_oil_sand}</li>
 *   <li><b>BiomeModifier</b> — 保留 JSON，不变</li>
 * </ul>
 * </p>
 */
public class SynthesisWorldGen {

    /**
     * Feature 注册器。Feature 属于 built-in registry，可直接用 DeferredRegister。
     */
    public static final DeferredRegister<Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, SynthesisMod.MOD_ID);

    /**
     * 油砂矿自定义特征：{@code synthesis:ore_oil_sand}
     * <p>
     * JSON configured_feature 通过 {@code "type": "synthesis:ore_oil_sand"} 引用此特征。
     * 继承 {@link net.minecraft.world.level.levelgen.feature.OreFeature}，
     * 复用原版矿脉生成算法，但注册为独立类型方便后续扩展。
     * </p>
     */
    public static final DeferredHolder<Feature<?>, OilSandFeature> OIL_SAND_FEATURE =
            FEATURES.register("ore_oil_sand", () -> new OilSandFeature(OreConfiguration.CODEC));
}
