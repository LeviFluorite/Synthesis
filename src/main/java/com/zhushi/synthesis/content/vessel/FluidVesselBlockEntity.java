package com.zhushi.synthesis.content.vessel;

import com.zhushi.synthesis.SynthesisBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 圆底烧瓶 / 烧杯<b>方块形态</b>的方块实体（#13 / #33）：一格最多放 4 只容器。
 *
 * <h2>数据模型</h2>
 * <p>每个「座位」（{@link VesselSeat}）是一只容器：种类（烧瓶 4000mB / 8 格固体，烧杯 2000mB / 4 格）
 * + 独立流体槽 + 独立固体物品槽。座位之间完全独立，所以同一格里可以混放不同种类、不同流体。</p>
 * <p>摆放位置只由<b>座位数量</b>决定（见 {@link VesselClusterLayout}），增删容器时所有座位按新数量
 * 重新布局。</p>
 *
 * <h2>NBT</h2>
 * <ul>
 *   <li>当前格式：{@code Vessels} = List&lt;{Kind,Tank,Inventory}&gt;；</li>
 *   <li>旧格式（1.1.11 及以前，一格一只）：根上的 {@code TankContent} / {@code FluidStack} /
 *       {@code Inventory} 会被当成第 0 个座位读入，<b>老存档不丢内容</b>；</li>
 *   <li>物品形态的内容 NBT（{@code CUSTOM_DATA} / {@code BLOCK_ENTITY_DATA}）仍然是旧格式，
 *       战斗利 / 放置路径复用同一套键。</li>
 * </ul>
 *
 * <h2>能力</h2>
 * <p>流体 / 物品能力都由「摊平所有座位」的包装类提供（{@link VesselSeatFluidHandler} /
 * {@link VesselSeatItemHandler}），管道接上来时按座位顺序填 / 抽。</p>
 */
public class FluidVesselBlockEntity extends BlockEntity {

    /** 当前格式：座位列表。 */
    public static final String TAG_VESSELS = "Vessels";
    /** 旧格式（单容器）键，物品形态也用这套。 */
    public static final String TAG_TANK_CONTENT = "TankContent";
    public static final String TAG_FLUID_STACK = "FluidStack";
    public static final String TAG_INVENTORY = "Inventory";

    private final List<VesselSeat> seats = new ArrayList<>(VesselClusterLayout.MAX_VESSELS);
    private final VesselSeatFluidHandler fluidHandler = new VesselSeatFluidHandler(this);
    private final VesselSeatItemHandler itemHandler = new VesselSeatItemHandler(this);

    /** 读 NBT 期间不要向外广播方块更新（区块加载 / 客户端同步时会炸）。 */
    private boolean loading;

