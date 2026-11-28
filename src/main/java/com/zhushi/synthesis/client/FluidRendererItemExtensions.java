package com.zhushi.synthesis.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * 样品瓶 / 圆底烧瓶 / 烧杯共用的客户端物品扩展：挂 {@link SynthesisFluidItemRenderer}。
 *
 * <p>渲染器<b>懒加载</b>：本扩展实例在 {@code RegisterClientExtensionsEvent} 阶段就被 new 出来，
 * 而 BEWLR 父类构造要 {@code Minecraft.getInstance().getBlockEntityRenderDispatcher()} / 
 * {@code getEntityModels()}，客户端启动早期构造会出事（与 {@code SyringeItemExtensions} 同款处理）。</p>
 */
public class FluidRendererItemExtensions implements IClientItemExtensions {

    private SynthesisFluidItemRenderer renderer;

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (this.renderer == null) {
            this.renderer = new SynthesisFluidItemRenderer();
        }
        return this.renderer;
    }
}
