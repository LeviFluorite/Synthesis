package com.zhushi.synthesis.content.detection;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import com.zhushi.synthesis.SynthesisMod;

/**
 * 服务端 → 客户端：整张「可检测物质」静态表。
 *
 * <p>为什么需要同步：客户端的资源管理器只暴露 {@code assets/}，看不到
 * {@code data/synthesis/substance/}（数据包资源只在服务端加载），
 * 而物品 tooltip 与学术期刊 GUI 都在客户端渲染，因此登录 / {@code /reload} 时
 * 由 {@link DetectionEvents} 把整张表一次性发过来。
 *
 * <p>整张表用 NBT 承载，避免为 {@link Substance} 再写一套 StreamCodec；
 * 14 条物质的数据量只有几 KB。
 */
public record SubstanceSyncPayload(CompoundTag data) implements CustomPacketPayload {

    public static final Type<SubstanceSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, "substance_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SubstanceSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.COMPOUND_TAG, SubstanceSyncPayload::data,
                    SubstanceSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
