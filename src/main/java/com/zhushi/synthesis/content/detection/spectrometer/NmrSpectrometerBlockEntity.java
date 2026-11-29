package com.zhushi.synthesis.content.detection.spectrometer;

import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 核磁共振氢谱仪方块实体 —— 单方块动能检测机。
 *
 * <p>与质谱仪同流程，但额外要求正下方有热源（{@code BoilerHeater.findHeat > 0}），
 * 并新增<b>冷却剂</b>：运行时持续消耗液氮（现实 NMR 超导磁体的液氮夹套），
 * 冷却剂耗尽会中断分析（不消耗样品）。冷却剂从任意一面用管道输入，
 * 内部罐 {@value #COOLANT_CAPACITY} mB；后续要加液氦只需往
 * {@link #COOLANT_TAG} 流体标签里加条目，代码不用改。</p>
 */
public class NmrSpectrometerBlockEntity extends AbstractSpectrometerBlockEntity {

    /** 基础分析时间（tick；256 RPM 时按档位缩短）。 */
    public static final int BASE_PROCESSING_TIME = 300;

    /** 应力影响（比质谱仪略高）。 */
    private static final float STRESS_APPLIED = 4f;

    /** 内部冷却剂罐容量（mB）。 */
    public static final int COOLANT_CAPACITY = 4000;

    /** 每多少 tick 消耗 1 mB 冷却剂（运行时持续消耗）。 */
    private static final int COOLANT_INTERVAL_TICKS = 4;

    private static final String NBT_COOLANT = "Coolant";

    /** 可当冷却剂的流体：目前只有液氮；以后加液氦只改这个标签的数据文件。 */
    public static final TagKey<Fluid> COOLANT_TAG = TagKey.create(Registries.FLUID,
            ResourceLocation.fromNamespaceAndPath("synthesis", "spectrometer_coolant"));

    public SmartFluidTank coolantTank;

    /** 冷却剂消耗节流计数（不持久化）。 */
    private int coolantTickCounter;

    public NmrSpectrometerBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.NMR_SPECTROMETER.get(), pos, state);
        coolantTank = createCoolantTank();
    }

    private SmartFluidTank createCoolantTank() {
        SmartFluidTank tank = new SmartFluidTank(COOLANT_CAPACITY, stack -> {
            setChanged();
            if (!isVirtual()) {
                sendData();
            }
        });
        tank.setValidator(stack -> stack.isEmpty() || stack.is(COOLANT_TAG));
        return tank;
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.NMR_SPECTROMETER.get(),
                (NmrSpectrometerBlockEntity be, @Nullable Direction side) -> be.itemInventory
        );
        // 冷却剂输入口：任意一面都能接管
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.NMR_SPECTROMETER.get(),
                (NmrSpectrometerBlockEntity be, @Nullable Direction side) -> be.coolantTank
        );
    }

    @Override
    protected int baseProcessingTime() {
        return BASE_PROCESSING_TIME;
    }

    @Override
    protected boolean requiresHeat() {
        return true;
    }

    @Override
    protected Item resultItem() {
        return SynthesisItems.NMR_NOTE.get();
    }

    @Override
    public float calculateStressApplied() {
        return STRESS_APPLIED;
    }

    // ========== 冷却剂 ==========

    @Override
    protected boolean needsCoolant() {
        return true;
    }

    @Override
    protected boolean hasCoolant() {
        return coolantTank.getFluidAmount() > 0;
    }

    @Override
    protected void consumeCoolantTick() {
        if (++coolantTickCounter < COOLANT_INTERVAL_TICKS) {
            return;
        }
        coolantTickCounter = 0;
        coolantTank.drain(1, IFluidHandler.FluidAction.EXECUTE);
        setChanged();
    }

    @Override
    protected void appendCoolantTooltip(List<Component> tooltip) {
        if (!hasCoolant()) {
            tooltip.add(Component.translatable("info.synthesis.spectrometer.coolant.none")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        Component name = coolantTank.getFluid().getHoverName();
        tooltip.add(Component.translatable("info.synthesis.spectrometer.coolant",
                        name, coolantTank.getFluidAmount(), COOLANT_CAPACITY)
                .withStyle(ChatFormatting.AQUA));
    }

    // ========== NBT ==========

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put(NBT_COOLANT, coolantTank.writeToNBT(registries, new CompoundTag()));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        coolantTank = createCoolantTank();
        if (tag.contains(NBT_COOLANT, Tag.TAG_COMPOUND)) {
            coolantTank.readFromNBT(registries, tag.getCompound(NBT_COOLANT));
        }
    }
}
