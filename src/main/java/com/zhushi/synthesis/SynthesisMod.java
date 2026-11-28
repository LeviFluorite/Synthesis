package com.zhushi.synthesis;

import com.mojang.logging.LogUtils;
import com.simibubi.create.AllBlockEntityTypes;
import com.zhushi.synthesis.content.bleaching.BleachingFanType;
import com.zhushi.synthesis.content.detection.DetectionNetwork;
import com.zhushi.synthesis.content.detection.SynthesisAttachments;
import com.zhushi.synthesis.content.detection.spectrometer.MassSpectrometerBlockEntity;
import com.zhushi.synthesis.content.detection.spectrometer.NmrSpectrometerBlockEntity;
import com.zhushi.synthesis.content.distillation.DistillationTankBlockEntity;
import com.zhushi.synthesis.content.electrolysis.ElectrolysisCellBlockEntity;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockEntity;
import com.zhushi.synthesis.content.liquefier.LiquefierTankBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorTankBlockEntity;
import com.zhushi.synthesis.content.reactor.industrial.ReactorData;
import com.zhushi.synthesis.content.reactor.industrial.ReactorDataHolder;
import com.zhushi.synthesis.content.syringe.SyringeFluidComponents;
import com.zhushi.synthesis.content.syringe.SyringeFluidHandler;
import com.zhushi.synthesis.content.vessel.FluidVesselBlockEntity;
import com.zhushi.synthesis.content.vessel.VesselFluidComponents;
import com.zhushi.synthesis.content.vessel.VesselFluidItemHandler;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import com.zhushi.synthesis.worldgen.SynthesisWorldGen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.capability.wrappers.FluidBucketWrapper;
import org.slf4j.Logger;

@Mod(SynthesisMod.MOD_ID)
public class SynthesisMod {

    public static final String MOD_ID = "synthesis";
    private static final Logger LOGGER = LogUtils.getLogger();

    public SynthesisMod(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("Initializing Create: Synthesis — 机械动力：合成");

        SynthesisFluids.FLUID_TYPES.register(modEventBus);
        SynthesisFluids.FLUIDS.register(modEventBus);
        SynthesisBlocks.BLOCKS.register(modEventBus);
        // 数据组件（注射器的 synthesis:syringe_fluid）必须和物品同阶段注册，物品属性/读写才拿得到
        SyringeFluidComponents.DATA_COMPONENTS.register(modEventBus);
        // 双形态容器（圆底烧瓶/烧杯）物品形态的流体组件 synthesis:vessel_fluid，同样必须先于 ITEMS
        VesselFluidComponents.DATA_COMPONENTS.register(modEventBus);
        SynthesisItems.ITEMS.register(modEventBus);
        // 有机检测：物品类 GUI 的 MenuType + 玩家研究进度数据附件
        SynthesisMenus.MENUS.register(modEventBus);
        SynthesisAttachments.ATTACHMENT_TYPES.register(modEventBus);
        // 有机检测：物质表同步（服务端 → 客户端）
        modEventBus.addListener(DetectionNetwork::register);
        SynthesisBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        SynthesisCreativeTab.CREATIVE_MODE_TABS.register(modEventBus);
        SynthesisWorldGen.FEATURES.register(modEventBus);
        SynthesisEntities.ENTITY_TYPES.register(modEventBus);
        SynthesisRecipes.RECIPE_TYPES.register(modEventBus);
        SynthesisRecipes.RECIPE_SERIALIZERS.register(modEventBus);

        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::registerCapabilities);

        modContainer.registerConfig(ModConfig.Type.COMMON, SynthesisConfig.SPEC);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        // 配方已由数据包 JSON 驱动（synthesis:distillation / liquefaction / reactor / electrolysis / bleaching），支持 /reload 热重载
        LOGGER.info("Common setup complete — 合成就绪，配方由数据包驱动");

        // 「漂白」风扇处理类型：注册表在 mod 构造阶段就已冻结（实测，FFA 环境更早），
        // 只能在冻结后通过反射补注册 + 往排序列表注入。失败安全，不会崩游戏。
        event.enqueueWork(BleachingFanType::registerIntoCreate);
    }

    private void registerCapabilities(final RegisterCapabilitiesEvent event) {
        DistillationTankBlockEntity.registerCapabilities(event);
        LiquefierTankBlockEntity.registerCapabilities(event);
        KeroseneLampBlockEntity.registerCapabilities(event);
        ReactorBlockEntity.registerCapabilities(event);
        ReactorTankBlockEntity.registerCapabilities(event);
        ElectrolysisCellBlockEntity.registerCapabilities(event);

        // 有机检测仪器：输入槽（样品瓶）/ 产物槽（笔记）对漏斗等自动化开放
        MassSpectrometerBlockEntity.registerCapabilities(event);
        NmrSpectrometerBlockEntity.registerCapabilities(event);

        // 工业反应釜：把「3 槽物品能力」注册到 Create 流体储罐的 BE 类型上（**不重复注册流体能力**，
        // 流体走 mixin 包装的 handlerForCapability）。未激活的储罐返回 null（= 没有该能力），
        // 行为与普通储罐完全一致；激活后结构和任意一格都能用漏斗 / 溜槽 / 机械臂进出。
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                AllBlockEntityTypes.FLUID_TANK.get(),
                (tank, side) -> {
                    // 部件没有自己的 ReactorData：路由到 controller（结构任意一格都能进出）
                    var controller = tank.getControllerBE();
                    if (controller == null) return null;
                    if (!(controller instanceof ReactorDataHolder holder)) return null;
                    ReactorData data = holder.synthesis$getReactorData();
                    return data != null && data.isActive() ? data.getItemHandler() : null;
                }
        );

        // 我们的桶继承原版 BucketItem，但流体能力按物品粒度注册 —— 原版默认只覆盖原版桶。
        // 挂上 FluidBucketWrapper 后：
        // ① Create 判定桶在传送带/置物台上“直立”摆放（BeltHelper.isItemUpright 会检查该能力）
        // ② 可与储罐/流体接口正常装桶、倒桶（与原版桶行为一致）
        event.registerItem(Capabilities.FluidHandler.ITEM,
                (stack, item) -> new FluidBucketWrapper(stack),
                SynthesisItems.FLUID_BUCKETS.toArray(new net.minecraft.world.level.ItemLike[0]));

        // 注射器：物品流体能力（注液机灌注 / 物品排水口抽取都用它）。
        // 只给注射器注册，不要用 ITEMS.getEntries() 通配 —— 那会把所有物品变成流体容器。
        event.registerItem(Capabilities.FluidHandler.ITEM,
                (stack, ctx) -> new SyringeFluidHandler(stack),
                SynthesisItems.SYRINGE);

        // 双形态容器：方块形态流体 + 物品槽能力（管道/漏斗可接），物品形态流体能力（注液机/排水口可用）
        FluidVesselBlockEntity.registerCapabilities(event);
        event.registerItem(Capabilities.FluidHandler.ITEM,
                (stack, ctx) -> new VesselFluidItemHandler(stack),
                SynthesisItems.ROUND_BOTTOM_FLASK, SynthesisItems.BEAKER);

        LOGGER.info("Capabilities registered — 能力注册完成");
    }
}
