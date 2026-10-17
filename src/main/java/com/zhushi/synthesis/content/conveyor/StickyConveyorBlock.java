package com.zhushi.synthesis.content.conveyor;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 粘性传送带 — 带式运输方块（Create 动能驱动 + 双面粘附）。
 *
 * <p><b>放置</b>（对齐 Create）：先放置两根传动杆，手持传送带物品分别右键起点和终点
 * 传动杆，自动铺满（水平最多 {@value #MAX_LENGTH} 段；竖直同列亦可），消耗 1 个物品。
 *
 * <p>形态由 {@code FACING} 决定：
 * <ul>
 *   <li><b>水平</b>：带面贯穿方块中部，上表面顺向运输，下表面（背面）反向回程——构成循环</li>
 *   <li><b>竖直</b>：带面竖直贯穿，物品吸附在带面上上下运输</li>
 * </ul>
 *
 * <p><b>中途加传动杆</b>：手持传动杆右键传送带任意段，消耗传动杆，
 * 该段加入一根一起转动的传动杆（{@code SHAFTED}），可作为动力接入点。
 *
 * <p><b>扳手</b>：右键两端任意一端 → 缩短一格（端点后退）；
 * <b>潜行右键任意部位 → 拆除一整条</b>（返还 1 个物品）。
 *
 * <p>粘性特性：物品永不掉落、末端滞留；只能通过物流元件或右键取出。
 */
public class StickyConveyorBlock extends DirectionalKineticBlock implements IBE<StickyConveyorBlockEntity>, IWrenchable {

    public static final MapCodec<StickyConveyorBlock> CODEC = simpleCodec(StickyConveyorBlock::new);
    public static final DirectionProperty FACING = DirectionalKineticBlock.FACING;
    /** 该段是否插入了传动杆（手持传动杆右键加入） */
    public static final BooleanProperty SHAFTED = BooleanProperty.create("shafted");
    /**
     * 竖直带的两个可载物侧面朝哪条水平轴（仅 FACING 为竖直时有意义）。
     * 水平带的物品载于上下表面，此属性不参与几何。
     */
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<Direction.Axis> SIDE =
            BlockStateProperties.HORIZONTAL_AXIS;

    /** 水平带面：贯穿方块中部的薄板（y 10~14，与 Create 皮带同高），上下两面都可载物 */
    private static final VoxelShape SHAPE_HORIZONTAL = box(0, 10, 0, 16, 14, 16);
    /** 竖直带面：贯穿方块中部的竖板（x/z 6~10） */
    private static final VoxelShape SHAPE_VERTICAL = box(6, 0, 6, 10, 16, 10);

    public StickyConveyorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(SHAFTED, false)
                .setValue(SIDE, Direction.Axis.X));
    }

    @Override
    protected @NotNull MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SHAFTED);
        builder.add(SIDE);
    }

    // ========== 动能接口 ==========

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == getRotationAxis(state);
    }

    @Override
    public @NotNull Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    // ========== 放置（由 StickyConveyorBlockItem 两点铺设，禁止普通放置） ==========

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(SIDE, context.getHorizontalDirection().getAxis());
    }

    // ========== 形状 ==========

    public static boolean isVertical(BlockState state) {
        return state.getValue(FACING).getAxis().isVertical();
    }

    /** 竖直带的两个载物侧面所在的水平轴（水平带无意义） */
    public static Direction.Axis getSideAxis(BlockState state) {
        return state.getValue(SIDE);
    }

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return isVertical(state) ? SHAPE_VERTICAL : SHAPE_HORIZONTAL;
    }

    @Override
    public @NotNull VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return isVertical(state) ? SHAPE_VERTICAL : SHAPE_HORIZONTAL;
    }

    @Override
    public @NotNull VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // 供光照/面剔除使用：返回实体形状（否则相邻方块会出现漏面）
        return isVertical(state) ? SHAPE_VERTICAL : SHAPE_HORIZONTAL;
    }

    // ========== 交互 ==========

    @Override
    protected @NotNull ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                       Player player,
                                                       net.minecraft.world.InteractionHand hand,
                                                       net.minecraft.world.phys.BlockHitResult hit) {
        StickyConveyorBlockEntity be = getBlockEntity(level, pos);
        if (be == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

        // 1) 手持传动杆 → 插入本段（消耗传动杆，作为动力接入点）
        if (stack.is(AllBlocks.SHAFT.get().asItem()) && !state.getValue(SHAFTED)) {
            if (!level.isClientSide) {
                level.setBlockAndUpdate(pos, state.setValue(SHAFTED, true));
                level.playSound(null, pos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.8f, 1.0f);
                if (!player.isCreative()) stack.shrink(1);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // 2) 物品放取（正面/背面通道）
        return be.onPlayerUse(player, hand, stack);
    }

    // ========== 扳手：缩短 / 拆整条 ==========

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (level.isClientSide) return InteractionResult.SUCCESS;

        Direction axis1 = state.getValue(FACING);
        Direction axis2 = axis1.getOpposite();
        boolean endPositive = !isConveyorAt(level, pos.relative(axis1));
        boolean endNegative = !isConveyorAt(level, pos.relative(axis2));

        // 只有端段可以被缩短（中段无操作）
        if (!endPositive && !endNegative) {
            return InteractionResult.PASS;
        }

        // 移除本段（端点后退一格）
        boolean wasLast = endPositive && endNegative;   // 整条只剩这一段
        level.removeBlock(pos, false);
        if (wasLast) {
            popResource(level, pos, new ItemStack(SynthesisBlocks.STICKY_CONVEYOR.get()));
        }
        playWrenchSound(level, pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (level.isClientSide) return InteractionResult.SUCCESS;

        // 潜行扳手 → 拆除一整条（沿轴 flood fill）
        Direction.Axis axis = state.getValue(FACING).getAxis();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        java.util.HashSet<BlockPos> visited = new java.util.HashSet<>();
        queue.add(pos);
        visited.add(pos);
        while (!queue.isEmpty()) {
            BlockPos current = queue.poll();
            for (Direction dir : new Direction[]{
                    Direction.get(Direction.AxisDirection.POSITIVE, axis),
                    Direction.get(Direction.AxisDirection.NEGATIVE, axis)}) {
                BlockPos next = current.relative(dir);
                if (visited.add(next) && isConveyorAt(level, next)) {
                    queue.add(next);
                }
            }
            level.removeBlock(current, false);
        }
        popResource(level, pos, new ItemStack(SynthesisBlocks.STICKY_CONVEYOR.get()));
        playWrenchSound(level, pos);
        return InteractionResult.SUCCESS;
    }

    private static boolean isConveyorAt(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof StickyConveyorBlockEntity;
    }

    private static void playWrenchSound(Level level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4f, 0.8f);
    }

    // ========== 渲染 ==========

    @Override
    public @NotNull RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ========== IBE ==========

    @Override
    public Class<StickyConveyorBlockEntity> getBlockEntityClass() {
        return StickyConveyorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends StickyConveyorBlockEntity> getBlockEntityType() {
        return SynthesisBlockEntities.STICKY_CONVEYOR.get();
    }
}
