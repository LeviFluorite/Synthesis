package com.zhushi.synthesis.content.common;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.SynthesisConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.IFluidTank;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 公共多方块储罐方块实体基类 — 提取分馏塔和液化器（冷却器）的共享逻辑。
 * <p>
 * 子类仅需实现 {@link #tickProcessing()} 和 {@link #getTankBlock()} 即可。
 * {@link #addToGoggleTooltip} 可在子类中覆写以追加特有信息。
 */
public abstract class SynthesisTankBlockEntity extends SmartBlockEntity
        implements IMultiBlockEntityContainer.Fluid, IHaveGoggleInformation {

    // ========== 常量 ==========

    protected static final int MAX_SIZE = 3;
    protected static final int CAPACITY_PER_BLOCK = 8000;
    protected static final String SPACING = "    ";
    protected static final int SYNC_RATE = 8;

    // ========== 流体存储 ==========

    public SmartFluidTank tankInventory;
    protected IFluidHandler fluidCapability;
    protected boolean forceFluidLevelUpdate = false;

    // ========== 多块结构 ==========

    protected BlockPos controller;
    protected BlockPos lastKnownPos;
    protected boolean updateConnectivity = false;
    protected int width = 1;
    protected int height = 1;
    public boolean window = false;
    protected int luminosity;

    // ========== 处理同步 ==========

    /** 同步冷却计时器，SYNC_RATE tick 发一次包 */
    protected int syncCooldown = 0;

    /** 正在拆卸标志 — 防止扳手拆卸时 playerWillDestroy 额外掉落控制器物品 */
    public boolean isDismantling = false;

    // ========== 构造 ==========

    public SynthesisTankBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                    BlockPos pos, BlockState state) {
        super(type, pos, state);
        tankInventory = createInventory();
        forceFluidLevelUpdate = true;
        refreshCapability();
    }

    // ========== 库存创建 ==========

    protected SmartFluidTank createInventory() {
        return new SmartFluidTank(getCapacityMultiplier(), this::onFluidStackChanged);
    }

    protected void onFluidStackChanged(FluidStack newStack) {
        if (!hasLevel()) return;
        if (!isController()) {
            if (level.isClientSide) {
                luminosity = 0;
                if (!newStack.isEmpty() && newStack.getFluid() != null) {
                    luminosity = newStack.getFluid().getFluidType().getLightLevel(newStack);
                }
            } else {
                setChanged();
                sendData();
            }
            return;
        }
        luminosity = 0;
        if (!newStack.isEmpty()) {
            var fluid = newStack.getFluid();
            if (fluid != null) {
                luminosity = fluid.getFluidType().getLightLevel(newStack);
            }
        }
        setChanged();
        // 控制器自身也要即时同步 — 否则客户端/观察镜不更新（如反应器储罐无 controller 链接时）
        if (!level.isClientSide) sendData();
    }

    protected int getCapacityMultiplier() {
        return CAPACITY_PER_BLOCK * width * width;
    }

    // ========== 抽象方法 ==========

    /**
     * 子类实现自己的处理逻辑（在 {@link #tick()} 中调用）。
     * 仅在 isController() && hasLevel() && !level.isClientSide && isBottom() 时调用。
     */
    protected abstract void tickProcessing();

    /**
     * @return 本 BE 对应的 TankBlock 实例，用于 updateBlockState 中的 instanceof 判断。
     */
    protected abstract Block getTankBlock();

    /**
     * @return 是否为本多块结构的底层方块。
     */
    protected boolean isBottom() {
        if (level == null) return false;
        return !level.getBlockState(worldPosition.below()).is(getTankBlock());
    }

    // ========== 方块状态更新 ==========

    /** 更新 TOP / BOTTOM 状态属性 */
    public void updateBlockState() {
        if (!isController()) return;
        if (level != null && level.isClientSide) return;
        BlockState state = getBlockState();
        if (state.getBlock() != getTankBlock()) return;

        Block tankBlock = getTankBlock();
        boolean bottom = level != null &&
                !level.getBlockState(worldPosition.below()).is(tankBlock);
        boolean top = level != null &&
                !level.getBlockState(worldPosition.above()).is(tankBlock);

        BlockState newState = state;
        if (state.hasProperty(SynthesisTankBlock.TOP)) {
            newState = newState.setValue(SynthesisTankBlock.TOP, top);
        }
        if (state.hasProperty(SynthesisTankBlock.BOTTOM)) {
            newState = newState.setValue(SynthesisTankBlock.BOTTOM, bottom);
        }
        if (newState != state) {
            level.setBlock(worldPosition, newState, 3);
        }
    }

    // ========== tick ==========

    @Override
    public void tick() {
        if (syncCooldown > 0) syncCooldown--;

        if (!isController()) return;
        if (!hasLevel()) return;

        if (updateConnectivity) {
            updateConnectivity = false;
            updateConnectivity();
        }

        // 定期同步所有储罐（不只底层）— 修复非底层储罐流体/状态不更新的问题
        if (syncCooldown == 0) {
            sendData();
            syncCooldown = SYNC_RATE;
        }

        if (!isBottom()) return;

        tickProcessing();
    }

    // ========== 多块结构管理 ==========

    @Override
    public BlockPos getController() { return controller != null ? controller : worldPosition; }

    @Override
    public void setController(BlockPos pos) { controller = pos; }

    @Override
    public BlockPos getLastKnownPos() { return lastKnownPos != null ? lastKnownPos : worldPosition; }

    public void setLastKnownPos(BlockPos pos) { lastKnownPos = pos; }

    @Override
    public boolean isController() { return controller == null || worldPosition.equals(controller); }

    @Override
    public int getWidth() { return width; }

    @Override
    public int getHeight() { return height; }

    @Override
    public void setWidth(int width) {
        if (width == this.width) return;
        FluidStack existing = tankInventory.getFluid().copy();
        this.width = width;
        tankInventory = createInventory();
        if (!existing.isEmpty()) {
            tankInventory.fill(existing, IFluidHandler.FluidAction.EXECUTE);
        }
        refreshCapability();
    }

    @Override
    public void setHeight(int height) { this.height = height; }

    public int getMaxWidth() { return MAX_SIZE; }

    /** 最大高度受配置 distillationColumnHeight 控制（默认 8 层） */
    public int getMaxHeight() { return SynthesisConfig.DISTILLATION_COLUMN_HEIGHT.get(); }

    @Override
    public int getMaxLength(Direction.Axis axis, int i) {
        return axis == Direction.Axis.Y ? SynthesisConfig.DISTILLATION_COLUMN_HEIGHT.get() : MAX_SIZE;
    }

    @Override
    public Direction.Axis getMainConnectionAxis() { return Direction.Axis.Y; }

    @Override
    public void removeController(boolean keepFluids) { controller = null; }

    @Override
    public void preventConnectivityUpdate() {}

    @Override
    public void notifyMultiUpdated() {
        if (isController()) updateBlockState();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity & IMultiBlockEntityContainer> T getControllerBE() {
        if (isController()) return (T) this;
        if (level == null || controller == null) return (T) this;
        BlockEntity be = level.getBlockEntity(controller);
        if (this.getClass().isInstance(be)) return (T) be;
        return (T) this;
    }

    public boolean hasTank() { return true; }
    public boolean isTank() { return true; }
    public boolean isRadial() { return false; }

    public void updateConnectivity() {
        updateConnectivity = false;
        if (level == null || level.isClientSide) return;
        if (!isController()) return;
        updateBlockState();
    }

    @Override
    public IFluidTank getTank(int tank) { return tankInventory; }

    @Override
    public FluidStack getFluid(int tank) { return tankInventory.getFluid(); }

    @Override
    public int getTankSize(int tank) { return width * width; }

    @Override
    public void setTankSize(int tank, int blocks) {}

    public void onNeighbourUpdate() {
        if (updateConnectivity) return;
        updateConnectivity = true;
        setChanged();
    }

    // ========== 能力刷新 ==========

    public void refreshCapability() {
        this.fluidCapability = handlerForCapability();
    }

    @Nullable
    protected IFluidHandler handlerForCapability() {
        return tankInventory;
    }

    @Override
    public void invalidateCapabilities() {
        super.invalidateCapabilities();
        refreshCapability();
    }

    // ========== Goggle 信息（基础部分，子类可覆写追加） ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        FluidStack fluid = tankInventory.getFluid();
        if (!fluid.isEmpty()) {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid)))
                    .append(": " + fluid.getAmount() + "mB / " + tankInventory.getCapacity() + "mB")
                    .withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.literal(SPACING + "无").withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    // ========== NBT ==========

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);

        width = tag.getInt("Width");
        height = tag.getInt("Height");

        tankInventory = createInventory();
        tankInventory.readFromNBT(registries, tag.getCompound("TankContent"));

        if (tag.contains("Controller")) {
            controller = NbtUtils.readBlockPos(tag, "Controller").orElse(null);
        }
        if (tag.contains("LastKnownPos")) {
            lastKnownPos = NbtUtils.readBlockPos(tag, "LastKnownPos").orElse(null);
        }
        window = tag.getBoolean("Window");
        forceFluidLevelUpdate = true;

        refreshCapability();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("TankContent", tankInventory.writeToNBT(registries, new CompoundTag()));

        if (controller != null) tag.put("Controller", NbtUtils.writeBlockPos(controller));
        if (lastKnownPos != null) tag.put("LastKnownPos", NbtUtils.writeBlockPos(lastKnownPos));
        tag.putInt("Width", width);
        tag.putInt("Height", height);
        tag.putBoolean("Window", window);
    }

    // ========== 网络同步 ==========

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection,
                             ClientboundBlockEntityDataPacket packet,
                             HolderLookup.Provider registries) {
        read(packet.getTag(), registries, true);
    }

    // ========== BE 行为 ==========

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

    @Override
    public void initialize() {
        super.initialize();
        if (!hasLevel()) return;
        if (!isController()) return;
        updateBlockState();
    }
}
