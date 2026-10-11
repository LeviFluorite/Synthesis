package com.zhushi.synthesis;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import org.jetbrains.annotations.NotNull;

/**
 * 通用的流体类型——可用不同的纹理、色调、以及是否气体来创建多种流体。
 * <p>
 * ★ 直接实现 {@link IClientFluidTypeExtensions} 接口，
 * 这样 {@code IClientFluidTypeExtensions.of(fluidType)} 可以通过
 * instanceof 检查自动发现本实现，无需依赖事件注册系统。
 */
public class BaseFluidType extends FluidType implements IClientFluidTypeExtensions {

    private final ResourceLocation stillTexture;
    private final ResourceLocation flowingTexture;
    private final int tintColor;
    private final boolean gaseous;

    public BaseFluidType(Properties properties,
                         ResourceLocation stillTexture,
                         ResourceLocation flowingTexture,
                         int tintColor,
                         boolean gaseous) {
        super(properties);
        this.stillTexture = stillTexture;
        this.flowingTexture = flowingTexture;
        this.tintColor = tintColor;
        this.gaseous = gaseous;
    }

    public BaseFluidType(Properties properties,
                         ResourceLocation stillTexture,
                         ResourceLocation flowingTexture,
                         int tintColor) {
        this(properties, stillTexture, flowingTexture, tintColor, false);
    }

    // ========== IClientFluidTypeExtensions 实现 ==========

    /* 无参版本（某些 NeoForge 内部调用） */
    @Override
    public @NotNull ResourceLocation getStillTexture() {
        return stillTexture;
    }

    @Override
    public @NotNull ResourceLocation getFlowingTexture() {
        return flowingTexture;
    }

    @Override
    public int getTintColor() {
        return tintColor;
    }

    /* FluidStack 版本 — 物品（桶）渲染 */
    @Override
    public @NotNull ResourceLocation getStillTexture(@NotNull FluidStack stack) {
        return stillTexture;
    }

    @Override
    public @NotNull ResourceLocation getFlowingTexture(@NotNull FluidStack stack) {
        return flowingTexture;
    }

    @Override
    public int getTintColor(@NotNull FluidStack stack) {
        return tintColor;
    }

    /* FluidState 版本 — 流体方块渲染 */
    @Override
    public @NotNull ResourceLocation getStillTexture(@NotNull FluidState state,
                                                     @NotNull BlockAndTintGetter getter,
                                                     @NotNull BlockPos pos) {
        return stillTexture;
    }

    @Override
    public @NotNull ResourceLocation getFlowingTexture(@NotNull FluidState state,
                                                       @NotNull BlockAndTintGetter getter,
                                                       @NotNull BlockPos pos) {
        return flowingTexture;
    }

    @Override
    public int getTintColor(@NotNull FluidState state,
                            @NotNull BlockAndTintGetter getter,
                            @NotNull BlockPos pos) {
        return tintColor;
    }

    // ========== 其他方法 ==========

    public boolean isGaseousFluid() {
        return gaseous;
    }
}
