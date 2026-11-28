package com.zhushi.synthesis.content.vessel;

import com.zhushi.synthesis.SynthesisBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

/**
 * 圆底烧瓶 / 烧杯<b>方块形态</b>的方块实体（#13）：一个流体槽 + 若干固体物品槽。
 *
 * <p>数据分三路保存，互相兜底：</p>
 * <ul>
 *   <li>方块实体自身 NBT（随区块保存）—— 世界里正常存取的权威数据；</li>
 *   <li>物品 {@code CUSTOM_DATA}（战利品表 {@code copy_custom_data} + {@code VesselDropEvents} 双写）——
 *       物品在背包里也能被 NBT 工具读到；</li>
 *   <li>物品 {@code BLOCK_ENTITY_DATA}（{@code VesselDropEvents} 用 {@code BlockItem.setBlockEntityData} 写入）——
 *       原版 BlockItem 放置时直接 {@code loadWithComponents}。</li>
 * </ul>
 *
 * <p>NBT 键沿用煤油灯 / 集气瓶那套：{@code TankContent}（Create 流体槽格式，子键 {@code Fluid} 是完整
 * FluidStack NBT）、{@code FluidStack}（完整 FluidStack NBT 镜像）、{@code Inventory}（ItemStackHandler 格式）。</p>
 */
public class FluidVesselBlockEntity extends BlockEntity {

    public static final String TAG_TANK_CONTENT = "TankContent";
    public static final String TAG_FLUID_STACK = "FluidStack";
    public static final String TAG_INVENTORY = "Inventory";

    private final VesselKind kind;
    private final VesselTank tank;
    private final ItemStackHandler inventory;

    public FluidVesselBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.FLUID_VESSEL.get(), pos, state);
        this.kind = state.getBlock() instanceof FluidVesselBlock vessel ? vessel.kind() : VesselKind.ROUND_BOTTOM_FLASK;
        this.tank = new VesselTank(kind.capacity());
        this.inventory = new ItemStackHandler(kind.slots()) {
            @Override
            protected void onContentsChanged(int slot) {
                sync();
            }
        };
    }

    // ==================== 能力注册 ====================

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.FLUID_VESSEL.get(), (be, side) -> be.tank);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.FLUID_VESSEL.get(), (be, side) -> be.inventory);
    }

    // ==================== 访问器 ====================

    public VesselKind kind() {
        return kind;
    }

    public FluidTank tank() {
        return tank;
    }

    public ItemStackHandler inventory() {
        return inventory;
    }

    /** 方块形态：把手上的一整叠物品塞进内部槽位，返回没能塞进去的剩余（空 = 全部塞进去了）。 */
    public ItemStack insertHeldStack(ItemStack held) {
        ItemStack remaining = held;
        for (int i = 0; i < inventory.getSlots() && !remaining.isEmpty(); i++) {
            remaining = inventory.insertItem(i, remaining, false);
        }
        return remaining;
    }

    /** 方块形态：空手右键取出第一个非空槽位；没有东西返回 {@link ItemStack#EMPTY}。 */
    public ItemStack extractFirst() {
        for (int i = 0; i < inventory.getSlots(); i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (!stack.isEmpty()) {
                return inventory.extractItem(i, stack.getCount(), false);
            }
        }
        return ItemStack.EMPTY;
    }

    public boolean hasAnyItem() {
        for (int i = 0; i < inventory.getSlots(); i++) {
            if (!inventory.getStackInSlot(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    // ==================== 物品 ↔ 方块内容搬运 ====================

    /**
     * 把方块里的内容（流体 + 固体）写成一份独立 NBT，供掉落物 / 物品 tooltip / 放置恢复共用。
     * 空槽位不写，空流体不写（空容器物品保持干净）。
     */
    public CompoundTag saveContent(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (!tank.isEmpty()) {
            CompoundTag tankTag = tank.writeToNBT(registries, new CompoundTag());
            tag.put(TAG_TANK_CONTENT, tankTag);
            if (tankTag.contains("Fluid")) {
                tag.put(TAG_FLUID_STACK, tankTag.getCompound("Fluid").copy());
            }
        }
        if (hasAnyItem()) {
            tag.put(TAG_INVENTORY, inventory.serializeNBT(registries));
        }
        return tag;
    }

    /**
     * 从一份内容 NBT 恢复（放置时 CUSTOM_DATA / BLOCK_ENTITY_DATA 兜底路径）。
     * <b>只覆盖 NBT 里确实存在的键</b>，避免"只有流体"的旧物品把已经由
     * {@code BLOCK_ENTITY_DATA} 恢复好的物品槽清空。
     */
    public void loadContent(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.contains(TAG_TANK_CONTENT, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            tank.readFromNBT(registries, tag.getCompound(TAG_TANK_CONTENT));
        } else if (tag.contains(TAG_FLUID_STACK, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag tankTag = new CompoundTag();
            tankTag.put("Fluid", tag.getCompound(TAG_FLUID_STACK).copy());
            tank.readFromNBT(registries, tankTag);
        }
        if (tag.contains(TAG_INVENTORY, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            inventory.deserializeNBT(registries, tag.getCompound(TAG_INVENTORY));
        }
        sync();
    }

    // ==================== NBT ====================

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!tank.isEmpty()) {
            CompoundTag tankTag = tank.writeToNBT(registries, new CompoundTag());
            tag.put(TAG_TANK_CONTENT, tankTag);
            if (tankTag.contains("Fluid")) {
                tag.put(TAG_FLUID_STACK, tankTag.getCompound("Fluid").copy());
            }
        }
        // 空槽位也写（Size 必须保留，否则读回来槽位数可能不对），ItemStackHandler 自己只记非空槽
        tag.put(TAG_INVENTORY, inventory.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(TAG_TANK_CONTENT, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            tank.readFromNBT(registries, tag.getCompound(TAG_TANK_CONTENT));
        } else if (tag.contains(TAG_FLUID_STACK, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag tankTag = new CompoundTag();
            tankTag.put("Fluid", tag.getCompound(TAG_FLUID_STACK).copy());
            tank.readFromNBT(registries, tankTag);
        }
        if (tag.contains(TAG_INVENTORY, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            inventory.deserializeNBT(registries, tag.getCompound(TAG_INVENTORY));
        }
    }

    // ==================== 同步 ====================

    /** 内容变化：标脏 + 广播方块更新（客户端靠 {@link #getUpdatePacket()} 拿液面/槽位）。 */
    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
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

    // ==================== 流体槽 ====================

    /** 内容一变就标脏 + 同步；容量由 {@link VesselKind} 决定。 */
    private final class VesselTank extends FluidTank {

        private VesselTank(int capacity) {
            super(capacity);
        }

        @Override
        protected void onContentsChanged() {
            sync();
        }
    }

    // 供外部（客户端渲染器 / 交互代码）判断方向无关的流体访问
    public FluidStack fluid() {
        return tank.getFluid();
    }

    /** 保留一个方向参数占位，避免以后接管道时改签名（当前单一槽不区分方向）。 */
    public FluidTank tank(@Nullable Direction side) {
        return tank;
    }
}
