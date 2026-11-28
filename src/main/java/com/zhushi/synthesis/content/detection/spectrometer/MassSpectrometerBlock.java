package com.zhushi.synthesis.content.detection.spectrometer;

import com.mojang.serialization.MapCodec;
import com.zhushi.synthesis.SynthesisBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.NotNull;

/**
 * 质谱仪 —— 单方块有机检测机器（判定「是什么」）。
 *
 * <p>接传动轴（背面），转速 &gt; 0 时把样品瓶检测成质谱笔记。逻辑全部在
 * {@link MassSpectrometerBlockEntity}，方块侧沿用
 * {@link AbstractSpectrometerBlock} 的动能 / 交互 / 掉落实现。
 */
public class MassSpectrometerBlock extends AbstractSpectrometerBlock<MassSpectrometerBlockEntity> {

    public static final MapCodec<MassSpectrometerBlock> CODEC = simpleCodec(MassSpectrometerBlock::new);

    public MassSpectrometerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public Class<MassSpectrometerBlockEntity> getBlockEntityClass() {
        return MassSpectrometerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends MassSpectrometerBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.MASS_SPECTROMETER.get();
    }
}
