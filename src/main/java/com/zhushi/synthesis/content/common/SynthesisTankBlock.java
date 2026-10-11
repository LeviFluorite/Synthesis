package com.zhushi.synthesis.content.common;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 公共多方块储罐 Block 基类 — 提取分馏塔和液化器（冷却器）Block 的共享代码。
 * <p>
 * 子类仅需提供构造函数、codec 和 IBE 方法即可。
 */
public abstract class SynthesisTankBlock extends Block implements IWrenchable {

    public static final BooleanProperty TOP = BooleanProperty.create("top");
    public static final BooleanProperty BOTTOM = BooleanProperty.create("bottom");
    public static final EnumProperty<FluidTankBlock.Shape> SHAPE =
            EnumProperty.create("shape", FluidTankBlock.Shape.class);

    public SynthesisTankBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(TOP, false)
                .setValue(BOTTOM, false)
                .setValue(SHAPE, FluidTankBlock.Shape.WINDOW));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TOP, BOTTOM, SHAPE);
    }

    // ========== 扳手交互：右键切换窗/实心外观 ==========

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        FluidTankBlock.Shape current = state.getValue(SHAPE);
        FluidTankBlock.Shape next = current == FluidTankBlock.Shape.PLAIN
                ? FluidTankBlock.Shape.WINDOW
                : FluidTankBlock.Shape.PLAIN;
        level.setBlock(pos, state.setValue(SHAPE, next), 3);
        return InteractionResult.SUCCESS;
    }

    // ========== 扳手交互：潜行+右键 → 还原为普通储罐（BFS 版，修复版） ==========

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        // 客户端立即返回 — 防止双端执行造成方块状态不一致
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        BlockPos start = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;

        Block tankBlock = level.getBlockState(start).getBlock();
        if (!(tankBlock instanceof SynthesisTankBlock)) return InteractionResult.PASS;

        // BFS 收集整个多方块结构（只含同类型方块，不依赖 controller 链接）
        Set<BlockPos> tankBlocks = collectConnected(level, start, tankBlock);
        if (tankBlocks.isEmpty()) return InteractionResult.PASS;

        // 创造模式：先标记拆卸中（防止 onRemove 把非底层方块变回 FluidTank），再直接移除
        if (player.isCreative()) {
            for (BlockPos bp : tankBlocks) {
                BlockEntity be = level.getBlockEntity(bp);
                if (be instanceof SynthesisTankBlockEntity stbe) stbe.isDismantling = true;
            }
            for (BlockPos bp : tankBlocks) {
                level.removeBlock(bp, false);
            }
            AllSoundEvents.WRENCH_REMOVE.playAt(level,
                    start.getX() + 0.5, start.getY() + 0.5, start.getZ() + 0.5,
                    2.0f, 1.0f, false);
            return InteractionResult.SUCCESS;
        }

        // 1. 保存每格流体
        Map<BlockPos, FluidStack> fluidsByPos = new LinkedHashMap<>();
        for (BlockPos bp : tankBlocks) {
            IFluidHandler handler = level.getCapability(
                    Capabilities.FluidHandler.BLOCK, bp, null);
            if (handler != null && handler.getTanks() > 0) {
                FluidStack fluid = handler.getFluidInTank(0);
                if (!fluid.isEmpty()) {
                    fluidsByPos.put(bp, fluid.copy());
                }
            }
        }

        // 2. 标记正在拆卸 — 防止 playerWillDestroy 额外掉落控制器
        //    并阻止 onRemove/neighborChanged 中的替换与 setChanged()
        for (BlockPos bp : tankBlocks) {
            BlockEntity be = level.getBlockEntity(bp);
            if (be instanceof SynthesisTankBlockEntity stbe) {
                stbe.isDismantling = true;
            }
        }

        // ★ 同步返还控制器 —— 每个储罐格返还 1 个（与构建时每格消耗 1 个对应）
        // placeItemBackInInventory 为 void：背包满时物品会自动掉落到玩家位置，不会丢失
        Item controllerItem = getControllerItem();
        if (controllerItem != null) {
            player.getInventory().placeItemBackInInventory(
                    new ItemStack(controllerItem, tankBlocks.size()));
        }

        // ★ 延迟到下一 tick 执行替换，彻底断开与扳手事件系统的干扰
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.getServer().execute(() -> {
                // 3. 替换所有方块为 FluidTank
                for (BlockPos bp : tankBlocks) {
                    serverLevel.setBlockAndUpdate(bp, AllBlocks.FLUID_TANK.getDefaultState());
                    // ★ 注意：本方块无 BlockItem（asItem() 返回 AIR），必须用控制器物品做粒子，
                    //   否则 ItemParticleOption 抛 "Empty stacks are not allowed" 导致拆除中断
                    ItemStack particleItem = controllerItem != null
                            ? new ItemStack(controllerItem)
                            : new ItemStack(level.getBlockState(bp).getBlock().asItem());
                    serverLevel.sendParticles(
                            new ItemParticleOption(ParticleTypes.ITEM, particleItem),
                            bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5,
                            1, 0.3, 0.3, 0.3, 0.1);
                }
                // 4. 恢复流体
                for (Map.Entry<BlockPos, FluidStack> entry : fluidsByPos.entrySet()) {
                    IFluidHandler h = serverLevel.getCapability(
                            Capabilities.FluidHandler.BLOCK, entry.getKey(), null);
                    if (h != null) h.fill(entry.getValue(), IFluidHandler.FluidAction.EXECUTE);
                }
                // 5. 音效
                AllSoundEvents.WRENCH_REMOVE.playAt(serverLevel,
                        start.getX() + 0.5, start.getY() + 0.5, start.getZ() + 0.5,
                        2.0f, 1.0f, false);
            });
        }

        return InteractionResult.SUCCESS;
    }

    /**
     * 从起点 BFS 收集所有相连的同类型储罐方块（不受方块实体 controller 链接影响）。
     */
    private Set<BlockPos> collectConnected(Level level, BlockPos start, Block tankBlock) {
        Set<BlockPos> result = new LinkedHashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            if (!result.add(p)) continue;
            for (Direction d : Direction.values()) {
                BlockPos np = p.relative(d);
                if (!result.contains(np) && level.getBlockState(np).getBlock() == tankBlock) {
                    queue.add(np);
                }
            }
        }
        return result;
    }

    /**
     * @return 拆卸时返还的控制器物品。
     */
    protected abstract Item getControllerItem();

    // ========== 方块破坏 ==========

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof SynthesisTankBlockEntity stbe) {
            // 正在拆卸时不额外掉落控制器
            if (stbe.isDismantling) {
                return super.playerWillDestroy(level, pos, state, player);
            }
            // 只有"控制器"且"底层"才返还 1 个控制器。
            // 用 BE 逻辑判断而非 blockstate：控制器被拆后其他底层格子的 BOTTOM 属性
            // 会残留为 true，若按 blockstate 判断会导致每个格子都返还控制器。
            if (!level.isClientSide && !player.isCreative()
                    && stbe.isController() && stbe.isBottom()) {
                popResource(level, pos, new ItemStack(getControllerItem(), 1));
            }
        } else if (!level.isClientSide && !player.isCreative()
                && state.hasProperty(BOTTOM) && state.getValue(BOTTOM)) {
            popResource(level, pos, new ItemStack(getControllerItem(), 1));
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    // ========== 方块移除 ==========

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        // 拆除与流体保留统一由 onSneakWrenched 处理，这里不做任何替换
        super.onRemove(state, level, pos, newState, isMoving);
    }

    // ========== 邻居更新 ==========

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                BlockPos neighborPos, boolean movedByPiston) {
        BlockEntity be = level.getBlockEntity(pos);
        // 正在拆卸时不触发 onNeighbourUpdate — 防止 setChanged() 向客户端发送旧状态
        if (be instanceof SynthesisTankBlockEntity stbe && !stbe.isDismantling) {
            stbe.onNeighbourUpdate();
        }
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
    }

    @Override
    public @NotNull BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                           LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    // ========== 渲染 ==========

    @Override
    public @NotNull net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
        return net.minecraft.world.level.block.RenderShape.MODEL;
    }
}
