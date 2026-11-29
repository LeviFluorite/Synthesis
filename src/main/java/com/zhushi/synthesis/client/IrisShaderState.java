package com.zhushi.synthesis.client;

import java.lang.reflect.Method;

/**
 * 查询 Iris 是否正在使用光影（反射实现，不把 Iris 变成硬依赖）。
 *
 * <p>用途：手里煤油灯的动态光在<b>不开光影</b>时靠我们自己摆客户端 {@code minecraft:light} 实现；
 * 开了光影则交给 Iris 的手持光源 uniform（见 {@code KeroseneLampItemIrisMixin}）——
 * 两条路同时开会出现「亮两次」，所以开光影时停掉客户端 light 方块那条路。</p>
 */
public final class IrisShaderState {

    private static Method getInstance;
    private static Method isShaderPackInUse;
    private static boolean unavailable;

    private IrisShaderState() {
    }

    /** 装了 Iris 且当前有光影包在用 → true；没装 Iris / 反射失败 → false。 */
    public static boolean isShaderPackInUse() {
        if (unavailable) {
            return false;
        }
        try {
            if (getInstance == null) {
                Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                getInstance = apiClass.getMethod("getInstance");
                isShaderPackInUse = apiClass.getMethod("isShaderPackInUse");
            }
            Object api = getInstance.invoke(null);
            return api != null && Boolean.TRUE.equals(isShaderPackInUse.invoke(api));
        } catch (Throwable ignored) {
            unavailable = true;     // 没装 Iris / API 版本变了：以后不再尝试
            return false;
        }
    }
}
