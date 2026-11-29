package com.zhushi.synthesis;

import com.zhushi.synthesis.content.detection.AcademicJournalItem;
import com.zhushi.synthesis.content.detection.ResearchNoteItem;
import com.zhushi.synthesis.content.detection.SampleVialItem;
import com.zhushi.synthesis.content.distillation.DistillationControllerItem;
import com.zhushi.synthesis.content.gas_collector.GasCollectorItem;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneBucketItem;
import com.zhushi.synthesis.content.liquefier.LiquefierControllerItem;
import com.zhushi.synthesis.content.reactor.ReactorControllerItem;
import com.zhushi.synthesis.content.syringe.SyringeItem;
import com.zhushi.synthesis.content.vessel.FluidVesselItem;
import com.zhushi.synthesis.content.vessel.VesselKind;
import com.zhushi.synthesis.content.viscose.ArtificialSlimeBallItem;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.FlowingFluid;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class SynthesisItems {

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(SynthesisMod.MOD_ID);

    /** 本模组全部流体桶（供能力注册等需要枚举桶物品的场合使用）。必须在桶字段之前声明。 */
    public static final List<DeferredItem<? extends Item>> FLUID_BUCKETS = new ArrayList<>();

    // ========== 控制器 ==========
    public static final DeferredItem<DistillationControllerItem> DISTILLATION_CONTROLLER =
            ITEMS.register("distillation_controller",
                    () -> new DistillationControllerItem(new Item.Properties().stacksTo(64)));
    public static final DeferredItem<LiquefierControllerItem> LIQUEFIER_CONTROLLER =
            ITEMS.register("liquefier_controller",
                    () -> new LiquefierControllerItem(new Item.Properties().stacksTo(64)));
    /** 反应器控制器 — 右键普通 Create 流体储罐，整座转换为反应器多方块（整座固定消耗 1 个，不按格数） */
    public static final DeferredItem<ReactorControllerItem> REACTOR_CONTROLLER =
            ITEMS.register("reactor_controller",
                    () -> new ReactorControllerItem(new Item.Properties().stacksTo(64)));

    // ========== 集气瓶（手持气体储罐，容量 100mB）==========
    public static final DeferredItem<GasCollectorItem> GAS_COLLECTOR =
            ITEMS.register("gas_collector", () -> new GasCollectorItem(new Item.Properties().stacksTo(1)));

    /** 注射器 — 手持式药水注射工具，容量 250 mB，右键对自己注射（时长×1.5、等级+1）。必须 stacksTo(1)。 */
    public static final DeferredItem<SyringeItem> SYRINGE =
            ITEMS.register("syringe", () -> new SyringeItem(new Item.Properties().stacksTo(1)));

    // ========== 有机合成检测（数据与界面基础，仪器方块后续再做）==========
    /** 样品瓶 — 100 mB 手持采样容器，记录完整 FluidStack + 来源结构方块数 + 批次号 */
    public static final DeferredItem<SampleVialItem> SAMPLE_VIAL =
            ITEMS.register("sample_vial", () -> new SampleVialItem(new Item.Properties().stacksTo(16)));

    // ========== 双形态实验容器（#13：手持是物品、放下是方块）==========
    // BlockItem 子类（FluidVesselItem）：放置后保留内部流体 + 固体；手持可右键流体容器装/倒液。
    // 内容物导致每份都不同，必须 stacksTo(1)。
    /** 圆底烧瓶 — 4000 mB + 8 格固体；手持 / 放下都是同一个容器 */
    public static final DeferredItem<FluidVesselItem> ROUND_BOTTOM_FLASK =
            ITEMS.register("round_bottom_flask", () -> new FluidVesselItem(
                    SynthesisBlocks.ROUND_BOTTOM_FLASK.get(),
                    new Item.Properties().stacksTo(1), VesselKind.ROUND_BOTTOM_FLASK));

    /** 烧杯 — 2000 mB + 4 格固体；手持 / 放下都是同一个容器 */
    public static final DeferredItem<FluidVesselItem> BEAKER =
            ITEMS.register("beaker", () -> new FluidVesselItem(
                    SynthesisBlocks.BEAKER.get(),
                    new Item.Properties().stacksTo(1), VesselKind.BEAKER));

    /** 质谱笔记 — 记录某物质的质谱碎片数据，学术期刊「确认鉴定」的两种材料之一 */
    public static final DeferredItem<ResearchNoteItem> MASS_SPEC_NOTE =
            ITEMS.register("mass_spec_note", () -> ResearchNoteItem.massSpec(new Item.Properties().stacksTo(16)));

    /** 氢谱笔记 — 记录某物质的核磁共振氢谱数据，学术期刊「确认鉴定」的两种材料之一 */
    public static final DeferredItem<ResearchNoteItem> NMR_NOTE =
            ITEMS.register("nmr_note", () -> ResearchNoteItem.nmr(new Item.Properties().stacksTo(16)));

    /** 学术期刊 — 右键打开独立 GUI，查看物质鉴定状态 / 用两张笔记确认鉴定 */
    public static final DeferredItem<AcademicJournalItem> ACADEMIC_JOURNAL =
            ITEMS.register("academic_journal", () -> new AcademicJournalItem(new Item.Properties().stacksTo(1)));

    // ========== 石油产品桶 ==========
    public static final DeferredItem<CrudeOilBucketItem> CRUDE_OIL_BUCKET = bucket("crude_oil_bucket", () -> SynthesisFluids.CRUDE_OIL.get());
    public static final DeferredItem<CrudeOilBucketItem> HEAVY_OIL_BUCKET = bucket("heavy_oil_bucket", () -> SynthesisFluids.HEAVY_OIL.get());
    public static final DeferredItem<CrudeOilBucketItem> LIGHT_OIL_BUCKET = bucket("light_oil_bucket", () -> SynthesisFluids.LIGHT_OIL.get());
    public static final DeferredItem<CrudeOilBucketItem> PETROLEUM_GAS_BUCKET = bucket("petroleum_gas_bucket", () -> SynthesisFluids.PETROLEUM_GAS.get());
    public static final DeferredItem<CrudeOilBucketItem> LPG_BUCKET = bucket("lpg_bucket", () -> SynthesisFluids.LIQUEFIED_PETROLEUM_GAS.get());

    // ========== 分馏产物桶 ==========
    public static final DeferredItem<CrudeOilBucketItem> NAPHTHA_BUCKET = bucket("naphtha_bucket", () -> SynthesisFluids.NAPHTHA.get());
    public static final DeferredItem<KeroseneBucketItem> KEROSENE_BUCKET = ITEMS.register("kerosene_bucket", () -> {
            KeroseneBucketItem bucket = new KeroseneBucketItem(() -> SynthesisFluids.KEROSENE.get(),
                    new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1));
            SynthesisFluidDispense.registerBehavior(bucket);
            return bucket;
        });
    // KEROSENE_BUCKET 未走 bucket() 辅助方法（煤油桶有自定义点燃逻辑），这里补入桶清单
    static {
        FLUID_BUCKETS.add(KEROSENE_BUCKET);
    }
    public static final DeferredItem<CrudeOilBucketItem> DIESEL_BUCKET = bucket("diesel_bucket", () -> SynthesisFluids.DIESEL.get());
    public static final DeferredItem<CrudeOilBucketItem> GASOLINE_BUCKET = bucket("gasoline_bucket", () -> SynthesisFluids.GASOLINE.get());
    public static final DeferredItem<CrudeOilBucketItem> WAX_OIL_BUCKET = bucket("wax_oil_bucket", () -> SynthesisFluids.WAX_OIL.get());
    public static final DeferredItem<CrudeOilBucketItem> ASPHALT_BUCKET = bucket("asphalt_bucket", () -> SynthesisFluids.ASPHALT.get());
    public static final DeferredItem<CrudeOilBucketItem> ETHYLENE_BUCKET = bucket("ethylene_bucket", () -> SynthesisFluids.ETHYLENE.get());
    public static final DeferredItem<CrudeOilBucketItem> MIXED_C3_BUCKET = bucket("mixed_c3_bucket", () -> SynthesisFluids.MIXED_C3.get());
    public static final DeferredItem<CrudeOilBucketItem> MIXED_C4_BUCKET = bucket("mixed_c4_bucket", () -> SynthesisFluids.MIXED_C4.get());
    public static final DeferredItem<CrudeOilBucketItem> CRUDE_BENZENE_BUCKET = bucket("crude_benzene_bucket", () -> SynthesisFluids.CRUDE_BENZENE.get());
    public static final DeferredItem<CrudeOilBucketItem> LUBRICATING_OIL_BUCKET = bucket("lubricating_oil_bucket", () -> SynthesisFluids.LUBRICATING_OIL.get());
    public static final DeferredItem<CrudeOilBucketItem> CRUDE_COAL_GAS_BUCKET = bucket("crude_coal_gas_bucket", () -> SynthesisFluids.CRUDE_COAL_GAS.get());
    public static final DeferredItem<CrudeOilBucketItem> COAL_TAR_BUCKET = bucket("coal_tar_bucket", () -> SynthesisFluids.COAL_TAR.get());
    public static final DeferredItem<CrudeOilBucketItem> COAL_GAS_BUCKET = bucket("coal_gas_bucket", () -> SynthesisFluids.COAL_GAS.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_COAL_GAS_BUCKET = bucket("liquefied_coal_gas_bucket", () -> SynthesisFluids.LIQUEFIED_COAL_GAS.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_ETHYLENE_BUCKET = bucket("liquefied_ethylene_bucket", () -> SynthesisFluids.LIQUEFIED_ETHYLENE.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_AIR_BUCKET = bucket("liquefied_air_bucket", () -> SynthesisFluids.LIQUEFIED_AIR.get());
    public static final DeferredItem<CrudeOilBucketItem> WATER_GAS_BUCKET = bucket("water_gas_bucket", () -> SynthesisFluids.WATER_GAS.get());

    // ========== 合成氨工业流体桶 ==========
    public static final DeferredItem<CrudeOilBucketItem> OXYGEN_BUCKET = bucket("oxygen_bucket", () -> SynthesisFluids.OXYGEN.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_OXYGEN_BUCKET = bucket("liquefied_oxygen_bucket", () -> SynthesisFluids.LIQUEFIED_OXYGEN.get());
    public static final DeferredItem<CrudeOilBucketItem> NITROGEN_BUCKET = bucket("nitrogen_bucket", () -> SynthesisFluids.NITROGEN.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_NITROGEN_BUCKET = bucket("liquefied_nitrogen_bucket", () -> SynthesisFluids.LIQUEFIED_NITROGEN.get());
    public static final DeferredItem<CrudeOilBucketItem> HYDROGEN_BUCKET = bucket("hydrogen_bucket", () -> SynthesisFluids.HYDROGEN.get());
    public static final DeferredItem<CrudeOilBucketItem> CARBON_DIOXIDE_BUCKET = bucket("carbon_dioxide_bucket", () -> SynthesisFluids.CARBON_DIOXIDE.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_CARBON_DIOXIDE_BUCKET = bucket("liquefied_carbon_dioxide_bucket", () -> SynthesisFluids.LIQUEFIED_CARBON_DIOXIDE.get());
    public static final DeferredItem<CrudeOilBucketItem> AMMONIA_BUCKET = bucket("ammonia_bucket", () -> SynthesisFluids.AMMONIA.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_AMMONIA_BUCKET = bucket("liquefied_ammonia_bucket", () -> SynthesisFluids.LIQUEFIED_AMMONIA.get());

    // ========== 补充液化气体桶（原本没有液化态的气体 → 液化产物） ==========
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_HYDROGEN_BUCKET = bucket("liquefied_hydrogen_bucket", () -> SynthesisFluids.LIQUEFIED_HYDROGEN.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_CHLORINE_BUCKET = bucket("liquefied_chlorine_bucket", () -> SynthesisFluids.LIQUEFIED_CHLORINE.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_WATER_GAS_BUCKET = bucket("liquefied_water_gas_bucket", () -> SynthesisFluids.LIQUEFIED_WATER_GAS.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_CRUDE_COAL_GAS_BUCKET = bucket("liquefied_crude_coal_gas_bucket", () -> SynthesisFluids.LIQUEFIED_CRUDE_COAL_GAS.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_MIXED_C3_BUCKET = bucket("liquefied_mixed_c3_bucket", () -> SynthesisFluids.LIQUEFIED_MIXED_C3.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_MIXED_C4_BUCKET = bucket("liquefied_mixed_c4_bucket", () -> SynthesisFluids.LIQUEFIED_MIXED_C4.get());

    // ========== 氯碱工业流体桶 ==========
    public static final DeferredItem<CrudeOilBucketItem> BRINE_BUCKET = bucket("brine_bucket", () -> SynthesisFluids.BRINE.get());
    public static final DeferredItem<CrudeOilBucketItem> CHLORINE_BUCKET = bucket("chlorine_bucket", () -> SynthesisFluids.CHLORINE.get());
    public static final DeferredItem<CrudeOilBucketItem> NAOH_SOLUTION_BUCKET = bucket("naoh_solution_bucket", () -> SynthesisFluids.NAOH_SOLUTION.get());
    public static final DeferredItem<CrudeOilBucketItem> HYDROCHLORIC_ACID_BUCKET = bucket("hydrochloric_acid_bucket", () -> SynthesisFluids.HYDROCHLORIC_ACID.get());
    public static final DeferredItem<CrudeOilBucketItem> BLEACH_BUCKET = bucket("bleach_bucket", () -> SynthesisFluids.BLEACH.get());

    // ========== 粘胶链流体桶 ==========
    public static final DeferredItem<CrudeOilBucketItem> VISCOSE_BUCKET = bucket("viscose_bucket", () -> SynthesisFluids.VISCOSE.get());
    public static final DeferredItem<CrudeOilBucketItem> NITRIC_ACID_BUCKET = bucket("nitric_acid_bucket", () -> SynthesisFluids.NITRIC_ACID.get());

    // ========== 有机合成常温液体桶（检测系统采样用） ==========
    public static final DeferredItem<CrudeOilBucketItem> METHANOL_BUCKET = bucket("methanol_bucket", () -> SynthesisFluids.METHANOL.get());
    public static final DeferredItem<CrudeOilBucketItem> ETHANOL_BUCKET = bucket("ethanol_bucket", () -> SynthesisFluids.ETHANOL.get());
    public static final DeferredItem<CrudeOilBucketItem> ACETONE_BUCKET = bucket("acetone_bucket", () -> SynthesisFluids.ACETONE.get());
    public static final DeferredItem<CrudeOilBucketItem> BENZENE_BUCKET = bucket("benzene_bucket", () -> SynthesisFluids.BENZENE.get());
    public static final DeferredItem<CrudeOilBucketItem> TOLUENE_BUCKET = bucket("toluene_bucket", () -> SynthesisFluids.TOLUENE.get());
    public static final DeferredItem<CrudeOilBucketItem> ETHYL_ACETATE_BUCKET = bucket("ethyl_acetate_bucket", () -> SynthesisFluids.ETHYL_ACETATE.get());
    // 有机合成检测：其余 7 种流体桶（氯甲烷为气体 + 液化态）
    public static final DeferredItem<CrudeOilBucketItem> ACETALDEHYDE_BUCKET = bucket("acetaldehyde_bucket", () -> SynthesisFluids.ACETALDEHYDE.get());
    public static final DeferredItem<CrudeOilBucketItem> ACETIC_ACID_BUCKET = bucket("acetic_acid_bucket", () -> SynthesisFluids.ACETIC_ACID.get());
    public static final DeferredItem<CrudeOilBucketItem> PHENOL_BUCKET = bucket("phenol_bucket", () -> SynthesisFluids.PHENOL.get());
    public static final DeferredItem<CrudeOilBucketItem> CHLOROMETHANE_BUCKET = bucket("chloromethane_bucket", () -> SynthesisFluids.CHLOROMETHANE.get());
    public static final DeferredItem<CrudeOilBucketItem> LIQUEFIED_CHLOROMETHANE_BUCKET = bucket("liquefied_chloromethane_bucket", () -> SynthesisFluids.LIQUEFIED_CHLOROMETHANE.get());
    public static final DeferredItem<CrudeOilBucketItem> CHLOROFORM_BUCKET = bucket("chloroform_bucket", () -> SynthesisFluids.CHLOROFORM.get());
    public static final DeferredItem<CrudeOilBucketItem> ETHYLENE_GLYCOL_BUCKET = bucket("ethylene_glycol_bucket", () -> SynthesisFluids.ETHYLENE_GLYCOL.get());
    public static final DeferredItem<CrudeOilBucketItem> GLYCEROL_BUCKET = bucket("glycerol_bucket", () -> SynthesisFluids.GLYCEROL.get());
    public static final DeferredItem<CrudeOilBucketItem> CUMENE_BUCKET = bucket("cumene_bucket", () -> SynthesisFluids.CUMENE.get());

    // ========== 有机合成检测：固体样品（非流体） ==========
    /** 苯甲酸 — 室温固体粉末。样品瓶只能采流体，本物质走 item 通道（substance JSON 用 "item" 字段），暂不可采样检测。 */
    public static final DeferredItem<Item> BENZOIC_ACID = ITEMS.register("benzoic_acid",
            () -> new Item(new Item.Properties()));

    // ========== 固体物品 ==========
    public static final DeferredItem<Item> CRUSHED_OIL_SAND = ITEMS.register("crushed_oil_sand",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> TAILINGS = ITEMS.register("tailings",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> COKE = ITEMS.register("coke",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> PARAFFIN = ITEMS.register("paraffin",
            () -> new Item(new Item.Properties()
                    .food(new FoodProperties.Builder()
                            .nutrition(1)
                            .saturationModifier(0.1f)
                            .alwaysEdible()
                            .build())));

    // ========== 合成氨工业物品 ==========
    public static final DeferredItem<Item> DRY_ICE = ITEMS.register("dry_ice",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> IRON_DUST = ITEMS.register("iron_dust",
            () -> new Item(new Item.Properties()));
    // ========== 催化剂（#9/#29）：4 种金属粉，由「砂砾 + 酸（+氢气）」在反应釜里浸出还原 ==========
    public static final DeferredItem<Item> SILVER_DUST = ITEMS.register("silver_dust",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> PALLADIUM_DUST = ITEMS.register("palladium_dust",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> COBALT_DUST = ITEMS.register("cobalt_dust",
            () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> MANGANESE_DUST = ITEMS.register("manganese_dust",
            () -> new Item(new Item.Properties()));

    // ========== 氯碱工业物品 ==========
    /** 盐 — 水 + 搅拌子（耗耐久）搅拌获得，盐水/氯碱工艺的前置原料 */
    public static final DeferredItem<Item> SALT = ITEMS.register("salt",
            () -> new Item(new Item.Properties()));

    /** 搅拌子 — 玻璃搅拌棒：制盐的催化剂/工具，只消耗耐久不消耗物品（耐久 100） */
    public static final DeferredItem<Item> STIRRING_ROD = ITEMS.register("stirring_rod",
            () -> new Item(new Item.Properties().durability(100).stacksTo(1)));

    /** 尿素 — 氨 + 二氧化碳合成，氮肥（可制成骨粉） */
    public static final DeferredItem<Item> UREA = ITEMS.register("urea",
            () -> new Item(new Item.Properties()));

    // ========== 粘胶链物品 ==========
    /** 纤维素 — 纸酸解制得，生物质化工的起点 */
    public static final DeferredItem<Item> CELLULOSE = ITEMS.register("cellulose",
            () -> new Item(new Item.Properties()));
    /** 硝化纤维素 — 纤维素硝化制得，火药原料 */
    public static final DeferredItem<Item> NITROCELLULOSE = ITEMS.register("nitrocellulose",
            () -> new Item(new Item.Properties()));
    /** 人造粘液球 — 粘胶制品，可投掷（减速）、可替代原版粘液球（c:slimeballs） */
    public static final DeferredItem<ArtificialSlimeBallItem> ARTIFICIAL_SLIME_BALL = ITEMS.register("artificial_slime_ball",
            () -> new ArtificialSlimeBallItem(new Item.Properties().stacksTo(16)));
    /** 碘粒 — 干海带干馏制得，聚合催化剂（不消耗） */
    public static final DeferredItem<Item> IODINE_PELLET = ITEMS.register("iodine_pellet",
            () -> new Item(new Item.Properties()));
    /** 聚乙烯片 — 乙烯聚合产物，粘性传送带原料 */
    public static final DeferredItem<Item> POLYETHYLENE_SHEET = ITEMS.register("polyethylene_sheet",
            () -> new Item(new Item.Properties()));
    /** 涂胶玻璃瓶 — 序列组装过渡物品 */
    public static final DeferredItem<Item> COATED_GLASS_BOTTLE = ITEMS.register("coated_glass_bottle",
            () -> new Item(new Item.Properties()));
    /** 涂胶聚乙烯片 — 粘性传送带序列组装的过渡物品 */
    public static final DeferredItem<Item> COATED_POLYETHYLENE_SHEET = ITEMS.register("coated_polyethylene_sheet",
            () -> new Item(new Item.Properties()));

    // ========== 辅助方法 ==========

    private static DeferredItem<CrudeOilBucketItem> bucket(String name, Supplier<? extends FlowingFluid> fluidSupplier) {
        DeferredItem<CrudeOilBucketItem> item = ITEMS.register(name, () -> {
            CrudeOilBucketItem bucket = new CrudeOilBucketItem(fluidSupplier, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1));
            SynthesisFluidDispense.registerBehavior(bucket);
            return bucket;
        });
        FLUID_BUCKETS.add(item);
        return item;
    }
}
