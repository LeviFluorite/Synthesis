package com.zhushi.synthesis.content.conveyor;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 粘性传送带方块实体 — 连续位置运输模型（概念对应 Create 的控制器 + BeltInventory）。
 *
 * <p>每格持有两条通道的物品列表，物品以<b>连续位置</b>（0=入口端，1=出口端）沿带面移动；
 * 到达出口端时交给下一格（携带余量，跨格平滑），无下游或入口拥挤则<b>滞留</b>（对应
 * Create 的 {@code Ending.BLOCKED}，永不丢出）。
 *
 * <p>通道：
 * <ul>
 *   <li>正面：沿 FACING 运输（水平带＝上表面；竖直带＝带面）</li>
 *   <li>背面：反向回程（仅水平带）——正面顺向 + 背面反向即可构成循环</li>
 * </ul>
 *
 * <p>转速驱动（对齐原版）：需要 |RPM| &gt; 0，速度随转速提升，
 * <b>反转电机则整体反向</b>（与原版皮带一致）。无应力消耗。
 *
 * <p>物品只能通过物流元件（物品能力）或玩家右键取出。
 */
public class StickyConveyorBlockEntity extends KineticBlockEntity implements IHaveGoggleInformation {

    /** 正面通道（上表面 / 竖直带正面） */
    public static final int LANE_FRONT = 0;
    /** 背面通道（水平带下表面 / 竖直带另一侧面，反向回程） */
    public static final int LANE_BACK = 1;
    public static final int LANE_COUNT = 2;
    /** 物流能力暴露的虚拟槽位数（正/背通道合计的容量上限） */
    public static final int CAPABILITY_SLOTS = 16;
    /** 同通道内物品的最小间距（格） */
    public static final float MIN_GAP = 0.5f;
    /** 单 tick 位移安全上限（防高速穿透间距检查；正常转速下由 RPM 决定，不封印速度） */
    private static final float MAX_SPEED_PER_TICK = 1.0f;
    /** 服务端同步间隔（tick）：物品位置推进累积到该间隔才发包，避免每 tick 同步风暴 */
    private static final int SYNC_INTERVAL = 4;

    private static final String SPACING = "    ";

    private final List<TransportedStack> frontLane = new ArrayList<>();
    private final List<TransportedStack> backLane = new ArrayList<>();

    /** 同步节流状态 */
    private boolean syncPending = false;
    private int syncCooldown = 0;

    protected IItemHandler itemCapability;

