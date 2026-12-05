package com.zhushi.synthesis;

import com.zhushi.synthesis.client.FluidItemModel;
import com.zhushi.synthesis.client.FluidRendererItemExtensions;
import com.zhushi.synthesis.client.FluidVesselBlockEntityRenderer;
import com.zhushi.synthesis.client.IndustrialTankShellRenderer;
import com.zhushi.synthesis.client.SyringeItemExtensions;
import com.zhushi.synthesis.client.SyringeItemModel;
import com.zhushi.synthesis.content.detection.client.AcademicJournalScreen;
import com.zhushi.synthesis.content.detection.client.MassSpectrometerRenderer;
import com.zhushi.synthesis.content.detection.client.NmrSpectrometerRenderer;
import com.zhushi.synthesis.content.electrolysis.ElectrolysisCellRenderer;
import com.zhushi.synthesis.content.electrolysis.ElectrolyzerRenderer;
import com.zhushi.synthesis.content.gas_collector.client.GasCollectorItemExtensions;
import com.zhushi.synthesis.content.reactor.PressureValveRenderer;
import com.zhushi.synthesis.content.reactor.ReactorRenderer;
import com.zhushi.synthesis.ponder.SynthesisPonderPlugin;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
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
        // 实验室反应釜：顶部凹槽里的传动杆（Create shaft 模型，随加压阀上报的结构速度旋转）
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.REACTOR.get(), ReactorRenderer::new);
        // 加压阀：机壳 + FACING 面凹槽在模型里，轴由渲染器按 FACING 动态绘制并随自身网络转速旋转
        // （1.0.89 修正变换顺序：轴经 12px 压缩 + 2px 外推后占据 [4,16] / [0,12]，
        //  朝外端面严格落在方块边界 16 / 0 上，与相邻 Create 轴无缝衔接）。
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.PRESSURE_VALVE.get(), PressureValveRenderer::new);
        // 电解槽：模型已恢复成「敞口槽 + 两根电极板」的上一版结构（外壳安山机壳、电极银灰），
        // 这里注册 ElectrolysisCellRenderer：在槽里竖画一截 Create 轴（14px 长，底端坐槽底 y2、
        // 顶端与方块顶面 y16 齐平），旋转角度取正上方电解器的转速（槽体本身不是 kinetic 方块）。
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.ELECTROLYSIS_CELL.get(), ElectrolysisCellRenderer::new);
        // 电解器：顶面凹槽内的传动杆（Create 轴模型，12px 压缩 + 2px 上推后占据 y[4,16]，
        // 轴端与方块顶面齐平），随自身网络转速旋转。
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.ELECTROLYZER.get(), ElectrolyzerRenderer::new);
        // 质谱仪 / 氢谱仪：接轴面（FACING 的反面）在方块模型里做成与电解器同款 socket 凹槽
        // （四周凸起 3px、中心 10x10 下沉 2px、槽底 socket 贴图），轴由渲染器画在凹槽里 ——
        // Create shaft 模型 12px 压缩 + 2px 沿「朝外」方向外推后轴端面严格落在方块边界上，
        // 凹槽里露出 2px 轴段，并随自身动能网络转速旋转（与 ElectrolyzerRenderer 同一套做法）。
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.MASS_SPECTROMETER.get(), MassSpectrometerRenderer::new);
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.NMR_SPECTROMETER.get(), NmrSpectrometerRenderer::new);
        // 工业反应釜（就地激活的 Create 流体储罐）：代理 Create 原生 FluidTankRenderer（保留液面/窗户），
        // 仅对挂有已激活 ReactorData 的整座储罐结构额外叠加一层银灰工业外壳（见类注释）。
        event.registerBlockEntityRenderer(
                com.simibubi.create.AllBlockEntityTypes.FLUID_TANK.get(),
                com.zhushi.synthesis.client.IndustrialTankShellRenderer::new);
        // 双形态实验容器（圆底烧瓶 / 烧杯）：方块形态玻璃内腔的液面渲染
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.FLUID_VESSEL.get(), FluidVesselBlockEntityRenderer::new);
        // 煤油灯（#21）：玻璃筒里的油量显示。灯本体只是动态光源 + 一个 2000mB 煤油槽，
        // 这个 BER 只读 tankInventory 按液面高度画油，与 KeroseneLampHeldLight（手持发光）互不影响。
        event.registerBlockEntityRenderer(
                SynthesisBlockEntities.KEROSENE_LAMP.get(),
                com.zhushi.synthesis.content.kerosene_lamp.client.KeroseneLampContentsRenderer::new);
    }

    /** 实体渲染器：投掷物用原版抛射物渲染器（按实体携带物品渲染） */
    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                SynthesisEntities.ARTIFICIAL_SLIME_BALL.get(), ThrownItemRenderer::new);
    }

    /**
     * 注册物品类 GUI 的 Screen（学术期刊：物品右键打开，非方块）。
     */
    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(SynthesisMenus.ACADEMIC_JOURNAL.get(), AcademicJournalScreen::new);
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

        // 注射器自定义渲染（筒身窗口里画该流体自己的 still 贴图 + tint 色，见 docs/syringe-fluid.md §8）
        event.registerItem(new SyringeItemExtensions(), SynthesisItems.SYRINGE.get());

        // 样品瓶（#12）与两个双形态容器（#13）：先画内藏流体、再画玻璃外壳
        event.registerItem(new FluidRendererItemExtensions(), SynthesisItems.SAMPLE_VIAL.get());
        event.registerItem(new FluidRendererItemExtensions(), SynthesisItems.ROUND_BOTTOM_FLASK.get());
        event.registerItem(new FluidRendererItemExtensions(), SynthesisItems.BEAKER.get());
    }

    /**
     * 注射器：把烘好的 {@code synthesis:syringe} 物品模型包一层 {@link SyringeItemModel}，
     * 让 {@code isCustomRenderer()} 变成 true —— 否则 {@code ItemRenderer#render} 永远走"普通模型"分支，
     * {@link com.zhushi.synthesis.client.SyringeRenderer} 就成了一坨死代码（§1.3 坑 ②）。
     *
     * <p>为什么用 {@link ModelResourceLocation#inventory(ResourceLocation)}：{@code ModelBakery}
     * 内部就是拿物品 id 的 inventory 变体作为 key 注册物品模型的，键必须完全一致才命中。</p>
     *
     * <p>{@code ModelEvent.ModifyBakingResult} 由 {@code ClientHooks#onModifyBakingResult} 用
     * {@code ModLoader.postEvent(...)} 发出（MOD 总线），此刻 {@code models} 仍可写，改完立刻被
     * {@code ModelManager} / {@code ItemModelShaper} 读走。每次资源重载都会重新烘，所以每次都要包一次；
     * {@code instanceof} 只是防同一个 map 被重复处理。</p>
     */
    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        ModelResourceLocation location = ModelResourceLocation.inventory(
                ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "syringe"));
        BakedModel original = event.getModels().get(location);
        if (original != null && !(original instanceof SyringeItemModel)) {
            event.getModels().put(location, new SyringeItemModel(original));
        }

        // 样品瓶（#12）/ 圆底烧瓶 / 烧杯（#13）：同样必须包一层，否则 isCustomRenderer 恒 false、
        // FluidRendererItemExtensions 挂的自定义渲染器永远不执行。
        for (String id : new String[]{"sample_vial", "round_bottom_flask", "beaker"}) {
            ModelResourceLocation loc = ModelResourceLocation.inventory(
                    ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, id));
            BakedModel baked = event.getModels().get(loc);
            if (baked != null && !(baked instanceof FluidItemModel)) {
                event.getModels().put(loc, new FluidItemModel(baked));
            }
        }
    }

    @SuppressWarnings("deprecation")
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        // Ponder 思索场景接入（第一批 3 个：液化精馏柱 / 工业反应釜 / 核磁共振氢谱仪）。
        // 与 Create 本体 CreateClient.clientInit 完全同一写法：FMLClientSetupEvent 里登记插件，
        // 之后 PonderIndex.reload() 会回调插件的 registerScenes。
        PonderIndex.addPlugin(new SynthesisPonderPlugin());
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

        // 补充液化气体（原本没有液化态的气体 → 液化产物）
        setTranslucent(SynthesisFluids.LIQUEFIED_HYDROGEN, SynthesisFluids.LIQUEFIED_HYDROGEN_FLOWING, SynthesisBlocks.LIQUEFIED_HYDROGEN_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_CHLORINE, SynthesisFluids.LIQUEFIED_CHLORINE_FLOWING, SynthesisBlocks.LIQUEFIED_CHLORINE_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_WATER_GAS, SynthesisFluids.LIQUEFIED_WATER_GAS_FLOWING, SynthesisBlocks.LIQUEFIED_WATER_GAS_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_CRUDE_COAL_GAS, SynthesisFluids.LIQUEFIED_CRUDE_COAL_GAS_FLOWING, SynthesisBlocks.LIQUEFIED_CRUDE_COAL_GAS_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_MIXED_C3, SynthesisFluids.LIQUEFIED_MIXED_C3_FLOWING, SynthesisBlocks.LIQUEFIED_MIXED_C3_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_MIXED_C4, SynthesisFluids.LIQUEFIED_MIXED_C4_FLOWING, SynthesisBlocks.LIQUEFIED_MIXED_C4_BLOCK);

        // 氯碱工业流体
        setTranslucent(SynthesisFluids.BRINE, SynthesisFluids.BRINE_FLOWING, SynthesisBlocks.BRINE_BLOCK);
        setTranslucent(SynthesisFluids.CHLORINE, SynthesisFluids.CHLORINE_FLOWING, SynthesisBlocks.CHLORINE_BLOCK);
        setTranslucent(SynthesisFluids.NAOH_SOLUTION, SynthesisFluids.NAOH_SOLUTION_FLOWING, SynthesisBlocks.NAOH_SOLUTION_BLOCK);
        setTranslucent(SynthesisFluids.HYDROCHLORIC_ACID, SynthesisFluids.HYDROCHLORIC_ACID_FLOWING, SynthesisBlocks.HYDROCHLORIC_ACID_BLOCK);
        setTranslucent(SynthesisFluids.BLEACH, SynthesisFluids.BLEACH_FLOWING, SynthesisBlocks.BLEACH_BLOCK);

        // 粘胶链流体
        setTranslucent(SynthesisFluids.VISCOSE, SynthesisFluids.VISCOSE_FLOWING, SynthesisBlocks.VISCOSE_BLOCK);
        setTranslucent(SynthesisFluids.NITRIC_ACID, SynthesisFluids.NITRIC_ACID_FLOWING, SynthesisBlocks.NITRIC_ACID_BLOCK);

        // 有机合成常温液体（检测系统采样用）
        setTranslucent(SynthesisFluids.METHANOL, SynthesisFluids.METHANOL_FLOWING, SynthesisBlocks.METHANOL_BLOCK);
        setTranslucent(SynthesisFluids.ETHANOL, SynthesisFluids.ETHANOL_FLOWING, SynthesisBlocks.ETHANOL_BLOCK);
        setTranslucent(SynthesisFluids.ACETONE, SynthesisFluids.ACETONE_FLOWING, SynthesisBlocks.ACETONE_BLOCK);
        setTranslucent(SynthesisFluids.BENZENE, SynthesisFluids.BENZENE_FLOWING, SynthesisBlocks.BENZENE_BLOCK);
        setTranslucent(SynthesisFluids.TOLUENE, SynthesisFluids.TOLUENE_FLOWING, SynthesisBlocks.TOLUENE_BLOCK);
        setTranslucent(SynthesisFluids.ETHYL_ACETATE, SynthesisFluids.ETHYL_ACETATE_FLOWING, SynthesisBlocks.ETHYL_ACETATE_BLOCK);

        // 有机合成检测：其余 7 种（氯甲烷为气体 + 液化态）
        setTranslucent(SynthesisFluids.ACETALDEHYDE, SynthesisFluids.ACETALDEHYDE_FLOWING, SynthesisBlocks.ACETALDEHYDE_BLOCK);
        setTranslucent(SynthesisFluids.ACETIC_ACID, SynthesisFluids.ACETIC_ACID_FLOWING, SynthesisBlocks.ACETIC_ACID_BLOCK);
        setTranslucent(SynthesisFluids.PHENOL, SynthesisFluids.PHENOL_FLOWING, SynthesisBlocks.PHENOL_BLOCK);
        setTranslucent(SynthesisFluids.CHLOROMETHANE, SynthesisFluids.CHLOROMETHANE_FLOWING, SynthesisBlocks.CHLOROMETHANE_BLOCK);
        setTranslucent(SynthesisFluids.LIQUEFIED_CHLOROMETHANE, SynthesisFluids.LIQUEFIED_CHLOROMETHANE_FLOWING, SynthesisBlocks.LIQUEFIED_CHLOROMETHANE_BLOCK);
        setTranslucent(SynthesisFluids.CHLOROFORM, SynthesisFluids.CHLOROFORM_FLOWING, SynthesisBlocks.CHLOROFORM_BLOCK);
        setTranslucent(SynthesisFluids.ETHYLENE_GLYCOL, SynthesisFluids.ETHYLENE_GLYCOL_FLOWING, SynthesisBlocks.ETHYLENE_GLYCOL_BLOCK);
        setTranslucent(SynthesisFluids.GLYCEROL, SynthesisFluids.GLYCEROL_FLOWING, SynthesisBlocks.GLYCEROL_BLOCK);
        setTranslucent(SynthesisFluids.CUMENE, SynthesisFluids.CUMENE_FLOWING, SynthesisBlocks.CUMENE_BLOCK);

        // 煤油灯渲染层
        ItemBlockRenderTypes.setRenderLayer(SynthesisBlocks.KEROSENE_LAMP.get(), RenderType.cutout());
        // 双形态实验容器：玻璃需要半透明渲染层（模型 JSON 里同时也写了 "render_type": "translucent"）
        ItemBlockRenderTypes.setRenderLayer(SynthesisBlocks.ROUND_BOTTOM_FLASK.get(), RenderType.translucent());
        ItemBlockRenderTypes.setRenderLayer(SynthesisBlocks.BEAKER.get(), RenderType.translucent());
    }

    private static void setTranslucent(net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.material.Fluid, ?> still,
                                        net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.material.Fluid, ?> flowing,
                                        net.neoforged.neoforge.registries.DeferredBlock<?> block) {
        ItemBlockRenderTypes.setRenderLayer(still.get(), RenderType.translucent());
        ItemBlockRenderTypes.setRenderLayer(flowing.get(), RenderType.translucent());
        ItemBlockRenderTypes.setRenderLayer(block.get(), RenderType.translucent());
    }
}
