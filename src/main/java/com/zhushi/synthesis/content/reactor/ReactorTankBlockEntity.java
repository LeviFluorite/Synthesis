package com.zhushi.synthesis.content.reactor;

import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.common.SynthesisTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 反应器储罐方块实体 — 纯流体存储，无处理逻辑。
 * 继承 SynthesisTankBlockEntity，tickProcessing 为空。
 */
public class ReactorTankBlockEntity extends SynthesisTankBlockEntity {

    public ReactorTankBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.REACTOR_TANK.get(), pos, state);
    }

    @Override
    protected Block getTankBlock() {
        return SynthesisBlocks.REACTOR_TANK.get();
    }

    @Override
    protected void tickProcessing() {
        // 纯存储，无处理逻辑
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.REACTOR_TANK.get(),
                (ReactorTankBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
    }
}
