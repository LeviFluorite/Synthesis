package com.zhushi.synthesis.content.detection;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 「可检测物质」的数据定义（data-driven）。
 *
 * <p>来源：{@code data/synthesis/substance/<id>.json}，由 {@link SubstanceReloadListener} 读取，
 * 存进 {@link SynthesisSubstances} 的静态表，供：
 * <ul>
 *   <li>质谱笔记 / 氢谱笔记的 tooltip（客户端）；</li>
 *   <li>学术期刊 GUI 的列表（客户端 + 服务端 / 后续机器逻辑）；</li>
 *   <li>后续质谱仪 / 氢谱仪按流体 id 反查物质（{@link SynthesisSubstances#byFluid}）。</li>
 * </ul>
 *
 * <p>JSON 字段（与企划一致）：
 * <pre>{@code
 * { "name": "乙醇", "formula": "C2H6O", "mass": 46,
 *   "name_key": "substance.synthesis.ethanol",  // 可选，缺省 = substance.<命名空间>.<路径>
 *   "density": 0.789,                  // 可选，常温密度 g/cm³；缺省 0 = 未知
 *   "ms_peaks":   [{"mz": 31, "intensity": 100}, ...],
 *   "nmr_groups": [{"shift": 3.7, "integral": 2}, ...],
 *   "fluid": "synthesis:ethanol",     // 可选
 *   "item":  "synthesis:...",          // 可选
 * }
 * }</pre>
 *
 * <p>{@code density}（#22）单位 <b>g/cm³</b>，填常温真实值：液体/固体填液态或固态密度，
 * 气体填<b>气态</b>密度（如氯甲烷 0.0021）。{@code 0} 表示「未知」——查询方
 * （{@link com.zhushi.synthesis.util.SubstanceDensity}）会退回流体自身的密度数据或安全兜底，
 * 绝不把 0 当真实密度参与浮沉判断。</p>
 *
 * <p>{@code name_key} 是显示名的翻译键：所有 UI（tooltip / 学术期刊 / 护目镜）都通过
 * {@link #displayName()} 取 {@code Component.translatable(nameKey)}，因此英文客户端会显示英文，
 * 中文客户端显示中文。{@code name} 字段保留为「翻译键缺翻译时的兜底文本」（同时兼容旧数据包），
 * 不再直接作为显示名。缺省 {@code name_key} 时按
 * {@code substance.<id 命名空间>.<id 路径>} 推导（见 {@link SynthesisSubstances#defaultNameKey}）。
 *
 * <p>{@code fluid} / {@code item} 目前为占位（14 种物质的流体/物品尚未加入游戏），
 * 加载器允许缺省；等后续批次加入对应流体/物品后，在 JSON 里补上即可自动关联，
 * 不需要改 Java 代码。
 */
public record Substance(
        ResourceLocation id,
        String name,
        String nameKey,
        String formula,
        int mass,
        /**
         * 常温密度（g/cm³）；{@code 0} = 未知。
         *
         * <p>用于「固体在液体里浮还是沉」与「气体分层」（#22）。液体 / 固体填该物态下的真实密度，
         * 气体填<b>气态</b>密度（量级 0.001~0.003），不要拿液化密度冒充——气体本身不参与固体浮沉，
         * 只在气体分层里用来排序（见 {@link com.zhushi.synthesis.util.SubstanceDensity}）。</p>
         */
        double density,
        List<MassPeak> msPeaks,
        List<NmrGroup> nmrGroups,
        @Nullable ResourceLocation fluid,
        @Nullable ResourceLocation item
) {

    /** 质谱碎片峰：m/z 与相对强度（0-100，100 = 基峰）。 */
    public record MassPeak(int mz, int intensity) {
    }

    /** 核磁共振氢谱峰组：化学位移（ppm）与积分（氢原子数）。 */
    public record NmrGroup(double shift, int integral) {
    }

    public Substance {
        msPeaks = List.copyOf(msPeaks);
        nmrGroups = List.copyOf(nmrGroups);
    }

    /** 是否有任何谱图数据（占位物质可能只有 name/formula/mass）。 */
    public boolean hasSpectra() {
        return !msPeaks.isEmpty() || !nmrGroups.isEmpty();
    }

    /**
     * 是否填了有效密度（{@code > 0}）。
     *
     * <p>返回 {@code false} 时，调用方必须把密度当「未知」处理（固体默认沉底；
     * 气体排序退回 {@code FluidType#getDensity()}），不能拿 0 当真实密度比较。</p>
     */
    public boolean hasDensity() {
        return density > 0.0 && Double.isFinite(density);
    }

    /**
     * 当前语言下的显示名：{@code Component.translatable(nameKey)}。
     *
     * <p>翻译键缺翻译（例如第三方数据包只给了 name_key 没带 lang）时回退到 JSON 里的
     * {@code name} 原文；两者都缺时才显示翻译键本身（原版行为）。
     */
    public Component displayName() {
        return Component.translatableWithFallback(nameKey, name);
    }

    // ==================== JSON → 对象 ====================

    /**
     * 解析一条物质 JSON。
     *
     * @throws IllegalArgumentException JSON 结构不合法（由调用方跳过该条并记日志）
     */
    public static Substance fromJson(ResourceLocation id, JsonObject json) {
        String name = GsonHelper.getAsString(json, "name").trim();
        String formula = GsonHelper.getAsString(json, "formula").trim();
        int mass = GsonHelper.getAsInt(json, "mass");
        if (name.isEmpty()) throw new IllegalArgumentException("name 不能为空");
        if (formula.isEmpty()) throw new IllegalArgumentException("formula 不能为空");
        if (mass <= 0) throw new IllegalArgumentException("mass 必须为正整数");

        String nameKey = readNameKey(json, id);
        double density = readDensity(json);
        List<MassPeak> peaks = new ArrayList<>();
        if (json.has("ms_peaks") && !json.get("ms_peaks").isJsonNull()) {
            JsonArray array = GsonHelper.getAsJsonArray(json, "ms_peaks");
            for (JsonElement element : array) {
                JsonObject peak = element.getAsJsonObject();
                int mz = GsonHelper.getAsInt(peak, "mz");
                int intensity = GsonHelper.getAsInt(peak, "intensity", 100);
                if (mz <= 0) throw new IllegalArgumentException("ms_peaks.mz 必须为正整数");
                peaks.add(new MassPeak(mz, Math.max(0, Math.min(100, intensity))));
            }
        }

        List<NmrGroup> groups = new ArrayList<>();
        if (json.has("nmr_groups") && !json.get("nmr_groups").isJsonNull()) {
            JsonArray array = GsonHelper.getAsJsonArray(json, "nmr_groups");
            for (JsonElement element : array) {
                JsonObject group = element.getAsJsonObject();
                double shift = GsonHelper.getAsDouble(group, "shift");
                int integral = GsonHelper.getAsInt(group, "integral");
                if (integral < 0) throw new IllegalArgumentException("nmr_groups.integral 不能为负");
                groups.add(new NmrGroup(shift, integral));
            }
        }

        return new Substance(id, name, nameKey, formula, mass, density, peaks, groups,
                readOptionalId(json, "fluid"), readOptionalId(json, "item"));
    }

    /**
     * 读可选的 {@code density}（g/cm³）。
     *
     * <p>缺省 = {@code 0}（未知，兼容旧数据包）；负数 / 非有限值视为数据错误（抛
     * {@link IllegalArgumentException}，由 {@link SubstanceReloadListener} 跳过该条并记日志）；
     * 非数字类型由 {@link GsonHelper} 抛异常，走同一条错误路径。</p>
     */
    private static double readDensity(JsonObject json) {
        if (!json.has("density") || json.get("density").isJsonNull()) return 0.0;
        double density = GsonHelper.getAsDouble(json, "density");
        if (!Double.isFinite(density) || density < 0.0) {
            throw new IllegalArgumentException("density 必须是非负数（0 表示未知）：" + density);
        }
        return density;
    }

    /** 读可选的 {@code name_key}；缺省时按 {@link SynthesisSubstances#defaultNameKey} 推导。 */
    private static String readNameKey(JsonObject json, ResourceLocation id) {
        if (json.has("name_key") && !json.get("name_key").isJsonNull()) {
            String value = GsonHelper.convertToString(json.get("name_key"), "name_key").trim();
            if (!value.isEmpty()) return value;
        }
        return SynthesisSubstances.defaultNameKey(id);
    }

    @Nullable
    private static ResourceLocation readOptionalId(JsonObject json, String key) {
        if (!json.has(key) || json.get(key).isJsonNull()) return null;
        String value = GsonHelper.convertToString(json.get(key), key).trim();
        if (value.isEmpty()) return null;
        ResourceLocation parsed = ResourceLocation.tryParse(value);
        if (parsed == null) throw new IllegalArgumentException(key + " 不是合法的资源 id：" + value);
        return parsed;
    }

    // ==================== 对象 → NBT（服务端 → 客户端同步用） ====================

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putString("name", name);
        tag.putString("name_key", nameKey);
        tag.putString("formula", formula);
        tag.putInt("mass", mass);
        // density 总是写出（0 = 未知）；旧版客户端只会忽略这个多余字段，不影响同步
        tag.putDouble("density", density);
        if (fluid != null) tag.putString("fluid", fluid.toString());
        if (item != null) tag.putString("item", item.toString());

        ListTag peaks = new ListTag();
        for (MassPeak peak : msPeaks) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("mz", peak.mz());
            entry.putInt("intensity", peak.intensity());
            peaks.add(entry);
        }
        tag.put("ms_peaks", peaks);

        ListTag groups = new ListTag();
        for (NmrGroup group : nmrGroups) {
            CompoundTag entry = new CompoundTag();
            entry.putDouble("shift", group.shift());
            entry.putInt("integral", group.integral());
            groups.add(entry);
        }
        tag.put("nmr_groups", groups);
        return tag;
    }

    /**
     * 从同步 NBT 还原。
     *
     * @throws IllegalArgumentException NBT 结构不合法
     */
    public static Substance fromTag(CompoundTag tag) {
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("id"));
        if (id == null) throw new IllegalArgumentException("无效的物质 id：" + tag.getString("id"));

        int mass = tag.getInt("mass");
        if (mass <= 0) throw new IllegalArgumentException("mass 必须为正整数");

        List<MassPeak> peaks = new ArrayList<>();
        ListTag peakList = tag.getList("ms_peaks", Tag.TAG_COMPOUND);
        for (int i = 0; i < peakList.size(); i++) {
            CompoundTag entry = peakList.getCompound(i);
            peaks.add(new MassPeak(entry.getInt("mz"), entry.getInt("intensity")));
        }

        List<NmrGroup> groups = new ArrayList<>();
        ListTag groupList = tag.getList("nmr_groups", Tag.TAG_COMPOUND);
        for (int i = 0; i < groupList.size(); i++) {
            CompoundTag entry = groupList.getCompound(i);
            groups.add(new NmrGroup(entry.getDouble("shift"), entry.getInt("integral")));
        }

        return new Substance(id, tag.getString("name"), readNameKey(tag, id), tag.getString("formula"), mass,
                readDensity(tag), peaks, groups, readTagId(tag, "fluid"), readTagId(tag, "item"));
    }

    /**
     * 从同步 NBT 读 {@code density}。
     *
     * <p><b>旧存档 / 旧服务端兼容</b>：没有这个字段时读成 {@code 0}（未知），
     * 而不是报错——#22 之前生成的存档 / 老版本服务端同步过来的数据都能照常工作。</p>
     */
    private static double readDensity(CompoundTag tag) {
        if (!tag.contains("density", Tag.TAG_ANY_NUMERIC)) return 0.0;
        double density = tag.getDouble("density");
        return Double.isFinite(density) && density > 0.0 ? density : 0.0;
    }

    /** 从同步 NBT 读 {@code name_key}；旧版本服务端没发该字段时按 id 推导（向后兼容）。 */
    private static String readNameKey(CompoundTag tag, ResourceLocation id) {
        if (tag.contains("name_key", Tag.TAG_STRING)) {
            String value = tag.getString("name_key").trim();
            if (!value.isEmpty()) return value;
        }
        return SynthesisSubstances.defaultNameKey(id);
    }

    @Nullable
    private static ResourceLocation readTagId(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_STRING)) return null;
        return ResourceLocation.tryParse(tag.getString(key));
    }
}
