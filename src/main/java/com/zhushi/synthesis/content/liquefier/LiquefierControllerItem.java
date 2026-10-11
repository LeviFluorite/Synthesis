package com.zhushi.synthesis.content.liquefier;

import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.common.AbstractTankControllerItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * 液化器（冷却器）控制器物品 — 继承 {@link AbstractTankControllerItem} 公共基类。
 */
public class LiquefierControllerItem extends AbstractTankControllerItem {

    public LiquefierControllerItem(Properties properties) {
        super(properties);
    }

    @Override
    protected DeferredBlock<? extends Block> getTargetBlock() {
        return SynthesisBlocks.LIQUEFIER_TANK;
    }

    @Override
    protected int getMinHeight() {
        return 2;
    }

    @Override
    protected String getTooShortKey() {
        return "info.synthesis.liquefier.too_short";
    }

    @Override
    protected String getTooTallKey() {
        return "info.synthesis.liquefier.too_tall";
    }

    @Override
    protected String getNotEnoughKey() {
        return "info.synthesis.liquefier.not_enough";
    }

    @Override
    protected void applyFluidStrategy(Level level, BlockPos controllerPos,
                                       FluidStack tankFluid, int tankWidth, int tankHeight) {
        if (tankFluid.isEmpty()) return;

        // 液化器：气体（负密度）→顶层，液体→底层
        BlockPos targetPos;
        boolean isGas = tankFluid.getFluid().getFluidType().getDensity() < 0;
        if (isGas) {
            targetPos = controllerPos.above(tankHeight - 1); // 塔顶
        } else {
            targetPos = controllerPos; // 塔底
        }
        IFluidHandler handler = level.getCapability(
                Capabilities.FluidHandler.BLOCK, targetPos, null);
        if (handler != null) {
            handler.fill(tankFluid, IFluidHandler.FluidAction.EXECUTE);
        }
    }
}
