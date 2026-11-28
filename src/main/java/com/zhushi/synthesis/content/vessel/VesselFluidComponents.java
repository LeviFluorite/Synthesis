package com.zhushi.synthesis.content.vessel;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 圆底烧瓶 / 烧杯<b>物品形态</b>的流体数据组件：{@code synthesis:vessel_fluid}。
 *
 * <p>为什么用数据组件而不是只靠 {@code CUSTOM_DATA} 里的 NBT：</p>
 * <ol>
 *   <li>物品流体能力 {@link net.neoforged.neoforge.fluids.capability.IFluidHandlerItem} 的
 *       {@code fill / drain} 拿不到 {@code HolderLookup.Provider}，没法把 {@code FluidStack}
 *       的组件补丁（药水等）序列化成 NBT；{@link net.neoforged.neoforge.fluids.SimpleFluidContent}
 *       自带 codec，读写都不需要注册表访问。</li>
 *   <li>数据组件默认会被物品同步（{@code networkSynchronized}），创造栏 / JEI / 手持渲染都拿得到。</li>
 * </ol>
 *
 * <p>方块形态的流体仍然存在 {@link FluidVesselBlockEntity} 的流体槽里；破坏方块时
 * （{@code BlockDropsEvent}）会同时写回本组件 + {@code CUSTOM_DATA} + {@code BLOCK_ENTITY_DATA}
 * 三份，放置时三份都能还原。</p>
 */
public final class VesselFluidComponents {

    private VesselFluidComponents() {
    }

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SynthesisMod.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SimpleFluidContent>> VESSEL_FLUID =
            DATA_COMPONENTS.registerComponentType("vessel_fluid",
                    builder -> builder
                            .persistent(SimpleFluidContent.CODEC)
                            .networkSynchronized(SimpleFluidContent.STREAM_CODEC));
}
