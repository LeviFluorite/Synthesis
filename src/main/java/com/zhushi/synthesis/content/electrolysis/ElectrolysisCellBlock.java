package com.zhushi.synthesis.content.electrolysis;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 电解槽 — 氯碱工艺的电解池方块（单方块，非多方块）。
 *
 * <p>1 个电解液输入槽 + 2 个产物槽，管道可直接对接（只能从输入槽注入、从产物槽抽取）。
 * 需在正上方放置 {@link ElectrolyzerBlock} 提供转速才会开始电解。
 */
public class ElectrolysisCellBlock extends Block implements IBE<ElectrolysisCellBlockEntity> {

    public static final MapCodec<ElectrolysisCellBlock> CODEC = simpleCodec(ElectrolysisCellBlock::new);

    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 16, 16);

    public ElectrolysisCellBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ========== 交互：空桶手动排出电解液 ==========

    @Override
    protected @NotNull ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                       net.minecraft.world.entity.player.Player player,
                                                       net.minecraft.world.InteractionHand hand,
                                                       net.minecraft.world.phys.BlockHitResult hit) {
        // 手持电解器右键电解槽 → 自动在"隔一格"的位置放下（省去玩家数格子）
        if (stack.is(SynthesisBlocks.ELECTROLYZER.get().asItem())) {
            BlockPos gapPos = pos.above();
            BlockPos target = pos.above(ElectrolyzerBlockEntity.CELL_GAP + 1);
            if (level.getBlockState(gapPos).isAir() && level.getBlockState(target).canBeReplaced()) {
                if (!level.isClientSide) {
                    level.setBlockAndUpdate(target, SynthesisBlocks.ELECTROLYZER.get().defaultBlockState());
                    level.playSound(null, target, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
                    if (!player.isCreative()) stack.shrink(1);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }

        // 流体容器交互：手持装液桶 → 倒入电解液槽；手持空桶 → 从槽中取出
        // 只在服务端执行：FluidUtil 在客户端也会真跑一遍，会对客户端 BE 做一次"预演"改动
        ElectrolysisCellBlockEntity be = getBlockEntity(level, pos);
        if (be == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            if (net.neoforged.neoforge.fluids.FluidUtil.interactWithFluidHandler(player, hand, be.getFluidHandler())) {
                return ItemInteractionResult.sidedSuccess(false);
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    // ========== IBE ==========

    @Override
    public Class<ElectrolysisCellBlockEntity> getBlockEntityClass() {
        return ElectrolysisCellBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ElectrolysisCellBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.ELECTROLYSIS_CELL.get();
    }
}
