package com.zhushi.synthesis.content.distillation;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * 分馏塔方块 — 继承 {@link SynthesisTankBlock} 公共基类。
 */
public class DistillationTankBlock extends SynthesisTankBlock implements IBE<DistillationTankBlockEntity> {

    public static final MapCodec<DistillationTankBlock> CODEC = simpleCodec(DistillationTankBlock::new);

    public DistillationTankBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected Item getControllerItem() {
        return SynthesisItems.DISTILLATION_CONTROLLER.get();
    }

    @Override
    public Class<DistillationTankBlockEntity> getBlockEntityClass() {
        return DistillationTankBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends DistillationTankBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.DISTILLATION_TANK.get();
    }
}
