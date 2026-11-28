package com.zhushi.synthesis.util;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 规范物质 ↔ 物态变体映射表（「按 mol 声明、物态无关」方案的物态层）。
 *
 * <p><b>为什么需要</b>：反应釜配方改用 {@code input_mols} / {@code output_mols} 按
 * <b>物质的量</b>声明后，玩家投料既可能是<b>气体</b>（{@code synthesis:nitrogen}），
 * 也可能是<b>液化气</b>（{@code synthesis:liquefied_nitrogen}）。两者在化学上是同一种物质
 * （1 mol N₂ 就是 1 mol N₂），只是每桶 mB 对应的 mol 数差 2~3 个数量级
 * （见 {@link ChemUnits#molPerBucket} / {@code docs/流体摩尔表.md}）。
 * 配方只声明规范物质，匹配时由本表把「任一物态变体」都认成同一种物质，
 * 再按<b>实际物态</b>把 mol 折算成 mB（{@link ChemUnits#mBForMol}）。</p>
 *
 * <p><b>物态对</b>（气体规范态 ↔ {@code liquefied_*} 液化态，均在本模组命名空间内）：</p>
 * <pre>
 *   hydrogen          ↔ liquefied_hydrogen
 *   oxygen            ↔ liquefied_oxygen
 *   nitrogen          ↔ liquefied_nitrogen
 *   chlorine          ↔ liquefied_chlorine
 *   carbon_dioxide    ↔ liquefied_carbon_dioxide
 *   ammonia           ↔ liquefied_ammonia
 *   ethylene          ↔ liquefied_ethylene
 *   petroleum_gas     ↔ liquefied_petroleum_gas
 *   coal_gas          ↔ liquefied_coal_gas
 *   crude_coal_gas    ↔ liquefied_crude_coal_gas
 *   water_gas         ↔ liquefied_water_gas
 *   mixed_c3          ↔ liquefied_mixed_c3
 *   mixed_c4          ↔ liquefied_mixed_c4
 *   chloromethane     ↔ liquefied_chloromethane
 *   air               ↔ liquefied_air
 * </pre>
 * <p>水 / 盐酸 / 硝酸 / 碱液 / 有机液体等<b>没有物态变体</b>，本表查不到即原样返回，
 * 匹配退化为「同一种流体」——与旧 mB 配方行为一致。</p>
 *
 * <p><b>注意</b>：本类无 JEI / 客户端依赖（会被配方法、机器与 JEI 类目共用），且只持有
 * {@link ResourceLocation}、实际 {@link Fluid} 现查注册表，避免在类初始化期过早触碰注册表。</p>
 */
public final class FluidEquivalence {

    private static final String NAMESPACE = "synthesis";

    /**
     * 可气/液互换的规范物质（<b>气体态</b>的 path）。
     *
     * <p>约定液化态 id 一律是 {@code liquefied_<气体 path>}，所以只列气体一侧即可；
     * 新增液化气体时在这里加一行。</p>
     */
    private static final List<String> GASEOUS_SUBSTANCES = List.of(
            "hydrogen",
            "oxygen",
            "nitrogen",
            "chlorine",
            "carbon_dioxide",
            "ammonia",
            "ethylene",
            "petroleum_gas",
            "coal_gas",
            "crude_coal_gas",
            "water_gas",
            "mixed_c3",
            "mixed_c4",
            "chloromethane",
            "air");

    /** 气体态 id → 液化态 id */
    private static final Map<ResourceLocation, ResourceLocation> GAS_TO_LIQUID;
    /** 液化态 id → 气体态 id */
    private static final Map<ResourceLocation, ResourceLocation> LIQUID_TO_GAS;

    static {
        Map<ResourceLocation, ResourceLocation> gasToLiquid = new HashMap<>();
        Map<ResourceLocation, ResourceLocation> liquidToGas = new HashMap<>();
        for (String path : GASEOUS_SUBSTANCES) {
            ResourceLocation gasId = ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
            ResourceLocation liquidId = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "liquefied_" + path);
            gasToLiquid.put(gasId, liquidId);
            liquidToGas.put(liquidId, gasId);
        }
        GAS_TO_LIQUID = Map.copyOf(gasToLiquid);
        LIQUID_TO_GAS = Map.copyOf(liquidToGas);
    }

    private FluidEquivalence() {
    }

    /**
     * 两种流体是否表示同一种规范物质（同种流体，或同一物质的「气体 / 液化气」两个物态）。
     *
     * <p>匹配规则是<b>双向</b>的：配方声明 {@code nitrogen}、罐里是 {@code liquefied_nitrogen}
     * 成立；配方声明 {@code liquefied_nitrogen}、罐里是 {@code nitrogen} 也成立。</p>
     */
    public static boolean isEquivalent(Fluid actual, Fluid declared) {
        if (actual == null || declared == null) return false;
        if (actual == declared) return true;
        ResourceLocation actualId = BuiltInRegistries.FLUID.getKey(actual);
        ResourceLocation declaredId = BuiltInRegistries.FLUID.getKey(declared);
        if (actualId == null || declaredId == null) return false;
        if (actualId.equals(declaredId)) return true;
        // actual 是液化态、declared 是它的气体态
        if (declaredId.equals(LIQUID_TO_GAS.get(actualId))) return true;
        // actual 是气体态、declared 是它的液化态
        return declaredId.equals(GAS_TO_LIQUID.get(actualId));
    }

    /**
     * 规范态（气体态）：液化变体返回其气体 id，其它流体原样返回。
     *
     * <p>用于「配方只写了液化态、文档/显示想统一到规范态」的场合；机器产出<b>按配方声明</b>
     * 的流体走，不经过本方法（详见 {@code ReactorRecipe#outputFluids()}）。</p>
     */
    public static Fluid canonical(Fluid fluid) {
        if (fluid == null) return null;
        ResourceLocation gasId = LIQUID_TO_GAS.get(BuiltInRegistries.FLUID.getKey(fluid));
        if (gasId == null) return fluid;
        Fluid gas = BuiltInRegistries.FLUID.get(gasId);
        return gas != null ? gas : fluid;
    }

    /**
     * 与给定流体可互换的<b>另一个物态</b>（没有物态变体时返回 {@code null}）。
     *
     * <p>JEI 用：配方声明气体时给出它的液化态，让玩家一眼看到「同一 mol 数在液化状态下只占多少 mB」；
     * 反之亦然。</p>
     */
    public static Fluid phaseVariant(Fluid fluid) {
        if (fluid == null) return null;
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        if (id == null) return null;
        ResourceLocation otherId = GAS_TO_LIQUID.get(id);
        if (otherId == null) otherId = LIQUID_TO_GAS.get(id);
        if (otherId == null) return null;
        Fluid other = BuiltInRegistries.FLUID.get(otherId);
        return other == fluid ? null : other;
    }

    /**
     * 物态判定：气体返回 {@code true}。
     *
     * <p>口径与 {@link ChemUnits#molPerBucket} 的兜底一致——本模组气体流体的
     * {@code FluidType.density} 一律为负（见 {@code SynthesisFluids}），液化气 / 液体为正。
     * JEI 的「气体 / 液体」标注与「≈ mB」换算都走这里，保证显示与机器换算同一判据。</p>
     */
    public static boolean isGaseous(Fluid fluid) {
        return fluid != null && fluid.getFluidType().getDensity() < 0;
    }
}
