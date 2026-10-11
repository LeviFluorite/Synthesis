package com.zhushi.synthesis.content.distillation;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.common.SynthesisTankBlockEntity;
import com.zhushi.synthesis.recipe.DistillationRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;

/**
 * 分馏塔方块实体 — 加热分馏多层输出。
 */
public class DistillationTankBlockEntity extends SynthesisTankBlockEntity {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String LOG_PREFIX = "[分馏塔] ";

    // ========== 物品存储（仅控制器有效）==========
    public ItemStackHandler itemInventory;
    protected IItemHandler itemCapability;

    // ========== 处理状态 ==========
    public float progress = 0f;
    public int processingTime = -1;
    public BlazeBurnerBlock.HeatLevel highestHeatLevel = BlazeBurnerBlock.HeatLevel.NONE;

    /** 当前配方（快照） */
    @Nullable
    private DistillationRecipe currentRecipe = null;

    // ========== 构造 ==========

    public DistillationTankBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.DISTILLATION_TANK.get(), pos, state);
        itemInventory = createItemInventory();
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.DISTILLATION_TANK.get(),
                (DistillationTankBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.DISTILLATION_TANK.get(),
                (DistillationTankBlockEntity be, @Nullable Direction ctx) -> be.itemCapability
        );
    }

    // ========== 库存创建 ==========

    private ItemStackHandler createItemInventory() {
        return new ItemStackHandler(2) {
            @Override
            protected void onContentsChanged(int slot) {
                setChanged();
                if (!level.isClientSide) sendData();
            }

            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                // 不限制物品种类 — 处理逻辑由 findRecipe() 按配方判断，无配方的物品只是不处理
                return true;
            }
        };
    }

    // ========== 抽象方法实现 ==========

    @Override
    protected Block getTankBlock() {
        return SynthesisBlocks.DISTILLATION_TANK.get();
    }

    @Override
    protected void tickProcessing() {
        if (level == null) return;

        // 热源检测
        detectHeat();

        if (processingTime < 0) {
            tryStartProcessing();
        }

        if (processingTime > 0 && currentRecipeValid()) {
            processingTime--;
            progress = 1f - (float) processingTime / currentDuration();
            if (processingTime <= 0) {
                completeProcessing();
            }
        } else if (processingTime >= 0 && !currentRecipeValid()) {
            LOGGER.warn(LOG_PREFIX + "处理中断！配方条件不再满足");
            processingTime = -1;
            progress = 0f;
            currentRecipe = null;
        }
    }

    // ========== 热源检测 ==========

    private void detectHeat() {
        if (level == null) return;
        highestHeatLevel = BlazeBurnerBlock.HeatLevel.NONE;

        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                BlockPos below = getController().offset(x, -1, z);
                BlockState belowState = level.getBlockState(below);
                BlazeBurnerBlock.HeatLevel heat = BasinBlockEntity.getHeatLevelOf(belowState);
                if (heat != null && heat.isAtLeast(highestHeatLevel)) {
                    highestHeatLevel = heat;
                }
            }
        }
    }

    // ========== 配方查找（数据包驱动，RecipeManager 统一查询） ==========

    @Nullable
    private DistillationRecipe findRecipe() {
        if (level == null) return null;
        FluidStack fluid = tankInventory.getFluid();
        ItemStack inputItem = isController() ? itemInventory.getStackInSlot(0) : ItemStack.EMPTY;
        for (RecipeHolder<DistillationRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.DISTILLATION_TYPE.get())) {
            DistillationRecipe recipe = holder.value();
            if (recipe.input() instanceof DistillationRecipe.FluidInput fi) {
                if (fi.test(fluid)) return recipe;
            } else if (recipe.input() instanceof DistillationRecipe.ItemInput ii) {
                if (ii.test(inputItem)) return recipe;
            }
        }
        return null;
    }

    // ========== 处理控制 ==========

    private void tryStartProcessing() {
        if (!canProcess()) return;
        DistillationRecipe recipe = findRecipe();
        if (recipe == null) return;
        currentRecipe = recipe;
        processingTime = recipe.processingTime();
        progress = 0f;
        LOGGER.info(LOG_PREFIX + "开始处理！耗时 {} tick, 位置: {}", processingTime, worldPosition.toShortString());
    }

    private boolean canProcess() {
        DistillationRecipe recipe = findRecipe();
        if (recipe == null) return false;
        if (!recipe.heatMatches(highestHeatLevel)) return false;

        if (recipe.input() instanceof DistillationRecipe.FluidInput fi) {
            if (!fi.test(tankInventory.getFluid())) return false;
        } else if (recipe.input() instanceof DistillationRecipe.ItemInput ii) {
            if (level == null || level.isClientSide) return false;
            if (!ii.test(itemInventory.getStackInSlot(0))) return false;
        }
        return checkOutputSpace(recipe);
    }

    private boolean currentRecipeValid() {
        if (currentRecipe == null) return false;
        if (!currentRecipe.heatMatches(highestHeatLevel)) return false;

        if (currentRecipe.input() instanceof DistillationRecipe.FluidInput fi) {
            if (!fi.test(tankInventory.getFluid())) return false;
        } else if (currentRecipe.input() instanceof DistillationRecipe.ItemInput ii) {
            if (!ii.test(itemInventory.getStackInSlot(0))) return false;
        }
        return checkOutputSpace(currentRecipe);
    }

    private int currentDuration() {
        return currentRecipe != null ? currentRecipe.processingTime() : 100;
    }

    // ========== 输出空间检查 ==========

    private boolean checkOutputSpace(DistillationRecipe recipe) {
        if (level == null) return false;
        BlockPos ctrlPos = getController();

        if (!recipe.top().isEmpty()) {
            if (recipe.top().isItem()) {
                ItemStack outSlot = itemInventory.getStackInSlot(1);
                if (!outSlot.isEmpty() && (outSlot.getCount() + recipe.top().amount() > outSlot.getMaxStackSize()
                        || !outSlot.is(recipe.top().asItem().getDefaultInstance().getItem()))) return false;
            } else {
                if (!hasFluidSpaceFor(ctrlPos.above(3), recipe.top().asFluid(), recipe.top().amount())) return false;
            }
        }
        if (!recipe.middle().isEmpty()) {
            if (recipe.middle().isItem()) {
                ItemStack outSlot = itemInventory.getStackInSlot(1);
                if (!outSlot.isEmpty() && (outSlot.getCount() + recipe.middle().amount() > outSlot.getMaxStackSize()
                        || !outSlot.is(recipe.middle().asItem().getDefaultInstance().getItem()))) return false;
            } else {
                if (!hasFluidSpaceFor(ctrlPos.above(2), recipe.middle().asFluid(), recipe.middle().amount())) return false;
            }
        }
        if (!recipe.bottom().isEmpty()) {
            if (recipe.bottom().isItem()) {
                ItemStack outSlot = itemInventory.getStackInSlot(1);
                if (!outSlot.isEmpty() && (outSlot.getCount() + recipe.bottom().amount() > outSlot.getMaxStackSize()
                        || !outSlot.is(recipe.bottom().asItem().getDefaultInstance().getItem()))) return false;
            } else {
                if (!hasFluidSpaceFor(ctrlPos.above(1), recipe.bottom().asFluid(), recipe.bottom().amount())) return false;
            }
        }
        return true;
    }

    private boolean hasFluidSpaceFor(BlockPos pos, net.minecraft.world.level.material.Fluid fluid, int amount) {
        if (fluid == null || amount <= 0) return true;
        BlockPos ctrlPos = getController();
        int layerY = pos.getY() - ctrlPos.getY();
        int gridSize = width * width;
        int perBlock = amount / gridSize;
        int remainder = amount % gridSize;
        int gridIndex = 0;

        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                BlockPos layerPos = ctrlPos.offset(x, layerY, z);
                BlockEntity be = level != null ? level.getBlockEntity(layerPos) : null;
                if (be instanceof DistillationTankBlockEntity tankBE && tankBE.getController().equals(getController())) {
                    // 每格需要 perBlock，最后一格补余数 — 与 fillOutput 分配逻辑保持一致
                    int needed = perBlock + (gridIndex == gridSize - 1 ? remainder : 0);
                    if (tankBE.tankInventory.getSpace() < needed) return false;
                }
                gridIndex++;
            }
        }
        return true;
    }

    // ========== 完成处理 ==========

    private void completeProcessing() {
        if (level == null || level.isClientSide) return;
        DistillationRecipe recipe = currentRecipe;
        if (recipe == null) return;

        LOGGER.info(LOG_PREFIX + "处理完成 @ {}", worldPosition.toShortString());

        if (recipe.input() instanceof DistillationRecipe.FluidInput fi) {
            tankInventory.drain(fi.amount(), IFluidHandler.FluidAction.EXECUTE);
        } else if (recipe.input() instanceof DistillationRecipe.ItemInput ii) {
            itemInventory.extractItem(0, ii.count(), false);
        }

        BlockPos ctrlPos = getController();
        fillOutput(recipe.top(), ctrlPos.above(3));
        fillOutput(recipe.middle(), ctrlPos.above(2));
        fillOutput(recipe.bottom(), ctrlPos.above(1));

        level.playSound(null, ctrlPos, SoundEvents.BREWING_STAND_BREW,
                SoundSource.BLOCKS, 0.5f, 1.0f);

        processingTime = -1;
        progress = 0f;
        currentRecipe = null;
        setChanged();
        sendData();
    }

    private void fillOutput(DistillationRecipe.Fraction fraction, BlockPos pos) {
        if (fraction == null || fraction.isEmpty()) return;
        if (fraction.isItem()) {
            ItemStack stack = fraction.toItemStack();
            ItemStack remaining = itemInventory.insertItem(1, stack, false);
            if (!remaining.isEmpty()) {
                LOGGER.warn(LOG_PREFIX + "物品输出槽已满，丢失 {}x {}", remaining.getCount(),
                        remaining.getHoverName().getString());
            }
        } else {
            FluidStack fullStack = fraction.toFluidStack();
            int totalAmount = fullStack.getAmount();
            int gridSize = width * width;
            int perBlock = totalAmount / gridSize;
            int remainder = totalAmount % gridSize;   // 余数补到最后一格，保证输出总量精确
            BlockPos ctrlPos = getController();
            int layerY = pos.getY() - ctrlPos.getY();
            int gridIndex = 0;

            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    BlockPos layerPos = ctrlPos.offset(x, layerY, z);
                    BlockEntity be = level.getBlockEntity(layerPos);
                    if (be instanceof DistillationTankBlockEntity tankBE && tankBE.getController().equals(getController())) {
                        int amount = perBlock + (gridIndex == gridSize - 1 ? remainder : 0);
                        if (amount > 0) {
                            FluidStack blockStack = fullStack.copy();
                            blockStack.setAmount(amount);
                            tankBE.tankInventory.fill(blockStack, IFluidHandler.FluidAction.EXECUTE);
                        }
                    }
                    gridIndex++;
                }
            }
        }
    }

    // ========== 能力刷新（扩展物品能力） ==========

    @Override
    public void refreshCapability() {
        super.refreshCapability();
        this.itemCapability = isController() ? itemInventory : null;
    }

    // ========== Goggle 信息 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        if (isController()) {
            ItemStack inputItem = itemInventory.getStackInSlot(0);
            if (!inputItem.isEmpty()) {
                tooltip.add(Component.literal(SPACING + "输入: ")
                        .append(inputItem.getHoverName())
                        .append(" x" + inputItem.getCount())
                        .withStyle(ChatFormatting.GRAY));
            }
            ItemStack outputItem = itemInventory.getStackInSlot(1);
            if (!outputItem.isEmpty()) {
                tooltip.add(Component.literal(SPACING + "产出: ")
                        .append(outputItem.getHoverName())
                        .append(" x" + outputItem.getCount())
                        .withStyle(ChatFormatting.GRAY));
            }
            if (processingTime >= 0) {
                int pct = (Math.round(progress * 100) / 5) * 5;
                tooltip.add(Component.literal(SPACING + "进度: " + pct + "%")
                        .withStyle(ChatFormatting.GREEN));
            }
            if (highestHeatLevel != BlazeBurnerBlock.HeatLevel.NONE) {
                String heatChinese = switch (highestHeatLevel) {
                    case SMOULDERING -> "不加热";
                    case KINDLED -> "普通加热";
                    case SEETHING -> "超级加热";
                    default -> highestHeatLevel.name();
                };
                tooltip.add(Component.literal(SPACING + "热源: ")
                        .append(Component.literal(heatChinese))
                        .withStyle(ChatFormatting.GOLD));
            } else {
                tooltip.add(Component.literal(SPACING + "无热源").withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        return true;
    }

    // ========== NBT（扩展物品存储） ==========

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        itemInventory = createItemInventory();
        if (tag.contains("ItemContent")) {
            itemInventory.deserializeNBT(registries, tag.getCompound("ItemContent"));
        }
        processingTime = tag.getInt("ProcessingTime");
        progress = tag.getFloat("Progress");
        refreshCapability();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("ItemContent", itemInventory.serializeNBT(registries));
        tag.putInt("ProcessingTime", processingTime);
        tag.putFloat("Progress", progress);
    }

    // ========== 宽度更新（重创建物品库存） ==========

    @Override
    public void setWidth(int width) {
        if (width == this.width) return;
        super.setWidth(width);
        ItemStack slot0 = itemInventory.getStackInSlot(0).copy();
        ItemStack slot1 = itemInventory.getStackInSlot(1).copy();
        itemInventory = createItemInventory();
        itemInventory.setStackInSlot(0, slot0);
        itemInventory.setStackInSlot(1, slot1);
        refreshCapability();
    }
}