    public FluidVesselBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.FLUID_VESSEL.get(), pos, state);
        // 放置出来的第一只：由方块种类决定；随后 BlockItem 会把内容灌进这只容器
        seats.add(newSeat(nominalKind(state)));
    }

    private static VesselKind nominalKind(BlockState state) {
        return state.getBlock() instanceof FluidVesselBlock vessel ? vessel.kind() : VesselKind.ROUND_BOTTOM_FLASK;
    }

    // ==================== 能力注册 ====================

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.FLUID_VESSEL.get(), (be, side) -> be.fluidHandler);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.FLUID_VESSEL.get(), (be, side) -> be.itemHandler);
    }

    // ==================== 座位 ====================

    public int seatCount() {
        return seats.size();
    }

    public boolean isFull() {
        return seats.size() >= VesselClusterLayout.MAX_VESSELS;
    }

    @Nullable
    public VesselSeat seat(int index) {
        return index >= 0 && index < seats.size() ? seats.get(index) : null;
    }

    public List<VesselSeat> seats() {
        return Collections.unmodifiableList(seats);
    }

    /** 点击位置落在哪一只容器上（按截面最近）。 */
    public int nearestSeat(net.minecraft.world.phys.Vec3 hitLocation, BlockPos pos) {
        return VesselClusterLayout.nearest(seatCount(), hitLocation, pos.getX(), pos.getZ());
    }

    /** 方块名义上的种类（第一只容器的种类；被全部取出前不会变）。 */
    public VesselKind kind() {
        return seats.isEmpty() ? VesselKind.ROUND_BOTTOM_FLASK : seats.get(0).kind();
    }

    private VesselSeat newSeat(VesselKind kind) {
        return new VesselSeat(kind, this::sync);
    }

    /**
     * 再放一只容器进这一格。
     *
     * @param kind        容器种类
     * @param fluid       物品里带来的流体（可为空）
     * @param itemContent 物品的内容 NBT（取 {@code Inventory} 部分）
     * @return 新座位；已经满了返回 {@code null}
     */
    @Nullable
    public VesselSeat addVessel(VesselKind kind, @Nullable FluidStack fluid, @Nullable CompoundTag itemContent) {
        if (isFull()) {
            return null;
        }
        VesselSeat seat = newSeat(kind);
        seats.add(seat);
        if (fluid != null && !fluid.isEmpty()) {
            seat.tank().setFluid(fluid);
        }
        if (itemContent != null && itemContent.contains(TAG_INVENTORY, Tag.TAG_COMPOUND)) {
            HolderLookup.Provider registries = level == null ? null : level.registryAccess();
            if (registries != null) {
                seat.inventory().deserializeNBT(registries, itemContent.getCompound(TAG_INVENTORY));
            }
        }
        sync();
        return seat;
    }

    /**
     * 把第 {@code index} 只容器取出来（带内容），座位从列表里删掉；取不到返回 {@link ItemStack#EMPTY}。
     * <p>调用方负责在 {@link #seatCount()} 变成 0 时销毁方块。</p>
     */
    public ItemStack removeSeat(int index) {
        if (index < 0 || index >= seats.size()) {
            return ItemStack.EMPTY;
        }
        VesselSeat seat = seats.remove(index);
        ItemStack stack = buildVesselItem(seat);
        sync();
        return stack;
    }

    /**
     * 把一只座位打包成物品形态（数据组件流体 + CUSTOM_DATA + BLOCK_ENTITY_DATA 三份）。
     * 掉落物与「单独取出」共用。
     */
    public ItemStack buildVesselItem(VesselSeat seat) {
        ItemStack stack = FluidVesselItem.create(seat.kind());
        HolderLookup.Provider registries = level == null ? null : level.registryAccess();
        FluidStack fluid = seat.fluid();
        CompoundTag content = new CompoundTag();
        if (!fluid.isEmpty()) {
            // ① 数据组件：物品形态权威流体
            FluidVesselItem.setFluid(stack, fluid);
            // ② CUSTOM_DATA / BLOCK_ENTITY_DATA：与煤油灯、集气瓶同款键
            if (registries != null) {
                CompoundTag tankTag = seat.tank().writeToNBT(registries, new CompoundTag());
                content.put(TAG_TANK_CONTENT, tankTag);
                if (tankTag.contains("Fluid")) {
                    content.put(TAG_FLUID_STACK, tankTag.getCompound("Fluid").copy());
                }
            }
        }
        if (seat.hasAnyItem() && registries != null) {
            content.put(TAG_INVENTORY, seat.inventory().serializeNBT(registries));
        }
        if (!content.isEmpty()) {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(content.copy()));
            BlockItem.setBlockEntityData(stack, getType(), content.copy());
        }
        return stack;
    }

    // ==================== 便捷访问（兼容旧调用点，都指向第 0 只） ====================

    @Nullable
    public FluidTank tank() {
        VesselSeat seat = seat(0);
        return seat == null ? null : seat.tank();
    }

    @Nullable
    public ItemStackHandler inventory() {
        VesselSeat seat = seat(0);
        return seat == null ? null : seat.inventory();
    }

    public FluidStack fluid() {
        VesselSeat seat = seat(0);
        return seat == null ? FluidStack.EMPTY : seat.fluid();
    }

    public FluidTank tank(@Nullable Direction side) {
        return tank();
    }

    /** 方块形态：把手上的一整叠物品塞进各座位的固体槽，返回没能塞进去的剩余。 */
    public ItemStack insertHeldStack(ItemStack held) {
        ItemStack remaining = held;
        for (VesselSeat seat : seats) {
            for (int i = 0; i < seat.inventory().getSlots() && !remaining.isEmpty(); i++) {
                remaining = seat.inventory().insertItem(i, remaining, false);
            }
            if (remaining.isEmpty()) {
                break;
            }
        }
        return remaining;
    }

    /** 指定座位的固体槽里取一叠（空手右键用）。 */
    public ItemStack extractFirst(int seatIndex) {
        VesselSeat seat = seat(seatIndex);
        if (seat == null) {
            return ItemStack.EMPTY;
        }
        for (int i = 0; i < seat.inventory().getSlots(); i++) {
            ItemStack stack = seat.inventory().getStackInSlot(i);
            if (!stack.isEmpty()) {
                return seat.inventory().extractItem(i, stack.getCount(), false);
            }
        }
        return ItemStack.EMPTY;
    }

    public boolean hasAnyItem() {
        for (VesselSeat seat : seats) {
            if (seat.hasAnyItem()) {
                return true;
            }
        }
        return false;
    }

    // ==================== 旧单容器内容 NBT（物品形态用） ====================

    /** 把第 0 只容器的内容写成旧格式（物品 tooltip / 掉落物 / 放置恢复共用）。 */
    public CompoundTag saveContent(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        VesselSeat seat = seat(0);
        if (seat == null) {
            return tag;
        }
        if (!seat.tank().isEmpty()) {
            CompoundTag tankTag = seat.tank().writeToNBT(registries, new CompoundTag());
            tag.put(TAG_TANK_CONTENT, tankTag);
            if (tankTag.contains("Fluid")) {
                tag.put(TAG_FLUID_STACK, tankTag.getCompound("Fluid").copy());
            }
        }
        if (seat.hasAnyItem()) {
            tag.put(TAG_INVENTORY, seat.inventory().serializeNBT(registries));
        }
        return tag;
    }

    /** 从旧格式内容 NBT 恢复第 0 只容器；只覆盖 NBT 里确实存在的键。 */
    public void loadContent(CompoundTag tag, HolderLookup.Provider registries) {
        VesselSeat seat = seat(0);
        if (seat == null) {
            return;
        }
        if (tag.contains(TAG_TANK_CONTENT, Tag.TAG_COMPOUND)) {
            seat.tank().readFromNBT(registries, tag.getCompound(TAG_TANK_CONTENT));
        } else if (tag.contains(TAG_FLUID_STACK, Tag.TAG_COMPOUND)) {
            CompoundTag tankTag = new CompoundTag();
            tankTag.put("Fluid", tag.getCompound(TAG_FLUID_STACK).copy());
            seat.tank().readFromNBT(registries, tankTag);
        }
        if (tag.contains(TAG_INVENTORY, Tag.TAG_COMPOUND)) {
            seat.inventory().deserializeNBT(registries, tag.getCompound(TAG_INVENTORY));
        }
        sync();
    }

    // ==================== NBT ====================

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (VesselSeat seat : seats) {
            list.add(seat.save(registries));
        }
        tag.put(TAG_VESSELS, list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        loading = true;
        try {
            seats.clear();
            if (tag.contains(TAG_VESSELS, Tag.TAG_LIST)) {
                ListTag list = tag.getList(TAG_VESSELS, Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size() && seats.size() < VesselClusterLayout.MAX_VESSELS; i++) {
                    seats.add(VesselSeat.load(list.getCompound(i), registries, this::sync));
                }
            } else {
                // 旧格式（1.1.11 及以前的单容器存档）：根上的 TankContent / FluidStack / Inventory
                VesselSeat seat = newSeat(nominalKind(getBlockState()));
                if (tag.contains(TAG_TANK_CONTENT, Tag.TAG_COMPOUND)) {
                    seat.tank().readFromNBT(registries, tag.getCompound(TAG_TANK_CONTENT));
                } else if (tag.contains(TAG_FLUID_STACK, Tag.TAG_COMPOUND)) {
                    CompoundTag tankTag = new CompoundTag();
                    tankTag.put("Fluid", tag.getCompound(TAG_FLUID_STACK).copy());
                    seat.tank().readFromNBT(registries, tankTag);
                }
                if (tag.contains(TAG_INVENTORY, Tag.TAG_COMPOUND)) {
                    seat.inventory().deserializeNBT(registries, tag.getCompound(TAG_INVENTORY));
                }
                seats.add(seat);
            }
            if (seats.isEmpty()) {
                seats.add(newSeat(nominalKind(getBlockState())));
            }
        } finally {
            loading = false;
        }
    }

    // ==================== 同步 ====================

    /** 内容 / 座位变化：标脏 + 广播方块更新（客户端靠 {@link #getUpdatePacket()} 拿到新布局）。 */
    private void sync() {
        setChanged();
        if (loading || level == null || level.isClientSide) {
            return;
        }
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        CompoundTag tag = packet.getTag();
        if (tag != null) {
            loadWithComponents(tag, registries);
        }
    }
}
