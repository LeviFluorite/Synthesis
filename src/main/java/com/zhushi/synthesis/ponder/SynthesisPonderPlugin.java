package com.zhushi.synthesis.ponder;

import com.zhushi.synthesis.SynthesisMod;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/**
 * 本模组的 Ponder（思索）插件入口。
 *
 * <p>由 {@code SynthesisClientEvents#onClientSetup} 里的
 * {@code PonderIndex.addPlugin(new SynthesisPonderPlugin())} 注册（与 Create 本体的
 * {@code CreateClient.clientInit} 同一时机、同一写法）。
 *
 * <p>Ponder 在资源重载/首次进客户端时会调用 {@code PonderIndex.reload()}，再依次对每个插件调用
 * {@link #registerScenes} —— 我们把该模组所有 storyboard 统一交给
 * {@link SynthesisPonderScenes#register}。
 */
public class SynthesisPonderPlugin implements PonderPlugin {

    @Override
    public String getModId() {
        return SynthesisMod.MOD_ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        SynthesisPonderScenes.register(helper);
    }
}
