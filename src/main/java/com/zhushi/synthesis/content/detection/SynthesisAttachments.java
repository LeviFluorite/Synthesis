package com.zhushi.synthesis.content.detection;

import com.zhushi.synthesis.SynthesisMod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * 玩家「研究进度」数据附件（NeoForge {@code AttachmentType}）。
 *
 * <p>选 {@code AttachmentType} 而不是 {@code SavedData} 的原因：企划已定「按玩家解锁」，
 * 且玩家进度需要跨维度 / 死亡保留。{@code copyOnDeath} 保证死亡重生后不丢；
 * 序列化走 {@code INBTSerializable<CompoundTag>}，随玩家存档自动保存，
 * 不需要额外写文件、也不需要 UUID 索引表。
 */
public final class SynthesisAttachments {

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, SynthesisMod.MOD_ID);

    /** 玩家鉴定 / 工业化进度。读取方式：{@code player.getData(SynthesisAttachments.JOURNAL_PROGRESS)} */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<JournalProgress>> JOURNAL_PROGRESS =
            ATTACHMENT_TYPES.register("journal_progress", () ->
                    AttachmentType.serializable(JournalProgress::new)
                            .copyOnDeath()
                            .build());

    private SynthesisAttachments() {
    }
}
