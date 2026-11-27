package com.zhushi.synthesis.content.reactor;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 反应器 —— <b>Create 式同质多方块</b>的构成方块（v3 搭法：普通储罐 + 控制器右键转换）。
 *
 * <p>外观与 Create 储罐一致：{@code TOP}/{@code BOTTOM}/{@code SHAPE} 三个方块状态由
 * {@link ReactorBlockEntity} 在结构成形/变化时写入（见 {@code updateTankState()}），
 * blockstate 复用 {@code distillation_tank*} 的连续纹理模型（上/下封口、窗口、实心边框）。
 * 扳手右键可切换观察窗（PLAIN ↔ WINDOW），与分馏塔/液化器同款交互。</p>
 *
 * <p>v3 起不再接受传动轴（{@code hasShaftTowards} 已删除：本方块不再是 kinetic 方块），
 * 转速由外挂的「加压阀」接入；破坏时由 {@link ConnectivityHandler#splitMulti} 拆回单格。</p>
 */
public class ReactorBlock extends Block implements IBE<ReactorBlockEntity>, IWrenchable {

    public static final MapCodec<ReactorBlock> CODEC = simpleCodec(ReactorBlock::new);

    /** 与 {@code SynthesisTankBlock} 完全同名的三个属性，blockstate 直接复用储罐变体 */
    public static final BooleanProperty TOP = BooleanProperty.create("top");
    public static final BooleanProperty BOTTOM = BooleanProperty.create("bottom");
    public static final EnumProperty<FluidTankBlock.Shape> SHAPE =
            EnumProperty.create("shape", FluidTankBlock.Shape.class);

    // 完整方块碰撞箱
    private static final VoxelShape CUBE = box(0, 0, 0, 16, 16, 16);

    public ReactorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(TOP, false)
                .setValue(BOTTOM, false)
                .setValue(SHAPE, FluidTankBlock.Shape.WINDOW));
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TOP, BOTTOM, SHAPE);
    }

    // ========== 扳手：切换观察窗（与储罐/分馏塔一致） ==========

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        FluidTankBlock.Shape current = state.getValue(SHAPE);
        FluidTankBlock.Shape next = current == FluidTankBlock.Shape.PLAIN
                ? FluidTankBlock.Shape.WINDOW
                : FluidTankBlock.Shape.PLAIN;
        level.setBlock(context.getClickedPos(), state.setValue(SHAPE, next), 3);
        return InteractionResult.SUCCESS;
    }

    /** 潜行扳手暂不做整结构拆卸（会丢控制器/流体），保持无动作 */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    // ========== 碰撞箱 / 渲染 ==========

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CUBE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ========== 交互：桶换液 / 放入物品 / 取出产物 ==========

    @Override
    protected @NotNull ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                       Player player, net.minecraft.world.InteractionHand hand,
                                                       net.minecraft.world.phys.BlockHitResult hit) {
        ReactorBlockEntity be = getBlockEntity(level, pos);
        if (be == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

        // 1) 流体容器交互：只在服务端执行（FluidUtil 内部无 isClientSide 检查）
        if (!level.isClientSide) {
            if (net.neoforged.neoforge.fluids.FluidUtil.interactWithFluidHandler(player, hand, be.getFluidHandler())) {
                return ItemInteractionResult.sidedSuccess(false);
            }
        }

        // 2) 手持物品 → 输入槽（0）或催化剂槽（1）
        if (!stack.isEmpty()) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            ItemStackHandler inv = be.getItemInventory();
            for (int slot : new int[]{ReactorBlockEntity.ITEM_INPUT_SLOT, ReactorBlockEntity.CATALYST_SLOT}) {
                if (!inv.isItemValid(slot, stack)) continue;
                ItemStack remainder = inv.insertItem(slot, stack.copy(), false);
                int moved = stack.getCount() - remainder.getCount();
                if (moved <= 0) continue;
                if (!player.isCreative()) stack.shrink(moved);
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.2f);
                return ItemInteractionResult.SUCCESS;
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // 3) 空手 → 取出产物槽物品
        ItemStack out = be.getItemInventory().getStackInSlot(ReactorBlockEntity.ITEM_OUTPUT_SLOT);
        if (out.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        ItemStack taken = be.getItemInventory().extractItem(ReactorBlockEntity.ITEM_OUTPUT_SLOT, out.getCount(), false);
        player.getInventory().placeItemBackInInventory(taken);
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.0f);
        return ItemInteractionResult.SUCCESS;
    }

    // ========== 多方块容器：成形 / 拆分（照抄 Create 储罐的生命周期） ==========

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (oldState.getBlock() == state.getBlock()) return;
        if (isMoving) return;
        withBlockEntityDo(level, pos, ReactorBlockEntity::updateConnectivity);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (state.getBlock() != newState.getBlock()
                && level.getBlockEntity(pos) instanceof ReactorBlockEntity reactor) {
            // BE 仍存活时拆分；splitMulti 会逐个拆回 1×1×1 并让剩余部件重新成形
            ConnectivityHandler.splitMulti(reactor);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (level.isClientSide) return;
        if (!(neighborBlock instanceof ReactorBlock)) return;
        withBlockEntityDo(level, pos, ReactorBlockEntity::updateConnectivity);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && neighborState.getBlock() != this) {
            withBlockEntityDo(level, pos, ReactorBlockEntity::updateConnectivity);
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    // ========== IBE ==========

    @Override
    public Class<ReactorBlockEntity> getBlockEntityClass() {
        return ReactorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ReactorBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.REACTOR.get();
    }
}
