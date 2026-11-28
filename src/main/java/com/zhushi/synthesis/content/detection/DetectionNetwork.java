package com.zhushi.synthesis.content.detection;

import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * 检测系统的网络注册与同步工具。
 *
 * <p>目前只有一条 payload：{@link SubstanceSyncPayload}（服务端 → 客户端，整张物质表）。
 * 鉴定按钮走原版 {@code ServerboundContainerButtonClickPacket}（
 * {@code AbstractContainerMenu#clickMenuButton}），不需要自定义网络包。
 */
public final class DetectionNetwork {

    private DetectionNetwork() {
    }

    /** 在 MOD 事件总线上调用（{@code SynthesisMod} 构造器）。 */
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(
                SubstanceSyncPayload.TYPE,
                SubstanceSyncPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> SynthesisSubstances.applyClient(payload.data())));
    }

    /** 把当前服务端的物质表发给单个玩家。 */
    public static void syncTo(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new SubstanceSyncPayload(SynthesisSubstances.toTag()));
    }
}
