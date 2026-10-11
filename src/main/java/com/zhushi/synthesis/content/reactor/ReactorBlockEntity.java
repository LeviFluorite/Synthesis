package com.zhushi.synthesis.content.reactor;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import com.zhushi.synthesis.SynthesisBlockEntities;
import com.zhushi.synthesis.SynthesisConfig;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.recipe.ReactorRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 反应器方块实体 — Create 动能方块（单方块，非多方块）。
 *
 * <p>自带 <b>2 个输入储罐 + 2 个产物储罐</b>（容量由配置决定）。输入罐按<b>流体种类</b>
 * 自动分罐并锁定（不需要玩家指定哪一罐放什么），因此配方匹配与投料顺序无关；
 * 这也是旧多方块方案（按下标 y-1/y-2 顺序匹配）最易踩坑的地方。
 *
 * <p>外部流体能力：只能把流体注入输入罐、只能从产物罐抽取（输入罐无法被管道抽走，
 * 避免自动化把反应物吸回）；玩家可用空桶手动排出输入罐。
 *
 * <p>条件：下方 1~3 格内的烈焰人燃烧室提供温度；转速提供压力等级（每档应力不同）。
 */
public class ReactorBlockEntity extends KineticBlockEntity implements IHaveGoggleInformation {

    // ========== 压力等级 ==========
    public enum PressureLevel {
        IDLE("idle", 0, ChatFormatting.GRAY),
        PRESSURIZED("pressurized", 4, ChatFormatting.YELLOW),
        HIGH_PRESSURE("high_pressure", 8, ChatFormatting.RED);

        public final String name;
        public final float stressImpact;
        public final ChatFormatting color;

        PressureLevel(String name, float stressImpact, ChatFormatting color) {
            this.name = name;
            this.stressImpact = stressImpact;
            this.color = color;
        }
    }

    // ========== 常量 ==========
    private static final int SYNC_RATE = 8;
    private static final float PRESSURIZED_THRESHOLD = 64;
    public static final int ITEM_INPUT_SLOT = 0;
    public static final int CATALYST_SLOT = 1;
    public static final int ITEM_OUTPUT_SLOT = 2;
    public static final int INPUT_TANKS = 2;
    public static final int OUTPUT_TANKS = 2;

    private static final String SPACING = "    ";

    // ========== 处理状态 ==========
    public float progress = 0f;
    public int processingTime = -1;
    public int processingDuration = -1;
    public BlazeBurnerBlock.HeatLevel highestHeatLevel = BlazeBurnerBlock.HeatLevel.NONE;

    @Nullable
    private ReactorRecipe currentRecipe = null;
    private int syncCooldown = 0;

    // ========== 储罐与物品 ==========
    private final SmartFluidTank[] inputTanks = new SmartFluidTank[INPUT_TANKS];
    private final SmartFluidTank[] outputTanks = new SmartFluidTank[OUTPUT_TANKS];
    protected IFluidHandler fluidCapability;

    public ItemStackHandler itemInventory;
    protected IItemHandler itemCapability;

    // ========== 构造 ==========

    public ReactorBlockEntity(BlockPos pos, BlockState state) {
        super(SynthesisBlockEntities.REACTOR.get(), pos, state);
        createTanks();
        itemInventory = createItemInventory();
        refreshCapabilities();
    }

