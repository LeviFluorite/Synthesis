package com.zhushi.synthesis.ponder;

import com.zhushi.synthesis.SynthesisMod;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/**
 * 第一批 Ponder 场景的注册表（3 个）。
 *
 * <p>每个 storyboard 挂在「启动它的物品」上：玩家把鼠标移到该物品上并按住思索键即可观看。
 * 第二个参数是蓝图路径 —— 本模组暂未随包提供蓝图（见 {@link PonderSceneUtil} 类注释），
 * 所以场景内容全部由 storyboard 在代码里现场摆放，蓝图缺失只会让 Ponder 记一条
 * “Ponder schematic missing” 日志，场景本身仍能正常播放。
 */
public final class SynthesisPonderScenes {

    private SynthesisPonderScenes() {
    }

    public static void register(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        // 液化精馏柱：手持液化器控制器右键 Create 流体储罐结构
        helper.addStoryBoard(id("liquefier_controller"), "liquefier", LiquefierPonderScene::scene);
        // 工业反应釜：手持反应釜控制器右键 Create 流体储罐结构
        helper.addStoryBoard(id("reactor_controller"), "reactor", ReactorPonderScene::scene);
        // 核磁共振氢谱仪：单方块检测机
        helper.addStoryBoard(id("nmr_spectrometer"), "nmr_spectrometer", SpectrometerPonderScene::scene);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(SynthesisMod.MOD_ID, path);
    }
}
