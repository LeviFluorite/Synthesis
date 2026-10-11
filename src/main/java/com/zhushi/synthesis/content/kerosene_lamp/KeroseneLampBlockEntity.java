package com.zhushi.synthesis.content.kerosene_lamp;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisFluids;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class KeroseneLampBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {

    private static final int CAPACITY = 2000;             // 2桶
    private static final int CONSUMPTION_INTERVAL = 20;   // 每20tick（1秒）消耗1mB
    private static final String SPACING = "    ";

    public SmartFluidTank tankInventory;
    protected IFluidHandler fluidCapability;
    private int burnTickCounter = 0;

    public KeroseneLampBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.KEROSENE_LAMP.get(), pos, state);
        tankInventory = createInventory();
        refreshCapability();
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.KEROSENE_LAMP.get(),
                (KeroseneLampBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
    }

    // ========== 流体槽 ==========

    protected SmartFluidTank createInventory() {
        return new SmartFluidTank(CAPACITY, this::onFluidStackChanged);
    }

    protected void onFluidStackChanged(FluidStack newStack) {
        setChanged();
        if (!level.isClientSide) sendData();
    }

    protected void refreshCapability() {
        this.fluidCapability = tankInventory;
    }

    // ========== Tick：消耗燃料 ==========

    public void tick() {
        if (!hasLevel()) return;
        if (level.isClientSide) return;

        BlockState state = getBlockState();
        boolean isLit = state.getValue(KeroseneLampBlock.LIT);

        if (isLit) {
            burnTickCounter++;
            if (burnTickCounter >= CONSUMPTION_INTERVAL) {
                burnTickCounter = 0;
                FluidStack toDrain = new FluidStack(SynthesisFluids.KEROSENE.get(), 1);
                FluidStack drained = tankInventory.drain(toDrain, IFluidHandler.FluidAction.EXECUTE);
                if (drained.isEmpty()) {
                    // 没燃料了 → 熄灭
                    level.setBlock(worldPosition, state.setValue(KeroseneLampBlock.LIT, false), 3);
                }
            }
        } else {
            burnTickCounter = 0;
        }
    }

    // ========== NBT ==========

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        tankInventory = createInventory();
        tankInventory.readFromNBT(registries, tag.getCompound("TankContent"));
        refreshCapability();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("TankContent", tankInventory.writeToNBT(registries, new CompoundTag()));
        // 保存点亮状态，让战利品表可复制到掉落物
        if (hasLevel()) {
            tag.putBoolean("IsLit", getBlockState().getValue(KeroseneLampBlock.LIT));
        }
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

    // ========== 护目镜信息 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        FluidStack fluid = tankInventory.getFluid();
        if (!fluid.isEmpty()) {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid)))
                    .append(": " + fluid.getAmount() + "mB / " + tankInventory.getCapacity() + "mB")
                    .withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.literal(SPACING + "Empty / " + tankInventory.getCapacity() + "mB")
                    .withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    // ========== BE 行为 ==========

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}
}
