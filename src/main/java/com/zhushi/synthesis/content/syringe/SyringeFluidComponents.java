package com.zhushi.synthesis.content.syringe;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 注射器的流体组件（{@code docs/syringe-fluid.md} §3）。
 *
 * <p>{@link DeferredRegister.DataComponents#registerComponentType} 是 NeoForge 21.1 提供的数据组件专用注册入口，
 * 签名（javap 核对）：{@code <D> DeferredHolder<DataComponentType<?>, DataComponentType<D>>
 * registerComponentType(String name, UnaryOperator<DataComponentType.Builder<D>> operator)}。</p>
 *
 * <p>{@link DataComponentType.Builder} 只有三个方法：{@code persistent(Codec)}、
 * {@code networkSynchronized(StreamCodec<? super RegistryFriendlyByteBuf, T>)}、{@code build()}。
 * 这里不透传 builder，直接 return builder.persistent(...).networkSynchronized(...) —— 由 registerComponentType 内部 build()。</p>
 *
 * <p>注册点：{@link SynthesisMod} 构造里 {@code SyringeFluidComponents.DATA_COMPONENTS.register(modEventBus)}。</p>
 *
 * <p>工厂用 {@code createDataComponents(Registries.DATA_COMPONENT_TYPE, modId)}（NeoForge 21.1 推荐形式）；
 * 单参重载 {@code createDataComponents(String)} 已 {@code @Deprecated(forRemoval = true)}（21.1 sources 原文：
 * "Scheduled for removal in 1.21.2"）。</p>
 */
public final class SyringeFluidComponents {

    private SyringeFluidComponents() {
    }

    /** 组件注册器（在 {@link SynthesisMod} 构造里 register(modEventBus)）。 */
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SynthesisMod.MOD_ID);

    /**
     * 注射器内的流体：{@code synthesis:syringe_fluid}。
     *
     * <p>持久化用 {@link SimpleFluidContent#CODEC}（= {@code FluidStack.OPTIONAL_CODEC}，含组件补丁，
     * 所以药水的 {@code POTION_CONTENTS} 会被原样存下来）；同步用 {@link SimpleFluidContent#STREAM_CODEC}。</p>
     *
     * <p>⚠️ {@code networkSynchronized} 不能漏：漏了会表现为"单人正常、服务器上窗口全空"。</p>
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SimpleFluidContent>> SYRINGE_FLUID =
            DATA_COMPONENTS.registerComponentType("syringe_fluid",
                    builder -> builder
                            .persistent(SimpleFluidContent.CODEC)
                            .networkSynchronized(SimpleFluidContent.STREAM_CODEC));
}
