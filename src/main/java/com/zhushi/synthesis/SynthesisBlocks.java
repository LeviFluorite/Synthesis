package com.zhushi.synthesis;

import com.zhushi.synthesis.content.detection.spectrometer.MassSpectrometerBlock;
import com.zhushi.synthesis.content.detection.spectrometer.NmrSpectrometerBlock;
import com.zhushi.synthesis.content.distillation.DistillationTankBlock;
import com.zhushi.synthesis.content.electrolysis.ElectrolysisCellBlock;
import com.zhushi.synthesis.content.electrolysis.ElectrolyzerBlock;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlock;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockItem;
import com.zhushi.synthesis.content.liquefier.LiquefierTankBlock;
import com.zhushi.synthesis.content.reactor.PressureValveBlock;
import com.zhushi.synthesis.content.reactor.ReactorBlock;
import com.zhushi.synthesis.content.reactor.ReactorTankBlock;
import com.zhushi.synthesis.content.vessel.FluidVesselBlock;
import com.zhushi.synthesis.content.vessel.VesselKind;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class SynthesisBlocks {

    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(SynthesisMod.MOD_ID);

    // ========== 油砂矿 ==========
    public static final DeferredBlock<Block> OIL_SAND_ORE = register("oil_sand_ore",
            com.zhushi.synthesis.content.oil_sand.OilSandBlock::new);

    // ========== 流体方块 ==========
    public static final DeferredBlock<LiquidBlock> CRUDE_OIL_BLOCK = fluidBlock("crude_oil", () -> SynthesisFluids.CRUDE_OIL.get());
    public static final DeferredBlock<LiquidBlock> HEAVY_OIL_BLOCK = fluidBlock("heavy_oil", () -> SynthesisFluids.HEAVY_OIL.get());
    public static final DeferredBlock<LiquidBlock> LIGHT_OIL_BLOCK = fluidBlock("light_oil", () -> SynthesisFluids.LIGHT_OIL.get());
    public static final DeferredBlock<LiquidBlock> PETROLEUM_GAS_BLOCK = fluidBlock("petroleum_gas", () -> SynthesisFluids.PETROLEUM_GAS.get());
    public static final DeferredBlock<LiquidBlock> LPG_BLOCK = fluidBlock("liquefied_petroleum_gas", () -> SynthesisFluids.LIQUEFIED_PETROLEUM_GAS.get());
    public static final DeferredBlock<LiquidBlock> NAPHTHA_BLOCK = fluidBlock("naphtha", () -> SynthesisFluids.NAPHTHA.get());
    public static final DeferredBlock<LiquidBlock> KEROSENE_BLOCK = fluidBlock("kerosene", () -> SynthesisFluids.KEROSENE.get());
    public static final DeferredBlock<LiquidBlock> DIESEL_BLOCK = fluidBlock("diesel", () -> SynthesisFluids.DIESEL.get());
    public static final DeferredBlock<LiquidBlock> GASOLINE_BLOCK = fluidBlock("gasoline", () -> SynthesisFluids.GASOLINE.get());
    public static final DeferredBlock<LiquidBlock> WAX_OIL_BLOCK = fluidBlock("wax_oil", () -> SynthesisFluids.WAX_OIL.get());
    public static final DeferredBlock<LiquidBlock> ASPHALT_BLOCK = fluidBlock("asphalt", () -> SynthesisFluids.ASPHALT.get());
    public static final DeferredBlock<LiquidBlock> ETHYLENE_BLOCK = fluidBlock("ethylene", () -> SynthesisFluids.ETHYLENE.get());
    public static final DeferredBlock<LiquidBlock> MIXED_C3_BLOCK = fluidBlock("mixed_c3", () -> SynthesisFluids.MIXED_C3.get());
    public static final DeferredBlock<LiquidBlock> MIXED_C4_BLOCK = fluidBlock("mixed_c4", () -> SynthesisFluids.MIXED_C4.get());
    public static final DeferredBlock<LiquidBlock> CRUDE_BENZENE_BLOCK = fluidBlock("crude_benzene", () -> SynthesisFluids.CRUDE_BENZENE.get());
    public static final DeferredBlock<LiquidBlock> LUBRICATING_OIL_BLOCK = fluidBlock("lubricating_oil", () -> SynthesisFluids.LUBRICATING_OIL.get());
    public static final DeferredBlock<LiquidBlock> CRUDE_COAL_GAS_BLOCK = fluidBlock("crude_coal_gas", () -> SynthesisFluids.CRUDE_COAL_GAS.get());
    public static final DeferredBlock<LiquidBlock> COAL_TAR_BLOCK = fluidBlock("coal_tar", () -> SynthesisFluids.COAL_TAR.get());
    public static final DeferredBlock<LiquidBlock> COAL_GAS_BLOCK = fluidBlock("coal_gas", () -> SynthesisFluids.COAL_GAS.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_COAL_GAS_BLOCK = fluidBlock("liquefied_coal_gas", () -> SynthesisFluids.LIQUEFIED_COAL_GAS.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_ETHYLENE_BLOCK = fluidBlock("liquefied_ethylene", () -> SynthesisFluids.LIQUEFIED_ETHYLENE.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_AIR_BLOCK = fluidBlock("liquefied_air", () -> SynthesisFluids.LIQUEFIED_AIR.get());
    public static final DeferredBlock<LiquidBlock> WATER_GAS_BLOCK = fluidBlock("water_gas", () -> SynthesisFluids.WATER_GAS.get());

    // ========== 氯碱工业流体方块 ==========
    public static final DeferredBlock<LiquidBlock> BRINE_BLOCK = fluidBlock("brine", () -> SynthesisFluids.BRINE.get());
    public static final DeferredBlock<LiquidBlock> CHLORINE_BLOCK = fluidBlock("chlorine", () -> SynthesisFluids.CHLORINE.get());
    public static final DeferredBlock<LiquidBlock> NAOH_SOLUTION_BLOCK = fluidBlock("naoh_solution", () -> SynthesisFluids.NAOH_SOLUTION.get());
    public static final DeferredBlock<LiquidBlock> HYDROCHLORIC_ACID_BLOCK = fluidBlock("hydrochloric_acid", () -> SynthesisFluids.HYDROCHLORIC_ACID.get());
    public static final DeferredBlock<LiquidBlock> BLEACH_BLOCK = fluidBlock("bleach", () -> SynthesisFluids.BLEACH.get());

    // ========== 粘胶链流体方块 ==========
    public static final DeferredBlock<LiquidBlock> VISCOSE_BLOCK = fluidBlock("viscose", () -> SynthesisFluids.VISCOSE.get());
    public static final DeferredBlock<LiquidBlock> NITRIC_ACID_BLOCK = fluidBlock("nitric_acid", () -> SynthesisFluids.NITRIC_ACID.get());

    // ========== 有机合成常温液体方块（检测系统采样用） ==========
    public static final DeferredBlock<LiquidBlock> METHANOL_BLOCK = fluidBlock("methanol", () -> SynthesisFluids.METHANOL.get());
    public static final DeferredBlock<LiquidBlock> ETHANOL_BLOCK = fluidBlock("ethanol", () -> SynthesisFluids.ETHANOL.get());
    public static final DeferredBlock<LiquidBlock> ACETONE_BLOCK = fluidBlock("acetone", () -> SynthesisFluids.ACETONE.get());
    public static final DeferredBlock<LiquidBlock> BENZENE_BLOCK = fluidBlock("benzene", () -> SynthesisFluids.BENZENE.get());
    public static final DeferredBlock<LiquidBlock> TOLUENE_BLOCK = fluidBlock("toluene", () -> SynthesisFluids.TOLUENE.get());
    public static final DeferredBlock<LiquidBlock> ETHYL_ACETATE_BLOCK = fluidBlock("ethyl_acetate", () -> SynthesisFluids.ETHYL_ACETATE.get());
    // 有机合成检测：其余 7 种（氯甲烷为气体 + 液化态）
    public static final DeferredBlock<LiquidBlock> ACETALDEHYDE_BLOCK = fluidBlock("acetaldehyde", () -> SynthesisFluids.ACETALDEHYDE.get());
    public static final DeferredBlock<LiquidBlock> ACETIC_ACID_BLOCK = fluidBlock("acetic_acid", () -> SynthesisFluids.ACETIC_ACID.get());
    public static final DeferredBlock<LiquidBlock> PHENOL_BLOCK = fluidBlock("phenol", () -> SynthesisFluids.PHENOL.get());
    public static final DeferredBlock<LiquidBlock> CHLOROMETHANE_BLOCK = fluidBlock("chloromethane", () -> SynthesisFluids.CHLOROMETHANE.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_CHLOROMETHANE_BLOCK = fluidBlock("liquefied_chloromethane", () -> SynthesisFluids.LIQUEFIED_CHLOROMETHANE.get());
    public static final DeferredBlock<LiquidBlock> CHLOROFORM_BLOCK = fluidBlock("chloroform", () -> SynthesisFluids.CHLOROFORM.get());
    public static final DeferredBlock<LiquidBlock> ETHYLENE_GLYCOL_BLOCK = fluidBlock("ethylene_glycol", () -> SynthesisFluids.ETHYLENE_GLYCOL.get());
    public static final DeferredBlock<LiquidBlock> GLYCEROL_BLOCK = fluidBlock("glycerol", () -> SynthesisFluids.GLYCEROL.get());
    public static final DeferredBlock<LiquidBlock> CUMENE_BLOCK = fluidBlock("cumene", () -> SynthesisFluids.CUMENE.get());

    // ========== 合成氨工业流体方块 ==========
    public static final DeferredBlock<LiquidBlock> OXYGEN_BLOCK = fluidBlock("oxygen", () -> SynthesisFluids.OXYGEN.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_OXYGEN_BLOCK = fluidBlock("liquefied_oxygen", () -> SynthesisFluids.LIQUEFIED_OXYGEN.get());
    public static final DeferredBlock<LiquidBlock> NITROGEN_BLOCK = fluidBlock("nitrogen", () -> SynthesisFluids.NITROGEN.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_NITROGEN_BLOCK = fluidBlock("liquefied_nitrogen", () -> SynthesisFluids.LIQUEFIED_NITROGEN.get());
    public static final DeferredBlock<LiquidBlock> HYDROGEN_BLOCK = fluidBlock("hydrogen", () -> SynthesisFluids.HYDROGEN.get());
    public static final DeferredBlock<LiquidBlock> CARBON_DIOXIDE_BLOCK = fluidBlock("carbon_dioxide", () -> SynthesisFluids.CARBON_DIOXIDE.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_CARBON_DIOXIDE_BLOCK = fluidBlock("liquefied_carbon_dioxide", () -> SynthesisFluids.LIQUEFIED_CARBON_DIOXIDE.get());
    public static final DeferredBlock<LiquidBlock> AMMONIA_BLOCK = fluidBlock("ammonia", () -> SynthesisFluids.AMMONIA.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_AMMONIA_BLOCK = fluidBlock("liquefied_ammonia", () -> SynthesisFluids.LIQUEFIED_AMMONIA.get());

    // ========== 补充液化气体方块（原本没有液化态的气体 → 液化产物） ==========
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_HYDROGEN_BLOCK = fluidBlock("liquefied_hydrogen", () -> SynthesisFluids.LIQUEFIED_HYDROGEN.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_CHLORINE_BLOCK = fluidBlock("liquefied_chlorine", () -> SynthesisFluids.LIQUEFIED_CHLORINE.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_WATER_GAS_BLOCK = fluidBlock("liquefied_water_gas", () -> SynthesisFluids.LIQUEFIED_WATER_GAS.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_CRUDE_COAL_GAS_BLOCK = fluidBlock("liquefied_crude_coal_gas", () -> SynthesisFluids.LIQUEFIED_CRUDE_COAL_GAS.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_MIXED_C3_BLOCK = fluidBlock("liquefied_mixed_c3", () -> SynthesisFluids.LIQUEFIED_MIXED_C3.get());
    public static final DeferredBlock<LiquidBlock> LIQUEFIED_MIXED_C4_BLOCK = fluidBlock("liquefied_mixed_c4", () -> SynthesisFluids.LIQUEFIED_MIXED_C4.get());

    // ========== 分馏塔方块 ==========
    public static final DeferredBlock<DistillationTankBlock> DISTILLATION_TANK =
            BLOCKS.register("distillation_tank",
                    () -> new DistillationTankBlock(BlockBehaviour.Properties.of()
                            .strength(3.5f).requiresCorrectToolForDrops()
                            .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));

    // ========== 液化器方块 ==========
    public static final DeferredBlock<LiquefierTankBlock> LIQUEFIER_TANK =
            BLOCKS.register("liquefier_tank",
                    () -> new LiquefierTankBlock(BlockBehaviour.Properties.of()
                            .strength(3.5f).requiresCorrectToolForDrops()
                            .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));

    // ========== 反应器 ==========
    public static final DeferredBlock<ReactorBlock> REACTOR = register("reactor",
            () -> new ReactorBlock(BlockBehaviour.Properties.of()
                    .strength(3.5f).requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));

    // ========== 反应器储罐（仅自动组装，不生成 BlockItem）==========
    public static final DeferredBlock<ReactorTankBlock> REACTOR_TANK =
            BLOCKS.register("reactor_tank",
                    () -> new ReactorTankBlock(BlockBehaviour.Properties.of()
                            .strength(3.5f).requiresCorrectToolForDrops()
                            .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));

    // ========== 加压阀（反应器 v3：外挂转速入口，轴只能插在阀上）==========
    public static final DeferredBlock<PressureValveBlock> PRESSURE_VALVE = register("pressure_valve",
            () -> new PressureValveBlock(BlockBehaviour.Properties.of()
                    .strength(3.5f).requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.METAL)));

    // ========== 煤油灯 ==========
    // 本体只保留 6 的「基础微光」；9/12/15 由 KeroseneLampBlockEntity 按液量分档，
    // 在灯朝口前方/上方一格动态放置 minecraft:light 提供（光源方块被清掉时灯至少还有微光）。
    public static final DeferredBlock<KeroseneLampBlock> KEROSENE_LAMP = register("kerosene_lamp",
            () -> new KeroseneLampBlock(BlockBehaviour.Properties.of()
                    .strength(2.0f, 3.0f)
                    .sound(net.minecraft.world.level.block.SoundType.LANTERN)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(KeroseneLampBlock.LIT) ? 6 : 0)));

    // ========== 电解槽 / 电解器（氯碱工艺） ==========
    public static final DeferredBlock<ElectrolysisCellBlock> ELECTROLYSIS_CELL = register("electrolysis_cell",
            () -> new ElectrolysisCellBlock(BlockBehaviour.Properties.of()
                    .strength(3.5f).requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<ElectrolyzerBlock> ELECTROLYZER = register("electrolyzer",
            () -> new ElectrolyzerBlock(BlockBehaviour.Properties.of()
                    .strength(3.5f).requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));

    // ========== 有机检测仪器（质谱仪 / 核磁共振氢谱仪） ==========
    public static final DeferredBlock<MassSpectrometerBlock> MASS_SPECTROMETER = register("mass_spectrometer",
            () -> new MassSpectrometerBlock(BlockBehaviour.Properties.of()
                    .strength(3.5f).requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<NmrSpectrometerBlock> NMR_SPECTROMETER = register("nmr_spectrometer",
            () -> new NmrSpectrometerBlock(BlockBehaviour.Properties.of()
                    .strength(3.5f).requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion()));

    // ========== 双形态实验容器（#13：手持是物品、放下是方块，内部同时存流体 + 固体）==========
    // 注意：这两个方块的 BlockItem 是自定义的 FluidVesselItem（见 SynthesisItems），
    // 所以这里直接用 BLOCKS.register，不走 register() 的「自动注册普通 BlockItem」。
    public static final DeferredBlock<FluidVesselBlock> ROUND_BOTTOM_FLASK =
            BLOCKS.register("round_bottom_flask",
                    () -> new FluidVesselBlock(BlockBehaviour.Properties.of()
                            .strength(0.8f).requiresCorrectToolForDrops()
                            .sound(SoundType.GLASS).noOcclusion(), VesselKind.ROUND_BOTTOM_FLASK));

    public static final DeferredBlock<FluidVesselBlock> BEAKER =
            BLOCKS.register("beaker",
                    () -> new FluidVesselBlock(BlockBehaviour.Properties.of()
                            .strength(0.8f).requiresCorrectToolForDrops()
                            .sound(SoundType.GLASS).noOcclusion(), VesselKind.BEAKER));

    // ========== 压缩方块 ==========
    public static final DeferredBlock<Block> COKE_BLOCK = register("coke_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(3.0f).requiresCorrectToolForDrops()
                    .sound(net.minecraft.world.level.block.SoundType.STONE)));
    public static final DeferredBlock<Block> PARAFFIN_BLOCK = register("paraffin_block",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(1.0f)
                    .sound(net.minecraft.world.level.block.SoundType.SNOW)));

    // ========== 辅助方法 ==========

    private static DeferredBlock<LiquidBlock> fluidBlock(String name, Supplier<? extends net.minecraft.world.level.material.FlowingFluid> fluid) {
        return BLOCKS.register(name, () -> new LiquidBlock(fluid.get(), fluidProps()));
    }

    private static BlockBehaviour.Properties fluidProps() {
        return BlockBehaviour.Properties.of()
                .noLootTable().liquid().noCollission().strength(100f).replaceable();
    }

    private static <T extends Block> DeferredBlock<T> register(String name, Supplier<T> block) {
        DeferredBlock<T> toReturn = BLOCKS.register(name, block);
        registerBlockItem(name, toReturn);
        return toReturn;
    }

    private static <T extends Block> void registerBlockItem(String name, DeferredBlock<T> block) {
        SynthesisItems.ITEMS.register(name, () -> {
            T b = block.get();
            // 煤油灯使用自定义 BlockItem（NBT 流体保留 + 手持光源）
            if (b instanceof KeroseneLampBlock) {
                return new KeroseneLampBlockItem(b, new Item.Properties());
            }
            return new BlockItem(b, new Item.Properties());
        });
    }
}
