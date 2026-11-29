package com.zhushi.synthesis.client;

import net.neoforged.fml.loading.FMLEnvironment;

/**
 * 工具提示（tooltip）的「按住展开」判定（#38）。
 *
 * <p>动机：物品用法写成一大段横排，在 tooltip 里会糊成一坨、还互相挤压。参照 Create 原版物品的
 * 习惯——<b>默认只显示一两行关键信息 + 一句「按住 Shift / Ctrl 查看用法」</b>，按住按键才展开
 * 逐条说明。</p>
 *
 * <p>为什么放在 client 包：{@code Screen.hasShiftDown()/hasControlDown()} 是客户端类。
 * 方法内部<b>先判断 Dist</b>，专用服务端调用时直接返回 false，永远不会碰到 {@code Screen}，
 * 因此可以在公共代码（物品类）里安全调用。</p>
 */
public final class TooltipExpansion {

    private TooltipExpansion() {
    }

    /** 客户端且按住 Shift / Ctrl 时为 true；专用服务端恒 false。 */
    public static boolean expanded() {
        if (!FMLEnvironment.dist.isClient()) {
            return false;
        }
        return net.minecraft.client.gui.screens.Screen.hasShiftDown()
                || net.minecraft.client.gui.screens.Screen.hasControlDown();
    }
}
