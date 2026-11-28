package com.zhushi.synthesis.content.detection.spectrometer;

import com.mojang.serialization.MapCodec;
import com.zhushi.synthesis.SynthesisBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.NotNull;

/**
 * 核磁共振氢谱仪 —— 单方块有机检测机器（判定「结构」）。
 *
 * <p>接传动轴（背面），转速 &gt; 0 且正下方有热源时把样品瓶检测成氢谱笔记。逻辑全部在
 * {@link NmrSpectrometerBlockEntity}，方块侧沿用
 * {@link AbstractSpectrometerBlock} 的动能 / 交互 / 掉落实现。
 */
public class NmrSpectrometerBlock extends AbstractSpectrometerBlock<NmrSpectrometerBlockEntity> {

    public static final MapCodec<NmrSpectrometerBlock> CODEC = simpleCodec(NmrSpectrometerBlock::new);

    public NmrSpectrometerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public Class<NmrSpectrometerBlockEntity> getBlockEntityClass() {
        return NmrSpectrometerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends NmrSpectrometerBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.NMR_SPECTROMETER.get();
    }
}
