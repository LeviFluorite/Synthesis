package com.zhushi.synthesis;

import com.zhushi.synthesis.content.detection.spectrometer.MassSpectrometerBlockEntity;
import com.zhushi.synthesis.content.detection.spectrometer.NmrSpectrometerBlockEntity;
import com.zhushi.synthesis.content.distillation.DistillationTankBlockEntity;
import com.zhushi.synthesis.content.electrolysis.ElectrolysisCellBlockEntity;
import com.zhushi.synthesis.content.electrolysis.ElectrolyzerBlockEntity;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockEntity;
import com.zhushi.synthesis.content.liquefier.LiquefierTankBlockEntity;
import com.zhushi.synthesis.content.reactor.PressureValveBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorTankBlockEntity;
import com.zhushi.synthesis.content.vessel.FluidVesselBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class SynthesisBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SynthesisMod.MOD_ID);

    // ========== 分馏塔 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DistillationTankBlockEntity>> DISTILLATION_TANK =
            BLOCK_ENTITIES.register("distillation_tank",
                    () -> BlockEntityType.Builder.of(
                            DistillationTankBlockEntity::new,
                            SynthesisBlocks.DISTILLATION_TANK.get()
                    ).build(null));

    // ========== 液化器 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LiquefierTankBlockEntity>> LIQUEFIER_TANK =
            BLOCK_ENTITIES.register("liquefier_tank",
                    () -> BlockEntityType.Builder.of(
                            LiquefierTankBlockEntity::new,
                            SynthesisBlocks.LIQUEFIER_TANK.get()
                    ).build(null));

    // ========== 反应器 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ReactorBlockEntity>> REACTOR =
            BLOCK_ENTITIES.register("reactor",
                    () -> BlockEntityType.Builder.of(
                            ReactorBlockEntity::new,
                            SynthesisBlocks.REACTOR.get()
                    ).build(null));

    // ========== 反应器储罐 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ReactorTankBlockEntity>> REACTOR_TANK =
            BLOCK_ENTITIES.register("reactor_tank",
                    () -> BlockEntityType.Builder.of(
                            ReactorTankBlockEntity::new,
                            SynthesisBlocks.REACTOR_TANK.get()
                    ).build(null));

    // ========== 加压阀（反应器 v3：外挂转速入口）==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PressureValveBlockEntity>> PRESSURE_VALVE =
            BLOCK_ENTITIES.register("pressure_valve",
                    () -> BlockEntityType.Builder.of(
                            PressureValveBlockEntity::new,
                            SynthesisBlocks.PRESSURE_VALVE.get()
                    ).build(null));

    // ========== 煤油灯 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<KeroseneLampBlockEntity>> KEROSENE_LAMP =
            BLOCK_ENTITIES.register("kerosene_lamp",
                    () -> BlockEntityType.Builder.of(
                            KeroseneLampBlockEntity::new,
                            SynthesisBlocks.KEROSENE_LAMP.get()
                    ).build(null));

    // ========== 电解槽 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ElectrolysisCellBlockEntity>> ELECTROLYSIS_CELL =
            BLOCK_ENTITIES.register("electrolysis_cell",
                    () -> BlockEntityType.Builder.of(
                            ElectrolysisCellBlockEntity::new,
                            SynthesisBlocks.ELECTROLYSIS_CELL.get()
                    ).build(null));

    // ========== 电解器 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ElectrolyzerBlockEntity>> ELECTROLYZER =
            BLOCK_ENTITIES.register("electrolyzer",
                    () -> BlockEntityType.Builder.of(
                            ElectrolyzerBlockEntity::new,
                            SynthesisBlocks.ELECTROLYZER.get()
                    ).build(null));

    // ========== 双形态实验容器（#13：圆底烧瓶 + 烧杯共用一个 BE 类型）==========
    // 两种方块的种类（容量/槽位数）由 FluidVesselBlock#kind 决定，BE 构造时从方块状态里现取。
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FluidVesselBlockEntity>> FLUID_VESSEL =
            BLOCK_ENTITIES.register("fluid_vessel",
                    () -> BlockEntityType.Builder.of(
                            FluidVesselBlockEntity::new,
                            SynthesisBlocks.ROUND_BOTTOM_FLASK.get(),
                            SynthesisBlocks.BEAKER.get()
                    ).build(null));

    // ========== 有机检测仪器 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MassSpectrometerBlockEntity>> MASS_SPECTROMETER =
            BLOCK_ENTITIES.register("mass_spectrometer",
                    () -> BlockEntityType.Builder.of(
                            MassSpectrometerBlockEntity::new,
                            SynthesisBlocks.MASS_SPECTROMETER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NmrSpectrometerBlockEntity>> NMR_SPECTROMETER =
            BLOCK_ENTITIES.register("nmr_spectrometer",
                    () -> BlockEntityType.Builder.of(
                            NmrSpectrometerBlockEntity::new,
                            SynthesisBlocks.NMR_SPECTROMETER.get()
                    ).build(null));
}
