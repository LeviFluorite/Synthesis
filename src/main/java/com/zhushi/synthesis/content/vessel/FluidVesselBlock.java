package com.zhushi.synthesis.content.vessel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * 圆底烧瓶 / 烧杯的<b>方块形态</b>（#13 / #33）：一格最多放 4 只容器。
 *
 * <h2>交互（参考 Create 原版工厂仪表 Factory Gauge 的做法）</h2>
 * <ul>
 *   <li><b>普通右键（手持本模组容器）</b> → 把手上这只容器<b>放进</b>这一格（还有空位时）；
 *       和工厂仪表「右键往面板里塞」一致，不需要潜行；</li>
 *   <li><b>潜行 + 右键（手持本模组容器）</b> → 与<b>命中的那一只</b>容器换流体
 *       （空容器抽 / 有液倒）；没有可搬的就放行，交给物品去「放置新方块」；</li>
 *   <li><b>普通右键（手持桶 / 注射器等其它流体容器）</b> → 与命中的那一只换流体；</li>
 *   <li><b>普通右键（手持固体物品）</b> → 塞进命中那一只的固体槽（烧瓶 8 格 / 烧杯 4 格）；</li>
 *   <li><b>普通空手右键</b> → 从命中那只里取出一叠固体；</li>
 *   <li><b>潜行 + 空手右键</b> → 把命中的那只容器<b>整只取出</b>（内容随物品走）；取出后可再放回去；
 *       一只不剩时方块自动消失（对应工厂仪表「面板拆完方块没了」）。</li>
 * </ul>
 *
 * <h2>放置条件</h2>
 * <p>下方方块的<b>上表面必须是完整面</b>（{@code isFaceSturdy(..., UP)}）：完整方块、下半砖都行，
 * 栅栏、台阶的非完整面、箱子之类不行。不要求下方是完整方块。</p>
 *
 * <h2>摆放</h2>
 * <p>1 只在正中；2 只对角线；3 只三角形；4 只四等分——位置只由数量决定，
 * 见 {@link VesselClusterLayout}。数量同步在方块状态的 {@link #VESSELS} 属性里，形状/选中框跟着变。</p>
 */
public class FluidVesselBlock extends Block implements EntityBlock {

    /** 这一格里放了几只容器（1..4）。 */
    public static final IntegerProperty VESSELS = IntegerProperty.create("vessels", 1, VesselClusterLayout.MAX_VESSELS);

    private final VesselKind kind;

    public FluidVesselBlock(Properties properties, VesselKind kind) {
        super(properties);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(VESSELS, 1));
    }

    public VesselKind kind() {
        return kind;
    }

    // ==================== 方块实体 / 状态 ====================

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FluidVesselBlockEntity(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(VESSELS);
    }

    // ==================== 放置条件：下方上表面完整 ====================

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        return canSurvive(state, context.getLevel(), context.getClickedPos()) ? state : null;
    }

    /** 底下那块被挖掉 / 变形状时，容器跟着掉下来（和原版花草的行为一致）。 */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   BlockPos neighborPos, boolean movedByPiston) {
        if (!level.isClientSide && !state.canSurvive(level, pos)) {
            level.destroyBlock(pos, true);
        }
    }

    // ==================== 形状 ====================

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return VesselClusterLayout.shape(state.getValue(VESSELS));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        return VesselClusterLayout.shape(state.getValue(VESSELS));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    // ==================== 交互 ====================

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // ① 手持本模组容器
        if (stack.getItem() instanceof FluidVesselItem heldVessel) {
            if (player.isShiftKeyDown()) {
                // 潜行：换流体；没得搬就放行给物品的放置逻辑
                if (tapFluid(player, hand, level, pos, hit, vessel)) {
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            // 普通右键：还有空位就直接叠进去（仿工厂仪表）
            if (!vessel.isFull()) {
                if (level.isClientSide) {
                    return ItemInteractionResult.sidedSuccess(true);
                }
                addVesselFromItem(stack, player, hand, level, pos, state, vessel, heldVessel);
                return ItemInteractionResult.sidedSuccess(false);
            }
            // 满了：退化成换流体
            if (tapFluid(player, hand, level, pos, hit, vessel)) {
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // ② 手持其它流体容器（桶 / 注射器…）：与命中的那一只换流体
        if (FluidUtil.getFluidHandler(stack).isPresent()) {
            return tapFluid(player, hand, level, pos, hit, vessel)
                    ? ItemInteractionResult.sidedSuccess(level.isClientSide)
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // ③ 固体物品：塞进命中那只的固体槽
        if (!level.isClientSide) {
            int seatIndex = vessel.nearestSeat(hit.getLocation(), pos);
            if (!insertHeld(player, hand, stack, vessel, seatIndex)) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 1.2f);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel) || vessel.seatCount() == 0) {
            return InteractionResult.PASS;
        }
        int seatIndex = vessel.nearestSeat(hit.getLocation(), pos);

        // 潜行 + 空手：整只容器取出（仿工厂仪表「拆单块面板」）
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) {
                return InteractionResult.SUCCESS;
            }
            return takeVessel(level, pos, hit, player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }

        // 普通空手：从命中那只里取一叠固体
        if (!level.isClientSide) {
            ItemStack extracted = vessel.extractFirst(seatIndex);
            if (extracted.isEmpty()) {
                return InteractionResult.PASS;
            }
            ItemHandlerHelper.giveItemToPlayer(player, extracted);
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 0.9f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // ==================== 内部实现 ====================

    /**
     * 把命中位置的那只容器<b>整只取出</b>放进玩家背包（内容随物品走，见
     * {@link FluidVesselBlockEntity#buildVesselItem}）；这只被取走后方块变空就自行消失。
     *
     * <p><b>只服务服务端</b>（客户端调用会改不到数据）。同时被两条路径复用：</p>
     * <ol>
     *   <li>{@link #useWithoutItem} 的潜行分支（主手空、副手也空的常规情况）；</li>
     *   <li>{@link VesselQuickTake} 的右键事件接管——<b>副手拿着东西时原版会跳过整个方块交互</b>，
     *       只有事件层能补上。</li>
     * </ol>
     *
     * @return 真的取出来了一只
     */
    public static boolean takeVessel(Level level, BlockPos pos, BlockHitResult hit, Player player) {
        if (level.isClientSide) {
            return false;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel) || vessel.seatCount() == 0) {
            return false;
        }
        int seatIndex = vessel.nearestSeat(hit.getLocation(), pos);
        ItemStack extracted = vessel.removeSeat(seatIndex);
        if (extracted.isEmpty()) {
            return false;
        }
        // 背包满了会在玩家脚下掉出来，不会吞掉
        ItemHandlerHelper.giveItemToPlayer(player, extracted);
        refreshCluster(level, pos, vessel);
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.7f, 0.9f);
        return true;
    }

    /** 把手上的容器放进这一格。 */
    private static void addVesselFromItem(ItemStack stack, Player player, InteractionHand hand, Level level,
                                          BlockPos pos, BlockState state, FluidVesselBlockEntity vessel,
                                          FluidVesselItem item) {
        HolderLookup.Provider registries = level.registryAccess();
        FluidStack fluid = FluidVesselItem.getFluid(stack, registries);
        CompoundTag content = FluidVesselItem.getContentTag(stack);
        VesselSeat seat = vessel.addVessel(item.kind(), fluid, content.isEmpty() ? null : content);
        if (seat == null) {
            return;
        }
        boolean creative = player.getAbilities().instabuild;
        if (!creative) {
            stack.shrink(1);
            if (stack.isEmpty()) {
                player.setItemInHand(hand, ItemStack.EMPTY);
            }
        }
        level.setBlock(pos, state.setValue(VESSELS, vessel.seatCount()), Block.UPDATE_ALL);
        level.playSound(null, pos, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8f, 1.2f);
    }

    /** 与「命中的那一只」换流体：空容器抽 / 有液倒。返回这次是否真的会搬动东西（双端一致）。 */
    private static boolean tapFluid(Player player, InteractionHand hand, Level level, BlockPos pos,
                                    BlockHitResult hit, FluidVesselBlockEntity vessel) {
        VesselSeat seat = vessel.seat(vessel.nearestSeat(hit.getLocation(), pos));
        if (seat == null) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        ItemStack working = held.copy();
        IFluidHandlerItem itemHandler = FluidUtil.getFluidHandler(working).orElse(null);
        if (itemHandler == null) {
            return false;
        }
        // 先在副本上模拟，决定这次右键「有没有可搬的东西」（两端判断必须一致）
        boolean pull = !FluidUtil.tryFluidTransfer(itemHandler, seat.tank(), Integer.MAX_VALUE, false).isEmpty();
        boolean pour = !pull && !FluidUtil.tryFluidTransfer(seat.tank(), itemHandler, Integer.MAX_VALUE, false).isEmpty();
        if (!pull && !pour) {
            return false;
        }
        if (level.isClientSide) {
            return true;
        }
        FluidStack moved = pull
                ? FluidUtil.tryFluidTransfer(itemHandler, seat.tank(), Integer.MAX_VALUE, true)
                : FluidUtil.tryFluidTransfer(seat.tank(), itemHandler, Integer.MAX_VALUE, true);
        if (moved.isEmpty()) {
            return false;
        }
        // 创造模式也照常写回：容器内容是数据组件，不套用原版「创造模式桶不变」的取舍
        player.setItemInHand(hand, itemHandler.getContainer());
        level.playSound(null, pos, pull ? SoundEvents.BUCKET_FILL : SoundEvents.BUCKET_EMPTY,
                SoundSource.BLOCKS, 0.9f, 1.0f);
        return true;
    }

    /** 把手上整叠塞进指定座位的固体槽；创造模式不消耗手上的物品（只塞 1 个做样品）。 */
    private static boolean insertHeld(Player player, InteractionHand hand, ItemStack stack,
                                      FluidVesselBlockEntity vessel, int seatIndex) {
        VesselSeat seat = vessel.seat(seatIndex);
        if (seat == null) {
            return false;
        }
        boolean creative = player.getAbilities().instabuild;
        ItemStack toInsert = creative ? stack.copyWithCount(1) : stack;
        ItemStack remaining = toInsert;
        for (int i = 0; i < seat.inventory().getSlots() && !remaining.isEmpty(); i++) {
            remaining = seat.inventory().insertItem(i, remaining, false);
        }
        if (remaining.getCount() == toInsert.getCount()) {
            return false;   // 一个都没塞进去
        }
        if (!creative) {
            player.setItemInHand(hand, remaining);
        }
        return true;
    }

    /**
     * 座位数量变化后刷新方块状态；一只不剩就销毁方块（物品已经给玩家 / 变成掉落物了）。
     */
    private static void refreshCluster(Level level, BlockPos pos, FluidVesselBlockEntity vessel) {
        int count = vessel.seatCount();
        if (count <= 0) {
            level.removeBlock(pos, false);
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof FluidVesselBlock && state.getValue(VESSELS) != count) {
            level.setBlock(pos, state.setValue(VESSELS, count), Block.UPDATE_ALL);
        }
    }

    // ==================== 掉落 ====================

    /** 方便客户端渲染器 / 管道判断用：方块朝上的流体接口方向不区分，占位。 */
    public static boolean connectsTo(BlockState state, Direction side) {
        return side != null;
    }
}
