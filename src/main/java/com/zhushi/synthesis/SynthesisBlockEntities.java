package com.zhushi.synthesis;

import com.zhushi.synthesis.content.conveyor.StickyConveyorBlockEntity;
import com.zhushi.synthesis.content.distillation.DistillationTankBlockEntity;
import com.zhushi.synthesis.content.electrolysis.ElectrolysisCellBlockEntity;
import com.zhushi.synthesis.content.electrolysis.ElectrolyzerBlockEntity;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockEntity;
import com.zhushi.synthesis.content.liquefier.LiquefierTankBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorTankBlockEntity;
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

    // ========== 粘性传送带 ==========
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StickyConveyorBlockEntity>> STICKY_CONVEYOR =
            BLOCK_ENTITIES.register("sticky_conveyor",
                    () -> BlockEntityType.Builder.of(
                            StickyConveyorBlockEntity::new,
                            SynthesisBlocks.STICKY_CONVEYOR.get()
                    ).build(null));
}
