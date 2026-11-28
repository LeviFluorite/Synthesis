package com.zhushi.synthesis.content.detection;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 物质数据加载器 —— 随数据包重载（启动 / {@code /reload}）读取
 * {@code data/synthesis/substance/*.json}，解析后写入 {@link SynthesisSubstances}。
 *
 * <p>单条数据解析失败只记错误日志并跳过，不会让整个数据包重载失败（避免一个坏 JSON
 * 把游戏卡死在加载界面）。服务端在 {@code AddReloadListenerEvent} 注册；
 * 客户端不需要注册 —— 客户端通过 {@link SubstanceSyncPayload} 从服务端同步整张表。
 */
public class SubstanceReloadListener extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();

    public SubstanceReloadListener() {
        super(new Gson(), SynthesisSubstances.DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> jsons, ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<ResourceLocation, Substance> parsed = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : jsons.entrySet()) {
            ResourceLocation id = entry.getKey();
            try {
                JsonElement json = entry.getValue();
                if (json == null || !json.isJsonObject()) {
                    throw new IllegalArgumentException("顶层必须是 JSON 对象");
                }
                parsed.put(id, Substance.fromJson(id, json.getAsJsonObject()));
            } catch (RuntimeException e) {
                LOGGER.error("Synthesis：物质数据 {} 解析失败，已跳过：{}", id, e.getMessage());
            }
        }
        SynthesisSubstances.applyServer(parsed);
        LOGGER.info("Synthesis：已加载 {} 种可检测物质（共发现 {} 条数据）", parsed.size(), jsons.size());
    }
}
