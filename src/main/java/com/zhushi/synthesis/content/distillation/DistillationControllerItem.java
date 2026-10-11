package com.zhushi.synthesis.content.distillation;

import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisFluids;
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
 * 分馏塔控制器物品 — 继承 {@link AbstractTankControllerItem} 公共基类。
 */
public class DistillationControllerItem extends AbstractTankControllerItem {

    public DistillationControllerItem(Properties properties) {
        super(properties);
    }

    @Override
    protected DeferredBlock<? extends Block> getTargetBlock() {
        return SynthesisBlocks.DISTILLATION_TANK;
    }

    @Override
    protected int getMinHeight() {
        return 4;
    }

    @Override
    protected String getTooShortKey() {
        return "info.synthesis.distillation.too_short";
    }

    @Override
    protected String getTooTallKey() {
        return "info.synthesis.distillation.too_tall";
    }

    @Override
    protected String getNotEnoughKey() {
        return "info.synthesis.distillation.not_enough";
    }

    @Override
    protected void applyFluidStrategy(Level level, BlockPos controllerPos,
                                       FluidStack tankFluid, int tankWidth, int tankHeight) {
        // 分馏塔：所有流体保留在控制器位置（底层输入）
        if (!tankFluid.isEmpty()) {
            IFluidHandler handler = level.getCapability(
                    Capabilities.FluidHandler.BLOCK, controllerPos, null);
            if (handler != null) {
                handler.fill(tankFluid, IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }
}
