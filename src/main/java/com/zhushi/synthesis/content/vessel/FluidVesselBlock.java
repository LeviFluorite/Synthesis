package com.zhushi.synthesis.content.vessel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * 圆底烧瓶 / 烧杯的方块形态（#13）。
 *
 * <p>交互（方块形态）：</p>
 * <ul>
 *   <li>手持任意带流体能力的物品右键（桶 / 本模组两个容器 / 注射器…）→ 取液或注液；
 *       具体方向由 NeoForge {@link FluidUtil#interactWithFluidHandler} 决定（空容器抽、满容器倒）；</li>
 *   <li>手持固体物品右键 → 放进内部物品槽（4~8 格，见 {@link VesselKind}），每次尽量整叠塞入；</li>
 *   <li>空手右键 → 取出第一个非空槽位里的物品；</li>
 *   <li>潜行 + 手持本模组容器右键 → 不接管，交给物品的放置逻辑（避免"想叠放却先把流体倒进去"）。</li>
 * </ul>
 *
 * <p>流体能力挂在 {@link FluidVesselBlockEntity} 上（管道 / 泵可直接接），物品能力同理。</p>
 */
public class FluidVesselBlock extends Block implements EntityBlock {

    private final VesselKind kind;
    private final VoxelShape shape;

    public FluidVesselBlock(Properties properties, VesselKind kind) {
        super(properties);
        this.kind = kind;
        // 碰撞/选中形状按 #25 新模型的外轮廓近似：烧瓶 = 底盘+腹体 / 肩部 / 瓶颈三段；
        // 烧杯 = 直筒 3..13 高 10
        this.shape = kind == VesselKind.ROUND_BOTTOM_FLASK
                ? Shapes.or(
                        Shapes.box(3.5 / 16f, 0f, 3.5 / 16f, 12.5 / 16f, 9.5 / 16f, 12.5 / 16f),
                        Shapes.box(4 / 16f, 9.5 / 16f, 4 / 16f, 12 / 16f, 12.25f / 16f, 12 / 16f),
                        Shapes.box(5.5 / 16f, 12.25f / 16f, 5.5 / 16f, 10.5 / 16f, 16 / 16f, 10.5 / 16f))
                : Shapes.box(3 / 16f, 0f, 3 / 16f, 13 / 16f, 10 / 16f, 13 / 16f);
    }

    public VesselKind kind() {
        return kind;
    }

    // ==================== 方块实体 ====================

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FluidVesselBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState();
    }

    // ==================== 交互 ====================

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // 潜行 + 手持本模组容器：让位给放置逻辑（BlockItem.useOn），否则永远叠不上去
        if (player.isShiftKeyDown() && stack.getItem() instanceof FluidVesselItem) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // 1) 手持流体容器 → 抽 / 注（FluidUtil 自带头盔桶、本模组容器、注射器都走同一个物品能力）
        if (FluidUtil.getFluidHandler(stack).isPresent()) {
            boolean acted = false;
            if (!level.isClientSide) {
                acted = FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection());
            }
            if (level.isClientSide || acted) {
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // 2) 手持固体 → 放进内部槽位
        if (!level.isClientSide) {
            if (!insertHeld(player, hand, stack, vessel)) {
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
        if (!(blockEntity instanceof FluidVesselBlockEntity vessel) || !vessel.hasAnyItem()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            ItemStack extracted = vessel.extractFirst();
            if (!extracted.isEmpty()) {
                ItemHandlerHelper.giveItemToPlayer(player, extracted);
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 0.9f);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** 把手上整叠塞进内部槽位；创造模式不消耗手上的物品（只塞 1 个做样品）。 */
    private static boolean insertHeld(Player player, InteractionHand hand, ItemStack stack,
                                      FluidVesselBlockEntity vessel) {
        boolean creative = player.getAbilities().instabuild;
        ItemStack toInsert = creative ? stack.copyWithCount(1) : stack;
        ItemStack remaining = vessel.insertHeldStack(toInsert);
        if (remaining.getCount() == toInsert.getCount()) {
            return false;   // 一个都没塞进去
        }
        if (!creative) {
            player.setItemInHand(hand, remaining);
        }
        return true;
    }

    /** 方便客户端渲染器 / 管道判断用：方块朝上的流体接口方向不区分，占位。 */
    public static boolean connectsTo(BlockState state, Direction side) {
        return side != null;
    }
}
