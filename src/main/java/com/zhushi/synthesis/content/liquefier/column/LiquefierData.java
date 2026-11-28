package com.zhushi.synthesis.content.liquefier.column;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.recipe.LiquefactionFractionRecipe;
import com.zhushi.synthesis.recipe.LiquefactionRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * 液化精馏柱数据 —— 挂在 <b>Create 流体储罐 controller</b> 的 {@link FluidTankBlockEntity} 上
 * （见 {@code mixin/FluidTankBlockEntityMixin}），储罐本身<b>一个方块都不替换</b>。
 *
 * <p>与工业反应釜（{@code ReactorData}）同一套挂载方式：控制器物品右键 Create 普通储罐 →
 * 在 controller 的 BE 上挂一份本数据。两种数据<b>互斥</b>（同一座储罐不能同时是反应釜和精馏柱）。
 *
 * <p><b>结构 = 宽 × 宽 × 高 的方柱（controller 是最小角，Create 储罐语义）</b>，
 * 每层（Y 高度）一个独立 {@link FluidTank}：
 * <ul>
 *   <li>顶层（layer = 高-1，Y 最高）= <b>进气罐</b>，气体从管道打进这一层；</li>
 *   <li>中间层 = 该层的冷凝液罐；</li>
 *   <li>底层（layer = 0，Y 最低）= 产物罐 / 最终储气罐。</li>
 * </ul>
 * 每层容量 = 现有液化器的单罐容量公式 {@code 8000 × 宽² mB}
 * （与 {@code SynthesisTankBlockEntity#getCapacityMultiplier()} 一致；Create 单块储罐也是 8000 mB/块，
 * 所以整柱总容量恰好等于原版同样大小的储罐）。
 *
 * <p><b>逐层向下冷凝（每 tick）</b>：从顶层往底层依次处理，
 * <ol>
 *   <li>顶层（进气罐）：只把气体按下一层的单 tick 预算往下放，<b>不冷凝</b>
 *       （见下方「单流体罐限制」）；</li>
 *   <li>取该层气体，匹配 {@code synthesis:liquefaction} 配方；</li>
 *   <li>匹配 → 本层每 tick 最多冷凝 {@code rate} mB 气体，按配方的 投入:产出 比例转成液体写入本层罐；</li>
 *   <li>剩余气体向下一层转移（受下一层剩余空间 / 流体种类限制）；</li>
 *   <li>不匹配 → 整层气体尽量向下一层转移；</li>
 *   <li>底层冷凝不完的气体留在底层罐（背压，等管道抽走 / 上层继续冷凝）。</li>
 * </ol>
 *
 * <p><b>rate 的换算</b>：设计文档写「rate = 结构倍率 M = 宽²×(高-1)」。这里把 M 保持成旧液化塔的语义
 * ——「每 tick 可推进的配方 tick 数」，于是每层每 tick 可冷凝的气体量
 * = {@code M × 配方进气量 / 配方处理时长}。最小塔 1×1×2（M=1）正好是 5 mB 气体/tick、
 * 0.5 mB 液体/tick，与改造前的液化塔完全一致。
 *
 * <p><b>单流体罐限制（重要）</b>：{@link FluidTank} 一个罐只能装一种流体，
 * 所以「某层既存冷凝液、又要让气体穿过」在物理上不可能。策略：
 * <ul>
 *   <li>顶层只进气不出液（企划的「顶层=进气罐」与「顶层冷凝写入本层罐」在单流体罐上互斥，
 *       取前者；否则顶层一出液，管道对顶层的进气就会被拒绝）；</li>
 *   <li>其余层只有把本层气体「冷凝量 + 剩余下移量」全部结算干净（层罐能被清空）时，
 *       才把冷凝液写进本层罐；下一层接不住（空间不够 / 已经是别的液体）时本 tick 不冷凝，只尽量下移。</li>
 * </ul>
 * 由此带来的已知体验：某一层开始出液后，该层罐变成液体罐，上层气体无法穿过它，
 * 整柱从这一层往上「憋压」，直到用管道把该层液体抽走（这正是「每层独立罐」的用法）。
 */
public class LiquefierData {

    // ========== 结构限制 ==========
    /** 宽上限：Create 储罐本身就是 3 宽（与工业反应釜一致） */
    public static final int MAX_WIDTH = 3;
    /** 高上限：与配置 distillationColumnHeight 的默认 8 层一致（企划 §结构限制） */
    public static final int MAX_HEIGHT = 8;
    /** 精馏柱最小高度：至少要有「进气层 + 冷凝层」两层 */
    public static final int MIN_HEIGHT = 2;

    /** 每层每格容量（mB）：与 {@code SynthesisTankBlockEntity.CAPACITY_PER_BLOCK} / Create 储罐每块容量一致 */
    public static final int CAPACITY_PER_BLOCK = 8000;

    private static final String SPACING = "    ";
    private static final int SYNC_RATE = 8;
    /** 单层单 tick 冷凝量上限（纯防御，正常配方远达不到） */
    private static final int MAX_GAS_PER_TICK = 1_000_000;

    // ========== 宿主 ==========
    /** 宿主储罐 controller（构造 / NBT 反序列化时注入；不写进 NBT） */
    private final FluidTankBlockEntity owner;

    // ========== 状态 ==========
    private boolean active;
    private int width = 1;
    private int height = MIN_HEIGHT;

    // ========== 每层存储 ==========
    /** 层罐，下标 0 = 底层（controller 所在 Y），下标 length-1 = 顶层（进气罐） */
    private FluidTank[] layerTanks = new FluidTank[0];
    /** 每层液体小数余量（按配方比例换算时产生的零头，避免 0.5 mB 被反复截断丢掉） */
    private double[] liquidCarry = new double[0];

    private int syncCooldown;

    // ========== 构造 ==========

    public LiquefierData(FluidTankBlockEntity owner) {
        this.owner = owner;
    }

    // ========== 查询 ==========

    public boolean isActive() {
        return active;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    /** 层数 = 结构高度（激活时确定） */
    public int getLayerCount() {
        return layerTanks.length;
    }

    /** 每层容量 = 8000 × 宽² mB（沿用现有液化器容量公式） */
    public int getLayerCapacity() {
        int w = Math.max(1, width);
        return CAPACITY_PER_BLOCK * w * w;
    }

    /**
     * 结构倍率 M = 宽² ×（高-1），与旧液化塔的
     * {@code LiquefierTankBlockEntity#getStructureSpeedMultiplier()} 完全一致：
     * 最小塔 1×1×2 = 1 倍，默认最大塔 3×3×8 = 63 倍。
     */
    public int getStructureMultiplier() {
        int w = Math.max(1, width);
        int h = Math.max(MIN_HEIGHT, height);
        return Math.max(1, w * w * (h - 1));
    }

    /** 按方块相对 controller 的 Y 偏移取该层罐；越界返回 null。 */
    @Nullable
    public FluidTank getLayerTank(int layer) {
        if (layer < 0 || layer >= layerTanks.length) return null;
        return layerTanks[layer];
    }

    // ========== 激活 / 结构对齐 ==========

    /**
     * 激活为液化精馏柱：只建层罐、不碰方块（方块替换在控制器物品里已经去掉）。
     *
     * @param newWidth  储罐 controller 宽（1..3）
     * @param newHeight 储罐 controller 高（2..8）
     */
    public void activate(int newWidth, int newHeight) {
        this.width = Math.max(1, Math.min(MAX_WIDTH, newWidth));
        this.height = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, newHeight));
        rebuildTanks();
        this.active = true;
        this.syncCooldown = 0;
    }

    /**
     * 结构尺寸对齐：储罐被拆 / 扩之后 controller 的宽高会变，层罐数量与容量随之重建。
     *
     * @return 尺寸是否发生变化（由 Mixin 决定要不要刷新整结构的层能力缓存）
     */
    public boolean syncStructure(FluidTankBlockEntity tank) {
        int newWidth = Math.max(1, Math.min(MAX_WIDTH, tank.getWidth()));
        int newHeight = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, tank.getHeight()));
        if (newWidth == width && newHeight == height && layerTanks.length == newHeight) return false;
        this.width = newWidth;
        this.height = newHeight;
        rebuildTanks();
        markDirty();
        return true;
    }

    /**
     * 按当前宽高重建层罐：重叠的层按原下标保留流体；缩结构时多出来的高层流体尽量并进新顶层，
     * 放不下的部分按 Create 储罐缩小截断的语义丢弃。
     */
    private void rebuildTanks() {
        int newCount = Math.max(MIN_HEIGHT, height);
        FluidTank[] oldTanks = layerTanks;
        double[] oldCarry = liquidCarry;

        int capacity = getLayerCapacity();
        layerTanks = new FluidTank[newCount];
        liquidCarry = new double[newCount];
        for (int i = 0; i < newCount; i++) {
            layerTanks[i] = new FluidTank(capacity);
        }

        for (int i = 0; i < oldTanks.length && i < newCount; i++) {
            FluidStack content = oldTanks[i].getFluid();
            if (!content.isEmpty()) {
                layerTanks[i].fill(content.copy(), IFluidHandler.FluidAction.EXECUTE);
            }
            if (i < oldCarry.length) {
                liquidCarry[i] = oldCarry[i];
            }
        }
        // 缩结构：被砍掉的高层流体尽量并进新的顶层（同一流体才装得下，否则丢弃）
        for (int i = newCount; i < oldTanks.length; i++) {
            FluidStack content = oldTanks[i].getFluid();
            if (content.isEmpty()) continue;
            layerTanks[newCount - 1].fill(content.copy(), IFluidHandler.FluidAction.EXECUTE);
        }
    }

    /**
     * 激活时把储罐原有流体迁进层罐：气体从顶层往下灌，液体从底层往上灌（容量总和与原储罐一致）。
     * Create 容量配置比 8000 mB/块 更大等极端情况装不下的部分退回 controller 原罐，避免凭空消失。
     */
    public void distributeInitialFluid(FluidStack fluid) {
        if (fluid.isEmpty() || layerTanks.length == 0) return;
        FluidStack remaining = fluid.copy();
        boolean gas = fluid.getFluid().getFluidType().getDensity() < 0;
        if (gas) {
            for (int i = layerTanks.length - 1; i >= 0 && !remaining.isEmpty(); i--) {
                remaining.shrink(layerTanks[i].fill(remaining.copy(), IFluidHandler.FluidAction.EXECUTE));
            }
        } else {
            for (int i = 0; i < layerTanks.length && !remaining.isEmpty(); i++) {
                remaining.shrink(layerTanks[i].fill(remaining.copy(), IFluidHandler.FluidAction.EXECUTE));
            }
        }
        if (!remaining.isEmpty()) {
            owner.getTankInventory().fill(remaining, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    // ========== tick（只由储罐 controller 调用，且只在服务端跑逻辑） ==========

    public void tick(FluidTankBlockEntity tank) {
        Level level = owner.getLevel();
        if (level == null || level.isClientSide) return;
        if (!active || layerTanks.length < MIN_HEIGHT) return;

        boolean changed = tickCondense(level);
        if (changed) {
            markDirty();
        }
        if (syncCooldown > 0) {
            syncCooldown--;
            return;
        }
        if (changed) {
            sendData();
            syncCooldown = SYNC_RATE;
        }
    }

    /**
     * 逐层向下冷凝：从顶层开始，每层本 tick 最多冷凝 {@code rate} mB 气体写入本层罐，
     * 剩余气体继续往下一层走（同一 tick 内可以连降多层——企划「从顶层开始」的循环语义）。
     *
     * <p>顶层是例外：企划把顶层定义为「进气罐」，同时又说「顶层冷凝写入本层罐」——
     * 单流体罐做不到两者兼得（顶层一开始出液，顶层的进气就会被拒绝）。这里取「顶层 = 进气罐」：
     * 顶层只把气体按下一层的单 tick 预算往下放（保证下一层能一次把它全部转成液体），自己不冷凝。
     *
     * @return 本 tick 是否有流体变化
     */
    private boolean tickCondense(Level level) {
        boolean changed = false;
        int top = layerTanks.length - 1;
        for (int layer = top; layer >= 0; layer--) {
            FluidTank tank = layerTanks[layer];
            if (tank.isEmpty()) continue;

            // 注意：FluidTank#getFluid 返回内部对象，drain 会改它，所以先 copy
            FluidStack gas = tank.getFluid().copy();
            LiquefactionRecipe recipe = findRecipe(level, gas);
            LiquefactionFractionRecipe fraction = findFractionRecipe(level, gas);

            if (layer == top) {
                // 顶层 = 进气罐：只进气、不冷凝。
                int budget;
                if (fraction != null) {
                    budget = Math.min(gas.getAmount(), gasQuotaPerTick(fraction));
                } else {
                    budget = recipe == null ? gas.getAmount()
                            : Math.min(gas.getAmount(), gasQuotaPerTick(recipe));
                }
                changed |= forwardDown(layer, budget);
                continue;
            }

            // 分层分离配方优先：只有配方列出的层冷凝，其它层气体穿过继续向下
            if (fraction != null) {
                changed |= condenseFraction(layer, gas, fraction);
                continue;
            }

            if (recipe == null) {
                // 不匹配：整层气体尽量向下一层转移
                changed |= forwardDown(layer, gas.getAmount());
                continue;
            }

            int convertGas = Math.min(gas.getAmount(), gasQuotaPerTick(recipe));
            if (convertGas <= 0) continue;
            int remainingGas = gas.getAmount() - convertGas;

            // 单流体罐限制：剩余气体必须先全部离开本层罐，冷凝液才能写进本层罐
            if (layer == 0) {
                if (remainingGas > 0) {
                    continue;
                }
            } else if (remainingGas > spaceForGas(layer - 1, gas)) {
                int movable = Math.min(gas.getAmount(), spaceForGas(layer - 1, gas));
                if (movable > 0) changed |= forwardDown(layer, movable);
                continue;
            }

            // 按配方 投入:产出 比例换算液体量，零头存进本层余量，避免 0.5 mB 被反复截断丢掉
            double exact = (double) convertGas * recipe.output().getAmount()
                    / Math.max(1, recipe.input().getAmount()) + liquidCarry[layer];
            int liquidAmount = (int) Math.floor(exact + 1e-6d);
            liquidCarry[layer] = Math.max(0d, Math.min(1d, exact - liquidAmount));

            FluidStack drained = tank.drain(gas.getAmount(), IFluidHandler.FluidAction.EXECUTE);
            if (drained.isEmpty()) continue;
            changed = true;

            if (liquidAmount > 0) {
                tank.fill(new FluidStack(recipe.output().getFluid(), liquidAmount),
                        IFluidHandler.FluidAction.EXECUTE);
            }
            if (remainingGas > 0 && layer > 0) {
                changed |= forwardGas(layer - 1, new FluidStack(drained.getFluid(), remainingGas)) > 0;
            }
        }
        return changed;
    }

    /**
     * 分层分离配方的单层冷凝：本层有产物时冷凝，产物写本层罐，未冷凝的气体继续向下。
     * 与单流体配方共用「气体/液体不能同罐」的约束；零头进本层 {@code liquidCarry}。
     */
    private boolean condenseFraction(int layer, FluidStack gas, LiquefactionFractionRecipe fraction) {
        if (!fraction.hasOutputAtLayer(layer)) {
            // 该层不是冷凝层：气体穿过
            return forwardDown(layer, gas.getAmount());
        }
        int convertGas = Math.min(gas.getAmount(), gasQuotaPerTick(fraction));
        if (convertGas <= 0) return false;
        int remainingGas = gas.getAmount() - convertGas;

        if (layer == 0) {
            if (remainingGas > 0) return false;
        } else if (remainingGas > spaceForGas(layer - 1, gas)) {
            int movable = Math.min(gas.getAmount(), spaceForGas(layer - 1, gas));
            return movable > 0 && forwardDown(layer, movable);
        }

        FluidStack liquid = fraction.outputForLayer(layer);
        if (liquid.isEmpty()) return forwardDown(layer, gas.getAmount());

        double exact = (double) convertGas * liquid.getAmount()
                / Math.max(1, fraction.inputAmount()) + liquidCarry[layer];
        int liquidAmount = (int) Math.floor(exact + 1e-6d);
        liquidCarry[layer] = Math.max(0d, Math.min(1d, exact - liquidAmount));

        FluidStack drained = layerTanks[layer].drain(gas.getAmount(), IFluidHandler.FluidAction.EXECUTE);
        if (drained.isEmpty()) return false;
        boolean changed = true;
        if (liquidAmount > 0) {
            layerTanks[layer].fill(new FluidStack(liquid.getFluid(), liquidAmount),
                    IFluidHandler.FluidAction.EXECUTE);
        }
        if (remainingGas > 0 && layer > 0) {
            changed |= forwardGas(layer - 1, new FluidStack(drained.getFluid(), remainingGas)) > 0;
        }
        return changed;
    }

    /**
     * 单层每 tick 的冷凝量（mB 气体）= 结构倍率 M × 配方进气量 / 配方处理时长。
     * 最小塔 1×1×2（M=1、50 mB/10 tick）正好 5 mB 气体/tick，与旧液化塔一致。
     */
    private int gasQuotaPerTick(LiquefactionRecipe recipe) {
        long quota = (long) getStructureMultiplier() * Math.max(1, recipe.input().getAmount())
                / Math.max(1, recipe.processingTime());
        return (int) Math.max(1L, Math.min(MAX_GAS_PER_TICK, quota));
    }

    /** 把某层的气体尽量下移到下一层（受下一层剩余空间 / 流体种类限制），返回是否有移动。 */
    private boolean forwardDown(int layer, int amount) {
        if (layer < 1 || amount <= 0) return false;
        FluidTank from = layerTanks[layer];
        FluidStack gas = from.getFluid();
        if (gas.isEmpty()) return false;
        int moved = Math.min(amount, Math.min(gas.getAmount(), spaceForGas(layer - 1, gas)));
        if (moved <= 0) return false;
        FluidStack drained = from.drain(new FluidStack(gas.getFluid(), moved), IFluidHandler.FluidAction.EXECUTE);
        if (drained.isEmpty()) return false;
        return forwardGas(layer - 1, drained) > 0;
    }

    private int forwardGas(int targetLayer, FluidStack stack) {
        if (stack.isEmpty() || targetLayer < 0 || targetLayer >= layerTanks.length) return 0;
        return layerTanks[targetLayer].fill(stack, IFluidHandler.FluidAction.EXECUTE);
    }

    /** 下一层还能接多少这种气体：空罐 = 容量，同种流体 = 剩余空间，其它流体 = 0。 */
    private int spaceForGas(int layer, FluidStack gas) {
        if (layer < 0 || layer >= layerTanks.length || gas.isEmpty()) return 0;
        FluidTank tank = layerTanks[layer];
        if (tank.isEmpty()) return tank.getCapacity();
        if (FluidStack.isSameFluidSameComponents(tank.getFluid(), gas)) return tank.getSpace();
        return 0;
    }

    /** 分层分离配方的单层每 tick 进气预算（口径同 {@link #gasQuotaPerTick(LiquefactionRecipe)}）。 */
    private int gasQuotaPerTick(LiquefactionFractionRecipe recipe) {
        long quota = (long) getStructureMultiplier() * Math.max(1, recipe.inputAmount())
                / Math.max(1, recipe.processingTime());
        return (int) Math.max(1L, Math.min(MAX_GAS_PER_TICK, quota));
    }

    // ========== 配方查找（数据包驱动，RecipeManager 统一查询） ==========

    @Nullable
    private LiquefactionRecipe findRecipe(Level level, FluidStack gas) {
        if (level == null || gas.isEmpty()) return null;
        for (RecipeHolder<LiquefactionRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.LIQUEFACTION_TYPE.get())) {
            LiquefactionRecipe recipe = holder.value();
            if (recipe.input().getFluid() == gas.getFluid()) {
                return recipe;
            }
        }
        return null;
    }

    @Nullable
    private LiquefactionFractionRecipe findFractionRecipe(Level level, FluidStack gas) {
        if (level == null || gas.isEmpty()) return null;
        for (RecipeHolder<LiquefactionFractionRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.LIQUEFACTION_FRACTION_TYPE.get())) {
            LiquefactionFractionRecipe recipe = holder.value();
            if (recipe.input().getFluid() == gas.getFluid()) {
                return recipe;
            }
        }
        return null;
    }

    /** 护目镜「当前配方」：从上往下找第一层能匹配配方的不空气体。 */
    @Nullable
    private LiquefactionRecipe findCurrentRecipe(Level level) {
        if (level == null) return null;
        for (int layer = layerTanks.length - 1; layer >= 0; layer--) {
            FluidStack fluid = layerTanks[layer].getFluid();
            if (fluid.isEmpty()) continue;
            LiquefactionRecipe recipe = findRecipe(level, fluid);
            if (recipe != null) return recipe;
        }
        return null;
    }

    // ========== 护目镜 ==========

    /** 护目镜追加信息（层数 / 结构倍率 / 每层容量 / 每层流体 / 当前配方）。Mixin 的 RETURN 处调用。 */
    public void addToGoggleTooltip(List<Component> tooltip) {
        if (!active) return;
        Level level = owner.getLevel();

        tooltip.add(Component.literal(SPACING + "液化精馏柱")
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal(SPACING + "结构: " + width + "×" + width + "×" + height
                        + "（" + (width * width * height) + " 格 / " + layerTanks.length + " 层）")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(SPACING + "结构倍率: ×" + getStructureMultiplier())
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal(SPACING + "每层容量: " + getLayerCapacity() + " mB")
                .withStyle(ChatFormatting.GRAY));

        int top = layerTanks.length - 1;
        for (int layer = top; layer >= 0; layer--) {
            String role = layer == top ? "进气层" : layer == 0 ? "产物层" : "冷凝层";
            FluidStack fluid = layerTanks[layer].getFluid();
            String content;
            ChatFormatting color;
            if (fluid.isEmpty()) {
                content = "空";
                color = ChatFormatting.DARK_GRAY;
            } else {
                content = Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid))
                        .getString() + " " + fluid.getAmount() + "/" + layerTanks[layer].getCapacity() + " mB";
                color = ChatFormatting.GOLD;
            }
            tooltip.add(Component.literal(SPACING + "第" + (layer + 1) + "层（" + role + "）: " + content)
                    .withStyle(color));
        }

        LiquefactionRecipe recipe = findCurrentRecipe(level);
        if (recipe != null) {
            // 单层每 tick 可冷凝的进气量 = 结构倍率 × 每批进气量 / 每批时长（顶层不冷凝，其余层各一份预算）
            double gasPerTick = (double) recipe.input().getAmount() * getStructureMultiplier()
                    / Math.max(1, recipe.processingTime());
            String outputName = Component.translatable(
                    recipe.output().getFluid().getFluidType().getDescriptionId(recipe.output())).getString();
            tooltip.add(Component.literal(SPACING + "当前配方: " + outputName + "（单层预算 "
                            + String.format(Locale.ROOT, "%.1f", gasPerTick) + " mB/t 进气）")
                    .withStyle(ChatFormatting.GRAY));
        } else if (level != null) {
            tooltip.add(Component.literal(SPACING + "当前配方: 无（层内气体不匹配液化配方）")
                    .withStyle(ChatFormatting.RED));
        }
    }

    // ========== NBT ==========

    public CompoundTag write(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", active);
        tag.putInt("Width", width);
        tag.putInt("Height", height);
        ListTag layers = new ListTag();
        for (int i = 0; i < layerTanks.length; i++) {
            CompoundTag layerTag = new CompoundTag();
            layerTag.put("Tank", layerTanks[i].writeToNBT(registries, new CompoundTag()));
            layerTag.putDouble("Carry", liquidCarry.length > i ? liquidCarry[i] : 0d);
            layers.add(layerTag);
        }
        tag.put("Layers", layers);
        return tag;
    }

    /** 反序列化（服务端读档 / 客户端同步都走这里）。{@code owner} 由 Mixin 提供。 */
    public static LiquefierData read(HolderLookup.Provider registries, CompoundTag tag,
                                     FluidTankBlockEntity owner) {
        LiquefierData data = new LiquefierData(owner);
        data.active = tag.getBoolean("Active");
        data.width = Math.max(1, Math.min(MAX_WIDTH, tag.getInt("Width")));
        data.height = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, tag.getInt("Height")));
        // FluidTank#readFromNBT 不恢复容量：必须先按当前结构建好层罐，再读内容
        data.rebuildTanks();
        ListTag layers = tag.getList("Layers", Tag.TAG_COMPOUND);
        int count = Math.min(layers.size(), data.layerTanks.length);
        for (int i = 0; i < count; i++) {
            CompoundTag layerTag = layers.getCompound(i);
            if (layerTag.contains("Tank")) {
                data.layerTanks[i].readFromNBT(registries, layerTag.getCompound("Tank"));
            }
            data.liquidCarry[i] = Math.max(0d, Math.min(1d, layerTag.getDouble("Carry")));
        }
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

    /** 供 Mixin / 调试用：某层现在是什么（空则返回空栈）。 */
    public FluidStack getLayerFluid(int layer) {
        FluidTank tank = getLayerTank(layer);
        return tank == null ? FluidStack.EMPTY : tank.getFluid();
    }
}
