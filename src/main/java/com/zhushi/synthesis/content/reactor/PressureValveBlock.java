package com.zhushi.synthesis.content.reactor;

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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 加压阀（`synthesis:pressure_valve`）—— 反应器 v3 的<b>转速入口</b>（企划 §4.1）。
 *
 * <p>贴反应器结构的<b>外壁</b>放置：{@code FACING} = 放置时点击的面，也就是「朝外的那一面」。
 * 传动轴只能插在 {@code FACING} 这一面（{@link #hasShaftTowards}），反应器方块自身去轴
 * （{@link ReactorBlock#hasShaftTowards} 恒 false）——从机制上避免「轴直接插在储罐上」。
 *
 * <p>转速本身由 {@link PressureValveBlockEntity} 每 10 tick / 转速变化时上报给相邻反应器的
 * controller，controller 取所有阀的最大值作为结构速度。
 *
 * <p>方块状态属性：
 * <ul>
 *   <li>{@code FACING}（继承自 {@link DirectionalKineticBlock}）：朝外的轴口方向</li>
 * </ul>
 */
public class PressureValveBlock extends DirectionalKineticBlock implements IBE<PressureValveBlockEntity> {

    public static final MapCodec<PressureValveBlock> CODEC = simpleCodec(PressureValveBlock::new);

    // 完整方块碰撞箱（占位外观：黄铜机壳 + 朝外面的轴口）
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 16, 16);

    public PressureValveBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    // ========== 放置与朝向 ==========

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // 贴在反应器外壁放置时，getClickedFace() 就是「从反应器指向阀体」的那一面，
        // 也就是阀的朝外面（轴口）；朝外一侧可接传动轴。
        // 放在别的方块面上时同样取点击面：轴口朝外，符合「壁挂式阀门」的直觉。
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    // ========== 传动杆接口（只有朝外一面可接轴） ==========

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING);
    }

    @Override
    public @NotNull Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    // ========== 碰撞箱 / 渲染 ==========

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ========== 拆除：删除相邻反应器上的转速记录 ==========

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        boolean broken = state.hasBlockEntity()
                && (state.getBlock() != newState.getBlock() || !newState.hasBlockEntity());
        if (broken) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof PressureValveBlockEntity valve) {
                // 先清掉本阀在相邻 controller 上的转速记录（此时 BE 还在，6 邻格还能查到反应器），
                // 再走标准移除流程。拆阀后结构速度必须立刻回落，否则反应器会继续按旧转速处理配方。
                valve.reportRemoved();
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    // ========== IBE ==========

    @Override
    public Class<PressureValveBlockEntity> getBlockEntityClass() {
        return PressureValveBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PressureValveBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.PRESSURE_VALVE.get();
    }
}
