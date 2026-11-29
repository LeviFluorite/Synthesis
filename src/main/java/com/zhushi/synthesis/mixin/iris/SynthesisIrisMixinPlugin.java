package com.zhushi.synthesis.mixin.iris;

import net.neoforged.fml.ModList;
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
 */
public final class SynthesisIrisMixinPlugin implements IMixinConfigPlugin {

    private boolean irisLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        irisLoaded = ModList.get() != null && ModList.get().isLoaded("iris");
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
