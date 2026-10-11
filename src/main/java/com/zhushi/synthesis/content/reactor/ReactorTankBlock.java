package com.zhushi.synthesis.content.reactor;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 反应器储罐方块 — 自动组装模式的纯存储多方块。
 * 无控制器物品（由 ReactorBlock 放置时自动转换 FluidTank）。
 */
public class ReactorTankBlock extends SynthesisTankBlock implements IBE<ReactorTankBlockEntity> {

    public static final MapCodec<ReactorTankBlock> CODEC = simpleCodec(ReactorTankBlock::new);

    public ReactorTankBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected @Nullable Item getControllerItem() {
        return null; // 无控制器物品，由 ReactorBlock 自动组装
    }

    @Override
    public Class<ReactorTankBlockEntity> getBlockEntityClass() {
        return ReactorTankBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ReactorTankBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.REACTOR_TANK.get();
    }
}
