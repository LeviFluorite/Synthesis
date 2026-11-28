package com.zhushi.synthesis.content.detection.spectrometer;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.content.detection.SampleVialItem;
import com.zhushi.synthesis.content.detection.SynthesisSubstances;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;

/**
 * 检测仪（质谱仪 / 氢谱仪）的公共方块逻辑。
 *
 * <p>Create 动能方块：{@code FACING} 为正面（屏幕面），传动轴接在正面<b>背面</b>
 * （{@link #hasShaftTowards} 与 Create 的 EncasedFan / Drill 同一写法），旋转轴随 FACING。
 *
 * <p>交互（与反应器同款两段式）：
 * <ul>
 *   <li>手持样品瓶右击 → 放入输入槽（槽满 / 不是样品瓶则放行给默认交互）；</li>
 *   <li>空手右击 → 先取产物（笔记），产物槽空时取回还没处理的样品瓶。</li>
 * </ul>
 */
public abstract class AbstractSpectrometerBlock<T extends AbstractSpectrometerBlockEntity>
        extends DirectionalKineticBlock implements IBE<T> {

    private static final VoxelShape SHAPE = box(0.0, 0.0, 0.0, 16.0, 16.0, 16.0);

    protected AbstractSpectrometerBlock(Properties properties) {
        super(properties);
    }

    // ========== 传动：背面接轴 ==========

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite();
    }

    @Override
    public @NotNull Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    /**
     * 放置时优先把「背面」贴到相邻传动轴上（{@link #hasShaftTowards} 是背面朝轴，
     * 而 {@link DirectionalKineticBlock#getPreferredFacing} 返回的是轴上邻居的方向，故取反）。
     * 没找到轴时退回 Create 默认（正面朝向玩家）。
     *
     * <p>竖放（正面朝上/下）时轴会朝下/上：既难接轴，氢谱仪还要求正下方放热源，
     * 两者会抢同一个位置。因此这里统一把竖放改成水平朝向（正面朝玩家），轴从背面接。
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction preferred = getPreferredFacing(context);
        Direction facing = preferred != null
                ? preferred.getOpposite()
                : super.getStateForPlacement(context).getValue(FACING);
        if (facing.getAxis() == Direction.Axis.Y) {
            facing = context.getHorizontalDirection().getOpposite();
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    // ========== 形状 / 渲染 ==========

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ========== 交互 ==========

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        T be = getBlockEntity(level, pos);
        if (be == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

        // 1) 手持样品瓶 → 放入输入槽
        if (!stack.isEmpty()) {
            if (!stack.is(SynthesisItems.SAMPLE_VIAL.get())) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!be.canInsertSample()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (level.isClientSide) {
                return ItemInteractionResult.SUCCESS;
            }

            ItemStack sample = stack.copyWithCount(1);
            ItemStack remainder = be.insertSample(stack.copy());
            int moved = stack.getCount() - remainder.getCount();
            if (moved <= 0) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!player.isCreative()) {
                stack.shrink(moved);
            }
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.2f);

            // 物质表里查不到的样品：当场提示一次（护目镜里也会持续显示「未知样品」）
            FluidStack fluid = SampleVialItem.getFluid(sample, level.registryAccess());
            if (!fluid.isEmpty() && SynthesisSubstances.byFluid(fluid.getFluid()).isEmpty()) {
                player.displayClientMessage(
                        Component.translatable("info.synthesis.spectrometer.unknown_chat"), true);
            }
            return ItemInteractionResult.SUCCESS;
        }

        // 2) 空手 → 先取产物，再取回未处理的样品瓶
        if (level.isClientSide) {
            return be.hasAnyItem()
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        ItemStack taken = be.extractOutput();
        if (taken.isEmpty()) {
            taken = be.extractInput();
        }
        if (taken.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        player.getInventory().placeItemBackInInventory(taken);
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.0f);
        return ItemInteractionResult.SUCCESS;
    }

    // ========== 拆方块掉落内容物 ==========

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock())) {
            T be = getBlockEntity(level, pos);
            if (be != null) {
                be.dropContents();
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
