package com.zhushi.synthesis.content.detection;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 玩家个人的「研究进度」——按玩家持久化（NeoForge {@code AttachmentType}，随玩家 NBT 保存、
 * {@code copyOnDeath} 死亡不掉落、跨维度随玩家走）。
 *
 * <p>状态口径（与企划一致）：
 * <ul>
 *   <li>未鉴定：没记录；</li>
 *   <li>已鉴定：{@link #identified}；</li>
 *   <li>已工业化：{@link #industrialized}（本批机器未做，暂无写入方，GUI 已支持显示）。</li>
 * </ul>
 *
 * <p>修饰符：对象本身可变（GUI / 后续机器直接改集合），序列化由
 * {@code AttachmentType.serializable(...)} 在玩家存档时调用 {@link #serializeNBT} 完成。
 */
public class JournalProgress implements INBTSerializable<CompoundTag> {

    private static final String NBT_IDENTIFIED = "identified";
    private static final String NBT_INDUSTRIALIZED = "industrialized";

    private final Set<ResourceLocation> identified = new LinkedHashSet<>();
    private final Set<ResourceLocation> industrialized = new LinkedHashSet<>();

    // ==================== 查询 ====================

    public boolean isIdentified(ResourceLocation substanceId) {
        return identified.contains(substanceId);
    }

    public boolean isIndustrialized(ResourceLocation substanceId) {
        return industrialized.contains(substanceId);
    }

    /** 只读快照，供 GUI 位图 / 后续门控读取。 */
    public Set<ResourceLocation> identified() {
        return Collections.unmodifiableSet(identified);
    }

    public Set<ResourceLocation> industrialized() {
        return Collections.unmodifiableSet(industrialized);
    }

    // ==================== 修改 ====================

    /** @return 本次是否真的从「未鉴定」变为「已鉴定」 */
    public boolean markIdentified(ResourceLocation substanceId) {
        return identified.add(substanceId);
    }

    /** @return 本次是否真的从「未工业化」变为「已工业化」 */
    public boolean markIndustrialized(ResourceLocation substanceId) {
        return industrialized.add(substanceId);
    }

    // ==================== 持久化 ====================

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.put(NBT_IDENTIFIED, toTag(identified));
        tag.put(NBT_INDUSTRIALIZED, toTag(industrialized));
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        identified.clear();
        identified.addAll(fromTag(tag, NBT_IDENTIFIED));
        industrialized.clear();
        industrialized.addAll(fromTag(tag, NBT_INDUSTRIALIZED));
    }

    private static ListTag toTag(Set<ResourceLocation> ids) {
        ListTag list = new ListTag();
        for (ResourceLocation id : ids) {
            list.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
        }
        return list;
    }

    private static Set<ResourceLocation> fromTag(@Nullable CompoundTag tag, String key) {
        Set<ResourceLocation> result = new LinkedHashSet<>();
        if (tag == null) return result;
        ListTag list = tag.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
            if (id != null) result.add(id);
        }
        return result;
    }
}
