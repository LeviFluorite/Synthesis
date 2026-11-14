package com.zhushi.synthesis.client;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * 注射器的客户端物品扩展 —— 唯一的用途是把 {@link SyringeRenderer} 挂上去。
 *
 * <p>注册点：{@code SynthesisClientEvents#onRegisterClientExtensions(RegisterClientExtensionsEvent)}
 * 里的 {@code event.registerItem(new SyringeItemExtensions(), SynthesisItems.SYRINGE.get())}。
 * 该事件是 MOD 总线 + 仅客户端（{@code IModBusEvent}，{@code Dist.CLIENT}）。</p>
 *
 * <p>渲染器<b>懒加载</b>：{@link SyringeRenderer} 的父类构造要
 * {@code Minecraft.getInstance().getBlockEntityRenderDispatcher()} 与
 * {@code getEntityModels()}，在客户端启动早期（模型集/实体模型还没就绪时）构造会出事。
 * 本扩展实例在注册阶段就被 new 出来，所以渲染器必须等到第一次真正渲染时再造。</p>
 */
public class SyringeItemExtensions implements IClientItemExtensions {

    /** 懒加载单例：一个 BEWLR 实例可以服务所有注射器物品栈。 */
    private SyringeRenderer renderer;

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (this.renderer == null) {
            this.renderer = new SyringeRenderer();
        }
        return this.renderer;
    }
}
