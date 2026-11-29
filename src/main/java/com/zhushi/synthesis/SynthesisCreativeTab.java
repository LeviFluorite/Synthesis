package com.zhushi.synthesis;

import com.zhushi.synthesis.content.detection.ResearchNoteItem;
import com.zhushi.synthesis.content.detection.SynthesisSubstances;
import com.zhushi.synthesis.content.detection.Substance;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class SynthesisCreativeTab {

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SynthesisMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> SYNTHESIS_TAB = CREATIVE_MODE_TABS.register("synthesis_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.synthesis"))
                    .icon(() -> new ItemStack(SynthesisBlocks.KEROSENE_LAMP.get()))
                    .displayItems((parameters, output) -> {
                        // 油砂开采
                        output.accept(SynthesisBlocks.OIL_SAND_ORE.get());
                        output.accept(SynthesisItems.CRUSHED_OIL_SAND.get());
                        output.accept(SynthesisItems.TAILINGS.get());

                        // 手持工具
                        output.accept(SynthesisItems.GAS_COLLECTOR.get());
                        output.accept(SynthesisItems.SYRINGE.get());
                        // 双形态实验容器（手持是容器，潜行放置成方块）
                        output.accept(SynthesisItems.ROUND_BOTTOM_FLASK.get());
                        output.accept(SynthesisItems.BEAKER.get());

                        // 原油
                        output.accept(SynthesisItems.CRUDE_OIL_BUCKET.get());

                        // 分馏产物 — 流体桶
                        output.accept(SynthesisItems.HEAVY_OIL_BUCKET.get());
                        output.accept(SynthesisItems.LIGHT_OIL_BUCKET.get());
                        output.accept(SynthesisItems.NAPHTHA_BUCKET.get());
                        output.accept(SynthesisItems.KEROSENE_BUCKET.get());
                        output.accept(SynthesisItems.DIESEL_BUCKET.get());
                        output.accept(SynthesisItems.GASOLINE_BUCKET.get());
                        output.accept(SynthesisItems.PETROLEUM_GAS_BUCKET.get());
                        output.accept(SynthesisItems.LPG_BUCKET.get());
                        output.accept(SynthesisItems.WAX_OIL_BUCKET.get());
                        output.accept(SynthesisItems.ASPHALT_BUCKET.get());
                        output.accept(SynthesisItems.LUBRICATING_OIL_BUCKET.get());
                        output.accept(SynthesisItems.CRUDE_BENZENE_BUCKET.get());
                        output.accept(SynthesisItems.ETHYLENE_BUCKET.get());
                        output.accept(SynthesisItems.MIXED_C3_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_MIXED_C3_BUCKET.get());
                        output.accept(SynthesisItems.MIXED_C4_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_MIXED_C4_BUCKET.get());

                        // 煤干馏产物
                        output.accept(SynthesisItems.COAL_TAR_BUCKET.get());
                        output.accept(SynthesisItems.CRUDE_COAL_GAS_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_CRUDE_COAL_GAS_BUCKET.get());
                        output.accept(SynthesisItems.COAL_GAS_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_COAL_GAS_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_ETHYLENE_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_AIR_BUCKET.get());
                        output.accept(SynthesisItems.COKE.get());
                        output.accept(SynthesisBlocks.COKE_BLOCK.get());
                        output.accept(SynthesisItems.PARAFFIN.get());
                        output.accept(SynthesisBlocks.PARAFFIN_BLOCK.get());
                        output.accept(SynthesisItems.WATER_GAS_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_WATER_GAS_BUCKET.get());

                        // 反应器（v3：控制器物品 + 多方块壳 + 外挂加压阀）
                        output.accept(SynthesisBlocks.REACTOR.get());
                        output.accept(SynthesisBlocks.PRESSURE_VALVE.get());

                        // 合成氨工业 — 空气分离与气体
                        output.accept(SynthesisItems.LIQUEFIED_AIR_BUCKET.get());
                        output.accept(SynthesisItems.NITROGEN_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_NITROGEN_BUCKET.get());
                        output.accept(SynthesisItems.OXYGEN_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_OXYGEN_BUCKET.get());
                        output.accept(SynthesisItems.HYDROGEN_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_HYDROGEN_BUCKET.get());
                        output.accept(SynthesisItems.CARBON_DIOXIDE_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_CARBON_DIOXIDE_BUCKET.get());
                        output.accept(SynthesisItems.AMMONIA_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_AMMONIA_BUCKET.get());
                        output.accept(SynthesisItems.DRY_ICE.get());
                        output.accept(SynthesisItems.IRON_DUST.get());
                        output.accept(SynthesisItems.SILVER_DUST.get());
                        output.accept(SynthesisItems.PALLADIUM_DUST.get());
                        output.accept(SynthesisItems.COBALT_DUST.get());
                        output.accept(SynthesisItems.MANGANESE_DUST.get());

                        // 煤油灯
                        output.accept(SynthesisBlocks.KEROSENE_LAMP.get());

                        // 氯碱工业
                        output.accept(SynthesisItems.SALT.get());
                        output.accept(SynthesisItems.STIRRING_ROD.get());
                        output.accept(SynthesisItems.UREA.get());
                        output.accept(SynthesisItems.BRINE_BUCKET.get());
                        output.accept(SynthesisItems.CHLORINE_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_CHLORINE_BUCKET.get());
                        output.accept(SynthesisItems.NAOH_SOLUTION_BUCKET.get());
                        output.accept(SynthesisItems.HYDROCHLORIC_ACID_BUCKET.get());
                        output.accept(SynthesisItems.BLEACH_BUCKET.get());
                        output.accept(SynthesisBlocks.ELECTROLYSIS_CELL.get());
                        output.accept(SynthesisBlocks.ELECTROLYZER.get());

                        // 粘胶链
                        output.accept(SynthesisItems.CELLULOSE.get());
                        output.accept(SynthesisItems.NITROCELLULOSE.get());
                        output.accept(SynthesisItems.ARTIFICIAL_SLIME_BALL.get());
                        output.accept(SynthesisItems.IODINE_PELLET.get());
                        output.accept(SynthesisItems.POLYETHYLENE_SHEET.get());
                        output.accept(SynthesisItems.VISCOSE_BUCKET.get());
                        output.accept(SynthesisItems.NITRIC_ACID_BUCKET.get());

                        // 有机合成常温液体（检测系统采样用）
                        output.accept(SynthesisItems.METHANOL_BUCKET.get());
                        output.accept(SynthesisItems.ETHANOL_BUCKET.get());
                        output.accept(SynthesisItems.ACETONE_BUCKET.get());
                        output.accept(SynthesisItems.BENZENE_BUCKET.get());
                        output.accept(SynthesisItems.TOLUENE_BUCKET.get());
                        output.accept(SynthesisItems.ETHYL_ACETATE_BUCKET.get());
                        // 有机合成检测：其余 7 种（氯甲烷为气体 + 液化态）与苯甲酸（固体，item 通道）
                        output.accept(SynthesisItems.ACETALDEHYDE_BUCKET.get());
                        output.accept(SynthesisItems.ACETIC_ACID_BUCKET.get());
                        output.accept(SynthesisItems.PHENOL_BUCKET.get());
                        output.accept(SynthesisItems.CHLOROMETHANE_BUCKET.get());
                        output.accept(SynthesisItems.LIQUEFIED_CHLOROMETHANE_BUCKET.get());
                        output.accept(SynthesisItems.CHLOROFORM_BUCKET.get());
                        output.accept(SynthesisItems.ETHYLENE_GLYCOL_BUCKET.get());
                        output.accept(SynthesisItems.GLYCEROL_BUCKET.get());
                        output.accept(SynthesisItems.CUMENE_BUCKET.get());
                        output.accept(SynthesisItems.BENZOIC_ACID.get());

                        // 控制器物品
                        output.accept(SynthesisItems.DISTILLATION_CONTROLLER.get());
                        output.accept(SynthesisItems.LIQUEFIER_CONTROLLER.get());
                        output.accept(SynthesisItems.REACTOR_CONTROLLER.get());

                        // 有机合成检测（仪器方块 + 材料）
                        output.accept(SynthesisBlocks.MASS_SPECTROMETER.get());
                        output.accept(SynthesisBlocks.NMR_SPECTROMETER.get());
                        output.accept(SynthesisItems.SAMPLE_VIAL.get());
                        output.accept(SynthesisItems.ACADEMIC_JOURNAL.get());
                        for (Substance substance : SynthesisSubstances.sorted()) {
                            output.accept(ResearchNoteItem.create(SynthesisItems.MASS_SPEC_NOTE.get(), substance.id()));
                            output.accept(ResearchNoteItem.create(SynthesisItems.NMR_NOTE.get(), substance.id()));
                        }
                        // 物质表还没同步时（理论上只在极早期）至少给空笔记，保证创造栏可用
                        if (SynthesisSubstances.isEmpty()) {
                            output.accept(SynthesisItems.MASS_SPEC_NOTE.get());
                            output.accept(SynthesisItems.NMR_NOTE.get());
                        }

                    })
                    .build());
}
