package com.zhushi.synthesis.mixin.iris;

import com.zhushi.synthesis.client.IrisIntegrationState;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Iris 专用 mixin 配置的开关：<b>只有装 Iris 时才应用</b>。
 *
 * <p>为什么需要它：{@code KeroseneLampItemIrisMixin} 里 {@code implements IrisItemLightProvider}
 * 引用了 Iris 的类。如果没装 Iris 还应用这个 mixin，加载我们的物品类时会
 * {@code NoClassDefFoundError}。用 mixin config plugin 在应用阶段拦掉，Iris 不存在时
 * 这个 mixin 类根本不会被加载，公共 jar 也就不依赖 Iris 的存在。</p>
 *
 * <h2>1.1.25 的教训</h2>
 * <p>旧版在 {@link #onLoad} 里用 {@code ModList.get().isLoaded("iris")} 判定。但 mixin 配置应用
 * 发生在 mod 列表就绪<b>之前</b>，{@code ModList.get()} 可能还是 null / 空表，于是判定恒为
 * false、mixin 静默不应用（日志里连一行都不留），手持光没接上；再叠加「开光影就关掉客户端
 * light 兜底」的改动，就变成了完全没光。</p>
 *
 * <p>现在改成：先查 {@link LoadingModList}（这个阶段可用），再退到直接探测 Iris 的 API 类
 * （{@code Class.forName}，不初始化）。并且把判定结果打到日志、写进
 * {@link IrisIntegrationState}，让「兜底关不关」有依据。</p>
 */
public final class SynthesisIrisMixinPlugin implements IMixinConfigPlugin {

    private boolean irisLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        irisLoaded = detectIris();
        IrisIntegrationState.setHandLightActive(irisLoaded);
        // 这条日志是排查「煤油灯光影没光」的第一现场证据，别删
        System.out.println("[Synthesis] Iris dynamic hand light integration: " + (irisLoaded ? "ON" : "OFF"));
    }

    /** 先信 LoadingModList，再退到类探测；两条都失败就当没装 Iris。 */
    private static boolean detectIris() {
        try {
            LoadingModList list = LoadingModList.get();
            if (list != null && list.getModFileById("iris") != null) {
                return true;
            }
        } catch (Throwable ignored) {
            // 早期阶段 API 不可用：继续走类探测
        }
        try {
            Class.forName("net.irisshaders.iris.api.v0.item.IrisItemLightProvider", false,
                    SynthesisIrisMixinPlugin.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return irisLoaded;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
