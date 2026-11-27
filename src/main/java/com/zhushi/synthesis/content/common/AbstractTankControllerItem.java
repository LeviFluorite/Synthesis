package com.zhushi.synthesis.content.common;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.SynthesisConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.registries.DeferredBlock;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * 公共控制器物品基类 — 右键 Create FluidTank 转换为指定的多方块结构。
 * <p>
 * 子类仅需覆写 {@link #getTargetBlock()}、{@link #getMinHeight()} 和
 * {@link #applyFluidStrategy(Level, BlockPos, FluidStack, int, int)} 即可。
 */
public abstract class AbstractTankControllerItem extends Item {

    public AbstractTankControllerItem(Properties properties) {
        super(properties);
    }

    /**
     * @return 转换后的目标方块。
     */
    protected abstract DeferredBlock<? extends Block> getTargetBlock();

    /**
     * @return 多方块最小高度要求。
     */
    protected abstract int getMinHeight();

    /**
     * 转换完成后分配流体的策略（子类可自定义分层逻辑）。
     *
     * @param level         World
     * @param controllerPos 控制器位置
     * @param tankFluid     原储罐中的流体（可能为空）
     * @param tankWidth     储罐宽度
     * @param tankHeight    储罐高度
     */
    protected void applyFluidStrategy(Level level, BlockPos controllerPos,
                                       FluidStack tankFluid, int tankWidth, int tankHeight) {
        // 默认：全部流体保留在控制器位置
        if (!tankFluid.isEmpty()) {
            IFluidHandler handler = level.getCapability(
                    Capabilities.FluidHandler.BLOCK, controllerPos, null);
            if (handler != null) {
                handler.fill(tankFluid, IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }

    /**
     * @return 转换失败时显示的提示消息翻译键。
     */
    protected String getTooShortKey() {
        return "info.synthesis.too_short";
    }

    /**
     * @return 塔高超过上限时的提示消息翻译键。
     */
    protected String getTooTallKey() {
        return "info.synthesis.too_tall";
    }

    /**
     * @return 控制器不足时的提示消息翻译键。
     */
    protected String getNotEnoughKey() {
        return "info.synthesis.not_enough";
    }

    @Override
    public @NotNull InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        // 客户端直接返回 — 防止客户端预测执行 setBlock 导致崩溃
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null) return super.useOn(context);

        BlockEntity be = level.getBlockEntity(pos);

        if (be instanceof FluidTankBlockEntity tankBE) {
            BlockState tankState = tankBE.getBlockState();
            if (!AllBlocks.FLUID_TANK.has(tankState)) {
                return super.useOn(context);
            }

            FluidTankBlockEntity controllerBE = tankBE.getControllerBE();
            if (controllerBE == null) return super.useOn(context);

            BlockPos controllerPos = controllerBE.getBlockPos();
            int tankWidth = controllerBE.getWidth();
            int tankHeight = controllerBE.getHeight();

            if (tankWidth < 1 || tankHeight < 1) return super.useOn(context);

            int minHeight = getMinHeight();
            if (tankHeight < minHeight) {
                if (player instanceof ServerPlayer sp) {
                    sp.connection.send(new ClientboundSetActionBarTextPacket(
                            Component.translatable(getTooShortKey(), minHeight)
                                    .withStyle(ChatFormatting.RED)));
                }
                return InteractionResult.FAIL;
            }

            // 塔高上限校验（受配置 distillationColumnHeight 控制）
            int maxHeight = SynthesisConfig.DISTILLATION_COLUMN_HEIGHT.get();
            if (tankHeight > maxHeight) {
                if (player instanceof ServerPlayer sp) {
                    sp.connection.send(new ClientboundSetActionBarTextPacket(
                            Component.translatable(getTooTallKey(), maxHeight)
                                    .withStyle(ChatFormatting.RED)));
                }
                return InteractionResult.FAIL;
            }

            // 收集所有连接的方块位置
            List<BlockPos> positions = new ArrayList<>();
            for (int y = 0; y < tankHeight; y++) {
                for (int x = 0; x < tankWidth; x++) {
                    for (int z = 0; z < tankWidth; z++) {
                        BlockPos offset = controllerPos.offset(x, y, z);
                        if (ConnectivityHandler.isConnected(level, pos, offset)) {
                            positions.add(offset);
                        }
                    }
                }
            }

            if (positions.isEmpty()) return super.useOn(context);

            // 检查物品数量：每个储罐格消耗 1 个控制器（仅生存模式）
            if (!player.isCreative() && context.getItemInHand().getCount() < positions.size()) {
                if (player instanceof ServerPlayer sp) {
                    sp.connection.send(new ClientboundSetActionBarTextPacket(
                            Component.translatable(getNotEnoughKey(), positions.size())
                                    .withStyle(ChatFormatting.RED)));
                }
                return InteractionResult.FAIL;
            }

            // 保存流体
            IFluidHandler tankHandler = level.getCapability(
                    Capabilities.FluidHandler.BLOCK, controllerPos, null);
            FluidStack tankFluid = FluidStack.EMPTY;
            if (tankHandler != null) {
                tankFluid = tankHandler.getFluidInTank(0).copy();
            }

            // 替换方块
            Block targetBlock = getTargetBlock().get();
            for (BlockPos bp : positions) {
                level.setBlock(bp, targetBlock.defaultBlockState(), 3);
            }

            // 设置新 BE 并分配流体
            BlockEntity newBE = level.getBlockEntity(controllerPos);
            if (newBE instanceof SynthesisTankBlockEntity baseBE) {
                baseBE.setWidth(tankWidth);
                baseBE.setHeight(tankHeight);

                // 先把尺寸同步给所有格子，再分配流体：
                // 否则非控制器的罐（如液化器塔顶进气罐）容量还是默认 1×1 的 8000 mB，
                // 转换时超出部分会被 fill 静默截断（流体凭空消失）。
                for (BlockPos bp : positions) {
                    if (bp.equals(controllerPos)) continue;
                    BlockEntity other = level.getBlockEntity(bp);
                    if (other instanceof SynthesisTankBlockEntity otherBE) {
                        otherBE.setController(controllerPos);
                        otherBE.setWidth(tankWidth);
                        otherBE.setHeight(tankHeight);
                    }
                }

                // 应用流体策略（子类自定义分层，此时所有格子容量已是结构尺寸）
                applyFluidStrategy(level, controllerPos, tankFluid, tankWidth, tankHeight);

                // 更新方块状态
                baseBE.updateBlockState();
            }

            // 消耗控制器物品：每个储罐格 1 个（仅生存模式）
            if (!player.isCreative()) {
                context.getItemInHand().shrink(positions.size());
            }

            return InteractionResult.SUCCESS;
        }

        return super.useOn(context);
    }
}
