package com.zhushi.synthesis.content.electrolysis;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 电解器 — Create 动能方块，提供电解所需转速。
 *
 * <p>外观：机壳 + 上表面传动杆接口。放在 {@link ElectrolysisCellBlock} 正上方成对工作
 * （与"搅拌器在上、盆在下"的原版 Create 搭配一致，不做结构转换、无需控制器物品）。
 *
 * 方块状态属性：
 * - {@code FACING}（继承自 DirectionalKineticBlock）：恒为 UP
 * - {@code RUNNING}：运行状态（由 BE 根据转速自动切换）
 */
public class ElectrolyzerBlock extends DirectionalKineticBlock implements IBE<ElectrolyzerBlockEntity> {

    public static final MapCodec<ElectrolyzerBlock> CODEC = simpleCodec(ElectrolyzerBlock::new);
    public static final BooleanProperty RUNNING = BooleanProperty.create("running");

    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 16, 16);

    public ElectrolyzerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(RUNNING, false));
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    // ========== 方块状态 ==========

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(RUNNING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, Direction.UP);
    }

    /**
     * 凹面（底部开口）必须始终朝下，与玩家点击哪一面无关。
     * <p>{@link #getStateForPlacement} 已经保证新放置恒为 {@code FACING=UP}，
     * 但旧存档、结构方块/蓝图粘贴、setBlock 生成等路径可能带进来别的朝向；
     * 这里在放置时再强制纠正一次，保证任何来源放下的电解器都是凹面朝下。</p>
     */
    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (state.getValue(FACING) != Direction.UP) {
            level.setBlock(pos, state.setValue(FACING, Direction.UP), 3);
        }
    }

    // ========== 传动杆接口 ==========

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == Direction.UP;
    }

    @Override
    public @NotNull Direction.Axis getRotationAxis(BlockState state) {
        return Direction.Axis.Y;
    }

    // ========== 扳手 ==========

    @Override
    public BlockState getRotatedBlockState(BlockState state, Direction targetedFace) {
        // 传动接口恒朝上，只有一种有效朝向 —— 扳手不改变方块状态
        // （IRotate 默认实现会旋转 FACING，导致模型侧倒、接口与实际可连接面不符）
        return state;
    }

    // ========== 渲染 ==========

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ========== IBE ==========

    @Override
    public Class<ElectrolyzerBlockEntity> getBlockEntityClass() {
        return ElectrolyzerBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ElectrolyzerBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.ELECTROLYZER.get();
    }
}
