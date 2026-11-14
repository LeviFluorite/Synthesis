package com.zhushi.synthesis;

import com.zhushi.synthesis.content.electrolysis.ElectrolyzerRenderer;
import com.zhushi.synthesis.content.gas_collector.client.GasCollectorItemExtensions;
import com.zhushi.synthesis.content.reactor.ReactorRenderer;
import com.zhushi.synthesis.content.syringe.SyringeItem;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@EventBusSubscriber(modid = SynthesisMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class SynthesisClientEvents {

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.DISTILLATION_TANK.get(), SynthesisTankRenderer::new);
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.LIQUEFIER_TANK.get(), SynthesisTankRenderer::new);
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.REACTOR_TANK.get(), SynthesisTankRenderer::new);
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.REACTOR.get(), ReactorRenderer::new);
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.ELECTROLYZER.get(), ElectrolyzerRenderer::new);
    }

    /** 实体渲染器：投掷物用原版抛射物渲染器（按实体携带物品渲染） */
    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                SynthesisEntities.ARTIFICIAL_SLIME_BALL.get(), ThrownItemRenderer::new);
    }

    /**
     * 注册流体客户端扩展（纹理、色调）。
     * ★ 重要：NeoForge 21.1.234 废弃了 {@code FluidType.initializeClient}，
     * 必须通过 RegisterClientExtensionsEvent 注册。
     */
    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        // 遍历所有注册的流体类型，注册其客户端扩展
        for (var holder : SynthesisFluids.FLUID_TYPES.getEntries()) {
            if (holder.get() instanceof BaseFluidType bft) {
                // BaseFluidType 本身实现了 IClientFluidTypeExtensions
                event.registerFluidType(bft, bft);
            }
        }

        // 集气瓶自定义渲染（瓶内上半部分半透明气体）
        event.registerItem(new GasCollectorItemExtensions(), SynthesisItems.GAS_COLLECTOR.get());
    }

    @SuppressWarnings("deprecation")
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        setTranslucent(SynthesisFluids.CRUDE_OIL, SynthesisFluids.CRUDE_OIL_FLOWING, SynthesisBlocks.CRUDE_OIL_BLOCK);
        setTranslucent(SynthesisFluids.HEAVY_OIL, SynthesisFluids.HEAVY_OIL_FLOWING, SynthesisBlocks.HEAVY_OIL_BLOCK);
        setTranslucent(SynthesisFluids.LIGHT_OIL, SynthesisFluids.LIGHT_OIL_FLOWING, SynthesisBlocks.LIGHT_OIL_BLOCK);
        setTranslucent(SynthesisFluids.PETROLEUM_GAS, SynthesisFluids.PETROLEUM_GAS_FLOWING, SynthesisBlocks.PETROLEUM_GAS_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_PETROLEUM_GAS, SynthesisFluids.LIQUEFIED_PETROLEUM_GAS_FLOWING, SynthesisBlocks.LPG_BLOCK);
        setTranslucent(SynthesisFluids.NAPHTHA, SynthesisFluids.NAPHTHA_FLOWING, SynthesisBlocks.NAPHTHA_BLOCK);
        setTranslucent(SynthesisFluids.KEROSENE, SynthesisFluids.KEROSENE_FLOWING, SynthesisBlocks.KEROSENE_BLOCK);
        setTranslucent(SynthesisFluids.DIESEL, SynthesisFluids.DIESEL_FLOWING, SynthesisBlocks.DIESEL_BLOCK);
        setTranslucent(SynthesisFluids.GASOLINE, SynthesisFluids.GASOLINE_FLOWING, SynthesisBlocks.GASOLINE_BLOCK);
        setTranslucent(SynthesisFluids.WAX_OIL, SynthesisFluids.WAX_OIL_FLOWING, SynthesisBlocks.WAX_OIL_BLOCK);
        setTranslucent(SynthesisFluids.ASPHALT, SynthesisFluids.ASPHALT_FLOWING, SynthesisBlocks.ASPHALT_BLOCK);
        setTranslucent(SynthesisFluids.ETHYLENE, SynthesisFluids.ETHYLENE_FLOWING, SynthesisBlocks.ETHYLENE_BLOCK);
        setTranslucent(SynthesisFluids.MIXED_C3, SynthesisFluids.MIXED_C3_FLOWING, SynthesisBlocks.MIXED_C3_BLOCK);
        setTranslucent(SynthesisFluids.MIXED_C4, SynthesisFluids.MIXED_C4_FLOWING, SynthesisBlocks.MIXED_C4_BLOCK);
        setTranslucent(SynthesisFluids.CRUDE_BENZENE, SynthesisFluids.CRUDE_BENZENE_FLOWING, SynthesisBlocks.CRUDE_BENZENE_BLOCK);
        setTranslucent(SynthesisFluids.LUBRICATING_OIL, SynthesisFluids.LUBRICATING_OIL_FLOWING, SynthesisBlocks.LUBRICATING_OIL_BLOCK);
        setTranslucent(SynthesisFluids.CRUDE_COAL_GAS, SynthesisFluids.CRUDE_COAL_GAS_FLOWING, SynthesisBlocks.CRUDE_COAL_GAS_BLOCK);
        setTranslucent(SynthesisFluids.COAL_TAR, SynthesisFluids.COAL_TAR_FLOWING, SynthesisBlocks.COAL_TAR_BLOCK);
        setTranslucent(SynthesisFluids.COAL_GAS, SynthesisFluids.COAL_GAS_FLOWING, SynthesisBlocks.COAL_GAS_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_COAL_GAS, SynthesisFluids.LIQUEFIED_COAL_GAS_FLOWING, SynthesisBlocks.LIQUEFIED_COAL_GAS_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_ETHYLENE, SynthesisFluids.LIQUEFIED_ETHYLENE_FLOWING, SynthesisBlocks.LIQUEFIED_ETHYLENE_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_AIR, SynthesisFluids.LIQUEFIED_AIR_FLOWING, SynthesisBlocks.LIQUEFIED_AIR_BLOCK);
        setTranslucent(SynthesisFluids.WATER_GAS, SynthesisFluids.WATER_GAS_FLOWING, SynthesisBlocks.WATER_GAS_BLOCK);

        // 合成氨工业流体
        setTranslucent(SynthesisFluids.OXYGEN, SynthesisFluids.OXYGEN_FLOWING, SynthesisBlocks.OXYGEN_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_OXYGEN, SynthesisFluids.LIQUEFIED_OXYGEN_FLOWING, SynthesisBlocks.LIQUEFIED_OXYGEN_BLOCK);
        setTranslucent(SynthesisFluids.NITROGEN, SynthesisFluids.NITROGEN_FLOWING, SynthesisBlocks.NITROGEN_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_NITROGEN, SynthesisFluids.LIQUEFIED_NITROGEN_FLOWING, SynthesisBlocks.LIQUEFIED_NITROGEN_BLOCK);
        setTranslucent(SynthesisFluids.HYDROGEN, SynthesisFluids.HYDROGEN_FLOWING, SynthesisBlocks.HYDROGEN_BLOCK);
        setTranslucent(SynthesisFluids.CARBON_DIOXIDE, SynthesisFluids.CARBON_DIOXIDE_FLOWING, SynthesisBlocks.CARBON_DIOXIDE_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_CARBON_DIOXIDE, SynthesisFluids.LIQUEFIED_CARBON_DIOXIDE_FLOWING, SynthesisBlocks.LIQUEFIED_CARBON_DIOXIDE_BLOCK);
        setTranslucent(SynthesisFluids.AMMONIA, SynthesisFluids.AMMONIA_FLOWING, SynthesisBlocks.AMMONIA_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_AMMONIA, SynthesisFluids.LIQUEFIED_AMMONIA_FLOWING, SynthesisBlocks.LIQUEFIED_AMMONIA_BLOCK);

        // 氯碱工业流体
        setTranslucent(SynthesisFluids.BRINE, SynthesisFluids.BRINE_FLOWING, SynthesisBlocks.BRINE_BLOCK);
        setTranslucent(SynthesisFluids.CHLORINE, SynthesisFluids.CHLORINE_FLOWING, SynthesisBlocks.CHLORINE_BLOCK);
        setTranslucent(SynthesisFluids.NAOH_SOLUTION, SynthesisFluids.NAOH_SOLUTION_FLOWING, SynthesisBlocks.NAOH_SOLUTION_BLOCK);
        setTranslucent(SynthesisFluids.HYDROCHLORIC_ACID, SynthesisFluids.HYDROCHLORIC_ACID_FLOWING, SynthesisBlocks.HYDROCHLORIC_ACID_BLOCK);
        setTranslucent(SynthesisFluids.BLEACH, SynthesisFluids.BLEACH_FLOWING, SynthesisBlocks.BLEACH_BLOCK);

        // 粘胶链流体
        setTranslucent(SynthesisFluids.VISCOSE, SynthesisFluids.VISCOSE_FLOWING, SynthesisBlocks.VISCOSE_BLOCK);
        setTranslucent(SynthesisFluids.NITRIC_ACID, SynthesisFluids.NITRIC_ACID_FLOWING, SynthesisBlocks.NITRIC_ACID_BLOCK);

        // 煤油灯渲染层
        ItemBlockRenderTypes.setRenderLayer(SynthesisBlocks.KEROSENE_LAMP.get(), RenderType.cutout());

        // 注射器：空针 / 满针的物品模型切换谓词。
        // 谓词名 "synthesis:filled" 必须与 models/item/syringe.json 里 overrides 的
        // "predicate": { "synthesis:filled": 1.0 } 完全一致；返回 1.0F 命中阈值 1.0（原版判定是 阈值 <= 实际值）。
        // 客户端模型注册必须在 setup 阶段、主线程执行，所以走 enqueueWork，不能写进 static 块。
        event.enqueueWork(() -> ItemProperties.register(
                SynthesisItems.SYRINGE.get(),
                ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "filled"),
                (stack, level, entity, seed) -> SyringeItem.isCharged(stack) ? 1.0F : 0.0F));
    }

    /**
     * 注射器液体颜色 = 实际装填的药水颜色。
     * tintindex 0 = 液体层（syringe_filled.json 的 layer0，白模贴图 syringe_liquid），
     * tintindex 1 = 玻璃筒身（layer1，不染色）。
     * 颜色取自物品上的 POTION_CONTENTS，与 Create 药水流体、原版药水瓶的渲染色一致。
     */
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> {
            if (tintIndex != 0 || !SyringeItem.isCharged(stack)) {
                return -1;
            }
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents == null || !contents.hasEffects()) {
                return -1;
            }
            return contents.getColor();
        }, SynthesisItems.SYRINGE.get());
    }

    private static void setTranslucent(net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.material.Fluid, ?> still,
                                        net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.material.Fluid, ?> flowing,
                                        net.neoforged.neoforge.registries.DeferredBlock<?> block) {
        ItemBlockRenderTypes.setRenderLayer(still.get(), RenderType.translucent());
        ItemBlockRenderTypes.setRenderLayer(flowing.get(), RenderType.translucent());
        ItemBlockRenderTypes.setRenderLayer(block.get(), RenderType.translucent());
    }
}
