package com.zhushi.synthesis.content.detection;

import com.zhushi.synthesis.SynthesisMod;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;

/**
 * 检测系统的数据事件（GAME 总线）。
 *
 * <ol>
 *   <li>{@link AddReloadListenerEvent}：注册 {@link SubstanceReloadListener}，
 *       服务端启动 / {@code /reload} 时重新读取 {@code data/synthesis/substance/*.json}；</li>
 *   <li>{@link OnDatapackSyncEvent}：玩家登录 / {@code /reload} 时把整张物质表同步给客户端
 *       （事件保证在 tags / recipes 之前发出，客户端 GUI 打开时表已就绪）。</li>
 * </ol>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class DetectionEvents {

    private DetectionEvents() {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new SubstanceReloadListener());
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(DetectionNetwork::syncTo);
    }
}