    public StickyConveyorBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.STICKY_CONVEYOR.get(), pos, state);
        refreshCapability();
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.STICKY_CONVEYOR.get(),
                (StickyConveyorBlockEntity be, @Nullable Direction ctx) -> be.itemCapability
        );
    }

    private void refreshCapability() {
        this.itemCapability = new ConveyorItemHandler();
    }

    // ========== 通道定义 ==========

    public boolean isVertical() {
        return StickyConveyorBlock.isVertical(getBlockState());
    }

    public boolean hasLane(int lane) {
        // 正反两通道始终有效：
        // 水平带 → 上表面（正面）+ 下表面（背面，倒挂）；竖直带 → 两个侧面
        return lane == LANE_FRONT || lane == LANE_BACK;
    }

    /** 通道的运输方向（考虑旋转方向反转） */
    public Direction travelDirection(int lane) {
        Direction base = getBlockState().getValue(StickyConveyorBlock.FACING);
        if (lane == LANE_BACK) base = base.getOpposite();
        if (getSpeed() < 0) base = base.getOpposite();   // 反转电机 → 整体反向（对齐原版）
        return base;
    }

    public List<TransportedStack> getLane(int lane) {
        return lane == LANE_BACK ? backLane : frontLane;
    }

    // ========== 刻处理 ==========

    @Override
    public void tick() {
        super.tick();
        if (!hasLevel()) return;

        // 客户端：本地外推物品位置（配合服务端 4t 一次的快照，消除每 tick 同步的抖动感）
        if (level.isClientSide) {
            advanceClientSide();
            return;
        }

        // 1) 吸附带面上的掉落物（每 4 tick 扫一次，省开销）
        if (level.getGameTime() % 4 == 0) {
            absorbDroppedItems();
        }

        // 2) 推进两条通道
        boolean moved = advanceLane(LANE_FRONT);
        moved |= advanceLane(LANE_BACK);

        // 3) 同步节流：位置有推进才排队发包，最多每 SYNC_INTERVAL tick 一次
        if (moved) {
            syncPending = true;
        }
        if (syncPending && --syncCooldown <= 0) {
            syncPending = false;
            syncCooldown = SYNC_INTERVAL;
            setChanged();
            sendData();
        }
    }

    /** 客户端本地外推（与服务端同一套速度公式，漂移由快照校正） */
    private void advanceClientSide() {
        float speed = movementSpeed();
        if (speed <= 0f) return;
        advanceClientLane(frontLane, speed);
        advanceClientLane(backLane, speed);
    }

    private static void advanceClientLane(List<TransportedStack> items, float speed) {
        for (TransportedStack ts : items) {
            ts.prevPosition = ts.position;
            ts.position = Math.min(1f, ts.position + speed);
        }
    }

    /** 推进一条通道：连续位移 → 跨格转移 → 末端滞留 → 间距约束。返回是否有推进 */
    private boolean advanceLane(int lane) {
        List<TransportedStack> items = getLane(lane);
        if (items.isEmpty()) return false;
        float speed = movementSpeed();
        if (speed <= 0f) return false;
        Direction travel = travelDirection(lane);

        // 按位置排序（出口在前处理）
        items.sort(Comparator.comparing((TransportedStack ts) -> ts.position).reversed());

        float blocksPerTick = Math.min(speed, MAX_SPEED_PER_TICK);
        for (TransportedStack ts : items) {
            ts.prevPosition = ts.position;
            ts.position += blocksPerTick;
        }

        // 从最靠前的物品开始：跨格转移 / 滞留钳制 / 间距约束
        for (int i = 0; i < items.size(); i++) {
            TransportedStack ts = items.get(i);

            // a) 到达出口端 → 尝试交给下游（携带余量）
            if (ts.position > 1f) {
                if (tryTransfer(ts, lane, travel)) {
                    items.remove(i);
                    i--;
                    continue;
                }
                // 下游拒收 → 滞留在出口端排队（Create 的 Ending.BLOCKED 语义）
                ts.position = 1f;
            }

            // b) 间距约束：与前方的物品保持最小间距
            if (i > 0) {
                TransportedStack ahead = items.get(i - 1);
                if (ts.position > ahead.position - MIN_GAP) {
                    ts.position = Math.max(0f, ahead.position - MIN_GAP);
                }
            }
            if (ts.position < 0f) ts.position = 0f;
        }
        return true;
    }

    /** 尝试把出口端的物品交给下一格（同通道，携带余量）。成功返回 true */
    private boolean tryTransfer(TransportedStack ts, int lane, Direction travel) {
        if (level == null) return false;
        BlockEntity be = level.getBlockEntity(worldPosition.relative(travel));
        if (!(be instanceof StickyConveyorBlockEntity next)) return false;
        if (!next.hasLane(lane)) return false;
        if (!next.acceptsPush(lane, travel)) return false;
        return next.insertFromUpstream(lane, ts.carryOver());
    }

    /** 上游推入检查：对方运输方向不能与本通道对冲（避免两段来回弹） */
    public boolean acceptsPush(int lane, Direction fromDirection) {
        if (!hasLane(lane)) return false;
        return travelDirection(lane) != fromDirection.getOpposite();
    }

    /** 上游跨格推入：入口间距不拥挤才收下 */
    public boolean insertFromUpstream(int lane, TransportedStack incoming) {
        List<TransportedStack> items = getLane(lane);
        for (TransportedStack existing : items) {
            if (existing.position < MIN_GAP) return false;   // 入口 0.5 格内已有物品，真实排队
        }
        items.add(incoming);
        items.sort(Comparator.comparing((TransportedStack ts) -> ts.position).reversed());
        setChanged();
        sendData();
        return true;
    }

    /** 玩家/物流元件从入口端插入物品（返回剩余；入口拥挤则原样退回） */
    public ItemStack insertAtEntry(int lane, ItemStack stack) {
        List<TransportedStack> items = getLane(lane);
        // 入口间距检查
        for (TransportedStack existing : items) {
            if (existing.position < MIN_GAP) return stack;   // 入口附近已有物品
        }
        items.add(new TransportedStack(stack.copy(), 0f, null));
        items.sort(Comparator.comparing((TransportedStack ts) -> ts.position).reversed());
        setChanged();
        if (hasLevel() && !level.isClientSide) sendData();
        return ItemStack.EMPTY;
    }

    /** 取出最靠近出口端的物品 */
    public ItemStack extractFromExit(int lane) {
        List<TransportedStack> items = getLane(lane);
        if (items.isEmpty()) return ItemStack.EMPTY;
        items.sort(Comparator.comparing((TransportedStack ts) -> ts.position).reversed());
        TransportedStack head = items.get(0);
        items.remove(0);
        setChanged();
        if (hasLevel() && !level.isClientSide) sendData();
        return head.stack;
    }

    /** 单 tick 位移（格） */
    public float movementSpeed() {
        float rpm = Math.abs(getSpeed());
        float blocksPerSecond = rpm / SynthesisConfig.STICKY_CONVEYOR_RPM_DIVISOR.get().floatValue();
        return Math.min(blocksPerSecond / 20f, MAX_SPEED_PER_TICK);
    }

    /** 吸附落在带面上的掉落物 */
    private void absorbDroppedItems() {
        if (level == null) return;
        AABB area = new AABB(worldPosition).inflate(0.15);
        List<ItemEntity> itemEntities = level.getEntitiesOfClass(ItemEntity.class, area);
        for (ItemEntity itemEntity : itemEntities) {
            if (!itemEntity.isAlive()) continue;
            ItemStack stack = itemEntity.getItem();
            if (stack.isEmpty()) continue;
            ItemStack remainder = insertAtEntry(LANE_FRONT, stack.copy());
            if (remainder.getCount() == stack.getCount()) continue;
            if (remainder.isEmpty()) {
                itemEntity.discard();
            } else {
                itemEntity.setItem(remainder);
            }
            level.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.25f, 1.4f);
        }
    }

    // ========== 玩家交互 ==========

    public ItemInteractionResult onPlayerUse(Player player, InteractionHand hand, ItemStack heldStack) {
        if (level == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

        // 手持物品 → 放入正面通道（潜行=背面）
        if (!heldStack.isEmpty()) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            int lane = player.isShiftKeyDown() && hasLane(LANE_BACK) ? LANE_BACK : LANE_FRONT;
            ItemStack remainder = insertAtEntry(lane, heldStack.copy());
            int moved = heldStack.getCount() - remainder.getCount();
            if (moved <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!player.isCreative()) heldStack.shrink(moved);
            level.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.2f);
            return ItemInteractionResult.SUCCESS;
        }

        // 空手 → 取出最靠近出口的物品（先正面，再背面）
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        ItemStack taken = extractFromExit(LANE_FRONT);
        if (taken.isEmpty() && hasLane(LANE_BACK)) {
            taken = extractFromExit(LANE_BACK);
        }
        if (taken.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        player.getInventory().placeItemBackInInventory(taken);
        level.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.0f);
        return ItemInteractionResult.SUCCESS;
    }

    // ========== 物流能力（虚拟槽视图：正/背通道物品按顺序排列） ==========

    private class ConveyorItemHandler implements IItemHandler {

        /** 把"第 i 件物品"解析为（通道，列表内索引）；不存在返回 null */
        private TransportedStack itemAt(int slot) {
            int frontCount = frontLane.size();
            if (slot < frontCount) return frontLane.get(slot);
            int backIndex = slot - frontCount;
            if (backIndex < backLane.size()) return backLane.get(backIndex);
            return null;
        }

        @Override
        public int getSlots() {
            return CAPABILITY_SLOTS;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            TransportedStack ts = itemAt(slot);
            return ts == null ? ItemStack.EMPTY : ts.stack.copy();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return true;
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            // IItemHandler 契约：单格容量 1，只收 1 个，余量必须原样返回
            if (stack.isEmpty() || slot < 0 || slot >= CAPABILITY_SLOTS) return stack;
            List<TransportedStack> items = frontLane;
            for (TransportedStack existing : items) {
                if (existing.position < MIN_GAP) return stack;   // 入口拥挤，拒收
            }
            ItemStack remainder = stack.getCount() > 1 ? stack.copyWithCount(stack.getCount() - 1) : ItemStack.EMPTY;
            if (simulate) return remainder;
            items.add(new TransportedStack(stack.copyWithCount(1), 0f, null));
            items.sort(Comparator.comparing((TransportedStack ts) -> ts.position).reversed());
            setChanged();
            sendData();
            return remainder;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (amount <= 0) return ItemStack.EMPTY;
            TransportedStack ts = itemAt(slot);
            if (ts == null) return ItemStack.EMPTY;
            int taken = Math.min(amount, ts.stack.getCount());
            ItemStack result = ts.stack.copyWithCount(taken);
            if (simulate) return result;
            if (taken >= ts.stack.getCount()) {
                (frontLane.contains(ts) ? frontLane : backLane).remove(ts);
            } else {
                ts.stack.shrink(taken);
            }
            setChanged();
            sendData();
            return result;
        }
    }

    // ========== 护目镜 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        Direction facing = getBlockState().getValue(StickyConveyorBlock.FACING);
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.conveyor.direction",
                        Component.translatable("info.synthesis.conveyor.direction." + facing.getName()))
                        .withStyle(ChatFormatting.GRAY)));

        addLaneLine(tooltip, Component.translatable("info.synthesis.conveyor.lane_front").getString(), frontLane);
        if (hasLane(LANE_BACK)) {
            addLaneLine(tooltip, Component.translatable("info.synthesis.conveyor.lane_back").getString(), backLane);
        }
        return true;
    }

    private void addLaneLine(List<Component> tooltip, String label, List<TransportedStack> lane) {
        tooltip.add(Component.literal(SPACING + label + ": ")
                .append(Component.literal(lane.size() + " 件")
                        .withStyle(lane.isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.AQUA)));
    }

    // ========== NBT / 同步 ==========

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        ListTag front = new ListTag();
        for (TransportedStack ts : frontLane) front.add(ts.write(registries));
        tag.put("FrontLane", front);
        ListTag back = new ListTag();
        for (TransportedStack ts : backLane) back.add(ts.write(registries));
        tag.put("BackLane", back);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        // 客户端收到快照前先记下本地（外推中）的位置，用于平滑收敛
        List<TransportedStack> prevFront = clientPacket ? new ArrayList<>(frontLane) : null;
        List<TransportedStack> prevBack = clientPacket ? new ArrayList<>(backLane) : null;

        super.read(tag, registries, clientPacket);
        frontLane.clear();
        backLane.clear();
        if (tag.contains("FrontLane")) {
            for (Tag t : tag.getList("FrontLane", Tag.TAG_COMPOUND)) {
                frontLane.add(TransportedStack.read((CompoundTag) t, registries));
            }
        }
        if (tag.contains("BackLane")) {
            for (Tag t : tag.getList("BackLane", Tag.TAG_COMPOUND)) {
                backLane.add(TransportedStack.read((CompoundTag) t, registries));
            }
        }
        if (clientPacket) {
            blendSyncedLane(frontLane, prevFront);
            blendSyncedLane(backLane, prevBack);
        }
        refreshCapability();
    }

    /**
     * 客户端平滑：同数量的同种物品以"本地位置"作为渲染起点、服务端位置作为终点，
     * 由渲染器在 1 tick 内插值过去 —— 4t 同步间隔下也不会出现硬跳。
     * 数量或物品不一致（发生了插入/取出/跨格移交）则直接采用服务端数据。
     */
    private static void blendSyncedLane(List<TransportedStack> synced, List<TransportedStack> previous) {
        if (previous == null || previous.size() != synced.size()) return;
        for (int i = 0; i < synced.size(); i++) {
            TransportedStack s = synced.get(i);
            TransportedStack p = previous.get(i);
            if (!ItemStack.isSameItemSameComponents(s.stack, p.stack)) continue;
            if (Math.abs(s.position - p.position) <= 0.35f) {
                s.prevPosition = p.position;
            }
        }
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

    /** 应力消耗为 0（与原版皮带一致，仅需要转速存在） */
    @Override
    public float calculateStressApplied() {
        return 0f;
    }
}