    // ========== 能力注册 ==========

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.REACTOR.get(),
                (ReactorBlockEntity be, @Nullable Direction ctx) -> be.fluidCapability
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.REACTOR.get(),
                (ReactorBlockEntity be, @Nullable Direction ctx) -> be.getItemHandlerForSide(ctx)
        );
    }

    // ========== 储罐 ==========

    private void createTanks() {
        for (int i = 0; i < INPUT_TANKS; i++) {
            inputTanks[i] = new SmartFluidTank(SynthesisConfig.REACTOR_TANK_CAPACITY.get(), this::onFluidStackChanged);
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            outputTanks[i] = new SmartFluidTank(SynthesisConfig.REACTOR_TANK_CAPACITY.get(), this::onFluidStackChanged);
        }
    }

    private void onFluidStackChanged(FluidStack newStack) {
        setChanged();
        if (hasLevel() && !level.isClientSide) sendData();
    }

    private void refreshCapabilities() {
        this.fluidCapability = new ReactorFluidHandler();
        this.itemCapability = itemInventory;
    }

    /** 直接访问输入罐（内部逻辑/护目镜用） */
    public SmartFluidTank getInputTank(int index) {
        return index >= 0 && index < INPUT_TANKS ? inputTanks[index] : null;
    }

    /** 直接访问产物罐 */
    public SmartFluidTank getOutputTank(int index) {
        return index >= 0 && index < OUTPUT_TANKS ? outputTanks[index] : null;
    }

    // ========== 受限流体能力：注入输入罐 / 仅抽取产物罐 ==========

    private class ReactorFluidHandler implements IFluidHandler {

        @Override
        public int getTanks() {
            return INPUT_TANKS + OUTPUT_TANKS;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int tank) {
            return tank < INPUT_TANKS ? inputTanks[tank].getFluid() : outputTanks[tank - INPUT_TANKS].getFluid();
        }

        @Override
        public int getTankCapacity(int tank) {
            return tank < INPUT_TANKS ? inputTanks[tank].getCapacity() : outputTanks[tank - INPUT_TANKS].getCapacity();
        }

        @Override
        public boolean isFluidValid(int tank, @NotNull FluidStack stack) {
            return tank < INPUT_TANKS;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return 0;
            // 1) 已有同种流体的输入罐优先（自动分罐）
            for (SmartFluidTank tank : inputTanks) {
                FluidStack existing = tank.getFluid();
                if (!existing.isEmpty() && FluidStack.isSameFluid(existing, resource) && tank.getSpace() > 0) {
                    return tank.fill(resource, action);
                }
            }
            // 2) 否则占用第一个空罐
            for (SmartFluidTank tank : inputTanks) {
                if (tank.isEmpty()) {
                    return tank.fill(resource, action);
                }
            }
            return 0;
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return FluidStack.EMPTY;
            // 产物罐优先；输入罐也允许抽出（喂错流体时可用管道取回）
            for (SmartFluidTank tank : outputTanks) {
                FluidStack drained = tank.drain(resource, action);
                if (!drained.isEmpty()) return drained;
            }
            for (SmartFluidTank tank : inputTanks) {
                FluidStack drained = tank.drain(resource, action);
                if (!drained.isEmpty()) return drained;
            }
            return FluidStack.EMPTY;
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            for (SmartFluidTank tank : outputTanks) {
                FluidStack drained = tank.drain(maxDrain, action);
                if (!drained.isEmpty()) return drained;
            }
            for (SmartFluidTank tank : inputTanks) {
                FluidStack drained = tank.drain(maxDrain, action);
                if (!drained.isEmpty()) return drained;
            }
            return FluidStack.EMPTY;
        }
    }

    /** 预览第一个非空输入罐内容（空桶排出用） */
    public FluidStack peekInputFluid() {
        for (SmartFluidTank tank : inputTanks) {
            if (!tank.isEmpty()) return tank.getFluid();
        }
        return FluidStack.EMPTY;
    }

    /** 手动排出输入罐（空桶交互用，绕过能力限制） */
    @Nullable
    public FluidStack drainInputManually(int maxAmount) {
        for (SmartFluidTank tank : inputTanks) {
            if (!tank.isEmpty()) {
                return tank.drain(maxAmount, IFluidHandler.FluidAction.EXECUTE);
            }
        }
        return null;
    }

    /** 对方块交互（玩家倒桶/取液）使用的流体能力 */
    public IFluidHandler getFluidHandler() {
        return fluidCapability;
    }

    /** 物品库存（玩家手动放入/取出用） */
    public ItemStackHandler getItemInventory() {
        return itemInventory;
    }

    // ========== 物品库存 ==========

    private ItemStackHandler createItemInventory() {
        return new ItemStackHandler(3) {
            @Override
            protected void onContentsChanged(int slot) {
                setChanged();
                if (hasLevel() && !level.isClientSide) sendData();
            }

            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                if (slot == ITEM_INPUT_SLOT) return matchesAnyRecipeInput(stack);
                if (slot == CATALYST_SLOT) return matchesAnyRecipeCatalyst(stack);
                return true;
            }
        };
    }

    private boolean matchesAnyRecipeInput(ItemStack stack) {
        if (level == null) return true;
        for (RecipeHolder<ReactorRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.REACTOR_TYPE.get())) {
            ReactorRecipe recipe = holder.value();
            if (recipe.hasInputItem() && recipe.inputItemMatches(stack)) return true;
        }
        return false;
    }

    private boolean matchesAnyRecipeCatalyst(ItemStack stack) {
        if (level == null) return true;
        for (RecipeHolder<ReactorRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.REACTOR_TYPE.get())) {
            ReactorRecipe recipe = holder.value();
            if (recipe.hasCatalyst() && recipe.catalystMatches(stack)) return true;
        }
        return false;
    }

    @Nullable
    private IItemHandler getItemHandlerForSide(@Nullable Direction side) {
        if (side == Direction.UP) return new SidedItemHandler(itemInventory, true, false);
        if (side == Direction.DOWN) return new SidedItemHandler(itemInventory, false, true);
        return itemInventory;
    }

    private static class SidedItemHandler implements IItemHandler {
        private final ItemStackHandler parent;
        private final boolean canInsert;
        private final boolean canExtract;

        SidedItemHandler(ItemStackHandler parent, boolean canInsert, boolean canExtract) {
            this.parent = parent;
            this.canInsert = canInsert;
            this.canExtract = canExtract;
        }

        @Override public int getSlots() { return parent.getSlots(); }
        @Override public @NotNull ItemStack getStackInSlot(int slot) { return parent.getStackInSlot(slot); }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            if (!canInsert || (slot != ITEM_INPUT_SLOT && slot != CATALYST_SLOT)) return stack;
            return parent.insertItem(slot, stack, simulate);
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (!canExtract || slot != ITEM_OUTPUT_SLOT) return ItemStack.EMPTY;
            return parent.extractItem(slot, amount, simulate);
        }

        @Override public int getSlotLimit(int slot) { return parent.getSlotLimit(slot); }
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return parent.isItemValid(slot, stack); }
    }

    // ========== 压力与应力 ==========

    public PressureLevel getPressureLevel() {
        float speed = Math.abs(getSpeed());
        if (speed == 0) return PressureLevel.IDLE;
        if (speed <= PRESSURIZED_THRESHOLD) return PressureLevel.PRESSURIZED;
        return PressureLevel.HIGH_PRESSURE;
    }

    @Override
    public float calculateStressApplied() {
        return SynthesisConfig.REACTOR_STRESS.get().floatValue();
    }

    // ========== 刻处理 ==========

    @Override
    public void tick() {
        super.tick();
        if (!hasLevel()) return;

        updateRunningState();
        if (level.isClientSide) return;

        if (syncCooldown > 0) syncCooldown--;

        // 热源检测（每 20 tick，扫描下方 1~3 格）
        if (level.getGameTime() % 20 == 0) detectHeat();

        if (getSpeed() == 0) {
            if (processingTime > 0) resetProcessing();
            return;
        }

        if (processingTime < 0) tryStartProcessing();

        if (processingTime > 0 && currentRecipeValid()) {
            processingTime--;
            progress = 1f - (float) processingTime / processingDuration;
            if (processingTime <= 0) completeProcessing();
        } else if (processingTime >= 0 && !currentRecipeValid()) {
            resetProcessing();
        }

        if (syncCooldown == 0) {
            sendData();
            syncCooldown = SYNC_RATE;
        }
    }

    private void resetProcessing() {
        processingTime = -1;
        processingDuration = -1;
        progress = 0f;
        currentRecipe = null;
        setChanged();
    }

    private void updateRunningState() {
        boolean shouldRun = getSpeed() != 0;
        BlockState state = getBlockState();
        if (state.hasProperty(ReactorBlock.RUNNING) && state.getValue(ReactorBlock.RUNNING) != shouldRun) {
            level.setBlock(worldPosition, state.setValue(ReactorBlock.RUNNING, shouldRun), 3);
        }
    }

    private void detectHeat() {
        if (level == null) return;
        highestHeatLevel = BlazeBurnerBlock.HeatLevel.NONE;
        for (int offset = 1; offset <= 3; offset++) {
            BlockPos below = worldPosition.below(offset);
            BlazeBurnerBlock.HeatLevel heat = BasinBlockEntity.getHeatLevelOf(level.getBlockState(below));
            if (heat != null && heat.isAtLeast(highestHeatLevel)) highestHeatLevel = heat;
        }
    }

    // ========== 配方（数据包驱动） ==========

    @Nullable
    private ReactorRecipe findRecipe() {
        if (level == null) return null;
        ItemStack inputItem = itemInventory.getStackInSlot(ITEM_INPUT_SLOT);
        ItemStack catalyst = itemInventory.getStackInSlot(CATALYST_SLOT);
        for (RecipeHolder<ReactorRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.REACTOR_TYPE.get())) {
            ReactorRecipe recipe = holder.value();
            if (!inputItem.isEmpty()) {
                if (!recipe.hasInputItem() || !recipe.inputItemMatches(inputItem)) continue;
            } else if (recipe.hasInputItem()) {
                continue;
            }
            if (recipe.hasCatalyst()) {
                if (catalyst.isEmpty() || !recipe.catalystMatches(catalyst)) continue;
            }
            if (inputFluidsMatch(recipe)) return recipe;
        }
        return null;
    }

    /** 流体匹配：与罐位顺序无关，只要某个输入罐含有足量所需流体 */
    private boolean inputFluidsMatch(ReactorRecipe recipe) {
        List<FluidStack> required = recipe.inputFluids();
        if (required.size() > INPUT_TANKS) return false;
        boolean[] used = new boolean[INPUT_TANKS];
        for (FluidStack need : required) {
            boolean found = false;
            for (int i = 0; i < INPUT_TANKS; i++) {
                if (used[i]) continue;
                FluidStack inTank = inputTanks[i].getFluid();
                if (!inTank.isEmpty() && FluidStack.isSameFluid(inTank, need) && inTank.getAmount() >= need.getAmount()) {
                    used[i] = true;
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private boolean inputItemMatches(ReactorRecipe recipe) {
        if (recipe.hasInputItem()
                && !recipe.inputItemMatches(itemInventory.getStackInSlot(ITEM_INPUT_SLOT))) return false;
        if (recipe.hasCatalyst()
                && !recipe.catalystMatches(itemInventory.getStackInSlot(CATALYST_SLOT))) return false;
        return true;
    }

    private boolean canProcess(ReactorRecipe recipe) {
        if (getSpeed() == 0) return false;
        if (!recipe.heatMatches(highestHeatLevel)) return false;
        if (!recipe.pressureMatches(getPressureLevel())) return false;
        if (!inputItemMatches(recipe)) return false;
        return inputFluidsMatch(recipe) && hasOutputSpace(recipe);
    }

    private boolean currentRecipeValid() {
        return currentRecipe != null && canProcess(currentRecipe);
    }

    /** 产物罐必须为空或同种流体且有足够空间；物品输出槽同理 */
    private boolean hasOutputSpace(ReactorRecipe recipe) {
        if (!recipe.outputItem().isEmpty()) {
            ItemStack outSlot = itemInventory.getStackInSlot(ITEM_OUTPUT_SLOT);
            if (!outSlot.isEmpty() && (outSlot.getCount() + recipe.outputItem().getCount() > outSlot.getMaxStackSize()
                    || !outSlot.is(recipe.outputItem().getItem()))) return false;
        }

        List<FluidStack> outputs = recipe.outputFluids();
        if (outputs.size() > OUTPUT_TANKS) return false;
        for (int i = 0; i < outputs.size(); i++) {
            SmartFluidTank tank = outputTanks[i];
            FluidStack output = outputs.get(i);
            FluidStack existing = tank.getFluid();
            if (existing.isEmpty()) continue;
            if (!FluidStack.isSameFluid(existing, output)) return false;
            if (tank.getSpace() < output.getAmount()) return false;
        }
        return true;
    }

    private void tryStartProcessing() {
        ReactorRecipe recipe = findRecipe();
        if (recipe == null) return;
        if (!canProcess(recipe)) return;
        currentRecipe = recipe;

        PressureLevel pressure = getPressureLevel();
        int speedLevel = switch (pressure) {
            case HIGH_PRESSURE -> Math.max(2, Math.round(Math.abs(getSpeed()) / 8f));
            default -> Math.max(1, Math.round(Math.abs(getSpeed()) / 16f));
        };

        int duration = Math.max(2, recipe.processingTime() / speedLevel);
        // 搅拌子加速：催化剂槽里放着搅拌子时，反应时间减半
        if (itemInventory.getStackInSlot(CATALYST_SLOT).is(SynthesisItems.STIRRING_ROD.get())) {
            duration = Math.max(1, duration / 2);
        }
        processingTime = duration;
        processingDuration = duration;
        progress = 0f;
        setChanged();
        sendData();
    }

    private void completeProcessing() {
        if (level == null || level.isClientSide) return;
        ReactorRecipe recipe = currentRecipe;
        if (recipe == null) {
            resetProcessing();
            return;
        }

        // 消耗输入物品
        if (recipe.hasInputItem()) {
            itemInventory.extractItem(ITEM_INPUT_SLOT, recipe.inputItemCount(), false);
        }

        // 消耗催化剂耐久（不消耗物品本身；耐久耗尽则损坏）
        if (recipe.hasCatalyst() && recipe.catalystDamage() > 0) {
            ItemStack catalyst = itemInventory.getStackInSlot(CATALYST_SLOT);
            if (!catalyst.isEmpty() && catalyst.isDamageableItem()) {
                int next = catalyst.getDamageValue() + recipe.catalystDamage();
                if (next >= catalyst.getMaxDamage()) {
                    itemInventory.setStackInSlot(CATALYST_SLOT, ItemStack.EMPTY);
                    level.playSound(null, worldPosition, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 0.8f, 1.0f);
                } else {
                    catalyst.setDamageValue(next);
                    itemInventory.setStackInSlot(CATALYST_SLOT, catalyst);
                }
            }
        }

        // 消耗输入流体（按配方需求逐种扣除）
        for (FluidStack need : recipe.inputFluids()) {
            int remaining = need.getAmount();
            for (SmartFluidTank tank : inputTanks) {
                if (remaining <= 0) break;
                FluidStack inTank = tank.getFluid();
                if (!inTank.isEmpty() && FluidStack.isSameFluid(inTank, need)) {
                    FluidStack drained = tank.drain(Math.min(remaining, inTank.getAmount()),
                            IFluidHandler.FluidAction.EXECUTE);
                    remaining -= drained.getAmount();
                }
            }
        }

        // 物品产物
        if (!recipe.outputItem().isEmpty()) {
            itemInventory.insertItem(ITEM_OUTPUT_SLOT, recipe.outputItem().copy(), false);
        }

        // 流体产物
        List<FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size() && i < OUTPUT_TANKS; i++) {
            outputTanks[i].fill(outputs.get(i).copy(), IFluidHandler.FluidAction.EXECUTE);
        }

        level.playSound(null, worldPosition, SoundEvents.WIND_CHARGE_BURST.value(),
                SoundSource.BLOCKS, 0.3f, 1.0f + level.random.nextFloat() * 0.3f);

        resetProcessing();
        sendData();
    }

    // ========== 护目镜 ==========

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        PressureLevel pressure = getPressureLevel();
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.pressure",
                        Component.translatable("info.synthesis.reactor.pressure." + pressure.name)
                                .withStyle(pressure.color)).withStyle(ChatFormatting.GRAY)));

        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.heat",
                        Component.translatable(heatKey(highestHeatLevel)).withStyle(heatColor(highestHeatLevel)))
                        .withStyle(ChatFormatting.GRAY)));

        if (processingTime > 0 && currentRecipe != null) {
            int pct = (int) (progress * 100);
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.progress", pct)
                            .withStyle(ChatFormatting.YELLOW)));
        }

        // ===== 未处理诊断 =====
        if (processingTime < 0) {
            ReactorRecipe candidate = findRecipe();
            if (getSpeed() == 0) {
                tooltip.add(Component.translatable("info.synthesis.reactor.no_speed").withStyle(ChatFormatting.RED));
            } else if (candidate == null) {
                tooltip.add(Component.translatable("info.synthesis.reactor.no_recipe").withStyle(ChatFormatting.RED));
            } else if (!candidate.heatMatches(highestHeatLevel)) {
                tooltip.add(Component.translatable("info.synthesis.reactor.need_heat",
                        Component.translatable(heatKey(candidate.minHeat()))).withStyle(ChatFormatting.RED));
            } else if (!candidate.pressureMatches(getPressureLevel())) {
                tooltip.add(Component.translatable("info.synthesis.reactor.need_pressure",
                        Component.translatable("info.synthesis.reactor.pressure." + candidate.minPressure().name))
                        .withStyle(ChatFormatting.RED));
            } else if (!inputItemMatches(candidate)) {
                tooltip.add(Component.translatable("info.synthesis.reactor.need_item").withStyle(ChatFormatting.RED));
            } else if (!inputFluidsMatch(candidate)) {
                tooltip.add(Component.translatable("info.synthesis.reactor.need_fluid").withStyle(ChatFormatting.RED));
            } else if (!hasOutputSpace(candidate)) {
                tooltip.add(Component.translatable("info.synthesis.reactor.no_space").withStyle(ChatFormatting.RED));
            }
        }

        // ===== 内容物 =====
        for (int i = 0; i < INPUT_TANKS; i++) {
            addTankLine(tooltip, Component.translatable("info.synthesis.reactor.input_tank", i + 1).getString(), inputTanks[i]);
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            addTankLine(tooltip, Component.translatable("info.synthesis.reactor.output_tank", i + 1).getString(), outputTanks[i]);
        }

        ItemStack inputItem = itemInventory.getStackInSlot(ITEM_INPUT_SLOT);
        if (!inputItem.isEmpty()) {
            tooltip.add(Component.literal(SPACING + "§7输入: ").append(inputItem.getHoverName().copy()
                    .withStyle(ChatFormatting.GRAY)).append(" x" + inputItem.getCount()));
        }
        ItemStack catalyst = itemInventory.getStackInSlot(CATALYST_SLOT);
        if (!catalyst.isEmpty()) {
            tooltip.add(Component.literal(SPACING + "§7催化剂: ").append(catalyst.getHoverName().copy()
                    .withStyle(ChatFormatting.GRAY)));
        }
        return true;
    }

    private void addTankLine(List<Component> tooltip, String label, SmartFluidTank tank) {
        FluidStack fluid = tank.getFluid();
        if (fluid.isEmpty()) {
            tooltip.add(Component.literal(SPACING + label + ": ")
                    .append(Component.translatable("info.synthesis.reactor.empty").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(" / " + tank.getCapacity() + "mB").withStyle(ChatFormatting.DARK_GRAY)));
        } else {
            tooltip.add(Component.literal(SPACING + label + ": ")
                    .append(Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid))
                            .withStyle(ChatFormatting.AQUA))
                    .append(Component.literal(" " + fluid.getAmount() + "mB").withStyle(ChatFormatting.GRAY)));
        }
    }

    private static String heatKey(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> "info.synthesis.reactor.heat.kindled";
            case SEETHING -> "info.synthesis.reactor.heat.seething";
            default -> "info.synthesis.reactor.heat.none";
        };
    }

    private static ChatFormatting heatColor(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> ChatFormatting.GOLD;
            case SEETHING -> ChatFormatting.RED;
            default -> ChatFormatting.GRAY;
        };
    }

    // ========== NBT ==========

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("ProcessingTime", processingTime);
        tag.putInt("ProcessingDuration", processingDuration);
        tag.putFloat("Progress", progress);
        tag.put("ItemInventory", itemInventory.serializeNBT(registries));
        tag.putInt("HeatLevel", highestHeatLevel.ordinal());
        for (int i = 0; i < INPUT_TANKS; i++) {
            tag.put("InputTank" + i, inputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            tag.put("OutputTank" + i, outputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        processingTime = tag.getInt("ProcessingTime");
        processingDuration = tag.getInt("ProcessingDuration");
        progress = tag.getFloat("Progress");
        if (tag.contains("ItemInventory")) {
            itemInventory.deserializeNBT(registries, tag.getCompound("ItemInventory"));
        }
        if (tag.contains("HeatLevel")) {
            highestHeatLevel = BlazeBurnerBlock.HeatLevel.values()[tag.getInt("HeatLevel")];
        }
        createTanks();
        for (int i = 0; i < INPUT_TANKS; i++) {
            if (tag.contains("InputTank" + i)) {
                inputTanks[i].readFromNBT(registries, tag.getCompound("InputTank" + i));
            }
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            if (tag.contains("OutputTank" + i)) {
                outputTanks[i].readFromNBT(registries, tag.getCompound("OutputTank" + i));
            }
        }
        refreshCapabilities();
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
}
