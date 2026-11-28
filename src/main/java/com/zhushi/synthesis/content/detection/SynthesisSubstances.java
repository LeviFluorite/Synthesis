package com.zhushi.synthesis.content.detection;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 静态「可检测物质」表 —— 数据加载 / 客户端同步 / 查询的唯一入口。
 *
 * <p>数据来源分两路：
 * <ol>
 *   <li>服务端（含单人游戏的内置服务端）：{@link SubstanceReloadListener} 读
 *       {@code data/synthesis/substance/*.json}，调 {@link #applyServer(Map)}；</li>
 *   <li>客户端：登录 / {@code /reload} 时服务端通过 {@link SubstanceSyncPayload} 把整张表
 *       发过来，{@link #applyClient(CompoundTag)} 写入同一份静态表。
 *       （客户端的资源管理器只加载 {@code assets/}，看不到 {@code data/}，所以必须同步。）</li>
 * </ol>
 *
 * <p>表内容不可变：每次重载都整体替换 {@link #byId} / {@link #sorted}，读取方永远拿到
 * 一致快照（volatile 保证跨线程可见性）。单人游戏里客户端/服务端共享同一份 JVM 静态表，
 * 两者写入的内容相同，互不冲突。
 */
public final class SynthesisSubstances {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** 数据目录：{@code data/<namespace>/substance/<id>.json}（传给 SimpleJsonResourceReloadListener 的目录名）。 */
    public static final String DIRECTORY = "substance";

    private static volatile Map<ResourceLocation, Substance> byId = Map.of();
    private static volatile List<Substance> sorted = List.of();

    private SynthesisSubstances() {
    }

    /**
     * 物质显示名的默认翻译键规则：{@code substance.<id 命名空间>.<id 路径>}。
     *
     * <p>例如 {@code synthesis:ethanol → substance.synthesis.ethanol}。substance JSON 里
     * 可用可选的 {@code name_key} 字段覆盖本规则（自定义数据包 / 与其他模组共享翻译时）。
     * 只影响显示名，NBT / 存档里的物质 id 不变。
     */
    public static String defaultNameKey(ResourceLocation id) {
        return "substance." + id.getNamespace() + "." + id.getPath();
    }

    // ==================== 读取 ====================

    public static Map<ResourceLocation, Substance> all() {
        return byId;
    }

    /** 全部物质，按 id 字典序排序 —— 服务端与客户端顺序一致，GUI / 位图索引都依赖它。 */
    public static List<Substance> sorted() {
        return sorted;
    }

    public static boolean isEmpty() {
        return byId.isEmpty();
    }

    public static int size() {
        return byId.size();
    }

    @Nullable
    public static Substance get(@Nullable ResourceLocation id) {
        if (id == null) return null;
        return byId.get(id);
    }

    public static Optional<Substance> byId(ResourceLocation id) {
        return Optional.ofNullable(byId.get(id));
    }

    /** 按流体反查物质（后续质谱仪 / 氢谱仪用）。 */
    public static Optional<Substance> byFluid(@Nullable Fluid fluid) {
        if (fluid == null) return Optional.empty();
        ResourceLocation fluidId = BuiltInRegistries.FLUID.getKey(fluid);
        if (fluidId == null) return Optional.empty();
        for (Substance substance : sorted) {
            if (fluidId.equals(substance.fluid())) return Optional.of(substance);
        }
        return Optional.empty();
    }

    /** 按物品反查物质（结晶类物质 / 后续检测耗材用）。 */
    public static Optional<Substance> byItem(@Nullable Item item) {
        if (item == null) return Optional.empty();
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        if (itemId == null) return Optional.empty();
        for (Substance substance : sorted) {
            if (itemId.equals(substance.item())) return Optional.of(substance);
        }
        return Optional.empty();
    }

    // ==================== 写入（服务端 json / 客户端同步） ====================

    /** 整体替换物质表（服务端 json 重载、客户端同步都走这里）。 */
    public static void applyServer(Map<ResourceLocation, Substance> loaded) {
        Map<ResourceLocation, Substance> copy = Map.copyOf(loaded);
        List<Substance> list = new ArrayList<>(copy.values());
        list.sort(Comparator.comparing(substance -> substance.id().toString()));
        byId = copy;
        sorted = List.copyOf(list);
    }

    /** 序列化整张表（服务端 → 客户端同步用）。 */
    public static CompoundTag toTag() {
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        for (Substance substance : sorted) {
            list.add(substance.toTag());
        }
        root.put("substances", list);
        return root;
    }

    /** 客户端接收服务端同步的表（payload handler 调用）。 */
    public static void applyClient(CompoundTag root) {
        ListTag list = root.getList("substances", Tag.TAG_COMPOUND);
        Map<ResourceLocation, Substance> parsed = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            try {
                Substance substance = Substance.fromTag(list.getCompound(i));
                parsed.put(substance.id(), substance);
            } catch (RuntimeException e) {
                LOGGER.warn("Synthesis：客户端同步的物质数据损坏，已跳过第 {} 条：{}", i, e.getMessage());
            }
        }
        applyServer(parsed);
        LOGGER.info("Synthesis：客户端已同步 {} 种可检测物质", parsed.size());
    }
}
