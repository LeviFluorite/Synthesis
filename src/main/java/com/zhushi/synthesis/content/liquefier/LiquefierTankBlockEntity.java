package com.zhushi.synthesis.content.liquefier;

import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.content.common.SynthesisTankBlockEntity;
import com.zhushi.synthesis.recipe.LiquefactionRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 液化器（冷却器）方块实体 — 被动气体冷凝，无需 RPM 和热源。
 */
public class LiquefierTankBlockEntity extends SynthesisTankBlockEntity {

    // ========== 处理状态 ==========
    public float progress = 0f;
    public int processingTime = -1;
    public int processingDuration = -1;
    public boolean isCoalGasMode = false;
    public boolean isEthyleneMode = false;
    public boolean isAirMode = false;

    // ========== 构造 ==========

    public LiquefierTankBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.LIQUEFIER_TANK.get(), pos, state);
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.LIQUEFIER_TANK.get(),
                (LiquefierTankBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
    }

    // ========== 抽象方法实现 ==========

    @Override
    protected Block getTankBlock() {
        return SynthesisBlocks.LIQUEFIER_TANK.get();
    }

    @Override
    protected void tickProcessing() {
        if (processingTime < 0) {
            tryStartProcessing();
        }

        if (processingTime > 0 && currentRecipeValid()) {
            processingTime--;
            progress = 1f - (float) processingTime / processingDuration;
            if (processingTime <= 0) {
                completeProcessing();
            }
        } else if (processingTime >= 0 && !currentRecipeValid()) {
            processingTime = -1;
            processingDuration = -1;
            progress = 0f;
        }
    }

    // ========== 顶层访问 ==========

    @Nullable
    private LiquefierTankBlockEntity getTopBE() {
        if (level == null || height < 2) return null;
        BlockPos topPos = getController().above(height - 1);
        BlockEntity be = level.getBlockEntity(topPos);
        if (be instanceof LiquefierTankBlockEntity tankBE && tankBE.getController().equals(getController())) {
            return tankBE;
        }
        return null;
    }

    // ========== 配方查找（数据包驱动，RecipeManager 统一查询） ==========

    /** 根据顶层输入流体查找液化配方（数值均从数据包配方读取，JEI 与实际永不脱节） */
    @Nullable
    private LiquefactionRecipe findRecipe(FluidStack inputFluid) {
        if (inputFluid.isEmpty() || level == null) return null;
        for (RecipeHolder<LiquefactionRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.LIQUEFACTION_TYPE.get())) {
            LiquefactionRecipe recipe = holder.value();
            if (recipe.input().getFluid() == inputFluid.getFluid()) {
                return recipe;
            }
        }
        return null;
    }

    // ========== 配方检测 ==========

    private void detectRecipe() {
        LiquefierTankBlockEntity topBE = getTopBE();
        if (topBE == null) return;

        FluidStack inputFluid = topBE.tankInventory.getFluid();
        if (inputFluid.isEmpty() || findRecipe(inputFluid) == null) return;

        isCoalGasMode = inputFluid.getFluid() == SynthesisFluids.COAL_GAS.get();
        isEthyleneMode = inputFluid.getFluid() == SynthesisFluids.ETHYLENE.get();
        isAirMode = inputFluid.getFluid() == SynthesisFluids.AIR.get();
    }

    private void tryStartProcessing() {
        if (!canProcess()) return;
        detectRecipe();
        LiquefierTankBlockEntity topBE = getTopBE();
        if (topBE == null) return;
        LiquefactionRecipe recipe = findRecipe(topBE.tankInventory.getFluid());
        if (recipe == null) return;
        processingDuration = recipe.processingTime();
        processingTime = recipe.processingTime();
        progress = 0f;
    }

    private boolean canProcess() {
        LiquefierTankBlockEntity topBE = getTopBE();
        if (topBE == null) return false;

        FluidStack inputFluid = topBE.tankInventory.getFluid();
        if (inputFluid.isEmpty()) return false;

        LiquefactionRecipe recipe = findRecipe(inputFluid);
        if (recipe == null) return false;

        if (inputFluid.getAmount() < recipe.input().getAmount()) return false;
        // 底部输出罐若已有其他流体则拒绝（否则产物 fill 失败、输入被白白消耗）
        FluidStack existing = tankInventory.getFluid();
        if (!existing.isEmpty() && !FluidStack.isSameFluid(existing, recipe.output())) return false;
        return tankInventory.getSpace() >= recipe.output().getAmount();
    }

    private boolean currentRecipeValid() {
        LiquefierTankBlockEntity topBE = getTopBE();
        if (topBE == null) return false;

        FluidStack inputFluid = topBE.tankInventory.getFluid();
        if (inputFluid.isEmpty()) return false;

        LiquefactionRecipe recipe = findRecipe(inputFluid);
        if (recipe == null) return false;

        if (inputFluid.getAmount() < recipe.input().getAmount()) return false;
        FluidStack existing = tankInventory.getFluid();
        if (!existing.isEmpty() && !FluidStack.isSameFluid(existing, recipe.output())) return false;
        return tankInventory.getSpace() >= recipe.output().getAmount();
    }

    private void completeProcessing() {
        if (level == null || level.isClientSide) return;

        LiquefierTankBlockEntity topBE = getTopBE();
        if (topBE == null) return;

        FluidStack inputFluid = topBE.tankInventory.getFluid();
        if (inputFluid.isEmpty()) return;

        LiquefactionRecipe recipe = findRecipe(inputFluid);
        if (recipe == null) return;

        topBE.tankInventory.drain(recipe.input().getAmount(), IFluidHandler.FluidAction.EXECUTE);
        tankInventory.fill(recipe.output().copy(), IFluidHandler.FluidAction.EXECUTE);

        level.playSound(null, getController(), SoundEvents.BREWING_STAND_BREW,
                SoundSource.BLOCKS, 0.5f, 1.0f);

        processingTime = -1;
        processingDuration = -1;
        progress = 0f;
        setChanged();
        sendData();
    }

    // ========== Goggle 信息 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        if (isController() && processingTime >= 0) {
            int pct = (Math.round(progress * 100) / 5) * 5;
            // 模式名从输入流体推导（LiquefactionRecipe 单一数据源，新增配方自动生效）
            LiquefierTankBlockEntity topBE = getTopBE();
            String mode = "液化";
            if (topBE != null) {
                FluidStack input = topBE.tankInventory.getFluid();
                LiquefactionRecipe recipe = findRecipe(input);
                if (recipe != null) {
                    mode = Component.translatable(input.getFluid().getFluidType().getDescriptionId(input))
                            .getString() + "液化";
                }
            }
            tooltip.add(Component.literal(SPACING + "模式: ")
                    .append(Component.literal(mode))
                    .withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal(SPACING + "进度: " + pct + "%")
                    .withStyle(ChatFormatting.GREEN));
        }
        return true;
    }

    // ========== NBT ==========

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        processingTime = tag.getInt("ProcessingTime");
        processingDuration = tag.getInt("ProcessingDuration");
        progress = tag.getFloat("Progress");
        isCoalGasMode = tag.getBoolean("CoalGasMode");
        isEthyleneMode = tag.getBoolean("EthyleneMode");
        isAirMode = tag.getBoolean("AirMode");
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("ProcessingTime", processingTime);
        tag.putInt("ProcessingDuration", processingDuration);
        tag.putFloat("Progress", progress);
        tag.putBoolean("CoalGasMode", isCoalGasMode);
        tag.putBoolean("EthyleneMode", isEthyleneMode);
        tag.putBoolean("AirMode", isAirMode);
    }
}
