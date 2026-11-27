package com.zhushi.synthesis.content.reactor.industrial;

import com.simibubi.create.api.boiler.BoilerHeater;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.SynthesisConfig;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.content.reactor.PressureValveBlockEntity;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity;
import com.zhushi.synthesis.recipe.ReactorRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 工业反应釜数据 —— 挂在 <b>Create 流体储罐 controller</b> 的 {@link FluidTankBlockEntity} 上
 * （见 {@code mixin/FluidTankBlockEntityMixin}），储罐本身<b>一个方块都不替换</b>。
 *
 * <p>为什么这样做：Create 储罐结构只能存 1 种流体，而反应釜配方里 7 条需要 2 种输入流体。
 * 因此反应釜自带 <b>2 个输入罐 + 2 个产物罐</b>（容量 = min(上限, 每块容量 × 方块数)），
 * 通过包装储罐的 {@link IFluidHandler} 对外暴露：
 * <ul>
 *   <li>{@code getTanks()} = 2 输入 + 2 产物（<b>产物排在后面</b>，与实验室反应釜的 4 罐视图一致）</li>
 *   <li>{@code fill} 只进输入罐：同种流体优先，否则占第一个空罐（第 2 种流体自然进第 2 罐）</li>
 *   <li>{@code drain} 产物罐优先，输入罐兜底（喂错料时可用管道抽回）</li>
 * </ul>
 * 物品同理：3 槽（输入 / 催化剂 / 产物）由 {@code SynthesisMod#registerCapabilities} 注册到
 * {@code AllBlockEntityTypes.FLUID_TANK}，激活后任意一格储罐都能用漏斗 / 溜槽 / 机械臂进出。
 *
 * <p>配方逻辑（匹配 / 热 / 压力 / 处理时长 / 产物空间守卫）与实验室
 * {@link ReactorBlockEntity} 完全同构，只是把「结构尺寸」换成储罐 controller 的
 * {@code width × width × height}、把「结构速度」换成外挂加压阀（{@link PressureValveBlockEntity}）
 * 上报转速的绝对值最大者。
 *
 * <p>结构尺寸变化（拆/加储罐格）会在 tick 里自动对齐；反应数据只存在于 controller 上，
 * 部件 tick 不跑任何逻辑（Mixin 里已判 {@code isController()}）。
 */
public class ReactorData {

    // ========== 槽位 / 罐位常量（与实验室反应釜保持一致） ==========
    public static final int INPUT_TANKS = 2;
    public static final int OUTPUT_TANKS = 2;
    public static final int ITEM_INPUT_SLOT = 0;
    public static final int CATALYST_SLOT = 1;
    public static final int ITEM_OUTPUT_SLOT = 2;
    /** 工业结构尺寸上限：宽 1..3（Create 储罐本身最多 3 宽） / 高 1..8（企划 §5） */
    public static final int MAX_WIDTH = 3;
    public static final int MAX_HEIGHT = 8;

    private static final String SPACING = "    ";
    private static final int SYNC_RATE = 8;
    /** 热源 / 加压阀残表强制重扫间隔（tick），与实验室反应釜一致 */
    private static final int STRUCTURE_SCAN_INTERVAL = 20;
    /** 与实验室反应釜一致：≤64 RPM 为「加压」，>64 为「高压」 */
    private static final float PRESSURIZED_THRESHOLD = 64f;

    // ========== 宿主 ==========
    /** 宿主储罐 controller（构造 / NBT 反序列化时注入；不写进 NBT） */
    private final FluidTankBlockEntity owner;

    // ========== 状态 ==========
    private boolean active;
    private int width = 1;
    private int height = 1;
    /** 结构方块数 = width² × height（控制器字段；部件恒为 1） */
    private int blocks = 1;

    // ========== 存储 ==========
    private final FluidTank[] inputTanks = new FluidTank[INPUT_TANKS];
    private final FluidTank[] outputTanks = new FluidTank[OUTPUT_TANKS];
    private final ItemStackHandler itemHandler;
    /** 对外流体能力（2 输入 + 2 产物）；缓存一份，避免每次能力查询都 new */
    private final IFluidHandler fluidHandler = new ReactorFluidHandler();

    // ========== 处理状态 ==========
    private float progress;
    private int processingTime = -1;
    private int processingDuration = -1;
    @Nullable
    private ReactorRecipe currentRecipe;

    // ========== 热 / 速度（护目镜与配方判定） ==========
    private int activeHeat;
    private boolean passiveHeat;
    private BlazeBurnerBlock.HeatLevel highestHeatLevel = BlazeBurnerBlock.HeatLevel.NONE;

    /** 加压阀转速表：key = 阀坐标，value = 转速（保留符号，0 也照常入库） */
    private final Map<BlockPos, Float> valveSpeeds = new HashMap<>();
    private float structureSpeed;
    private boolean structureSpeedDirty = true;
    /** 结构是否挂着至少一个加压阀（随同步包下发，护目镜客户端判断用） */
    private boolean hasValve;

    private int syncCooldown;

    // ========== 构造 ==========

    public ReactorData(FluidTankBlockEntity owner) {
        this.owner = owner;
        createTanks();
        this.itemHandler = createItemHandler();
    }

    // ========== 激活 / 尺寸 ==========

    public boolean isActive() {
        return active;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getBlocks() {
        return blocks;
    }

    /**
     * 激活为工业反应釜：只改反应数据，<b>不碰任何方块</b>（方块替换在控制器物品里已经被删掉）。
     *
     * @param newWidth  储罐 controller 宽（1..3）
     * @param newHeight 储罐 controller 高（1..8）
     */
    public void activate(int newWidth, int newHeight) {
        this.width = Math.max(1, Math.min(MAX_WIDTH, newWidth));
        this.height = Math.max(1, Math.min(MAX_HEIGHT, newHeight));
        this.blocks = this.width * this.width * this.height;
        this.active = true;
        this.processingTime = -1;
        this.processingDuration = -1;
        this.progress = 0f;
        this.currentRecipe = null;
        this.structureSpeedDirty = true;
        applyCapacity();
        // 激活瞬间就扫一次底面热源：否则要等 STRUCTURE_SCAN_INTERVAL（20 tick）才更新，
        // 玩家会看到「护目镜热量 20 tick 后才出现」的怪异延迟
        Level level = owner.getLevel();
        if (level != null && !level.isClientSide) {
            detectHeat(level);
        }
    }

    /**
     * 结构尺寸对齐：储罐被拆/扩之后 controller 的宽高会变，容量与底部加热面积随之变化。
     * 在 tick 里调用（只在 controller 上）。
     */
    private void syncStructure(FluidTankBlockEntity tank) {
        int newWidth = Math.max(1, tank.getWidth());
        int newHeight = Math.max(1, tank.getHeight());
        if (newWidth == width && newHeight == height) return;
        this.width = newWidth;
        this.height = newHeight;
        this.blocks = newWidth * newWidth * newHeight;
        this.structureSpeedDirty = true;
        applyCapacity();
        markDirty();
    }

    // ========== 容量 ==========

    /** 单罐容量 = min(上限, 每块容量 × 方块数)（默认 4000 / 64000 mB，与实验室一致）。 */
    public int tankCapacity() {
        return tankCapacityForBlocks(blocks);
    }

    private static int tankCapacityForBlocks(int blocks) {
        int perBlock = SynthesisConfig.REACTOR_TANK_CAPACITY_PER_BLOCK.get();
        int max = SynthesisConfig.REACTOR_TANK_CAPACITY_MAX.get();
        return Math.min(max, perBlock * Math.max(1, blocks));
    }

    private void createTanks() {
        int capacity = tankCapacityForBlocks(Math.max(1, blocks));
        for (int i = 0; i < INPUT_TANKS; i++) {
            inputTanks[i] = new FluidTank(capacity);
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            outputTanks[i] = new FluidTank(capacity);
        }
    }

    /** 按当前方块数重设 4 个罐的容量；缩结构时超出新容量的流体按 Create 储罐语义截断。 */
    private void applyCapacity() {
        int capacity = tankCapacityForBlocks(blocks);
        for (FluidTank tank : inputTanks) resizeTank(tank, capacity);
        for (FluidTank tank : outputTanks) resizeTank(tank, capacity);
    }

    private static void resizeTank(FluidTank tank, int capacity) {
        if (tank.getCapacity() == capacity) return;
        tank.setCapacity(capacity);
        FluidStack fluid = tank.getFluid();
        if (!fluid.isEmpty() && fluid.getAmount() > capacity) {
            tank.setFluid(fluid.copyWithAmount(capacity));
        }
    }

    // ========== 对外能力 ==========

    /** 流体能力（2 输入 + 2 产物）。激活后由 Mixin 包装进储罐的流体能力。 */
    public IFluidHandler getFluidHandler() {
        return fluidHandler;
    }

    /** 物品能力（3 槽：输入 / 催化剂 / 产物）。激活后由能力注册暴露给漏斗 / 溜槽 / 机械臂。 */
    public IItemHandler getItemHandler() {
        return itemHandler;
    }

    private ItemStackHandler createItemHandler() {
        return new ItemStackHandler(3) {
            @Override
            protected void onContentsChanged(int slot) {
                markDirty();
            }

            @Override
            public boolean isItemValid(int slot, @NotNull ItemStack stack) {
                if (slot == ITEM_INPUT_SLOT) return matchesAnyRecipeInput(stack);
                if (slot == CATALYST_SLOT) return matchesAnyRecipeCatalyst(stack);
                // 产物槽只出不进（避免漏斗把产物槽塞满后卡住生产）
                return false;
            }
        };
    }

    private boolean matchesAnyRecipeInput(ItemStack stack) {
        Level level = owner.getLevel();
        if (level == null) return true;
        for (RecipeHolder<ReactorRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.REACTOR_TYPE.get())) {
            ReactorRecipe recipe = holder.value();
            if (recipe.hasInputItem() && recipe.inputItemMatches(stack)) return true;
        }
        return false;
    }

    private boolean matchesAnyRecipeCatalyst(ItemStack stack) {
        Level level = owner.getLevel();
        if (level == null) return true;
        for (RecipeHolder<ReactorRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.REACTOR_TYPE.get())) {
            ReactorRecipe recipe = holder.value();
            if (recipe.hasCatalyst() && recipe.catalystMatches(stack)) return true;
        }
        return false;
    }

    // ========== 加压阀上报（结构速度唯一来源） ==========

    /**
     * 加压阀上报转速。0 也照常入库（含义是「阀还在、只是没转」），阀被拆走时走
     * {@link #removeValveSpeed(BlockPos)}。
     */
    public void reportValveSpeed(BlockPos valvePos, float speed) {
        Float previous = valveSpeeds.put(valvePos.immutable(), speed);
        if (previous != null && previous.floatValue() == speed) return;
        structureSpeedDirty = true;
        markDirty();
        updateHasValve(!valveSpeeds.isEmpty());
    }

    public void removeValveSpeed(BlockPos valvePos) {
        if (valveSpeeds.remove(valvePos.immutable()) == null) return;
        structureSpeedDirty = true;
        markDirty();
        updateHasValve(!valveSpeeds.isEmpty());
    }

    private void updateHasValve(boolean newValue) {
        if (hasValve == newValue) return;
        hasValve = newValue;
        markDirty();
        sendData();
    }

    /** 结构速度 = 所有阀转速里绝对值最大者（保留符号）；没有阀 = 0。 */
    public float getStructureSpeed() {
        if (structureSpeedDirty) recalcStructureSpeed();
        return structureSpeed;
    }

    private void recalcStructureSpeed() {
        structureSpeedDirty = false;
        float best = 0f;
        for (float speed : valveSpeeds.values()) {
            if (Math.abs(speed) > Math.abs(best)) best = speed;
        }
        structureSpeed = best;
    }

    public ReactorBlockEntity.PressureLevel getPressureLevel() {
        float speed = Math.abs(getStructureSpeed());
        if (speed == 0) return ReactorBlockEntity.PressureLevel.IDLE;
        if (speed <= PRESSURIZED_THRESHOLD) return ReactorBlockEntity.PressureLevel.PRESSURIZED;
        return ReactorBlockEntity.PressureLevel.HIGH_PRESSURE;
    }

    public boolean hasValve() {
        return hasValve;
    }

    /**
     * 清理残表：阀所在 chunk 已加载但已经不贴着本储罐 controller 时删掉记录
     * （chunk 卸载 / 结构重成形留下的残记录会让结构速度长期偏高）。
     */
    private void pruneValveSpeeds(Level level) {
        if (valveSpeeds.isEmpty()) {
            updateHasValve(false);
            return;
        }
        boolean changed = false;
        Iterator<Map.Entry<BlockPos, Float>> iterator = valveSpeeds.entrySet().iterator();
        while (iterator.hasNext()) {
            BlockPos valvePos = iterator.next().getKey();
            if (!level.isLoaded(valvePos)) continue;
            if (level.getBlockEntity(valvePos) instanceof PressureValveBlockEntity valve
                    && valve.isAttachedTo(owner)) {
                continue;
            }
            iterator.remove();
            changed = true;
        }
        if (changed) {
            structureSpeedDirty = true;
            updateHasValve(!valveSpeeds.isEmpty());
        }
    }

    // ========== 热源检测 ==========

    /**
     * 底面 width×width 每一列向下取一格，用 Create 公开的 {@link BoilerHeater#findHeat} 查询：
     * &gt;0 主动热累加、==0 被动热、&lt;0 无热。映射到 {@link BlazeBurnerBlock.HeatLevel}
     * （与实验室反应釜完全一致，保证 9 条配方的 min_heat 判定不变）。
     */
    private void detectHeat(Level level) {
        int heat = 0;
        boolean passive = false;
        BlockPos base = owner.getBlockPos();
        for (int dx = 0; dx < Math.max(1, width); dx++) {
            for (int dz = 0; dz < Math.max(1, width); dz++) {
                BlockPos heaterPos = base.offset(dx, -1, dz);
                if (level.isOutsideBuildHeight(heaterPos)) continue;
                float value = BoilerHeater.findHeat(level, heaterPos, level.getBlockState(heaterPos));
                if (value == 0) {
                    passive = true;
                } else if (value > 0) {
                    heat = (int) (heat + value);
                }
            }
        }
        this.activeHeat = heat;
        this.passiveHeat = passive;
        this.highestHeatLevel = heatLevelFor(heat, passive);
    }

    /** 热值 → 现有配方的 HeatLevel 语义（与实验室反应釜一致）。 */
    private static BlazeBurnerBlock.HeatLevel heatLevelFor(int activeHeat, boolean passiveHeat) {
        if (activeHeat >= 2) return BlazeBurnerBlock.HeatLevel.SEETHING;
        if (activeHeat >= 1 || passiveHeat) return BlazeBurnerBlock.HeatLevel.KINDLED;
        return BlazeBurnerBlock.HeatLevel.NONE;
    }

    // ========== tick（只由储罐 controller 调用，且只在服务端跑逻辑） ==========

    public void tick(FluidTankBlockEntity tank) {
        Level level = owner.getLevel();
        if (level == null || level.isClientSide) return;
        if (!active) return;

        syncStructure(tank);

        if (level.getGameTime() % STRUCTURE_SCAN_INTERVAL == 0) {
            pruneValveSpeeds(level);
            detectHeat(level);
        }

        if (getStructureSpeed() == 0f) {
            if (processingTime > 0) resetProcessing();
            syncIfNeeded(tank);
            return;
        }

        if (processingTime < 0) tryStartProcessing(level);

        // 与实验室反应釜 s4b 语义一致：处理途中不做产物空间检查，进度照常走到 100%，
        // 由 completeProcessing() 在扣输入之前统一检查，放不下就停在 100% 等待。
        if (processingTime > 0) {
            if (!currentRecipeValid(level)) {
                resetProcessing();
            } else {
                processingTime--;
                progress = 1f - (float) processingTime / processingDuration;
            }
        }

        if (processingTime == 0) {
            progress = 1f;
            if (!currentRecipeValid(level)) {
                resetProcessing();
            } else {
                completeProcessing(level);
            }
        }

        syncIfNeeded(tank);
    }

    private void syncIfNeeded(FluidTankBlockEntity tank) {
        if (syncCooldown > 0) {
            syncCooldown--;
            return;
        }
        tank.sendData();
        syncCooldown = SYNC_RATE;
    }

    // ========== 配方匹配 / 处理 ==========

    @Nullable
    private ReactorRecipe findRecipe(Level level) {
        ItemStack inputItem = itemHandler.getStackInSlot(ITEM_INPUT_SLOT);
        ItemStack catalyst = itemHandler.getStackInSlot(CATALYST_SLOT);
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

    /** 流体匹配：与罐位顺序无关，只要某个输入罐含有足量所需流体。 */
    private boolean inputFluidsMatch(ReactorRecipe recipe) {
        List<FluidStack> required = recipe.inputFluids();
        if (required.size() > INPUT_TANKS) return false;
        boolean[] used = new boolean[INPUT_TANKS];
        for (FluidStack need : required) {
            boolean found = false;
            for (int i = 0; i < INPUT_TANKS; i++) {
                if (used[i]) continue;
                FluidStack inTank = inputTanks[i].getFluid();
                if (!inTank.isEmpty() && FluidStack.isSameFluid(inTank, need)
                        && inTank.getAmount() >= need.getAmount()) {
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
                && !recipe.inputItemMatches(itemHandler.getStackInSlot(ITEM_INPUT_SLOT))) return false;
        if (recipe.hasCatalyst()
                && !recipe.catalystMatches(itemHandler.getStackInSlot(CATALYST_SLOT))) return false;
        return true;
    }

    private boolean canProcess(ReactorRecipe recipe) {
        return canContinue(recipe) && hasOutputSpace(recipe);
    }

    /** 配方是否还能继续（不含产物空间）：速度 / 热 / 压力 / 输入物品 / 输入流体。 */
    private boolean canContinue(ReactorRecipe recipe) {
        if (getStructureSpeed() == 0f) return false;
        if (!recipe.heatMatches(highestHeatLevel)) return false;
        if (!recipe.pressureMatches(getPressureLevel())) return false;
        if (!inputItemMatches(recipe)) return false;
        return inputFluidsMatch(recipe);
    }

    private boolean currentRecipeValid(Level level) {
        return currentRecipe != null && canContinue(currentRecipe);
    }

    /** 所有产物是否都放得下（物品输出槽 + 每个产物罐），与 completeProcessing 的写入位置一一对应。 */
    private boolean hasOutputSpace(ReactorRecipe recipe) {
        if (!recipe.outputItem().isEmpty()) {
            ItemStack out = recipe.outputItem();
            ItemStack outSlot = itemHandler.getStackInSlot(ITEM_OUTPUT_SLOT);
            int existing = outSlot.isEmpty() ? 0 : outSlot.getCount();
            if (existing + out.getCount() > out.getMaxStackSize()) return false;
            if (existing > 0 && !outSlot.is(out.getItem())) return false;
        }

        List<FluidStack> outputs = recipe.outputFluids();
        if (outputs.size() > OUTPUT_TANKS) return false;
        for (int i = 0; i < outputs.size(); i++) {
            FluidTank tank = outputTanks[i];
            FluidStack output = outputs.get(i);
            FluidStack existing = tank.getFluid();
            if (!existing.isEmpty() && !FluidStack.isSameFluid(existing, output)) return false;
            if (tank.getSpace() < output.getAmount()) return false;
        }
        return true;
    }

    private void tryStartProcessing(Level level) {
        ReactorRecipe recipe = findRecipe(level);
        if (recipe == null) return;
        if (!canProcess(recipe)) return;
        currentRecipe = recipe;

        float speed = Math.abs(getStructureSpeed());
        ReactorBlockEntity.PressureLevel pressure = getPressureLevel();
        int speedLevel = switch (pressure) {
            case HIGH_PRESSURE -> Math.max(2, Math.round(speed / 8f));
            default -> Math.max(1, Math.round(speed / 16f));
        };

        int duration = Math.max(2, recipe.processingTime() / speedLevel);
        // 搅拌子加速：催化剂槽里放着搅拌子时，反应时间减半（与实验室一致）
        if (itemHandler.getStackInSlot(CATALYST_SLOT).is(SynthesisItems.STIRRING_ROD.get())) {
            duration = Math.max(1, duration / 2);
        }
        processingTime = duration;
        processingDuration = duration;
        progress = 0f;
        markDirty();
        sendData();
    }

    /**
     * 完成一批：先检查产物空间，放得下才扣输入、写产物；放不下就停在 100% 等待。
     */
    private void completeProcessing(Level level) {
        ReactorRecipe recipe = currentRecipe;
        if (recipe == null) {
            resetProcessing();
            return;
        }
        if (!hasOutputSpace(recipe)) {
            processingTime = 0;
            progress = 1f;
            markDirty();
            return;
        }

        // 消耗输入物品
        if (recipe.hasInputItem()) {
            itemHandler.extractItem(ITEM_INPUT_SLOT, recipe.inputItemCount(), false);
        }

        // 消耗催化剂耐久（物品本身不消耗；耐久耗尽则损坏）
        if (recipe.hasCatalyst() && recipe.catalystDamage() > 0) {
            ItemStack catalyst = itemHandler.getStackInSlot(CATALYST_SLOT);
            if (!catalyst.isEmpty() && catalyst.isDamageableItem()) {
                int next = catalyst.getDamageValue() + recipe.catalystDamage();
                if (next >= catalyst.getMaxDamage()) {
                    itemHandler.setStackInSlot(CATALYST_SLOT, ItemStack.EMPTY);
                    level.playSound(null, owner.getBlockPos(), SoundEvents.ITEM_BREAK,
                            SoundSource.BLOCKS, 0.8f, 1.0f);
                } else {
                    catalyst.setDamageValue(next);
                    itemHandler.setStackInSlot(CATALYST_SLOT, catalyst);
                }
            }
        }

        // 消耗输入流体（按配方需求逐种扣除）
        for (FluidStack need : recipe.inputFluids()) {
            int remaining = need.getAmount();
            for (FluidTank tank : inputTanks) {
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
            itemHandler.insertItem(ITEM_OUTPUT_SLOT, recipe.outputItem().copy(), false);
        }

        // 流体产物
        List<FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size() && i < OUTPUT_TANKS; i++) {
            outputTanks[i].fill(outputs.get(i).copy(), IFluidHandler.FluidAction.EXECUTE);
        }

        level.playSound(null, owner.getBlockPos(), SoundEvents.WIND_CHARGE_BURST.value(),
                SoundSource.BLOCKS, 0.3f, 1.0f + level.random.nextFloat() * 0.3f);

        resetProcessing();
        sendData();
    }

    private void resetProcessing() {
        processingTime = -1;
        processingDuration = -1;
        progress = 0f;
        currentRecipe = null;
        markDirty();
    }

    // ========== 护目镜 ==========

    /**
     * 护目镜追加信息（尺寸 / 每罐容量 / 热明细 / 结构速度 / 进度 / 未处理诊断）。
     * 在 Mixin 的 {@code addToGoggleTooltip} RETURN 处调用；流体内容由 Create 原有的
     * {@code containedFluidTooltip} 从包装后的能力里自动列出（4 个罐）。
     */
    public void addToGoggleTooltip(List<Component> tooltip) {
        if (!active) return;
        Level level = owner.getLevel();

        ReactorBlockEntity.PressureLevel pressure = getPressureLevel();
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.pressure",
                        Component.translatable("info.synthesis.reactor.pressure." + pressure.name)
                                .withStyle(pressure.color)).withStyle(ChatFormatting.GRAY)));

        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.heat",
                        Component.translatable(heatKey(highestHeatLevel)).withStyle(heatColor(highestHeatLevel)))
                        .withStyle(ChatFormatting.GRAY)));

        // 结构宽×宽×高（Create 储罐是正方截面方柱）
        int structureWidth = Math.max(1, width);
        int structureHeight = Math.max(1, height);
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.structure",
                                structureWidth, structureWidth, structureHeight, blocks)
                        .withStyle(ChatFormatting.GRAY)));

        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.tank_capacity", tankCapacity())
                        .withStyle(ChatFormatting.GRAY)));

        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.heat_detail",
                                Component.translatable(passiveHeat
                                        ? "info.synthesis.reactor.heat.passive_on"
                                        : "info.synthesis.reactor.heat.passive_off"),
                                activeHeat,
                                Component.translatable(heatKey(highestHeatLevel)).withStyle(heatColor(highestHeatLevel)))
                        .withStyle(ChatFormatting.GRAY)));

        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.structure_speed",
                                String.format(Locale.ROOT, "%.1f", getStructureSpeed()))
                        .withStyle(ChatFormatting.GRAY)));

        if (!hasValve) {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.no_valve")
                            .withStyle(ChatFormatting.RED)));
        }

        if (processingTime > 0 && currentRecipe != null) {
            int pct = (int) (progress * 100);
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.progress", pct)
                            .withStyle(ChatFormatting.YELLOW)));
        }

        // 进度停在 100% 等产物空间（completeProcessing 的空间守卫置 processingTime=0 / progress=1f）
        if (processingTime == 0 && progress >= 1f) {
            tooltip.add(Component.translatable("info.synthesis.reactor.no_space").withStyle(ChatFormatting.RED));
        }

        if (processingTime < 0 && level != null) {
            ReactorRecipe candidate = findRecipe(level);
            if (getStructureSpeed() == 0f) {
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

    public CompoundTag write(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", active);
        tag.putInt("Width", width);
        tag.putInt("Height", height);
        tag.putInt("Blocks", blocks);
        tag.putFloat("Progress", progress);
        tag.putInt("ProcessingTime", processingTime);
        tag.putInt("ProcessingDuration", processingDuration);
        tag.putInt("ActiveHeat", activeHeat);
        tag.putBoolean("PassiveHeat", passiveHeat);
        tag.putInt("HeatLevel", highestHeatLevel.ordinal());
        tag.putFloat("StructureSpeed", getStructureSpeed());
        tag.putBoolean("HasValve", hasValve);
        tag.put("ItemInventory", itemHandler.serializeNBT(registries));
        for (int i = 0; i < INPUT_TANKS; i++) {
            tag.put("InputTank" + i, inputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            tag.put("OutputTank" + i, outputTanks[i].writeToNBT(registries, new CompoundTag()));
        }
        return tag;
    }

    /** 反序列化（服务端读档 / 客户端同步都走这里）。{@code owner} 由 Mixin 提供。 */
    public static ReactorData read(HolderLookup.Provider registries, CompoundTag tag, FluidTankBlockEntity owner) {
        ReactorData data = new ReactorData(owner);
        data.active = tag.getBoolean("Active");
        data.width = Math.max(1, Math.min(MAX_WIDTH, tag.getInt("Width")));
        data.height = Math.max(1, Math.min(MAX_HEIGHT, tag.getInt("Height")));
        data.blocks = Math.max(1, tag.contains("Blocks")
                ? tag.getInt("Blocks") : data.width * data.width * data.height);
        // 容量按「方块数」重算（FluidTank#readFromNBT 不恢复容量），再读内容
        data.applyCapacity();
        data.progress = tag.getFloat("Progress");
        data.processingTime = tag.getInt("ProcessingTime");
        data.processingDuration = tag.getInt("ProcessingDuration");
        // currentRecipe 不写进 NBT：读档后正在处理的那一批会在下一次 tick 里作废重来
        if (data.processingTime > 0) data.processingTime = -1;
        data.activeHeat = tag.getInt("ActiveHeat");
        data.passiveHeat = tag.getBoolean("PassiveHeat");
        if (tag.contains("HeatLevel")) {
            int ordinal = tag.getInt("HeatLevel");
            BlazeBurnerBlock.HeatLevel[] values = BlazeBurnerBlock.HeatLevel.values();
            if (ordinal >= 0 && ordinal < values.length) data.highestHeatLevel = values[ordinal];
        }
        if (tag.contains("ItemInventory")) {
            data.itemHandler.deserializeNBT(registries, tag.getCompound("ItemInventory"));
        }
        for (int i = 0; i < INPUT_TANKS; i++) {
            if (tag.contains("InputTank" + i)) {
                data.inputTanks[i].readFromNBT(registries, tag.getCompound("InputTank" + i));
            }
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            if (tag.contains("OutputTank" + i)) {
                data.outputTanks[i].readFromNBT(registries, tag.getCompound("OutputTank" + i));
            }
        }
        if (tag.contains("StructureSpeed")) {
            data.structureSpeed = tag.getFloat("StructureSpeed");
            data.structureSpeedDirty = false;
        }
        data.hasValve = tag.getBoolean("HasValve");
        return data;
    }

    // ========== 内部工具 ==========

    private void markDirty() {
        if (owner != null) owner.setChanged();
    }

    private void sendData() {
        if (owner == null) return;
        Level level = owner.getLevel();
        if (level != null && !level.isClientSide) owner.sendData();
    }

    // ========== 流体能力：2 输入 + 2 产物 ==========

    /**
     * 包装后的储罐流体能力：{@code getTanks()} = 2 输入 + 2 产物；
     * {@code fill} 只进输入罐（同种优先、否则占第一个空罐）；{@code drain} 产物罐优先、输入罐兜底。
     *
     * <p>产物罐排在后面（下标 2/3），与实验室反应釜的 4 罐视图一致，管道从任意面接入即可：
     * 输入自动进输入罐，抽取时产物罐先被抽空。
     */
    private class ReactorFluidHandler implements IFluidHandler {

        @Override
        public int getTanks() {
            return INPUT_TANKS + OUTPUT_TANKS;
        }

        @Override
        public @NotNull FluidStack getFluidInTank(int tank) {
            if (tank < INPUT_TANKS) return inputTanks[tank].getFluid();
            int index = tank - INPUT_TANKS;
            return index >= 0 && index < OUTPUT_TANKS ? outputTanks[index].getFluid() : FluidStack.EMPTY;
        }

        @Override
        public int getTankCapacity(int tank) {
            if (tank < INPUT_TANKS) return inputTanks[tank].getCapacity();
            int index = tank - INPUT_TANKS;
            return index >= 0 && index < OUTPUT_TANKS ? outputTanks[index].getCapacity() : 0;
        }

        @Override
        public boolean isFluidValid(int tank, @NotNull FluidStack stack) {
            return tank < INPUT_TANKS;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return 0;
            // 1) 已有同种流体的输入罐优先
            for (FluidTank tank : inputTanks) {
                FluidStack existing = tank.getFluid();
                if (!existing.isEmpty() && FluidStack.isSameFluid(existing, resource) && tank.getSpace() > 0) {
                    return tank.fill(resource, action);
                }
            }
            // 2) 否则占用第一个空罐 —— 第 2 种流体自然进第 2 个输入罐
            for (FluidTank tank : inputTanks) {
                if (tank.isEmpty()) {
                    return tank.fill(resource, action);
                }
            }
            return 0;
        }

        @Override
        public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) return FluidStack.EMPTY;
            for (FluidTank tank : outputTanks) {
                FluidStack drained = tank.drain(resource, action);
                if (!drained.isEmpty()) return drained;
            }
            for (FluidTank tank : inputTanks) {
                FluidStack drained = tank.drain(resource, action);
                if (!drained.isEmpty()) return drained;
            }
            return FluidStack.EMPTY;
        }

        @Override
        public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
            for (FluidTank tank : outputTanks) {
                FluidStack drained = tank.drain(maxDrain, action);
                if (!drained.isEmpty()) return drained;
            }
            for (FluidTank tank : inputTanks) {
                FluidStack drained = tank.drain(maxDrain, action);
                if (!drained.isEmpty()) return drained;
            }
            return FluidStack.EMPTY;
        }
    }
}
