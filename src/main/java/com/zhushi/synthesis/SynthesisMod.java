package com.zhushi.synthesis;

import com.mojang.logging.LogUtils;
import com.zhushi.synthesis.content.bleaching.BleachingFanType;
import com.zhushi.synthesis.content.conveyor.StickyConveyorBlockEntity;
import com.zhushi.synthesis.content.distillation.DistillationTankBlockEntity;
import com.zhushi.synthesis.content.electrolysis.ElectrolysisCellBlockEntity;
import com.zhushi.synthesis.content.kerosene_lamp.KeroseneLampBlockEntity;
import com.zhushi.synthesis.content.liquefier.LiquefierTankBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorTankBlockEntity;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import com.zhushi.synthesis.worldgen.SynthesisWorldGen;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.capability.wrappers.FluidBucketWrapper;
import com.simibubi.create.api.registry.CreateBuiltInRegistries;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingTypeRegistry;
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
        SynthesisItems.ITEMS.register(modEventBus);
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
        // 配方已由数据包 JSON 驱动（synthesis:distillation / liquefaction / reactor / electrolysis），支持 /reload 热重载
        LOGGER.info("Common setup complete — 合成就绪，配方由数据包驱动");

        // 注册「漂白」风扇处理类型（鼓风机气流穿过漂白液时激活），随后让 Create 重建已排序类型表
        event.enqueueWork(() -> {
            Registry.register(CreateBuiltInRegistries.FAN_PROCESSING_TYPE,
                    ResourceLocation.fromNamespaceAndPath(MOD_ID, "bleaching"),
                    new BleachingFanType());
            FanProcessingTypeRegistry.init();
            LOGGER.info("Fan processing type registered — 漂白气流已注册");
        });
    }

    private void registerCapabilities(final RegisterCapabilitiesEvent event) {
        DistillationTankBlockEntity.registerCapabilities(event);
        LiquefierTankBlockEntity.registerCapabilities(event);
        KeroseneLampBlockEntity.registerCapabilities(event);
        ReactorBlockEntity.registerCapabilities(event);
        ReactorTankBlockEntity.registerCapabilities(event);
        ElectrolysisCellBlockEntity.registerCapabilities(event);
        StickyConveyorBlockEntity.registerCapabilities(event);

        // 我们的桶继承原版 BucketItem，但流体能力按物品粒度注册 —— 原版默认只覆盖原版桶。
        // 挂上 FluidBucketWrapper 后：
        // ① Create 判定桶在传送带/置物台上“直立”摆放（BeltHelper.isItemUpright 会检查该能力）
        // ② 可与储罐/流体接口正常装桶、倒桶（与原版桶行为一致）
        event.registerItem(Capabilities.FluidHandler.ITEM,
                (stack, item) -> new FluidBucketWrapper(stack),
                SynthesisItems.FLUID_BUCKETS.toArray(new net.minecraft.world.level.ItemLike[0]));

        LOGGER.info("Capabilities registered — 能力注册完成");
    }
}
