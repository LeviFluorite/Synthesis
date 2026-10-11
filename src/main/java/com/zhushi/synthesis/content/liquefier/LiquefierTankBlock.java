package com.zhushi.synthesis.content.liquefier;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.NotNull;

/**
 * 液化器（冷却器）方块 — 继承 {@link SynthesisTankBlock} 公共基类。
 */
public class LiquefierTankBlock extends SynthesisTankBlock implements IBE<LiquefierTankBlockEntity> {

    public static final MapCodec<LiquefierTankBlock> CODEC = simpleCodec(LiquefierTankBlock::new);

    public LiquefierTankBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected Item getControllerItem() {
        return SynthesisItems.LIQUEFIER_CONTROLLER.get();
    }

    @Override
    public Class<LiquefierTankBlockEntity> getBlockEntityClass() {
        return LiquefierTankBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends LiquefierTankBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.LIQUEFIER_TANK.get();
    }
}
