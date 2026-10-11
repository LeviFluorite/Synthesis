package com.zhushi.synthesis.worldgen;

import com.mojang.serialization.Codec;
import com.zhushi.synthesis.SynthesisMod;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;

/**
 * 油砂矿自定义生成特征。
 * <p>
 * 继承 {@link OreFeature} 以复用原版的矿脉生成算法（团簇替换），
 * 但注册为合成专属的 feature 类型（{@code synthesis:ore_oil_sand}），
 * 与原版 {@code minecraft:ore} 解耦，为后续扩展保留代码修改入口。
 * </p>
 *
 * <h3>后续可自行添加的自定义行为：</h3>
 * <ul>
 *   <li>Y 高度依赖的替换规则（浅层多/深层少）</li>
 *   <li>生物群系特定密度调整</li>
 *   <li>生成时连带产生原油流体</li>
 *   <li>与 Create 的填充机械联动（如挖掘时渗出原油）</li>
 * </ul>
 */
public class OilSandFeature extends OreFeature {

    /**
     * @param codec 配置的序列化 codec，传入 {@link OreConfiguration#CODEC} 以使用原版矿脉配置格式
     */
    public OilSandFeature(Codec<OreConfiguration> codec) {
        super(codec);
    }
}
