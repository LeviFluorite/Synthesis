package com.zhushi.synthesis.content.liquefier.column;

/**
 * 单格储罐的「层能力刷新」接口 —— 由 {@code mixin/FluidTankBlockEntityMixin} 让 Create 的
 * {@code FluidTankBlockEntity} 实现。
 *
 * <p>Create 的能力缓存字段 {@code fluidCapability} 是每个 BE 各自的一份，能力注册用的 lambda
 * 直接读这个字段（见 Create {@code FluidTankBlockEntity#registerCapabilities}），所以激活精馏柱时
 * 必须把结构里<b>每一格</b> BE 的缓存都重算一遍，否则贴着结构部件的管道会继续用激活前的
 * 原版储罐 handler（全结构共用一个罐）。这里通过接口暴露「让这一格按自己所在层重算能力」，
 * 使 {@link LiquefierDataHolder#synthesis$activateLiquefier} 能对任意一格调用。
 */
public interface LiquefierLayerRefresher {

    /**
     * 重算本格的能力缓存：Create 的 {@code refreshCapability()} 内部会重新走
     * {@code handlerForCapability()}，而 Mixin 在那里的 HEAD 注入会按本格相对 controller 的 Y 偏移
     * 返回对应层的层罐。
     */
    void synthesis$refreshLayerCapability();
}
