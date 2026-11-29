package com.zhushi.synthesis;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public class SynthesisFluids {

    public static final DeferredRegister<Fluid> FLUIDS =
            DeferredRegister.create(Registries.FLUID, SynthesisMod.MOD_ID);

    public static final DeferredRegister<FluidType> FLUID_TYPES =
            DeferredRegister.create(NeoForgeRegistries.FLUID_TYPES, SynthesisMod.MOD_ID);

    // ===================== 原油 =====================
    public static final DeferredHolder<FluidType, FluidType> CRUDE_OIL_FLUID_TYPE = FLUID_TYPES.register("crude_oil",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.crude_oil").density(1200).viscosity(6000).temperature(300),
                    tex("crude_oil_still"), tex("crude_oil_flow"), 0xF0302010));

    public static final DeferredHolder<Fluid, FlowingFluid> CRUDE_OIL = FLUIDS.register("crude_oil",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.CRUDE_OIL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CRUDE_OIL_FLOWING = FLUIDS.register("crude_oil_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.CRUDE_OIL_PROPS));
    static final BaseFlowingFluid.Properties CRUDE_OIL_PROPS = makeProps(CRUDE_OIL_FLUID_TYPE, CRUDE_OIL, CRUDE_OIL_FLOWING, SynthesisItems.CRUDE_OIL_BUCKET, SynthesisBlocks.CRUDE_OIL_BLOCK);

    // ===================== 重质油 =====================
    public static final DeferredHolder<FluidType, FluidType> HEAVY_OIL_FLUID_TYPE = FLUID_TYPES.register("heavy_oil",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.heavy_oil").density(1500).viscosity(12000).temperature(350),
                    tex("heavy_oil_still"), tex("heavy_oil_flow"), 0xF02A1000));

    public static final DeferredHolder<Fluid, FlowingFluid> HEAVY_OIL = FLUIDS.register("heavy_oil",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.HEAVY_OIL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> HEAVY_OIL_FLOWING = FLUIDS.register("heavy_oil_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.HEAVY_OIL_PROPS));
    static final BaseFlowingFluid.Properties HEAVY_OIL_PROPS = makeProps(HEAVY_OIL_FLUID_TYPE, HEAVY_OIL, HEAVY_OIL_FLOWING, SynthesisItems.HEAVY_OIL_BUCKET, SynthesisBlocks.HEAVY_OIL_BLOCK);

    // ===================== 轻质油 =====================
    public static final DeferredHolder<FluidType, FluidType> LIGHT_OIL_FLUID_TYPE = FLUID_TYPES.register("light_oil",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.light_oil").density(900).viscosity(4000).temperature(270),
                    tex("light_oil_still"), tex("light_oil_flow"), 0xF0C8A832));

    public static final DeferredHolder<Fluid, FlowingFluid> LIGHT_OIL = FLUIDS.register("light_oil",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIGHT_OIL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIGHT_OIL_FLOWING = FLUIDS.register("light_oil_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIGHT_OIL_PROPS));
    static final BaseFlowingFluid.Properties LIGHT_OIL_PROPS = makeProps(LIGHT_OIL_FLUID_TYPE, LIGHT_OIL, LIGHT_OIL_FLOWING, SynthesisItems.LIGHT_OIL_BUCKET, SynthesisBlocks.LIGHT_OIL_BLOCK);

    // ===================== 石油气（气体，负密度） =====================
    public static final DeferredHolder<FluidType, FluidType> PETROLEUM_GAS_FLUID_TYPE = FLUID_TYPES.register("petroleum_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.petroleum_gas").density(-100).viscosity(100).temperature(220),
                    tex("petroleum_gas_still"), tex("petroleum_gas_flow"), 0xF080B0D0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> PETROLEUM_GAS = FLUIDS.register("petroleum_gas",
            () -> new GasSource(SynthesisFluids.PETROLEUM_GAS_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> PETROLEUM_GAS_FLOWING = FLUIDS.register("petroleum_gas_flowing",
            () -> new GasFlowing(SynthesisFluids.PETROLEUM_GAS_PROPS));
    static final BaseFlowingFluid.Properties PETROLEUM_GAS_PROPS = makeProps(PETROLEUM_GAS_FLUID_TYPE, PETROLEUM_GAS, PETROLEUM_GAS_FLOWING, SynthesisItems.PETROLEUM_GAS_BUCKET, SynthesisBlocks.PETROLEUM_GAS_BLOCK);

    // ===================== 液化石油气 =====================
    public static final DeferredHolder<FluidType, FluidType> LPG_FLUID_TYPE = FLUID_TYPES.register("liquefied_petroleum_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_petroleum_gas").density(600).viscosity(300).temperature(200),
                    tex("lpg_still"), tex("lpg_flow"), 0xF090C8E0));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_PETROLEUM_GAS = FLUIDS.register("liquefied_petroleum_gas",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LPG_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_PETROLEUM_GAS_FLOWING = FLUIDS.register("liquefied_petroleum_gas_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LPG_PROPS));
    static final BaseFlowingFluid.Properties LPG_PROPS = makeProps(LPG_FLUID_TYPE, LIQUEFIED_PETROLEUM_GAS, LIQUEFIED_PETROLEUM_GAS_FLOWING, SynthesisItems.LPG_BUCKET, SynthesisBlocks.LPG_BLOCK);

    // ===================== 石脑油 =====================
    public static final DeferredHolder<FluidType, FluidType> NAPHTHA_FLUID_TYPE = FLUID_TYPES.register("naphtha",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.naphtha").density(800).viscosity(2000).temperature(350),
                    tex("naphtha_still"), tex("naphtha_flow"), 0xF0D4A854));

    public static final DeferredHolder<Fluid, FlowingFluid> NAPHTHA = FLUIDS.register("naphtha",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.NAPHTHA_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> NAPHTHA_FLOWING = FLUIDS.register("naphtha_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.NAPHTHA_PROPS));
    static final BaseFlowingFluid.Properties NAPHTHA_PROPS = makeProps(NAPHTHA_FLUID_TYPE, NAPHTHA, NAPHTHA_FLOWING, SynthesisItems.NAPHTHA_BUCKET, SynthesisBlocks.NAPHTHA_BLOCK);

    // ===================== 煤油 =====================
    public static final DeferredHolder<FluidType, FluidType> KEROSENE_FLUID_TYPE = FLUID_TYPES.register("kerosene",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.kerosene").density(850).viscosity(3000).temperature(400),
                    tex("kerosene_still"), tex("kerosene_flow"), 0xF0E8D878));

    public static final DeferredHolder<Fluid, FlowingFluid> KEROSENE = FLUIDS.register("kerosene",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.KEROSENE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> KEROSENE_FLOWING = FLUIDS.register("kerosene_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.KEROSENE_PROPS));
    static final BaseFlowingFluid.Properties KEROSENE_PROPS = makeProps(KEROSENE_FLUID_TYPE, KEROSENE, KEROSENE_FLOWING, SynthesisItems.KEROSENE_BUCKET, SynthesisBlocks.KEROSENE_BLOCK);

    // ===================== 柴油 =====================
    public static final DeferredHolder<FluidType, FluidType> DIESEL_FLUID_TYPE = FLUID_TYPES.register("diesel",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.diesel").density(880).viscosity(4000).temperature(420),
                    tex("diesel_still"), tex("diesel_flow"), 0xF0C8A030));

    public static final DeferredHolder<Fluid, FlowingFluid> DIESEL = FLUIDS.register("diesel",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.DIESEL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> DIESEL_FLOWING = FLUIDS.register("diesel_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.DIESEL_PROPS));
    static final BaseFlowingFluid.Properties DIESEL_PROPS = makeProps(DIESEL_FLUID_TYPE, DIESEL, DIESEL_FLOWING, SynthesisItems.DIESEL_BUCKET, SynthesisBlocks.DIESEL_BLOCK);

    // ===================== 汽油 =====================
    public static final DeferredHolder<FluidType, FluidType> GASOLINE_FLUID_TYPE = FLUID_TYPES.register("gasoline",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.gasoline").density(750).viscosity(1500).temperature(350),
                    tex("gasoline_still"), tex("gasoline_flow"), 0xF0E8D0A0));

    public static final DeferredHolder<Fluid, FlowingFluid> GASOLINE = FLUIDS.register("gasoline",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.GASOLINE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> GASOLINE_FLOWING = FLUIDS.register("gasoline_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.GASOLINE_PROPS));
    static final BaseFlowingFluid.Properties GASOLINE_PROPS = makeProps(GASOLINE_FLUID_TYPE, GASOLINE, GASOLINE_FLOWING, SynthesisItems.GASOLINE_BUCKET, SynthesisBlocks.GASOLINE_BLOCK);

    // ===================== 蜡油 =====================
    public static final DeferredHolder<FluidType, FluidType> WAX_OIL_FLUID_TYPE = FLUID_TYPES.register("wax_oil",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.wax_oil").density(1000).viscosity(8000).temperature(500),
                    tex("wax_oil_still"), tex("wax_oil_flow"), 0xF05A3A20));

    public static final DeferredHolder<Fluid, FlowingFluid> WAX_OIL = FLUIDS.register("wax_oil",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.WAX_OIL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> WAX_OIL_FLOWING = FLUIDS.register("wax_oil_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.WAX_OIL_PROPS));
    static final BaseFlowingFluid.Properties WAX_OIL_PROPS = makeProps(WAX_OIL_FLUID_TYPE, WAX_OIL, WAX_OIL_FLOWING, SynthesisItems.WAX_OIL_BUCKET, SynthesisBlocks.WAX_OIL_BLOCK);

    // ===================== 沥青 =====================
    public static final DeferredHolder<FluidType, FluidType> ASPHALT_FLUID_TYPE = FLUID_TYPES.register("asphalt",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.asphalt").density(1500).viscosity(20000).temperature(600),
                    tex("asphalt_still"), tex("asphalt_flow"), 0xF01A0A00));

    public static final DeferredHolder<Fluid, FlowingFluid> ASPHALT = FLUIDS.register("asphalt",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.ASPHALT_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ASPHALT_FLOWING = FLUIDS.register("asphalt_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.ASPHALT_PROPS));
    static final BaseFlowingFluid.Properties ASPHALT_PROPS = makeProps(ASPHALT_FLUID_TYPE, ASPHALT, ASPHALT_FLOWING, SynthesisItems.ASPHALT_BUCKET, SynthesisBlocks.ASPHALT_BLOCK);

    // ===================== 乙烯（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> ETHYLENE_FLUID_TYPE = FLUID_TYPES.register("ethylene",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.ethylene").density(-120).viscosity(80).temperature(150),
                    tex("ethylene_still"), tex("ethylene_flow"), 0xF0C8E0D0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> ETHYLENE = FLUIDS.register("ethylene",
            () -> new GasSource(SynthesisFluids.ETHYLENE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ETHYLENE_FLOWING = FLUIDS.register("ethylene_flowing",
            () -> new GasFlowing(SynthesisFluids.ETHYLENE_PROPS));
    static final BaseFlowingFluid.Properties ETHYLENE_PROPS = makeProps(ETHYLENE_FLUID_TYPE, ETHYLENE, ETHYLENE_FLOWING, SynthesisItems.ETHYLENE_BUCKET, SynthesisBlocks.ETHYLENE_BLOCK);

    // ===================== 混合三碳烃（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> MIXED_C3_FLUID_TYPE = FLUID_TYPES.register("mixed_c3",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.mixed_c3").density(-80).viscosity(90).temperature(160),
                    tex("mixed_c3_still"), tex("mixed_c3_flow"), 0xF0A0C0E0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> MIXED_C3 = FLUIDS.register("mixed_c3",
            () -> new GasSource(SynthesisFluids.MIXED_C3_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> MIXED_C3_FLOWING = FLUIDS.register("mixed_c3_flowing",
            () -> new GasFlowing(SynthesisFluids.MIXED_C3_PROPS));
    static final BaseFlowingFluid.Properties MIXED_C3_PROPS = makeProps(MIXED_C3_FLUID_TYPE, MIXED_C3, MIXED_C3_FLOWING, SynthesisItems.MIXED_C3_BUCKET, SynthesisBlocks.MIXED_C3_BLOCK);

    // ===================== 混合四碳烃（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> MIXED_C4_FLUID_TYPE = FLUID_TYPES.register("mixed_c4",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.mixed_c4").density(-60).viscosity(100).temperature(170),
                    tex("mixed_c4_still"), tex("mixed_c4_flow"), 0xF080B0E0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> MIXED_C4 = FLUIDS.register("mixed_c4",
            () -> new GasSource(SynthesisFluids.MIXED_C4_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> MIXED_C4_FLOWING = FLUIDS.register("mixed_c4_flowing",
            () -> new GasFlowing(SynthesisFluids.MIXED_C4_PROPS));
    static final BaseFlowingFluid.Properties MIXED_C4_PROPS = makeProps(MIXED_C4_FLUID_TYPE, MIXED_C4, MIXED_C4_FLOWING, SynthesisItems.MIXED_C4_BUCKET, SynthesisBlocks.MIXED_C4_BLOCK);

    // ===================== 粗苯 =====================
    public static final DeferredHolder<FluidType, FluidType> CRUDE_BENZENE_FLUID_TYPE = FLUID_TYPES.register("crude_benzene",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.crude_benzene").density(900).viscosity(1500).temperature(300),
                    tex("crude_benzene_still"), tex("crude_benzene_flow"), 0xF0D0C8A8));

    public static final DeferredHolder<Fluid, FlowingFluid> CRUDE_BENZENE = FLUIDS.register("crude_benzene",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.CRUDE_BENZENE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CRUDE_BENZENE_FLOWING = FLUIDS.register("crude_benzene_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.CRUDE_BENZENE_PROPS));
    static final BaseFlowingFluid.Properties CRUDE_BENZENE_PROPS = makeProps(CRUDE_BENZENE_FLUID_TYPE, CRUDE_BENZENE, CRUDE_BENZENE_FLOWING, SynthesisItems.CRUDE_BENZENE_BUCKET, SynthesisBlocks.CRUDE_BENZENE_BLOCK);

    // ===================== 润滑油 =====================
    public static final DeferredHolder<FluidType, FluidType> LUBRICATING_OIL_FLUID_TYPE = FLUID_TYPES.register("lubricating_oil",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.lubricating_oil").density(950).viscosity(6000).temperature(400),
                    tex("lubricating_oil_still"), tex("lubricating_oil_flow"), 0xF0B09860));

    public static final DeferredHolder<Fluid, FlowingFluid> LUBRICATING_OIL = FLUIDS.register("lubricating_oil",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LUBRICATING_OIL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LUBRICATING_OIL_FLOWING = FLUIDS.register("lubricating_oil_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LUBRICATING_OIL_PROPS));
    static final BaseFlowingFluid.Properties LUBRICATING_OIL_PROPS = makeProps(LUBRICATING_OIL_FLUID_TYPE, LUBRICATING_OIL, LUBRICATING_OIL_FLOWING, SynthesisItems.LUBRICATING_OIL_BUCKET, SynthesisBlocks.LUBRICATING_OIL_BLOCK);

    // ===================== 粗煤气（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> CRUDE_COAL_GAS_FLUID_TYPE = FLUID_TYPES.register("crude_coal_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.crude_coal_gas").density(-120).viscosity(80).temperature(200),
                    tex("crude_coal_gas_still"), tex("crude_coal_gas_flow"), 0xF0C0A080, true));

    public static final DeferredHolder<Fluid, FlowingFluid> CRUDE_COAL_GAS = FLUIDS.register("crude_coal_gas",
            () -> new GasSource(SynthesisFluids.CRUDE_COAL_GAS_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CRUDE_COAL_GAS_FLOWING = FLUIDS.register("crude_coal_gas_flowing",
            () -> new GasFlowing(SynthesisFluids.CRUDE_COAL_GAS_PROPS));
    static final BaseFlowingFluid.Properties CRUDE_COAL_GAS_PROPS = makeProps(CRUDE_COAL_GAS_FLUID_TYPE, CRUDE_COAL_GAS, CRUDE_COAL_GAS_FLOWING, SynthesisItems.CRUDE_COAL_GAS_BUCKET, SynthesisBlocks.CRUDE_COAL_GAS_BLOCK);

    // ===================== 煤焦油 =====================
    public static final DeferredHolder<FluidType, FluidType> COAL_TAR_FLUID_TYPE = FLUID_TYPES.register("coal_tar",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.coal_tar").density(1300).viscosity(15000).temperature(500),
                    tex("coal_tar_still"), tex("coal_tar_flow"), 0xF01A1008));

    public static final DeferredHolder<Fluid, FlowingFluid> COAL_TAR = FLUIDS.register("coal_tar",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.COAL_TAR_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> COAL_TAR_FLOWING = FLUIDS.register("coal_tar_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.COAL_TAR_PROPS));
    static final BaseFlowingFluid.Properties COAL_TAR_PROPS = makeProps(COAL_TAR_FLUID_TYPE, COAL_TAR, COAL_TAR_FLOWING, SynthesisItems.COAL_TAR_BUCKET, SynthesisBlocks.COAL_TAR_BLOCK);

    // ===================== 煤气（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> COAL_GAS_FLUID_TYPE = FLUID_TYPES.register("coal_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.coal_gas").density(-110).viscosity(70).temperature(180),
                    tex("coal_gas_still"), tex("coal_gas_flow"), 0xF0E0E8F0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> COAL_GAS = FLUIDS.register("coal_gas",
            () -> new GasSource(SynthesisFluids.COAL_GAS_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> COAL_GAS_FLOWING = FLUIDS.register("coal_gas_flowing",
            () -> new GasFlowing(SynthesisFluids.COAL_GAS_PROPS));
    static final BaseFlowingFluid.Properties COAL_GAS_PROPS = makeProps(COAL_GAS_FLUID_TYPE, COAL_GAS, COAL_GAS_FLOWING, SynthesisItems.COAL_GAS_BUCKET, SynthesisBlocks.COAL_GAS_BLOCK);

    // ===================== 液化乙烯 =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_ETHYLENE_FLUID_TYPE = FLUID_TYPES.register("liquefied_ethylene",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_ethylene").density(600).viscosity(300).temperature(140),
                    tex("liquefied_ethylene_still"), tex("liquefied_ethylene_flow"), 0xF0A0E0C0));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_ETHYLENE = FLUIDS.register("liquefied_ethylene",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_ETHYLENE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_ETHYLENE_FLOWING = FLUIDS.register("liquefied_ethylene_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_ETHYLENE_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_ETHYLENE_PROPS = makeProps(LIQUEFIED_ETHYLENE_FLUID_TYPE, LIQUEFIED_ETHYLENE, LIQUEFIED_ETHYLENE_FLOWING, SynthesisItems.LIQUEFIED_ETHYLENE_BUCKET, SynthesisBlocks.LIQUEFIED_ETHYLENE_BLOCK);

    // ===================== 水煤气（合成气） =====================
    public static final DeferredHolder<FluidType, FluidType> WATER_GAS_FLUID_TYPE = FLUID_TYPES.register("water_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.water_gas").density(-110).viscosity(70).temperature(250),
                    tex("water_gas_still"), tex("water_gas_flow"), 0xF0C8E0D8, true));

    public static final DeferredHolder<Fluid, FlowingFluid> WATER_GAS = FLUIDS.register("water_gas",
            () -> new GasSource(SynthesisFluids.WATER_GAS_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> WATER_GAS_FLOWING = FLUIDS.register("water_gas_flowing",
            () -> new GasFlowing(SynthesisFluids.WATER_GAS_PROPS));
    static final BaseFlowingFluid.Properties WATER_GAS_PROPS = makeProps(WATER_GAS_FLUID_TYPE, WATER_GAS, WATER_GAS_FLOWING, SynthesisItems.WATER_GAS_BUCKET, SynthesisBlocks.WATER_GAS_BLOCK);

    // ===================== 液化煤气 =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_COAL_GAS_FLUID_TYPE = FLUID_TYPES.register("liquefied_coal_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_coal_gas").density(600).viscosity(300).temperature(180),
                    tex("liquefied_coal_gas_still"), tex("liquefied_coal_gas_flow"), 0xF0D0E0F0));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_COAL_GAS = FLUIDS.register("liquefied_coal_gas",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_COAL_GAS_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_COAL_GAS_FLOWING = FLUIDS.register("liquefied_coal_gas_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_COAL_GAS_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_COAL_GAS_PROPS = makeProps(LIQUEFIED_COAL_GAS_FLUID_TYPE, LIQUEFIED_COAL_GAS, LIQUEFIED_COAL_GAS_FLOWING, SynthesisItems.LIQUEFIED_COAL_GAS_BUCKET, SynthesisBlocks.LIQUEFIED_COAL_GAS_BLOCK);

    // ===================== 空气（气体，模仿煤气材质改色） =====================
    public static final DeferredHolder<FluidType, FluidType> AIR_FLUID_TYPE = FLUID_TYPES.register("air",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.air").density(-200).viscosity(50).temperature(300),
                    tex("coal_gas_still"), tex("coal_gas_flow"), 0xF0F0F8FF, true));

    public static final DeferredHolder<Fluid, FlowingFluid> AIR = FLUIDS.register("air",
            () -> new GasSource(SynthesisFluids.AIR_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> AIR_FLOWING = FLUIDS.register("air_flowing",
            () -> new GasFlowing(SynthesisFluids.AIR_PROPS));
    static final BaseFlowingFluid.Properties AIR_PROPS = new BaseFlowingFluid.Properties(AIR_FLUID_TYPE, AIR, AIR_FLOWING)
            .slopeFindDistance(2).levelDecreasePerBlock(2).tickRate(10);

    // ===================== 液化空气（液体，模仿液化气体材质改色） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_AIR_FLUID_TYPE = FLUID_TYPES.register("liquefied_air",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_air").density(500).viscosity(300).temperature(50),
                    tex("lpg_still"), tex("lpg_flow"), 0xF0B8D8FF, false));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_AIR = FLUIDS.register("liquefied_air",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_AIR_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_AIR_FLOWING = FLUIDS.register("liquefied_air_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_AIR_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_AIR_PROPS = makeProps(LIQUEFIED_AIR_FLUID_TYPE, LIQUEFIED_AIR, LIQUEFIED_AIR_FLOWING, SynthesisItems.LIQUEFIED_AIR_BUCKET, SynthesisBlocks.LIQUEFIED_AIR_BLOCK);

    // ===================== 氧气（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> OXYGEN_FLUID_TYPE = FLUID_TYPES.register("oxygen",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.oxygen").density(-100).viscosity(80).temperature(300),
                    tex("oxygen_still"), tex("oxygen_flow"), 0xF0D0E0F0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> OXYGEN = FLUIDS.register("oxygen",
            () -> new GasSource(SynthesisFluids.OXYGEN_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> OXYGEN_FLOWING = FLUIDS.register("oxygen_flowing",
            () -> new GasFlowing(SynthesisFluids.OXYGEN_PROPS));
    static final BaseFlowingFluid.Properties OXYGEN_PROPS = makeProps(OXYGEN_FLUID_TYPE, OXYGEN, OXYGEN_FLOWING, SynthesisItems.OXYGEN_BUCKET, SynthesisBlocks.OXYGEN_BLOCK);

    // ===================== 液化氧气（液体） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_OXYGEN_FLUID_TYPE = FLUID_TYPES.register("liquefied_oxygen",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_oxygen").density(650).viscosity(250).temperature(60),
                    tex("liquefied_oxygen_still"), tex("liquefied_oxygen_flow"), 0xF07FC0FF, false));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_OXYGEN = FLUIDS.register("liquefied_oxygen",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_OXYGEN_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_OXYGEN_FLOWING = FLUIDS.register("liquefied_oxygen_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_OXYGEN_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_OXYGEN_PROPS = makeProps(LIQUEFIED_OXYGEN_FLUID_TYPE, LIQUEFIED_OXYGEN, LIQUEFIED_OXYGEN_FLOWING, SynthesisItems.LIQUEFIED_OXYGEN_BUCKET, SynthesisBlocks.LIQUEFIED_OXYGEN_BLOCK);

    // ===================== 氮气（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> NITROGEN_FLUID_TYPE = FLUID_TYPES.register("nitrogen",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.nitrogen").density(-100).viscosity(70).temperature(300),
                    tex("nitrogen_still"), tex("nitrogen_flow"), 0xF0E0E8F0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> NITROGEN = FLUIDS.register("nitrogen",
            () -> new GasSource(SynthesisFluids.NITROGEN_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> NITROGEN_FLOWING = FLUIDS.register("nitrogen_flowing",
            () -> new GasFlowing(SynthesisFluids.NITROGEN_PROPS));
    static final BaseFlowingFluid.Properties NITROGEN_PROPS = makeProps(NITROGEN_FLUID_TYPE, NITROGEN, NITROGEN_FLOWING, SynthesisItems.NITROGEN_BUCKET, SynthesisBlocks.NITROGEN_BLOCK);

    // ===================== 液化氮气（液体） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_NITROGEN_FLUID_TYPE = FLUID_TYPES.register("liquefied_nitrogen",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_nitrogen").density(600).viscosity(200).temperature(60),
                    tex("liquefied_nitrogen_still"), tex("liquefied_nitrogen_flow"), 0xF0B8D0E8, false));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_NITROGEN = FLUIDS.register("liquefied_nitrogen",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_NITROGEN_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_NITROGEN_FLOWING = FLUIDS.register("liquefied_nitrogen_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_NITROGEN_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_NITROGEN_PROPS = makeProps(LIQUEFIED_NITROGEN_FLUID_TYPE, LIQUEFIED_NITROGEN, LIQUEFIED_NITROGEN_FLOWING, SynthesisItems.LIQUEFIED_NITROGEN_BUCKET, SynthesisBlocks.LIQUEFIED_NITROGEN_BLOCK);

    // ===================== 氢气（气体，无液化态） =====================
    public static final DeferredHolder<FluidType, FluidType> HYDROGEN_FLUID_TYPE = FLUID_TYPES.register("hydrogen",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.hydrogen").density(-150).viscosity(50).temperature(300),
                    tex("hydrogen_still"), tex("hydrogen_flow"), 0xF0E0F0F0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> HYDROGEN = FLUIDS.register("hydrogen",
            () -> new GasSource(SynthesisFluids.HYDROGEN_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> HYDROGEN_FLOWING = FLUIDS.register("hydrogen_flowing",
            () -> new GasFlowing(SynthesisFluids.HYDROGEN_PROPS));
    static final BaseFlowingFluid.Properties HYDROGEN_PROPS = makeProps(HYDROGEN_FLUID_TYPE, HYDROGEN, HYDROGEN_FLOWING, SynthesisItems.HYDROGEN_BUCKET, SynthesisBlocks.HYDROGEN_BLOCK);

    // ===================== 二氧化碳（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> CARBON_DIOXIDE_FLUID_TYPE = FLUID_TYPES.register("carbon_dioxide",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.carbon_dioxide").density(-50).viscosity(90).temperature(300),
                    tex("carbon_dioxide_still"), tex("carbon_dioxide_flow"), 0xF0D8D8D8, true));

    public static final DeferredHolder<Fluid, FlowingFluid> CARBON_DIOXIDE = FLUIDS.register("carbon_dioxide",
            () -> new GasSource(SynthesisFluids.CARBON_DIOXIDE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CARBON_DIOXIDE_FLOWING = FLUIDS.register("carbon_dioxide_flowing",
            () -> new GasFlowing(SynthesisFluids.CARBON_DIOXIDE_PROPS));
    static final BaseFlowingFluid.Properties CARBON_DIOXIDE_PROPS = makeProps(CARBON_DIOXIDE_FLUID_TYPE, CARBON_DIOXIDE, CARBON_DIOXIDE_FLOWING, SynthesisItems.CARBON_DIOXIDE_BUCKET, SynthesisBlocks.CARBON_DIOXIDE_BLOCK);

    // ===================== 液化二氧化碳（液体） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_CARBON_DIOXIDE_FLUID_TYPE = FLUID_TYPES.register("liquefied_carbon_dioxide",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_carbon_dioxide").density(700).viscosity(300).temperature(150),
                    tex("liquefied_carbon_dioxide_still"), tex("liquefied_carbon_dioxide_flow"), 0xF0C0D0E0, false));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CARBON_DIOXIDE = FLUIDS.register("liquefied_carbon_dioxide",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_CARBON_DIOXIDE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CARBON_DIOXIDE_FLOWING = FLUIDS.register("liquefied_carbon_dioxide_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_CARBON_DIOXIDE_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_CARBON_DIOXIDE_PROPS = makeProps(LIQUEFIED_CARBON_DIOXIDE_FLUID_TYPE, LIQUEFIED_CARBON_DIOXIDE, LIQUEFIED_CARBON_DIOXIDE_FLOWING, SynthesisItems.LIQUEFIED_CARBON_DIOXIDE_BUCKET, SynthesisBlocks.LIQUEFIED_CARBON_DIOXIDE_BLOCK);

    // ===================== 氨气（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> AMMONIA_FLUID_TYPE = FLUID_TYPES.register("ammonia",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.ammonia").density(-90).viscosity(60).temperature(300),
                    tex("ammonia_still"), tex("ammonia_flow"), 0xF0D8E8C0, true));

    public static final DeferredHolder<Fluid, FlowingFluid> AMMONIA = FLUIDS.register("ammonia",
            () -> new GasSource(SynthesisFluids.AMMONIA_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> AMMONIA_FLOWING = FLUIDS.register("ammonia_flowing",
            () -> new GasFlowing(SynthesisFluids.AMMONIA_PROPS));
    static final BaseFlowingFluid.Properties AMMONIA_PROPS = makeProps(AMMONIA_FLUID_TYPE, AMMONIA, AMMONIA_FLOWING, SynthesisItems.AMMONIA_BUCKET, SynthesisBlocks.AMMONIA_BLOCK);

    // ===================== 液化氨气（液体） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_AMMONIA_FLUID_TYPE = FLUID_TYPES.register("liquefied_ammonia",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_ammonia").density(500).viscosity(250).temperature(100),
                    tex("liquefied_ammonia_still"), tex("liquefied_ammonia_flow"), 0xF0C8E0B8, false));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_AMMONIA = FLUIDS.register("liquefied_ammonia",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_AMMONIA_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_AMMONIA_FLOWING = FLUIDS.register("liquefied_ammonia_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_AMMONIA_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_AMMONIA_PROPS = makeProps(LIQUEFIED_AMMONIA_FLUID_TYPE, LIQUEFIED_AMMONIA, LIQUEFIED_AMMONIA_FLOWING, SynthesisItems.LIQUEFIED_AMMONIA_BUCKET, SynthesisBlocks.LIQUEFIED_AMMONIA_BLOCK);

    // ===================== 盐水（氯碱前置） =====================
    public static final DeferredHolder<FluidType, FluidType> BRINE_FLUID_TYPE = FLUID_TYPES.register("brine",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.brine").density(1100).viscosity(1200).temperature(300),
                    tex("brine_still"), tex("brine_flow"), 0xF0C6DAE6));

    public static final DeferredHolder<Fluid, FlowingFluid> BRINE = FLUIDS.register("brine",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.BRINE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> BRINE_FLOWING = FLUIDS.register("brine_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.BRINE_PROPS));
    static final BaseFlowingFluid.Properties BRINE_PROPS = makeProps(BRINE_FLUID_TYPE, BRINE, BRINE_FLOWING, SynthesisItems.BRINE_BUCKET, SynthesisBlocks.BRINE_BLOCK);

    // ===================== 氯气（气体） =====================
    public static final DeferredHolder<FluidType, FluidType> CHLORINE_FLUID_TYPE = FLUID_TYPES.register("chlorine",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.chlorine").density(-80).viscosity(60).temperature(250),
                    tex("chlorine_still"), tex("chlorine_flow"), 0xF0D2D96B, true));

    public static final DeferredHolder<Fluid, FlowingFluid> CHLORINE = FLUIDS.register("chlorine",
            () -> new GasSource(SynthesisFluids.CHLORINE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CHLORINE_FLOWING = FLUIDS.register("chlorine_flowing",
            () -> new GasFlowing(SynthesisFluids.CHLORINE_PROPS));
    static final BaseFlowingFluid.Properties CHLORINE_PROPS = makeProps(CHLORINE_FLUID_TYPE, CHLORINE, CHLORINE_FLOWING, SynthesisItems.CHLORINE_BUCKET, SynthesisBlocks.CHLORINE_BLOCK);

    // ===================== 烧碱溶液 =====================
    public static final DeferredHolder<FluidType, FluidType> NAOH_SOLUTION_FLUID_TYPE = FLUID_TYPES.register("naoh_solution",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.naoh_solution").density(1200).viscosity(2000).temperature(300),
                    tex("naoh_solution_still"), tex("naoh_solution_flow"), 0xF0CFE6E2));

    public static final DeferredHolder<Fluid, FlowingFluid> NAOH_SOLUTION = FLUIDS.register("naoh_solution",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.NAOH_SOLUTION_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> NAOH_SOLUTION_FLOWING = FLUIDS.register("naoh_solution_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.NAOH_SOLUTION_PROPS));
    static final BaseFlowingFluid.Properties NAOH_SOLUTION_PROPS = makeProps(NAOH_SOLUTION_FLUID_TYPE, NAOH_SOLUTION, NAOH_SOLUTION_FLOWING, SynthesisItems.NAOH_SOLUTION_BUCKET, SynthesisBlocks.NAOH_SOLUTION_BLOCK);

    // ===================== 盐酸 =====================
    public static final DeferredHolder<FluidType, FluidType> HYDROCHLORIC_ACID_FLUID_TYPE = FLUID_TYPES.register("hydrochloric_acid",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.hydrochloric_acid").density(1100).viscosity(1000).temperature(300),
                    tex("hydrochloric_acid_still"), tex("hydrochloric_acid_flow"), 0xF0DED9A0));

    public static final DeferredHolder<Fluid, FlowingFluid> HYDROCHLORIC_ACID = FLUIDS.register("hydrochloric_acid",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.HYDROCHLORIC_ACID_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> HYDROCHLORIC_ACID_FLOWING = FLUIDS.register("hydrochloric_acid_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.HYDROCHLORIC_ACID_PROPS));
    static final BaseFlowingFluid.Properties HYDROCHLORIC_ACID_PROPS = makeProps(HYDROCHLORIC_ACID_FLUID_TYPE, HYDROCHLORIC_ACID, HYDROCHLORIC_ACID_FLOWING, SynthesisItems.HYDROCHLORIC_ACID_BUCKET, SynthesisBlocks.HYDROCHLORIC_ACID_BLOCK);

    // ===================== 漂白液 =====================
    public static final DeferredHolder<FluidType, FluidType> BLEACH_FLUID_TYPE = FLUID_TYPES.register("bleach",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.bleach").density(1050).viscosity(800).temperature(300),
                    tex("bleach_still"), tex("bleach_flow"), 0xF0E9F2E2));

    public static final DeferredHolder<Fluid, FlowingFluid> BLEACH = FLUIDS.register("bleach",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.BLEACH_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> BLEACH_FLOWING = FLUIDS.register("bleach_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.BLEACH_PROPS));
    static final BaseFlowingFluid.Properties BLEACH_PROPS = makeProps(BLEACH_FLUID_TYPE, BLEACH, BLEACH_FLOWING, SynthesisItems.BLEACH_BUCKET, SynthesisBlocks.BLEACH_BLOCK);

    // ===================== 粘胶（粘胶链，极高粘度） =====================
    public static final DeferredHolder<FluidType, FluidType> VISCOSE_FLUID_TYPE = FLUID_TYPES.register("viscose",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.viscose").density(1300).viscosity(18000).temperature(300),
                    tex("viscose_still"), tex("viscose_flow"), 0xF0D8C87A));

    public static final DeferredHolder<Fluid, FlowingFluid> VISCOSE = FLUIDS.register("viscose",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.VISCOSE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> VISCOSE_FLOWING = FLUIDS.register("viscose_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.VISCOSE_PROPS));
    static final BaseFlowingFluid.Properties VISCOSE_PROPS = makeProps(VISCOSE_FLUID_TYPE, VISCOSE, VISCOSE_FLOWING, SynthesisItems.VISCOSE_BUCKET, SynthesisBlocks.VISCOSE_BLOCK);

    // ===================== 硝酸（氨氧化） =====================
    public static final DeferredHolder<FluidType, FluidType> NITRIC_ACID_FLUID_TYPE = FLUID_TYPES.register("nitric_acid",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.nitric_acid").density(1500).viscosity(1000).temperature(300),
                    tex("nitric_acid_still"), tex("nitric_acid_flow"), 0xF0E6DE9A));

    public static final DeferredHolder<Fluid, FlowingFluid> NITRIC_ACID = FLUIDS.register("nitric_acid",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.NITRIC_ACID_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> NITRIC_ACID_FLOWING = FLUIDS.register("nitric_acid_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.NITRIC_ACID_PROPS));
    static final BaseFlowingFluid.Properties NITRIC_ACID_PROPS = makeProps(NITRIC_ACID_FLUID_TYPE, NITRIC_ACID, NITRIC_ACID_FLOWING, SynthesisItems.NITRIC_ACID_BUCKET, SynthesisBlocks.NITRIC_ACID_BLOCK);

    // ===================== 液化氢气（液氢，浅蓝白） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_HYDROGEN_FLUID_TYPE = FLUID_TYPES.register("liquefied_hydrogen",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_hydrogen").density(70).viscosity(120).temperature(20),
                    tex("liquefied_hydrogen_still"), tex("liquefied_hydrogen_flow"), 0xF0E0F0FF));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_HYDROGEN = FLUIDS.register("liquefied_hydrogen",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_HYDROGEN_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_HYDROGEN_FLOWING = FLUIDS.register("liquefied_hydrogen_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_HYDROGEN_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_HYDROGEN_PROPS = makeProps(LIQUEFIED_HYDROGEN_FLUID_TYPE, LIQUEFIED_HYDROGEN, LIQUEFIED_HYDROGEN_FLOWING, SynthesisItems.LIQUEFIED_HYDROGEN_BUCKET, SynthesisBlocks.LIQUEFIED_HYDROGEN_BLOCK);

    // ===================== 液化氯气（液氯，黄绿） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_CHLORINE_FLUID_TYPE = FLUID_TYPES.register("liquefied_chlorine",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_chlorine").density(1450).viscosity(400).temperature(240),
                    tex("liquefied_chlorine_still"), tex("liquefied_chlorine_flow"), 0xF0F0FFC8));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CHLORINE = FLUIDS.register("liquefied_chlorine",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_CHLORINE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CHLORINE_FLOWING = FLUIDS.register("liquefied_chlorine_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_CHLORINE_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_CHLORINE_PROPS = makeProps(LIQUEFIED_CHLORINE_FLUID_TYPE, LIQUEFIED_CHLORINE, LIQUEFIED_CHLORINE_FLOWING, SynthesisItems.LIQUEFIED_CHLORINE_BUCKET, SynthesisBlocks.LIQUEFIED_CHLORINE_BLOCK);

    // ===================== 液态水煤气（灰蓝） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_WATER_GAS_FLUID_TYPE = FLUID_TYPES.register("liquefied_water_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_water_gas").density(600).viscosity(280).temperature(200),
                    tex("liquefied_water_gas_still"), tex("liquefied_water_gas_flow"), 0xF0D0E0F0));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_WATER_GAS = FLUIDS.register("liquefied_water_gas",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_WATER_GAS_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_WATER_GAS_FLOWING = FLUIDS.register("liquefied_water_gas_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_WATER_GAS_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_WATER_GAS_PROPS = makeProps(LIQUEFIED_WATER_GAS_FLUID_TYPE, LIQUEFIED_WATER_GAS, LIQUEFIED_WATER_GAS_FLOWING, SynthesisItems.LIQUEFIED_WATER_GAS_BUCKET, SynthesisBlocks.LIQUEFIED_WATER_GAS_BLOCK);

    // ===================== 液态粗煤气（深灰） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_CRUDE_COAL_GAS_FLUID_TYPE = FLUID_TYPES.register("liquefied_crude_coal_gas",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_crude_coal_gas").density(700).viscosity(500).temperature(220),
                    tex("liquefied_crude_coal_gas_still"), tex("liquefied_crude_coal_gas_flow"), 0xF0B8B8C0));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CRUDE_COAL_GAS = FLUIDS.register("liquefied_crude_coal_gas",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_CRUDE_COAL_GAS_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CRUDE_COAL_GAS_FLOWING = FLUIDS.register("liquefied_crude_coal_gas_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_CRUDE_COAL_GAS_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_CRUDE_COAL_GAS_PROPS = makeProps(LIQUEFIED_CRUDE_COAL_GAS_FLUID_TYPE, LIQUEFIED_CRUDE_COAL_GAS, LIQUEFIED_CRUDE_COAL_GAS_FLOWING, SynthesisItems.LIQUEFIED_CRUDE_COAL_GAS_BUCKET, SynthesisBlocks.LIQUEFIED_CRUDE_COAL_GAS_BLOCK);

    // ===================== 液态混合三碳烃（橙） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_MIXED_C3_FLUID_TYPE = FLUID_TYPES.register("liquefied_mixed_c3",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_mixed_c3").density(600).viscosity(300).temperature(230),
                    tex("liquefied_mixed_c3_still"), tex("liquefied_mixed_c3_flow"), 0xF0F0D0A0));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_MIXED_C3 = FLUIDS.register("liquefied_mixed_c3",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_MIXED_C3_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_MIXED_C3_FLOWING = FLUIDS.register("liquefied_mixed_c3_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_MIXED_C3_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_MIXED_C3_PROPS = makeProps(LIQUEFIED_MIXED_C3_FLUID_TYPE, LIQUEFIED_MIXED_C3, LIQUEFIED_MIXED_C3_FLOWING, SynthesisItems.LIQUEFIED_MIXED_C3_BUCKET, SynthesisBlocks.LIQUEFIED_MIXED_C3_BLOCK);

    // ===================== 液态混合四碳烃（深橙） =====================
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_MIXED_C4_FLUID_TYPE = FLUID_TYPES.register("liquefied_mixed_c4",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_mixed_c4").density(620).viscosity(350).temperature(250),
                    tex("liquefied_mixed_c4_still"), tex("liquefied_mixed_c4_flow"), 0xF0E8B880));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_MIXED_C4 = FLUIDS.register("liquefied_mixed_c4",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_MIXED_C4_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_MIXED_C4_FLOWING = FLUIDS.register("liquefied_mixed_c4_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_MIXED_C4_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_MIXED_C4_PROPS = makeProps(LIQUEFIED_MIXED_C4_FLUID_TYPE, LIQUEFIED_MIXED_C4, LIQUEFIED_MIXED_C4_FLOWING, SynthesisItems.LIQUEFIED_MIXED_C4_BUCKET, SynthesisBlocks.LIQUEFIED_MIXED_C4_BLOCK);

    // ===================== 有机合成常温液体（检测系统采样用） =====================
    // 6 种常温有机液体：id 与 data/synthesis/substance/<id>.json 同名，SynthesisSubstances.byFluid 可自动关联。

    // ---- 甲醇 CH4O ----
    public static final DeferredHolder<FluidType, FluidType> METHANOL_FLUID_TYPE = FLUID_TYPES.register("methanol",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.methanol").density(792).viscosity(600).temperature(300),
                    tex("methanol_still"), tex("methanol_flow"), 0xF0E8EEF2));

    public static final DeferredHolder<Fluid, FlowingFluid> METHANOL = FLUIDS.register("methanol",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.METHANOL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> METHANOL_FLOWING = FLUIDS.register("methanol_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.METHANOL_PROPS));
    static final BaseFlowingFluid.Properties METHANOL_PROPS = makeProps(METHANOL_FLUID_TYPE, METHANOL, METHANOL_FLOWING, SynthesisItems.METHANOL_BUCKET, SynthesisBlocks.METHANOL_BLOCK);

    // ---- 乙醇 C2H6O ----
    public static final DeferredHolder<FluidType, FluidType> ETHANOL_FLUID_TYPE = FLUID_TYPES.register("ethanol",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.ethanol").density(789).viscosity(1200).temperature(300),
                    tex("ethanol_still"), tex("ethanol_flow"), 0xF0E8C87A));

    public static final DeferredHolder<Fluid, FlowingFluid> ETHANOL = FLUIDS.register("ethanol",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.ETHANOL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ETHANOL_FLOWING = FLUIDS.register("ethanol_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.ETHANOL_PROPS));
    static final BaseFlowingFluid.Properties ETHANOL_PROPS = makeProps(ETHANOL_FLUID_TYPE, ETHANOL, ETHANOL_FLOWING, SynthesisItems.ETHANOL_BUCKET, SynthesisBlocks.ETHANOL_BLOCK);

    // ---- 丙酮 C3H6O ----
    public static final DeferredHolder<FluidType, FluidType> ACETONE_FLUID_TYPE = FLUID_TYPES.register("acetone",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.acetone").density(784).viscosity(320).temperature(300),
                    tex("acetone_still"), tex("acetone_flow"), 0xF0EAF2F2));

    public static final DeferredHolder<Fluid, FlowingFluid> ACETONE = FLUIDS.register("acetone",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.ACETONE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ACETONE_FLOWING = FLUIDS.register("acetone_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.ACETONE_PROPS));
    static final BaseFlowingFluid.Properties ACETONE_PROPS = makeProps(ACETONE_FLUID_TYPE, ACETONE, ACETONE_FLOWING, SynthesisItems.ACETONE_BUCKET, SynthesisBlocks.ACETONE_BLOCK);

    // ---- 苯 C6H6 ----
    public static final DeferredHolder<FluidType, FluidType> BENZENE_FLUID_TYPE = FLUID_TYPES.register("benzene",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.benzene").density(876).viscosity(650).temperature(300),
                    tex("benzene_still"), tex("benzene_flow"), 0xF0DDE6F0));

    public static final DeferredHolder<Fluid, FlowingFluid> BENZENE = FLUIDS.register("benzene",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.BENZENE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> BENZENE_FLOWING = FLUIDS.register("benzene_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.BENZENE_PROPS));
    static final BaseFlowingFluid.Properties BENZENE_PROPS = makeProps(BENZENE_FLUID_TYPE, BENZENE, BENZENE_FLOWING, SynthesisItems.BENZENE_BUCKET, SynthesisBlocks.BENZENE_BLOCK);

    // ---- 甲苯 C7H8 ----
    public static final DeferredHolder<FluidType, FluidType> TOLUENE_FLUID_TYPE = FLUID_TYPES.register("toluene",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.toluene").density(867).viscosity(590).temperature(300),
                    tex("toluene_still"), tex("toluene_flow"), 0xF0E2E4EE));

    public static final DeferredHolder<Fluid, FlowingFluid> TOLUENE = FLUIDS.register("toluene",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.TOLUENE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> TOLUENE_FLOWING = FLUIDS.register("toluene_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.TOLUENE_PROPS));
    static final BaseFlowingFluid.Properties TOLUENE_PROPS = makeProps(TOLUENE_FLUID_TYPE, TOLUENE, TOLUENE_FLOWING, SynthesisItems.TOLUENE_BUCKET, SynthesisBlocks.TOLUENE_BLOCK);

    // ---- 乙酸乙酯 C4H8O2 ----
    public static final DeferredHolder<FluidType, FluidType> ETHYL_ACETATE_FLUID_TYPE = FLUID_TYPES.register("ethyl_acetate",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.ethyl_acetate").density(902).viscosity(440).temperature(300),
                    tex("ethyl_acetate_still"), tex("ethyl_acetate_flow"), 0xF0F0E8C0));

    public static final DeferredHolder<Fluid, FlowingFluid> ETHYL_ACETATE = FLUIDS.register("ethyl_acetate",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.ETHYL_ACETATE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ETHYL_ACETATE_FLOWING = FLUIDS.register("ethyl_acetate_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.ETHYL_ACETATE_PROPS));
    static final BaseFlowingFluid.Properties ETHYL_ACETATE_PROPS = makeProps(ETHYL_ACETATE_FLUID_TYPE, ETHYL_ACETATE, ETHYL_ACETATE_FLOWING, SynthesisItems.ETHYL_ACETATE_BUCKET, SynthesisBlocks.ETHYL_ACETATE_BLOCK);

    // ---- 乙醛 CH3CHO（易挥发液体） ----
    public static final DeferredHolder<FluidType, FluidType> ACETALDEHYDE_FLUID_TYPE = FLUID_TYPES.register("acetaldehyde",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.acetaldehyde").density(788).viscosity(250).temperature(300),
                    tex("acetaldehyde_still"), tex("acetaldehyde_flow"), 0xF0ECF1F3));

    public static final DeferredHolder<Fluid, FlowingFluid> ACETALDEHYDE = FLUIDS.register("acetaldehyde",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.ACETALDEHYDE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ACETALDEHYDE_FLOWING = FLUIDS.register("acetaldehyde_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.ACETALDEHYDE_PROPS));
    static final BaseFlowingFluid.Properties ACETALDEHYDE_PROPS = makeProps(ACETALDEHYDE_FLUID_TYPE, ACETALDEHYDE, ACETALDEHYDE_FLOWING, SynthesisItems.ACETALDEHYDE_BUCKET, SynthesisBlocks.ACETALDEHYDE_BLOCK);

    // ---- 乙酸 CH3COOH（腐蚀性液体） ----
    public static final DeferredHolder<FluidType, FluidType> ACETIC_ACID_FLUID_TYPE = FLUID_TYPES.register("acetic_acid",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.acetic_acid").density(1049).viscosity(1400).temperature(300),
                    tex("acetic_acid_still"), tex("acetic_acid_flow"), 0xF0F2EAC8));

    public static final DeferredHolder<Fluid, FlowingFluid> ACETIC_ACID = FLUIDS.register("acetic_acid",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.ACETIC_ACID_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ACETIC_ACID_FLOWING = FLUIDS.register("acetic_acid_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.ACETIC_ACID_PROPS));
    static final BaseFlowingFluid.Properties ACETIC_ACID_PROPS = makeProps(ACETIC_ACID_FLUID_TYPE, ACETIC_ACID, ACETIC_ACID_FLOWING, SynthesisItems.ACETIC_ACID_BUCKET, SynthesisBlocks.ACETIC_ACID_BLOCK);

    // ---- 苯酚 C6H5OH（按熔融/过冷液体处理） ----
    public static final DeferredHolder<FluidType, FluidType> PHENOL_FLUID_TYPE = FLUID_TYPES.register("phenol",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.phenol").density(1070).viscosity(3500).temperature(320),
                    tex("phenol_still"), tex("phenol_flow"), 0xF0F0DCE0));

    public static final DeferredHolder<Fluid, FlowingFluid> PHENOL = FLUIDS.register("phenol",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.PHENOL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> PHENOL_FLOWING = FLUIDS.register("phenol_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.PHENOL_PROPS));
    static final BaseFlowingFluid.Properties PHENOL_PROPS = makeProps(PHENOL_FLUID_TYPE, PHENOL, PHENOL_FLOWING, SynthesisItems.PHENOL_BUCKET, SynthesisBlocks.PHENOL_BLOCK);

    // ---- 氯甲烷 CH3Cl（气体） ----
    public static final DeferredHolder<FluidType, FluidType> CHLOROMETHANE_FLUID_TYPE = FLUID_TYPES.register("chloromethane",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.chloromethane").density(-60).viscosity(60).temperature(260),
                    tex("chloromethane_still"), tex("chloromethane_flow"), 0xF0D8E8EC, true));

    public static final DeferredHolder<Fluid, FlowingFluid> CHLOROMETHANE = FLUIDS.register("chloromethane",
            () -> new GasSource(SynthesisFluids.CHLOROMETHANE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CHLOROMETHANE_FLOWING = FLUIDS.register("chloromethane_flowing",
            () -> new GasFlowing(SynthesisFluids.CHLOROMETHANE_PROPS));
    static final BaseFlowingFluid.Properties CHLOROMETHANE_PROPS = makeProps(CHLOROMETHANE_FLUID_TYPE, CHLOROMETHANE, CHLOROMETHANE_FLOWING, SynthesisItems.CHLOROMETHANE_BUCKET, SynthesisBlocks.CHLOROMETHANE_BLOCK);

    // ---- 液化氯甲烷 CH3Cl（液体，液化态） ----
    public static final DeferredHolder<FluidType, FluidType> LIQUEFIED_CHLOROMETHANE_FLUID_TYPE = FLUID_TYPES.register("liquefied_chloromethane",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.liquefied_chloromethane").density(1000).viscosity(300).temperature(200),
                    tex("liquefied_chloromethane_still"), tex("liquefied_chloromethane_flow"), 0xF0D0E8E0));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CHLOROMETHANE = FLUIDS.register("liquefied_chloromethane",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.LIQUEFIED_CHLOROMETHANE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUEFIED_CHLOROMETHANE_FLOWING = FLUIDS.register("liquefied_chloromethane_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.LIQUEFIED_CHLOROMETHANE_PROPS));
    static final BaseFlowingFluid.Properties LIQUEFIED_CHLOROMETHANE_PROPS = makeProps(LIQUEFIED_CHLOROMETHANE_FLUID_TYPE, LIQUEFIED_CHLOROMETHANE, LIQUEFIED_CHLOROMETHANE_FLOWING, SynthesisItems.LIQUEFIED_CHLOROMETHANE_BUCKET, SynthesisBlocks.LIQUEFIED_CHLOROMETHANE_BLOCK);

    // ---- 三氯甲烷 CHCl3（氯仿，液体） ----
    public static final DeferredHolder<FluidType, FluidType> CHLOROFORM_FLUID_TYPE = FLUID_TYPES.register("chloroform",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.chloroform").density(1489).viscosity(550).temperature(300),
                    tex("chloroform_still"), tex("chloroform_flow"), 0xF0DEE8F2));

    public static final DeferredHolder<Fluid, FlowingFluid> CHLOROFORM = FLUIDS.register("chloroform",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.CHLOROFORM_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CHLOROFORM_FLOWING = FLUIDS.register("chloroform_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.CHLOROFORM_PROPS));
    static final BaseFlowingFluid.Properties CHLOROFORM_PROPS = makeProps(CHLOROFORM_FLUID_TYPE, CHLOROFORM, CHLOROFORM_FLOWING, SynthesisItems.CHLOROFORM_BUCKET, SynthesisBlocks.CHLOROFORM_BLOCK);

    // ---- 乙二醇 C2H6O2（粘稠液体） ----
    public static final DeferredHolder<FluidType, FluidType> ETHYLENE_GLYCOL_FLUID_TYPE = FLUID_TYPES.register("ethylene_glycol",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.ethylene_glycol").density(1113).viscosity(3000).temperature(300),
                    tex("ethylene_glycol_still"), tex("ethylene_glycol_flow"), 0xF0DCF0DC));

    public static final DeferredHolder<Fluid, FlowingFluid> ETHYLENE_GLYCOL = FLUIDS.register("ethylene_glycol",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.ETHYLENE_GLYCOL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> ETHYLENE_GLYCOL_FLOWING = FLUIDS.register("ethylene_glycol_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.ETHYLENE_GLYCOL_PROPS));
    static final BaseFlowingFluid.Properties ETHYLENE_GLYCOL_PROPS = makeProps(ETHYLENE_GLYCOL_FLUID_TYPE, ETHYLENE_GLYCOL, ETHYLENE_GLYCOL_FLOWING, SynthesisItems.ETHYLENE_GLYCOL_BUCKET, SynthesisBlocks.ETHYLENE_GLYCOL_BLOCK);

    // ---- 甘油 C3H8O3（极粘稠液体） ----
    public static final DeferredHolder<FluidType, FluidType> GLYCEROL_FLUID_TYPE = FLUID_TYPES.register("glycerol",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.glycerol").density(1261).viscosity(14000).temperature(320),
                    tex("glycerol_still"), tex("glycerol_flow"), 0xF0EEDFA8));

    public static final DeferredHolder<Fluid, FlowingFluid> GLYCEROL = FLUIDS.register("glycerol",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.GLYCEROL_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> GLYCEROL_FLOWING = FLUIDS.register("glycerol_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.GLYCEROL_PROPS));
    static final BaseFlowingFluid.Properties GLYCEROL_PROPS = makeProps(GLYCEROL_FLUID_TYPE, GLYCEROL, GLYCEROL_FLOWING, SynthesisItems.GLYCEROL_BUCKET, SynthesisBlocks.GLYCEROL_BLOCK);

    // ---- 异丙苯 C9H12（枯烯，液体；异丙苯法苯酚/丙酮的中间体） ----
    public static final DeferredHolder<FluidType, FluidType> CUMENE_FLUID_TYPE = FLUID_TYPES.register("cumene",
            () -> new BaseFluidType(FluidType.Properties.create().descriptionId("fluid.synthesis.cumene").density(862).viscosity(900).temperature(300),
                    tex("cumene_still"), tex("cumene_flow"), 0xF0EDE6D6));

    public static final DeferredHolder<Fluid, FlowingFluid> CUMENE = FLUIDS.register("cumene",
            () -> new BaseFlowingFluid.Source(SynthesisFluids.CUMENE_PROPS));
    public static final DeferredHolder<Fluid, FlowingFluid> CUMENE_FLOWING = FLUIDS.register("cumene_flowing",
            () -> new BaseFlowingFluid.Flowing(SynthesisFluids.CUMENE_PROPS));
    static final BaseFlowingFluid.Properties CUMENE_PROPS = makeProps(CUMENE_FLUID_TYPE, CUMENE, CUMENE_FLOWING, SynthesisItems.CUMENE_BUCKET, SynthesisBlocks.CUMENE_BLOCK);


    // ===================== 气体专用流体实现（#31） =====================
    // 气体方块仍然注册（桶倒出要能放下一格），但气体方块「不流动、不扩散」：
    // 只覆盖 FlowingFluid#spread —— 源方块 tick 时不做任何蔓延，流动方块（正常玩法里不会产生）
    // 也不会铺开。这样即使有路径把气体放进了世界，也只是一格静止气体，不会像水一样淹一片。
    // 机械泵/开口管道「排到空气不落地方块」的拦截见 mixin.OpenEndedPipeGasVentMixin。

    /** 气体源方块：静止、不扩散。 */
    public static class GasSource extends BaseFlowingFluid.Source {
        public GasSource(Properties properties) {
            super(properties);
        }

        @Override
        protected void spread(Level level, BlockPos pos, FluidState state) {
            // 气体不蔓延：留这一格原地（消散语义由桶/管网路径决定，见 #31）。
        }
    }

    /** 气体流动态：同样不扩散（唯一会产生流动态的地方是 spread，已经被禁用）。 */
    public static class GasFlowing extends BaseFlowingFluid.Flowing {
        public GasFlowing(Properties properties) {
            super(properties);
        }

        @Override
        protected void spread(Level level, BlockPos pos, FluidState state) {
            // 同上：气体不流动。
        }
    }

    // ===================== 辅助方法 =====================

    private static BaseFlowingFluid.Properties makeProps(DeferredHolder<FluidType, FluidType> type,
                                                          DeferredHolder<Fluid, FlowingFluid> still,
                                                          DeferredHolder<Fluid, FlowingFluid> flowing,
                                                          java.util.function.Supplier<? extends net.minecraft.world.item.Item> bucket,
                                                          java.util.function.Supplier<? extends net.minecraft.world.level.block.LiquidBlock> block) {
        return new BaseFlowingFluid.Properties(type, still, flowing)
                .bucket(bucket)
                .block(block)
                .slopeFindDistance(2).levelDecreasePerBlock(2).tickRate(10);
    }

    private static ResourceLocation tex(String path) {
        return ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "block/" + path);
    }
}
