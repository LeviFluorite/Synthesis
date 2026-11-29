package com.zhushi.synthesis.client;

/**
 * 「Iris 手持光源是否真的接上了」的共享状态。
 *
 * <p>由 {@code SynthesisIrisMixinPlugin} 在 mixin 应用阶段写入：只有当 Iris 存在、且我们的
 * {@code KeroseneLampItemIrisMixin} 被应用时才是 {@code true}。</p>
 *
 * <p>用途：{@code KeroseneLampHeldLight} 的客户端 light 方块兜底只有在「光影手持光已经接上」
 * 时才停掉。1.1.25 的 bug 就是没做这个判断——插件判定失败（ModList 在 mixin 阶段还没准备好）
 * 导致手持光没接上，而兜底却被无条件关了，结果光影下煤油灯一点光都没有。</p>
 */
public final class IrisIntegrationState {

    private static volatile boolean handLightActive;

    private IrisIntegrationState() {
    }

    public static void setHandLightActive(boolean active) {
        handLightActive = active;
    }

    /** Iris 的 {@code heldBlockLightValue} 通路是否已接上。 */
    public static boolean handLightActive() {
        return handLightActive;
    }
}
