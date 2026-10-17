package com.zhushi.synthesis.content.conveyor;

import com.simibubi.create.AllBlocks;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 粘性传送带物品 — 放置方式对齐 Create：
 * <b>先放置两根传动杆，手持本物品分别右键起点和终点的传动杆</b>，
 * 自动铺满两点间的整条带（水平最多 {@value #MAX_LENGTH} 段；竖直同列亦可）。
 * 完成后<b>只消耗 1 个物品</b>。潜行右键取消选择。
 *
 * <p>不做直接放置：本物品唯一的放带方式就是"杆到杆"。
 */
public class StickyConveyorBlockItem extends BlockItem {

    /** 两根传动杆之间最多铺设的传送带段数（与 Create 一致） */
    public static final int MAX_LENGTH = 16;

    private static final String TAG_FIRST_SHAFT = "FirstShaft";

    public StickyConveyorBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    // ========== NBT ==========

    @Nullable
    private static BlockPos getFirstShaft(ItemStack stack) {
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) return null;
        CompoundTag tag = customData.copyTag();
        if (!tag.contains(TAG_FIRST_SHAFT)) return null;
        return BlockPos.of(tag.getLong(TAG_FIRST_SHAFT));
    }

    private static void setFirstShaft(ItemStack stack, BlockPos pos) {
        CompoundTag tag = new CompoundTag();
        tag.putLong(TAG_FIRST_SHAFT, pos.asLong());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private static void clearFirstShaft(ItemStack stack) {
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(new CompoundTag()));
    }

    // ========== 交互 ==========

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        // 右键空中 + 潜行 → 取消选择
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && getFirstShaft(stack) != null) {
            if (!level.isClientSide) {
                clearFirstShaft(stack);
                hint(player, "msg.synthesis.conveyor.cancel");
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public @NotNull InteractionResult useOn(@NotNull UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        ItemStack stack = context.getItemInHand();
        Player player = context.getPlayer();
        BlockState state = level.getBlockState(pos);

        // 潜行 + 右键已选起点 → 取消
        if (player != null && player.isShiftKeyDown() && getFirstShaft(stack) != null) {
            if (!level.isClientSide) {
                clearFirstShaft(stack);
                hint(player, "msg.synthesis.conveyor.cancel");
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        // 端点必须是传动杆
        boolean isShaft = state.is(AllBlocks.SHAFT.get());
        if (!isShaft) {
            if (!level.isClientSide && player != null) {
                hint(player, getFirstShaft(stack) == null
                        ? "msg.synthesis.conveyor.need_shaft"
                        : "msg.synthesis.conveyor.need_shaft_end");
            }
            return InteractionResult.PASS;
        }

        Direction.Axis axis = state.getValue(BlockStateProperties.AXIS);

        // —— 第一次点击：记录起点 ——
        BlockPos first = getFirstShaft(stack);
        if (first == null) {
            if (!level.isClientSide) {
                setFirstShaft(stack, pos);
                hint(player, "msg.synthesis.conveyor.select");
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4f, 1.4f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // —— 再次点击同一根 → 取消 ——
        if (first.equals(pos)) {
            if (!level.isClientSide) {
                clearFirstShaft(stack);
                hint(player, "msg.synthesis.conveyor.cancel");
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (level.isClientSide) return InteractionResult.SUCCESS;

        // —— 校验第二端 ——
        BlockState firstState = level.getBlockState(first);
        if (!firstState.is(AllBlocks.SHAFT.get())) {
            clearFirstShaft(stack);
            hint(player, "msg.synthesis.conveyor.first_gone");
            return InteractionResult.FAIL;
        }
        Direction.Axis firstAxis = firstState.getValue(BlockStateProperties.AXIS);
        if (firstAxis != axis) {
            hint(player, "msg.synthesis.conveyor.not_same_axis");
            return InteractionResult.FAIL;
        }

        // 共线检查：除轴向外的两个坐标必须相同
        if (!isCollinear(first, pos, axis)) {
            hint(player, "msg.synthesis.conveyor.not_collinear");
            return InteractionResult.FAIL;
        }

        // 铺设段数（不含两端的传动杆）
        int segments = segmentsBetween(first, pos, axis);
        if (segments <= 0) {
            hint(player, "msg.synthesis.conveyor.too_close");
            return InteractionResult.FAIL;
        }
        if (segments > MAX_LENGTH) {
            hint(player, "msg.synthesis.conveyor.too_far", MAX_LENGTH);
            return InteractionResult.FAIL;
        }

        // 路径检查：所有中间格子必须可替换
        Direction fillDirection = directionFromTo(first, pos, axis);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 1; i <= segments; i++) {
            cursor.set(first).move(fillDirection.getStepX() * i,
                    fillDirection.getStepY() * i, fillDirection.getStepZ() * i);
            if (!level.getBlockState(cursor).canBeReplaced()) {
                hint(player, "msg.synthesis.conveyor.blocked",
                        cursor.getX() + " " + cursor.getY() + " " + cursor.getZ());
                return InteractionResult.FAIL;
            }
        }

        // —— 铺设 ——
        // 竖直带：用玩家水平朝向的轴作为两个载物侧面的朝向（贴在玩家面对的那侧墙上）
        Direction.Axis sideAxis = player != null
                ? player.getDirection().getAxis()
                : Direction.Axis.X;
        BlockState beltState = SynthesisBlocks.STICKY_CONVEYOR.get().defaultBlockState()
                .setValue(StickyConveyorBlock.FACING, fillDirection)
                .setValue(StickyConveyorBlock.SIDE, sideAxis);
        for (int i = 1; i <= segments; i++) {
            cursor.set(first).move(fillDirection.getStepX() * i,
                    fillDirection.getStepY() * i, fillDirection.getStepZ() * i);
            level.setBlockAndUpdate(cursor, beltState);
        }

        if (player == null || !player.isCreative()) stack.shrink(1);
        clearFirstShaft(stack);
        level.playSound(null, pos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.8f, 1.0f);
        hint(player, "msg.synthesis.conveyor.built", segments);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // ========== 工具方法 ==========

    private static boolean isCollinear(BlockPos a, BlockPos b, Direction.Axis axis) {
        return switch (axis) {
            case X -> a.getY() == b.getY() && a.getZ() == b.getZ();
            case Y -> a.getX() == b.getX() && a.getZ() == b.getZ();
            case Z -> a.getX() == b.getX() && a.getY() == b.getY();
        };
    }

    private static int segmentsBetween(BlockPos a, BlockPos b, Direction.Axis axis) {
        return switch (axis) {
            case X -> Math.abs(a.getX() - b.getX()) - 1;
            case Y -> Math.abs(a.getY() - b.getY()) - 1;
            case Z -> Math.abs(a.getZ() - b.getZ()) - 1;
        };
    }

    private static Direction directionFromTo(BlockPos from, BlockPos to, Direction.Axis axis) {
        int delta = switch (axis) {
            case X -> to.getX() - from.getX();
            case Y -> to.getY() - from.getY();
            case Z -> to.getZ() - from.getZ();
        };
        if (axis == Direction.Axis.X) return delta > 0 ? Direction.EAST : Direction.WEST;
        if (axis == Direction.Axis.Y) return delta > 0 ? Direction.UP : Direction.DOWN;
        return delta > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private static void hint(@Nullable Player player, String key, Object... args) {
        if (player != null) {
            player.displayClientMessage(Component.translatable(key, args).withStyle(ChatFormatting.GOLD), true);
        }
    }
}
