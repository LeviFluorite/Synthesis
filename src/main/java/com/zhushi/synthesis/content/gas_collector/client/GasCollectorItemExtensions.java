package com.zhushi.synthesis.content.gas_collector.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * 集气瓶客户端扩展 — 注册自定义渲染器（瓶内气体渲染）。
 */
public class GasCollectorItemExtensions implements IClientItemExtensions {

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        return GasCollectorRenderer.INSTANCE;
    }
}
