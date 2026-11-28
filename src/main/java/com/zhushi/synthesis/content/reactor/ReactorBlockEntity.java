package com.zhushi.synthesis.content.reactor;

import com.simibubi.create.api.boiler.BoilerHeater;
import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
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
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.IFluidTank;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 反应器方块实体 — Create 动能方块，同时是 <b>Create 式同质多方块容器</b>。
 *
 * <p>多方块部分完全照搬 {@code com.simibubi.create.content.fluids.tank.FluidTankBlockEntity}
 * 的做法：实现 {@link IMultiBlockEntityContainer.Fluid} + {@link IMultiBlockEntityContainer.Inventory}，
 * 由此获得「宽 1..3 × 高 1..4 正方截面方柱」的成形 / 拆分能力。成形与拆分本身全部交给
 * {@link ConnectivityHandler}（formMulti / splitMulti / partAt），本类只维护
 * {@code controller / width / height / lastKnownPos} 这几个字段以及「结构脏」标记。
 * <b>1×1×1 就是旧版单方块反应器</b>（controller == null，宽高均为 1），旧存档天然兼容。
 *
 * <p>自带 <b>2 个输入储罐 + 2 个产物储罐</b>（容量 = 结构方块数 × 每块容量，封顶见配置）。输入罐按<b>流体种类</b>
 * 自动分罐并锁定（不需要玩家指定哪一罐放什么），因此配方匹配与投料顺序无关；
 * 这也是旧多方块方案（按下标 y-1/y-2 顺序匹配）最易踩坑的地方。
 *
 * <p>外部流体能力：<b>与面无关</b>——整结构任意一格 / 任意一面都等价于 controller 的 4 罐视图；
 * 注入只进输入罐（按流体种类自动分罐），抽取产物罐优先、输入罐兜底（喂错料时可用管道取回）；
 * 玩家可用空桶手动排出输入罐。
 *
 * <p>条件：底面（width×width）下方一层用 {@link BoilerHeater#findHeat} 逐列求和
 * （&gt;0 主动热累加、==0 被动热、&lt;0 忽略）→ 映射到 {@link BlazeBurnerBlock.HeatLevel}；
 * 结构速度（<b>v3：外挂加压阀上报的转速取绝对值最大者</b>，没有阀 = 0）决定压力等级与
 * <b>反应速率</b>（需求 #32：热源 × 压力 → {@link ReactorRate}，不再按转速线性折算处理时长）。
 * 反应器自身不再是动能输入端（{@link ReactorBlock#hasShaftTowards} 恒 false），
 * 部件的 {@link #getSpeed()} <b>不再参与</b>结构速度计算。
 *
 * <p>注意（m3 节点范围）：<b>逻辑已全部迁到 controller</b>——
 * {@link #tick()} 里非 controller 直接提前返回（只保留每 {@value #CONTROLLER_REBIND_INTERVAL} tick
 * 一次的控制器失效重绑），热源检测 / 配方推进 / 同步 / 外观都只由 controller 执行；
 * 4 个共享罐的容量随结构尺寸缩放，结构速度按「加压阀上报表」缓存（v3），热源改走 Create 公开的
 * {@link BoilerHeater} 注册表（第三方热源自动兼容）。配方 JSON / 判定语义（heat_requirement 的
 * none / heated(superheated) 两级、catalyst、processing_time）完全不变。
 * m4 起护目镜显示结构尺寸 / 每罐容量 / 热明细（被动/主动）/ 结构速度，部件委托 controller 显示。
 * v3 起护目镜在「结构速度」行下方额外提示「缺少加压阀」（见 {@link #hasValve}）。
 */
public class ReactorBlockEntity extends KineticBlockEntity
        implements IHaveGoggleInformation, IMultiBlockEntityContainer.Fluid, IMultiBlockEntityContainer.Inventory {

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
    /** 热源 / 结构速度缓存的强制重算间隔（tick） */
    private static final int STRUCTURE_SCAN_INTERVAL = 20;
    /** 部件重新解析控制器的间隔（tick）：只做低频失效重绑，部件不跑配方逻辑 */
    private static final int CONTROLLER_REBIND_INTERVAL = 20;
    public static final int ITEM_INPUT_SLOT = 0;
    public static final int CATALYST_SLOT = 1;
    public static final int ITEM_OUTPUT_SLOT = 2;
    public static final int INPUT_TANKS = 2;
    public static final int OUTPUT_TANKS = 2;

    private static final String SPACING = "    ";

    // ========== 多方块容器（照抄 FluidTankBlockEntity 的字段布局） ==========
    /** 结构上限：正方截面宽 1..3 */
    public static final int MAX_WIDTH = 3;
    /** 结构上限：高 1..4（主生长轴为 Y） */
    public static final int MAX_HEIGHT = 4;

    /** 控制器坐标：{@code null} 或等于自身坐标表示自身即控制器（1×1×1 的最小情形） */
    protected BlockPos controller;
    protected int width = 1;
    protected int height = 1;
    protected BlockPos lastKnownPos;

    /**
     * 结构「脏」标记：block 的放置 / 破坏 / 邻块变化只置位本标记，
     * 真正的成形（ConnectivityHandler.formMulti）统一放到 {@link #tick()} 里做，避免递归更新。
     * 与 {@code FluidTankBlockEntity.updateConnectivity} 字段含义一致。
     */
    protected boolean updateConnectivity;

    /**
     * 连接附加数据（接口要求：储罐用它保存「窗户」状态）。
     * 反应器暂无需要跨部件共享的外观状态，先原样保存/合并，供后续节点使用。
     */
    protected Object extraData;

    // ========== 处理状态 ==========
    public float progress = 0f;
    public int processingTime = -1;
    public int processingDuration = -1;
    /**
     * 当前速率因子 f（需求 #32）—— 服务端每 tick 按「热源等级 × 结构转速 × 配方压力要求」重算，
     * 并随同步包下发（NBT 键 {@code RateFactor}）。
     *
     * <p>护目镜 tooltip 在客户端构建，而 {@code currentRecipe}（配方条件）不会同步到客户端；
     * 客户端拿它显示「反应速率 / 预估剩余 / 条件不足」，不需要也不可能在客户端重算速率方程。</p>
     */
    public float rateFactor = 0f;
    public BlazeBurnerBlock.HeatLevel highestHeatLevel = BlazeBurnerBlock.HeatLevel.NONE;
    /**
     * 底面是否存在「被动热源」（{@link BoilerHeater#findHeat} 返回 {@code 0}，例如
     * <b>有烈焰人但没燃料/未点燃</b>的烈焰人燃烧室、岩浆块 / 火 / 营火等
     * {@code create:passive_boiler_heaters} 标签方块）：<b>只用于护目镜提示</b>。
     *
     * <p>按需求 #28，被动热<b>不算</b>反应釜的热源，不参与 {@link #highestHeatLevel} 判定；
     * 护目镜在「检测到被动热但没有任何主动热」时用它提示玩家「被动热源不计入加热」。
     * 随同步包下发。
     */
    public boolean passiveHeat = false;

    @Nullable
    private ReactorRecipe currentRecipe = null;
    private int syncCooldown = 0;

    // ========== 结构速度（v3：外挂加压阀上报，取绝对值最大者；带缓存） ==========
    /**
     * 加压阀转速表：<b>key = 阀的方块坐标，value = 该阀所在动能网络的转速</b>（保留符号）。
     *
     * <p>只由 {@link PressureValveBlockEntity#reportSpeed} → {@link #reportValveSpeed} 写入：
     * <b>0 也照常入库</b>（表示「阀还贴着结构、只是当前没转」），阀被拆走时由
     * {@link #removeValveSpeed} 删除记录。结构速度 = 本表里绝对值最大的转速，
     * 表为空（没有阀）时结构速度恒为 0 —— 反应器 v3 唯一的转速来源。
     *
     * <p>表只在 controller 上维护（部件上的表不会被读）。
     */
    private final Map<BlockPos, Float> valveSpeeds = new HashMap<>();
    /** 结构速度缓存：{@link #valveSpeeds} 中绝对值最大的转速（保留符号） */
    private float structureSpeed = 0f;
    /** 结构速度缓存是否失效：{@link #reportValveSpeed} 改表 / 结构变化时置位 */
    private boolean structureSpeedDirty = true;
    /**
     * 结构是否挂有至少一个加压阀 —— <b>会随同步包下发</b>。
     *
     * <p>护目镜 tooltip 在客户端构建，而 {@link #valveSpeeds}（服务端数据）不会同步，
     * 所以客户端只能靠这个布尔量判断是否显示「缺少加压阀」。服务端在表空/非空切换时置位并
     * {@code sendData()}。
     */
    public boolean hasValve = false;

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
        refreshCapability();
    }

    // ========== 能力注册 ==========

    /**
     * 能力注册：<b>与面无关</b>（side 完全忽略）+ 部件委托 + 0 兜底。
     *
     * <p>写法逐条对照 Create 6.0.10 的 {@code FluidTankBlockEntity#registerCapabilities}
     * （javap -p -c 取证：lambda 体 = {@code if (fluidCapability == null) refreshCapability();
     * return fluidCapability;}），只是把最后的取值换成本类的递归路由入口：
     * 这样从结构的任意一格、任意一面取
     * {@code Capabilities.FluidHandler.BLOCK / Capabilities.ItemHandler.BLOCK}，
     * 拿到的都是 controller 的 4 罐 / 3 槽视图（部件 → {@link #getControllerBE()} → 控制器）。
     */
    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.FluidHandler.BLOCK,
                SynthesisBlockEntities.REACTOR.get(),
                (ReactorBlockEntity be, @Nullable Direction ignoredSide) -> {
                    // 与储罐一致：缓存可能尚未建立（防御性；正常构造/read 后已非 null）
                    if (be.fluidCapability == null) be.refreshCapability();
                    return be.handlerForCapability();
                }
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                SynthesisBlockEntities.REACTOR.get(),
                (ReactorBlockEntity be, @Nullable Direction ignoredSide) -> {
                    if (be.itemCapability == null) be.refreshCapability();
                    return be.itemHandlerForCapability();
                }
        );
    }

    // ========== 储罐 ==========

    private void createTanks() {
        // 构造/反序列化早期还没有结构尺寸，先按 1×1×1 的容量建；控制器随后由
        // applyStructureCapacity() 对齐到 min(上限, 每块容量 × 方块数)。
        int capacity = tankCapacityForBlocks(1);
        for (int i = 0; i < INPUT_TANKS; i++) {
            inputTanks[i] = new SmartFluidTank(capacity, this::onFluidStackChanged);
        }
        for (int i = 0; i < OUTPUT_TANKS; i++) {
            outputTanks[i] = new SmartFluidTank(capacity, this::onFluidStackChanged);
        }
    }

    /**
     * 单罐容量 = {@code min(上限, 每块容量 × 方块数)}（企划 v2 §3），
     * 两个参数都来自 {@link SynthesisConfig}，默认 4000 / 64000。
     */
    private static int tankCapacityForBlocks(int blocks) {
        int perBlock = SynthesisConfig.REACTOR_TANK_CAPACITY_PER_BLOCK.get();
        int max = SynthesisConfig.REACTOR_TANK_CAPACITY_MAX.get();
        return Math.min(max, perBlock * Math.max(1, blocks));
    }

    /** 当前结构的方块数 {@code N = width² × height}（控制器字段；部件恒为 1）。 */
    public int getBlockCount() {
        return Math.max(1, width) * Math.max(1, width) * Math.max(1, height);
    }

    /**
     * 按当前结构尺寸把控制器 4 个共享罐的容量重设为 {@code min(上限, 每块容量 × N)}（m3 / 企划 v2 §3）。
     *
     * <p>只对控制器生效：{@link ConnectivityHandler} 在成形时会给<b>每个</b>部件都调一遍
     * {@code setWidth/setHeight}，部件没有共享罐，不能跟着改容量。
     * 容量变了必须 {@link #refreshCapability()}：NeoForge 按 pos 缓存 handler，容量是 handler
     * 对外暴露的值，不刷新的话管道/漏斗可能拿着旧容量。
     *
     * <p>缩结构（例如 3×3×4 被拆成 1×1×1）时超出新容量的流体按 Create 储罐同样的语义截断丢弃
     * （{@link FluidTank#fill} 在已有量 &gt; 容量时会返回负数并破坏状态，见 {@link #resizeTank}）。
     */
    public void applyStructureCapacity() {
        applyStructureCapacityForBlocks(getBlockCount());
    }

    private void applyStructureCapacityForBlocks(int blocks) {
        if (!isController()) return;
        int capacity = tankCapacityForBlocks(blocks);
        boolean changed = false;
        for (SmartFluidTank tank : inputTanks) {
            if (resizeTank(tank, capacity)) changed = true;
        }
        for (SmartFluidTank tank : outputTanks) {
            if (resizeTank(tank, capacity)) changed = true;
        }
        if (changed) refreshCapability();
    }

    /**
     * 把单个罐的容量设成 {@code capacity}，并把超出新容量的流体截断掉。
     *
     * <p>为什么截断而不是保留：{@code FluidTank.fill} 在 {@code 容量 - 已有量 < 0} 时会走
     * 「setAmount(capacity)」分支并返回负数，状态会坏；Create 自己缩结构（储罐 setWidth →
     * 重建罐再 fill 回去）也是超出部分丢弃。所以缩结构时按同一语义处理，见交接单风险。
     *
     * @return 容量是否发生了变化（变化后调用方要刷新能力缓存）
     */
    private static boolean resizeTank(SmartFluidTank tank, int capacity) {
        boolean changed = tank.getCapacity() != capacity;
        if (changed) tank.setCapacity(capacity);
        FluidStack fluid = tank.getFluid();
        if (!fluid.isEmpty() && fluid.getAmount() > capacity) {
            tank.setFluid(fluid.copyWithAmount(capacity));
            changed = true;
        }
        return changed;
    }

    private void onFluidStackChanged(FluidStack newStack) {
        setChanged();
        if (hasLevel() && !level.isClientSide) sendData();
    }

    /**
     * 能力缓存刷新 —— 逐条对照 {@code FluidTankBlockEntity#refreshCapability()}
     * （javap 取证：{@code fluidCapability = handlerForCapability(); invalidateCapabilities();}）：
     * 重建本 BE 的流体 / 物品能力缓存，再 {@link #invalidateCapabilities()} 清掉 level 里的能力缓存
     * （NeoForge {@code IBlockEntityExtension} 默认方法：{@code level != null} 才清，构造期安全）。
     *
     * <p><b>只在结构收敛点调用</b>（构造 / {@link #read} / {@link #setController} /
     * {@link #removeController} / {@link #updateMultiState}），不要每 tick 调：
     * 清缓存会让管道 / 漏斗下一 tick 重新查询一次能力。
     */
    public void refreshCapability() {
        this.fluidCapability = handlerForCapability();
        this.itemCapability = itemHandlerForCapability();
        invalidateCapabilities();
    }

    /**
     * 流体能力路由（照抄 {@code FluidTankBlockEntity#handlerForCapability}）：
     * <ul>
     *   <li><b>控制器</b> → 自己的 4 罐合并视图（2 输入 + 2 产物，现有填充 / 抽取规则不变）</li>
     *   <li><b>部件</b> → 递归委托控制器（{@link #getControllerBE()}）</li>
     *   <li><b>控制器不存在</b>（结构残缺 / 跨 chunk 未加载 / 第三方移除）→ 0 容量兜底，
     *       不 NPE、不崩，管道拿到的就是一个空罐</li>
     * </ul>
     * 返回的 handler 永远非 null。
     */
    public IFluidHandler handlerForCapability() {
        if (isController()) {
            // 构造 / read 期间缓存可能还没建：懒建，保证永远返回非 null
            if (fluidCapability == null) fluidCapability = new ReactorFluidHandler();
            return fluidCapability;
        }
        ReactorBlockEntity controller = getControllerBE();
        // controller == this 只出现在「部件但 BE 没有 level」的极端情形
        // （储罐 getControllerBE 的约定：!hasLevel() 时返回 this），直接走 0 兜底避免自递归。
        if (controller != null && controller != this) {
            return controller.handlerForCapability();
        }
        return ZERO_FLUID_HANDLER;
    }

    /**
     * 物品能力路由（与 {@link #handlerForCapability()} 同构）：
     * 控制器 → 3 槽库存；部件 → 委托控制器；控制器不存在 → 0 槽兜底。
     */
    public IItemHandler itemHandlerForCapability() {
        if (isController()) {
            if (itemCapability == null) itemCapability = itemInventory;
            return itemCapability;
        }
        ReactorBlockEntity controller = getControllerBE();
        if (controller != null && controller != this) {
            return controller.itemHandlerForCapability();
        }
        return ZERO_ITEM_HANDLER;
    }

    /** 直接访问输入罐（内部逻辑/护目镜用） */
    public SmartFluidTank getInputTank(int index) {
        return index >= 0 && index < INPUT_TANKS ? inputTanks[index] : null;
    }

    /** 直接访问产物罐 */
    public SmartFluidTank getOutputTank(int index) {
        return index >= 0 && index < OUTPUT_TANKS ? outputTanks[index] : null;
    }

    // ========== 多方块容器接口（IMultiBlockEntityContainer.Fluid + .Inventory） ==========
    //
    // 逐方法对照 Create 6.0.10 的 FluidTankBlockEntity（javap -p -c 取证）：
    //   controller 为 null / 等于自身 = 控制器；否则本方块是部件，一切共享数据都在控制器上。
    //   成形 / 拆分 / 部件归属完全由 ConnectivityHandler 完成，本类只提供字段与回调。

    /**
     * 标记结构「脏」。只打标记，不立即成形——由 {@link #tick()} 中的
     * {@link #formMultiIfDirty()} 统一调用 {@link ConnectivityHandler#formMulti}。
     *
     * <p>block 的 onPlace / neighborChanged / updateShape 都调这里，避免在方块更新回调里
     * 递归修改世界（储罐的 updateConnectivity() 是立即成形，本类按企划 v2 §6 改成 tick 收敛）。
     */
    public void updateConnectivity() {
        if (!hasLevel() || level.isClientSide) return;
        this.updateConnectivity = true;
    }

    /**
     * tick 内调用：结构脏且自己是控制器时重新成形。
     *
     * <p>部件的脏标记<b>不在这里清掉</b>：{@link ConnectivityHandler#formMulti} 只接受控制器，
     * 部件的标记由 {@link #tick()} 里的「转交控制器」逻辑处理（否则「在部件旁边放/拆方块」
     * 永远不会触发结构重算——m1/m2 遗留问题，m3 顺手修正）。
     */
    private void formMultiIfDirty() {
        if (!updateConnectivity) return;
        if (!hasLevel() || level.isClientSide) {
            updateConnectivity = false;
            return;
        }
        if (!isController()) return;   // 部件：保留标记，交给 tick() 转交给控制器
        updateConnectivity = false;
        ConnectivityHandler.formMulti(this);
    }

    /** 位置漂移（被活塞/结构移动）时重新绑定（与储罐 onPositionChanged 一致）。 */
    private void onPositionChanged() {
        removeController(true);
        lastKnownPos = worldPosition;
    }

    /**
     * 结构状态刷新收口。Create 6.0.10 的 FluidTankBlockEntity 已没有独立的
     * {@code updateMultiState()}（旧版 Create 有），其职责被拆进
     * {@code setWidth/setHeight/notifyMultiUpdated}；这里保留一个统一入口，
     * 负责结构变化后的<b>容量对齐 + 能力缓存刷新 + 结构速度缓存失效 + 客户端同步</b>。
     */
    protected void updateMultiState() {
        if (!hasLevel()) return;
        // 结构收敛点：先按新尺寸对齐共享罐容量（只对控制器生效），
        // 再刷新能力缓存（含 invalidateCapabilities）、作废结构速度缓存，最后同步。
        // 客户端也刷新（客户端能力缓存同样可能被管道/渲染查询）；NBT 同步只在服务端发。
        applyStructureCapacity();
        structureSpeedDirty = true;
        refreshCapability();
        if (level.isClientSide) return;
        setChanged();
        sendData();
    }

    /** 成形 / 拆分后由 ConnectivityHandler 回调：刷新结构状态并向客户端同步。 */
    @Override
    public void notifyMultiUpdated() {
        // 反应器没有储罐的 TOP / BOTTOM / 窗户这类随结构变化的 blockstate 属性，
        // 因此这里不需要像储罐那样重写方块状态，只做数据/能力缓存刷新与同步。
        updateMultiState();
    }

    @Override
    public BlockPos getController() {
        return isController() ? worldPosition : controller;
    }

    @Override
    public boolean isController() {
        return controller == null || controller.equals(worldPosition);
    }

    @Override
    @Nullable
    public ReactorBlockEntity getControllerBE() {
        if (isController() || !hasLevel()) return this;
        BlockEntity be = level.getBlockEntity(controller);
        return be instanceof ReactorBlockEntity reactor ? reactor : null;
    }

    @Override
    public void setController(BlockPos pos) {
        // 与储罐一致：客户端（非虚拟 BE）不接受服务端之外的直接改控制器，
        // 部件的 controller 由 NBT 同步过来。
        if (hasLevel() && level.isClientSide && !isVirtual()) return;
        if (pos.equals(controller)) return;
        controller = pos;
        // 结构收敛点：从「自己的本地能力」切到「控制器的能力」（或反过来）。
        // 自己刚变成控制器时（pos == 自身坐标）顺手对齐一次罐容量；结构速度缓存一律作废。
        structureSpeedDirty = true;
        applyStructureCapacity();
        refreshCapability();
        setChanged();
        sendData();
    }

    @Override
    public void removeController(boolean keepData) {
        if (hasLevel() && level.isClientSide) return;
        updateConnectivity = true;
        // keepData = true 时储罐会跳过容量回收；反应器的共享罐在控制器上，
        // 这里统一把本 BE 退回 1×1×1 的容量（罐内流体保留，超出新容量的部分截断，见 resizeTank）。
        controller = null;
        width = 1;
        height = 1;
        structureSpeedDirty = true;
        // 结构收敛点：恢复成独立 1×1×1，能力缓存切回自己的 4 罐 / 3 槽视图
        // （与储罐 removeController 里的 refreshCapability 一致）。
        applyStructureCapacity();
        refreshCapability();
        if (hasLevel()) sendData();
        setChanged();
    }

    @Override
    public BlockPos getLastKnownPos() {
        return lastKnownPos;
    }

    @Override
    public void preventConnectivityUpdate() {
        updateConnectivity = false;
    }

    @Override
    public void setExtraData(Object data) {
        this.extraData = data;
    }

    @Override
    public Object getExtraData() {
        return extraData;
    }

    @Override
    public Object modifyExtraData(Object data) {
        // 与储罐同样的合并口：把多个部件的数据合并进控制器。本模组暂无跨部件共享状态，
        // 直接采用新值（返回它，ConnectivityHandler 会再 setExtraData 回控制器）。
        this.extraData = data;
        return extraData;
    }

    @Override
    public Direction.Axis getMainConnectionAxis() {
        // 反应器像储罐一样沿 Y 轴向上生长
        return Direction.Axis.Y;
    }

    @Override
    public int getMaxLength(Direction.Axis axis, int width) {
        // 主生长轴 Y：高最多 MAX_HEIGHT 格；其它轴按截面宽度限制（宽 1..3）
        if (axis == getMainConnectionAxis()) return MAX_HEIGHT;
        return Math.max(1, Math.min(MAX_WIDTH, width));
    }

    @Override
    public int getMaxWidth() {
        return MAX_WIDTH;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public void setHeight(int height) {
        if (this.height == height) return;
        this.height = height;
        // 结构变化收敛点（ConnectivityHandler 成形时会在控制器上调用）：
        // 对齐共享罐容量 + 作废结构速度缓存。
        applyStructureCapacity();
        structureSpeedDirty = true;
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public void setWidth(int width) {
        if (this.width == width) return;
        this.width = width;
        applyStructureCapacity();
        structureSpeedDirty = true;
    }

    // ---------- IMultiBlockEntityContainer.Fluid ----------

    /**
     * 连通性检查专用的只读空罐占位（容量 0：fill 恒返回 0、drain 恒返回空、流体恒为空）。
     *
     * <p>为什么不用真实的输入罐：{@link ConnectivityHandler} 在成形/拆分时会通过
     * {@code getTank(0)} / {@code getFluid(0)} / {@code getTankSize(0)} 做「多方块之间搬运流体」：
     * 成形时会把被并入部件的 0 号罐流体灌进控制器再把部件罐抽空，拆分时按格均分。
     * 反应器的共享罐是 <b>2 进 + 2 出共 4 个</b>，与框架「每格 1 个罐」的模型对不上，
     * 若把真实罐交给它，合并瞬间就会出现「控制器罐被灌满/部件罐被清空/超出容量丢失」。
     * 因此这里始终给空罐占位：连通性检查永远认为「没有罐内容需要处理」，
     * 控制器 4 个真实罐的内容原样保留（m3 已把容量按 N 缩放，但<b>不参与框架搬流体</b>）；
     * {@link #setTankSize(int, int)} 仅借用框架传进来的方块数来对齐控制器容量。
     */
    private static final IFluidTank CONNECTIVITY_PLACEHOLDER_TANK = new FluidTank(0);

    @Override
    public boolean hasTank() {
        // 结构任意一格对外都表现为控制器上的 2 进 2 出罐（m2 能力路由）；
        // 罐数据只在控制器上（m3 起配方/热/容量都只在控制器跑）。
        return true;
    }

    @Override
    public IFluidTank getTank(int tank) {
        // 非 null（ConnectivityHandler 会直接调用返回值，null 会 NPE）；
        // 恒为空占位：不参与框架的多方块流体搬运，理由见 CONNECTIVITY_PLACEHOLDER_TANK。
        return CONNECTIVITY_PLACEHOLDER_TANK;
    }

    @Override
    public FluidStack getFluid(int tank) {
        return FluidStack.EMPTY;
    }

    @Override
    public int getTankSize(int tank) {
        // 必须继续返回 0：ConnectivityHandler 在拆分时按这个值给各部件均分控制器罐里的流体
        // （splitMultiAndInvalidate 里 getTankSize(0) → FluidStack.shrink(...)），返回真实容量
        // 会把控制器 4 罐当成「每格 1 罐」重复分发，造成复制/丢失。容量缩放改由
        // applyStructureCapacity() 直接设置在控制器的 4 个真实罐上。
        return 0;
    }

    @Override
    public void setTankSize(int tank, int blocks) {
        // 框架在成形/拆分时把「结构方块数」交给控制器（blocks = width² × height，
        // 在 setWidth/setHeight 之前调用；splitMulti 里会先给 1）。这里只借这个数字
        // 把控制器 4 个真实罐的容量对齐到 min(上限, 每块容量 × blocks)，
        // 并不改变 getTankSize(0) = 0 的占位约定。
        applyStructureCapacityForBlocks(Math.max(1, blocks));
    }

    // ---------- IMultiBlockEntityContainer.Inventory ----------

    @Override
    public boolean hasInventory() {
        // 结构任意一格对外都表现为控制器的 3 槽库存（m2 能力路由）；
        // 物品数据与配方逻辑只在控制器上（m3）。
        return true;
    }

    // ========== 结构残缺时的 0 兜底（自写，不依赖 Create 内部类） ==========
    //
    // 照抄 FluidTankBlockEntity#handlerForCapability 的兜底语义：控制器解析不到时
    // 它直接 `new FluidTank(0)`（javap 取证）。这里自写两个静态匿名实现，避免依赖
    // Create 内部类，同时比 new FluidTank(0) / new ItemStackHandler(0) 更防御：
    // 任何下标访问都返回空 / 0，而不是抛 IndexOutOfBounds。

    /**
     * 0 容量流体兜底：1 个容量 0 的罐 → {@code fill} 恒 0、{@code drain} 恒空。
     * 管道 / 漏斗 / 扳手打到「结构残缺、控制器不在」的部件时拿到的就是它，不会 NPE。
     */
    private static final IFluidHandler ZERO_FLUID_HANDLER = new IFluidHandler() {
        @Override public int getTanks() { return 1; }
        @Override public @NotNull FluidStack getFluidInTank(int tank) { return FluidStack.EMPTY; }
        @Override public int getTankCapacity(int tank) { return 0; }
        @Override public boolean isFluidValid(int tank, @NotNull FluidStack stack) { return false; }
        @Override public int fill(FluidStack resource, FluidAction action) { return 0; }
        @Override public @NotNull FluidStack drain(FluidStack resource, FluidAction action) { return FluidStack.EMPTY; }
        @Override public @NotNull FluidStack drain(int maxDrain, FluidAction action) { return FluidStack.EMPTY; }
    };

    /** 0 槽物品兜底：任何插入原样退回、任何抽取返回空、任何下标都返回空（等价不可用的空库存）。 */
    private static final IItemHandler ZERO_ITEM_HANDLER = new IItemHandler() {
        @Override public int getSlots() { return 0; }
        @Override public @NotNull ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
        @Override public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) { return stack; }
        @Override public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public int getSlotLimit(int slot) { return 0; }
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return false; }
    };

    // ========== 4 罐合并视图（控制器对外能力：fill 只进输入罐；drain 产物优先、输入兜底） ==========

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

    /**
     * 对方块交互（玩家倒桶 / 取液）使用的流体能力。
     * m2 起与能力注册同一条路由：<b>任意一格</b>右键都作用于 controller 的 4 罐视图
     * （部件 → 控制器；控制器缺失 → 0 容量兜底，倒桶交互自然失败而不是 NPE）。
     */
    public IFluidHandler getFluidHandler() {
        return handlerForCapability();
    }

    /**
     * 物品库存（玩家手动放入 / 取出用）。m2 起与能力注册同一条路由：
     * 部件返回 controller 的 3 槽库存；控制器解析不到时退回本格库存（保证交互不崩）。
     */
    public ItemStackHandler getItemInventory() {
        if (!isController()) {
            ReactorBlockEntity controller = getControllerBE();
            if (controller != null && controller != this) return controller.itemInventory;
        }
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

    // 说明（m2）：原 `getItemHandlerForSide(UP=只进 / DOWN=只出)` 的按面包装已删除。
    // 企划 v2 §2.2 明确「面无关」——任意面等价于 controller，按面限制由玩家/管道自行决定抽取或注入；
    // 全局限流仍由槽位规则（slot 0/1 按配方校验 isItemValid、slot 2 为产物）承担。

    // ========== 压力、结构速度与应力 ==========

    /**
     * 结构速度（企划 v3 §4.1）：<b>所有加压阀上报的转速中绝对值最大者</b>（保留符号）。
     *
     * <p>反应器自身去轴，不再从部件的 {@link #getSpeed()} 取速度 —— v3 唯一的速度来源是外挂
     * 加压阀（{@link PressureValveBlockEntity}）写入的 {@link #valveSpeeds}。取绝对值最大是为了
     * 与压力等级 / 处理时长的 {@code Math.abs(...)} 语义一致：多个阀里以「转得最快的那一个」为准。
     * 没有阀（表为空）= 0，反应器不处理配方。
     *
     * <p>缓存放在 controller 上：{@link #reportValveSpeed} 改表 / 结构变化时置脏，下一次读取重算；
     * 在部件上调用会委托给 controller，所以结构任意一格读到的都是同一份值。
     */
    public float getStructureSpeed() {
        ReactorBlockEntity controller = getControllerBE();
        if (controller == null) return 0f;   // 控制器缺失：没有阀数据可读 → 0（不再退回本格转速）
        if (controller != this) return controller.getStructureSpeed();
        if (structureSpeedDirty) recalcStructureSpeed();
        return structureSpeed;
    }

    /**
     * 加压阀上报转速（企划 v3 §4.1）。
     *
     * <p>由 {@link PressureValveBlockEntity#reportSpeed} 每 10 tick / 转速变化时调用。
     * <b>0 也照常入库</b>：表里存着一条 0 表示「这个阀还在外壁上、只是当前没转」——
     * 护目镜据此区分「缺少加压阀」（表空）和「阀没接动力」（表非空但最大值为 0）。
     * 阀被拆走时才删除记录，见 {@link #removeValveSpeed(BlockPos)}。
     * 在部件上被调用时委托给 controller。
     *
     * @param valvePos 阀自身的方块坐标（表 key）
     * @param speed    阀所在动能网络的转速（RPM，保留符号）；0 = 停转
     */
    public void reportValveSpeed(BlockPos valvePos, float speed) {
        if (!isController()) {
            ReactorBlockEntity controller = getControllerBE();
            if (controller != null && controller != this) {
                controller.reportValveSpeed(valvePos, speed);
            }
            return;
        }
        Float previous = valveSpeeds.put(valvePos.immutable(), speed);
        if (previous != null && previous.floatValue() == speed) return;   // 没变化：不刷脏/不同步
        structureSpeedDirty = true;
        setChanged();
        updateHasValve(!valveSpeeds.isEmpty());
    }

    /**
     * 删除某个加压阀的记录（阀被拆走 / 阀不再贴在本结构外壁上时调用）。
     *
     * <p>与「上报 0」的区别很重要：0 表示「阀还在，但没转」，删除表示「阀没了」。
     * 护目镜的「缺少加压阀」提示只看表空不空，所以拆阀必须走这里。
     */
    public void removeValveSpeed(BlockPos valvePos) {
        if (!isController()) {
            ReactorBlockEntity controller = getControllerBE();
            if (controller != null && controller != this) {
                controller.removeValveSpeed(valvePos);
            }
            return;
        }
        if (valveSpeeds.remove(valvePos.immutable()) == null) return;
        structureSpeedDirty = true;
        setChanged();
        updateHasValve(!valveSpeeds.isEmpty());
    }

    /** {@link #hasValve} 变化时置位 + 同步（护目镜 tooltip 在客户端读）。 */
    private void updateHasValve(boolean newValue) {
        if (hasValve == newValue) return;
        hasValve = newValue;
        setChanged();
        if (hasLevel() && !level.isClientSide) sendData();
    }

    /** 重算并缓存结构速度（只在控制器上跑）：所有阀转速里绝对值最大者。 */
    private void recalcStructureSpeed() {
        structureSpeedDirty = false;
        float best = 0f;
        for (float speed : valveSpeeds.values()) {
            if (Math.abs(speed) > Math.abs(best)) best = speed;
        }
        structureSpeed = best;
    }

    /**
     * 清理加压阀残表：表里某些阀已经不再是「贴着本结构外壁的加压阀」时删掉。
     *
     * <p>为什么需要：阀每 10 tick 上报一次，正常情况下表是准的；但阀所在 chunk 卸载（不发
     * {@code onRemove}）、阀被挪走、结构重成形都可能留下残记录，残记录会让结构速度长期偏高。
     * 阀 chunk 已加载但 6 邻格不再指向本控制器时即可安全删除；未加载的阀保留（等它加载后自己补 0）。
     */
    private void pruneValveSpeeds() {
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
                    && valve.isAttachedTo(this)) {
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

    /**
     * 收集结构内全部部件（含控制器自己）。
     *
     * <p><b>v3 说明：本方法已不再作为结构速度来源</b>（速度只来自加压阀上报，见
     * {@link #reportValveSpeed}）。按节点要求保留方法本体，供后续需要「遍历结构部件」的逻辑
     * （结构校验 / 视觉 / 调试）复用，避免重新踩「控制器不在最小角 / 部件跨 chunk 未加载」的坑。
     *
     * <p>ConnectivityHandler 把控制器固定在结构<b>最小 X/Z 列的最底层</b>（成形时按
     * {@code 控制器坐标.offset(+dx, +dy, +dz)} 的正向网格给部件写 controller），
     * 所以先按 {@code width×width×height} 的正向网格解析；若数量对不上（控制器不是最小角、
     * 或有部件所在 chunk 未加载），再按最大包围盒扫描兜底。成员判定只看 {@link #getController()}，
     * 不额外解析 BE，避免每格再查一次方块实体。
     */
    private List<ReactorBlockEntity> collectStructureParts() {
        List<ReactorBlockEntity> parts = new ArrayList<>(getBlockCount());
        if (!hasLevel()) {
            parts.add(this);
            return parts;
        }
        collectPartsInBox(parts, 0, 0, 0, width - 1, height - 1, width - 1);
        if (parts.size() == getBlockCount()) return parts;
        // 兜底：控制器不在最小角 / 有部件未加载 → 按最大包围盒扫描
        parts.clear();
        collectPartsInBox(parts,
                -(MAX_WIDTH - 1), -(MAX_HEIGHT - 1), -(MAX_WIDTH - 1),
                MAX_WIDTH - 1, MAX_HEIGHT - 1, MAX_WIDTH - 1);
        if (parts.isEmpty()) parts.add(this);
        return parts;
    }

    /** 闭区间 [dx0,dx1] × [dy0,dy1] × [dz0,dz1] 内属于本结构的部件。 */
    private void collectPartsInBox(List<ReactorBlockEntity> parts,
                                   int dx0, int dy0, int dz0, int dx1, int dy1, int dz1) {
        if (level == null) return;
        BlockPos selfPos = getBlockPos();
        for (int dy = dy0; dy <= dy1; dy++) {
            for (int dx = dx0; dx <= dx1; dx++) {
                for (int dz = dz0; dz <= dz1; dz++) {
                    BlockPos pos = selfPos.offset(dx, dy, dz);
                    if (!level.isLoaded(pos)) continue;
                    if (level.getBlockEntity(pos) instanceof ReactorBlockEntity part
                            && selfPos.equals(part.getController())) {
                        parts.add(part);
                    }
                }
            }
        }
    }

    /**
     * 速度变化回调：Create 在动能网络更新转速（{@code RotationPropagator}）以及客户端同步时调用。
     *
     * <p><b>v3：本块转速不再参与结构速度</b>（反应器去轴、速度只来自加压阀上报），
     * 所以这里只保留 super 调用；保留 override 是为了在源码里明确「这里不再有结构速度联动」，
     * 避免后来者误以为漏了 {@code structureSpeedDirty = true}。
     */
    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
    }

    public PressureLevel getPressureLevel() {
        float speed = Math.abs(getStructureSpeed());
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

        // ===== 多方块：位置漂移 & 结构脏标记（照抄储罐 tick 的收敛顺序）=====
        if (lastKnownPos == null) {
            lastKnownPos = getBlockPos();
        } else if (!lastKnownPos.equals(worldPosition) && worldPosition != null) {
            onPositionChanged();
            return;
        }
        formMultiIfDirty();

        // ★ m3：逻辑只在 controller 上跑。部件 tick 到这里就结束，只保留两件极轻量的事：
        //   ① 把结构脏标记转交给控制器（formMulti 只能由控制器发起）；
        //   ② 每 CONTROLLER_REBIND_INTERVAL tick 一次的控制器失效重绑。
        // 避免「结构里每格各自扫热源 / 各自跑配方 / 各自同步」的 m2 过渡态。
        if (!isController()) {
            if (updateConnectivity && !level.isClientSide) {
                updateConnectivity = false;
                ReactorBlockEntity controllerBE = getControllerBE();
                if (controllerBE != null && controllerBE != this) controllerBE.updateConnectivity = true;
            }
            if (level.getGameTime() % CONTROLLER_REBIND_INTERVAL == 0) rebindControllerIfNeeded();
            return;
        }

        updateRunningState();
        if (level.isClientSide) return;

        if (syncCooldown > 0) syncCooldown--;

        // 每 20 tick 强制重扫：热源（底面下方逐列）+ 加压阀残表清理（v3：兜底 chunk 卸载 /
        // 阀被挪走留下的残记录，见 pruneValveSpeeds）。阀自己每 10 tick 会主动上报，
        // 这里只是兜底，不是速度来源。
        if (level.getGameTime() % STRUCTURE_SCAN_INTERVAL == 0) {
            pruneValveSpeeds();
            detectHeat();
        }

        if (getStructureSpeed() == 0f) {
            if (processingTime > 0) resetProcessing();
            return;
        }

        if (processingTime < 0) tryStartProcessing();

        // ★ 需求 #32：热源 / 压力不再是「中断条件」，而是折算成速率因子 f → 条件不符时进度
        // 仍以 0.001 倍极慢推进（护目镜会标「条件不足：反应极慢」）。只有硬条件（输入物品 /
        // 输入流体 / 转速归零）失效才整批作废 —— 产物的每 tick 校验同样不在这里（见 s4b 说明）。
        if (processingTime > 0) {
            if (!canContinueHard(currentRecipe)) {
                resetProcessing();
            } else {
                float factor = ReactorRate.factor(highestHeatLevel,
                        getStructureSpeed(), currentRecipe, hasStirringRod());
                rateFactor = factor;
                // 进度按「f / 基准处理时长」累积（等价于旧的每 tick 倒计时，但速率可变、带保底下限）
                progress += ReactorRate.progressPerTick(currentRecipe, factor);
                if (progress >= 1f) {
                    progress = 1f;
                    processingTime = 0;   // 进入「完成判定」分支
                } else {
                    // 剩余时间按「当前 f」动态估算（放慢 / 加速都会即时反映到护目镜）
                    processingTime = ReactorRate.remainingTicks(progress, currentRecipe, factor);
                }
            }
        }

        // ★ s4b：产物空间不再参与「处理中」的每 tick 校验（canProcess 仍用它做开工闸门）。
        // 空间不足时也要让进度正常走到 100%，然后由 completeProcessing() 在完成那一刻
        // 检查所有产物是否放得下：放不下就停在 100% 等待（processingTime 保持 0），
        // 不消耗输入、不丢弃产物；空间腾出来后下一 tick 直接补完成。
        //
        // 需求 #32：完成瞬间仍要求配方条件（热源 / 压力 / 输入）有效 —— 失效就整批作废
        // （沿用原来的中断逻辑；输入本来就没扣，不会损失材料），所以「极慢」不能绕过条件白嫖产物。
        if (processingTime == 0) {
            progress = 1f;
            if (!currentRecipeValid()) {
                resetProcessing();
            } else {
                completeProcessing();
            }
        }

        if (syncCooldown == 0) {
            sendData();
            syncCooldown = SYNC_RATE;
        }
    }

    /**
     * 部件低频重绑（每 {@value #CONTROLLER_REBIND_INTERVAL} tick）：控制器 BE 因跨 chunk 未加载
     * 或第三方异常移除而解析不到时，清掉本地 controller 引用并置脏，下一 tick 由
     * {@link #formMultiIfDirty()} 尝试把自己重新成形（正常拆分走 ConnectivityHandler.splitMulti，
     * 不依赖这条自救路径；这里只兜「控制器被异常移除、部件还在」的极端情况）。
     */
    private void rebindControllerIfNeeded() {
        if (isController() || !hasLevel() || level.isClientSide) return;
        if (controller == null) return;
        // 控制器所在 chunk 未加载时不能判定失效（跨 chunk 结构等它加载）
        if (!level.isLoaded(controller)) return;
        if (level.getBlockEntity(controller) instanceof ReactorBlockEntity) return;
        // 控制器真的没了：退回独立 1×1×1 并请求重新成形（best-effort）
        controller = null;
        width = 1;
        height = 1;
        updateConnectivity = true;
        structureSpeedDirty = true;
        applyStructureCapacity();
        refreshCapability();
        setChanged();
        sendData();
    }

    private void resetProcessing() {
        processingTime = -1;
        processingDuration = -1;
        progress = 0f;
        currentRecipe = null;
        rateFactor = 0f;
        setChanged();
    }

    private void updateRunningState() {
        // RUNNING 是外观属性（blockstate 里 running=true/false 目前用同一个模型），
        // m3 起只由 controller 按「结构速度」更新自己的状态；部件不跑 tick 逻辑。
        boolean shouldRun = getStructureSpeed() != 0f;
        BlockState state = getBlockState();
        if (state.hasProperty(ReactorBlock.RUNNING) && state.getValue(ReactorBlock.RUNNING) != shouldRun) {
            level.setBlock(worldPosition, state.setValue(ReactorBlock.RUNNING, shouldRun), 3);
        }
    }

    /**
     * 热源检测（m3 / 企划 v2 §4.2 + 需求 #28）：底面 {@code width×width} 每一列向下取一格，
     * 用 Create 公开的 {@link BoilerHeater#findHeat} 查询（第三方注册的热源自动兼容）。
     *
     * <p><b>Create 6.0.10 的真实返回语义</b>（{@code javap -c} 反编译
     * {@code com.simibubi.create.content.fluids.tank.BoilerHeaters#blazeBurner}，
     * 即 {@link BoilerHeater#BLAZE_BURNER} 的实现）：
     * <pre>
     *   HeatLevel v = state.getValue(BlazeBurnerBlock.HEAT_LEVEL);
     *   if (v == HeatLevel.NONE)           return -1; // BoilerHeater.NO_HEAT：空燃烧室
     *   if (v == HeatLevel.SEETHING)       return  2; // 超级加热（烈焰蛋糕）
     *   if (v.isAtLeast(HeatLevel.FADING)) return  1; // 普通加热：FADING（燃料将尽）/ KINDLED
     *   return 0;                                     // SMOULDERING -> PASSIVE_HEAT（有烈焰人但没燃料）
     * </pre>
     * 而 {@code BlazeBurnerBlockEntity#getHeatLevel()}（同样 javap）只在
     * {@code activeFuel == NORMAL} 时给 KINDLED / FADING、{@code SPECIAL} 时给 SEETHING，
     * 无燃料（{@code activeFuel == NONE}）时给 SMOULDERING，并由 {@code updateBlockState()} 写回方块状态。
     * 因此：<b>{@code findHeat == 1} 必然来自「燃烧中」的燃烧室</b>，{@code findHeat == 2} 必然来自
     * 「超级加热」的燃烧室；{@code findHeat == 0} 是「有烈焰人但没燃料/未点燃」的被动热，{@code -1}
     * 是空燃烧室或未注册方块。
     *
     * <p>Create 自己的锅炉把 0 当「被动热」用（{@code BoilerData.updateTemperature}：
     * {@code passiveHeat = (heat == 0) && activeHeat == 0}，被动热按 1/8 引擎效率折算）；但按
     * <b>需求 #28</b>，反应釜只认 1 / 2 为热源，<b>0（被动热）与 -1（无热）一律视为无热</b>。
     * 旧实现把 {@code passive} 也映射成 KINDLED，导致「未点燃/无燃料的烈焰人燃烧室」被当成普通加热
     * ——这就是本次修复的根因。
     *
     * <p>另外：超级加热只认「某一格 {@code findHeat ≥ 2}」（真正处于 SEETHING 的燃烧室），
     * 不再把多格普通热累加成过热（旧实现按累加值 ≥2 判定，两个普通燃烧室也会满足
     * {@code min_heat: seething}，与需求 #28「超级加热状态的燃烧室才提供超级加热」不符）。
     */
    private void detectHeat() {
        if (level == null) return;
        int normalSources = 0;   // findHeat == 1：燃烧中的普通加热（KINDLED / FADING）
        int seethingSources = 0; // findHeat >= 2：超级加热（SEETHING）
        boolean passive = false; // findHeat == 0：被动热，仅护目镜提示用，不参与判定
        BlockPos selfPos = getBlockPos();
        for (int dx = 0; dx < Math.max(1, width); dx++) {
            for (int dz = 0; dz < Math.max(1, width); dz++) {
                BlockPos heaterPos = selfPos.offset(dx, -1, dz);
                // 排除「没有下方位置」的列（低于世界最低建筑高度）
                if (level.isOutsideBuildHeight(heaterPos)) continue;
                float heat = BoilerHeater.findHeat(level, heaterPos, level.getBlockState(heaterPos));
                if (heat >= 2f) {
                    seethingSources++;
                } else if (heat > 0f) {
                    normalSources++;
                } else if (heat == 0f) {
                    passive = true;
                }
                // heat < 0（BoilerHeater.NO_HEAT）：不是热源，直接忽略
            }
        }
        this.passiveHeat = passive;
        highestHeatLevel = heatLevelFor(normalSources, seethingSources);
    }

    /**
     * 每格热源 → 反应釜有效热等级（需求 #28）：
     * 任一格 {@code findHeat ≥ 2} → SEETHING；否则任一格 {@code == 1}（燃烧中）→ KINDLED；
     * 其余（只有 0 被动热 / -1 无热）→ NONE。多个普通加热源不会叠加成超级加热。
     */
    private static BlazeBurnerBlock.HeatLevel heatLevelFor(int normalSources, int seethingSources) {
        if (seethingSources > 0) return BlazeBurnerBlock.HeatLevel.SEETHING;
        if (normalSources > 0) return BlazeBurnerBlock.HeatLevel.KINDLED;
        return BlazeBurnerBlock.HeatLevel.NONE;
    }

    // ========== 配方（数据包驱动） ==========

    /**
     * 找当前输入（物品 / 催化剂 / 流体）能匹配上的配方。
     *
     * <p><b>需求 #32 起</b>热源 / 压力不再参与开工硬判定，所以这里多了一层偏好：
     * 优先返回「热 / 压力条件也满足」的配方，其次才退到第一条输入匹配的配方（那条会以
     * 0.001 倍极慢推进，完成瞬间条件仍不满足则整批作废）。这样同一组输入对应多条配方时，
     * 不会因为数据包顺序而随机挑到一条条件不足的配方。</p>
     */
    @Nullable
    private ReactorRecipe findRecipe() {
        if (level == null) return null;
        ItemStack inputItem = itemInventory.getStackInSlot(ITEM_INPUT_SLOT);
        ItemStack catalyst = itemInventory.getStackInSlot(CATALYST_SLOT);
        ReactorRecipe fallback = null;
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
            if (!inputFluidsMatch(recipe)) continue;
            // 条件满足的配方优先（见方法注释）；都不满足时用第一条输入匹配的兜底
            if (conditionsMet(recipe)) return recipe;
            if (fallback == null) fallback = recipe;
        }
        return fallback;
    }

    /**
     * 流体匹配：与罐位顺序无关。
     *
     * <p>v2（mol 配方）由 {@link ReactorRecipe#matchFluidInputs(List)} 统一处理：
     * 接受配方声明物质的<b>任一物态变体</b>（气体 / 液化气），按罐里实际物态把 mol 折算成 mB；
     * 旧 mB 配方退化为「同种流体 + 足量」。匹配逻辑只此一份，实验室与工业反应釜共用。</p>
     */
    private boolean inputFluidsMatch(ReactorRecipe recipe) {
        return recipe.matchFluidInputs(inputTankContents()) != null;
    }

    /** 输入罐内容快照（匹配 / 消耗共用；调用方只读不写）。 */
    private List<FluidStack> inputTankContents() {
        List<FluidStack> contents = new ArrayList<>(INPUT_TANKS);
        for (SmartFluidTank tank : inputTanks) {
            contents.add(tank.getFluid());
        }
        return contents;
    }

    private boolean inputItemMatches(ReactorRecipe recipe) {
        if (recipe.hasInputItem()
                && !recipe.inputItemMatches(itemInventory.getStackInSlot(ITEM_INPUT_SLOT))) return false;
        if (recipe.hasCatalyst()
                && !recipe.catalystMatches(itemInventory.getStackInSlot(CATALYST_SLOT))) return false;
        return true;
    }

    /**
     * 开工闸门：<b>硬条件</b>（能跑）+ 产物放得下（产物空间不足就不开工，护目镜走
     * {@code info.synthesis.reactor.no_space}）。
     *
     * <p>需求 #32：热源 / 压力<b>不再参与开工判定</b>——条件不满足时也会开工，只是以 0.001 倍
     * 极慢推进（护目镜提示「条件不足：反应极慢」），完成瞬间再由 {@link #currentRecipeValid()}
     * 校验配方条件。处理中每 tick 只做硬条件校验，不含产物空间（见 tick() 里 s4b 的注释）。</p>
     */
    private boolean canProcess(ReactorRecipe recipe) {
        return canContinueHard(recipe) && hasOutputSpace(recipe);
    }

    /**
     * 硬条件：配方的输入（物品 / 催化剂 / 流体）还在、结构转速没归零。
     *
     * <p>需求 #32 起热源 / 压力从本方法移出（它们只影响速率，不中断整批）；转速归零仍然算硬条件：
     * 加压阀是反应釜唯一的转速来源，没有转速 = 机器没开（「无阀 = 0 速度，不处理配方」是终版方案约定）。
     * 传 {@code null} 返回 false（读档后 / 竞态下 currentRecipe 可能还没赋值）。</p>
     */
    private boolean canContinueHard(@Nullable ReactorRecipe recipe) {
        if (recipe == null) return false;
        // m3：开工条件用「结构速度」（部件最大值），不是本格转速
        if (getStructureSpeed() == 0f) return false;
        if (!inputItemMatches(recipe)) return false;
        return inputFluidsMatch(recipe);
    }

    /** 需求 #32：配方要求的热源 / 压力条件是否都满足（用于「完成瞬间」校验，不用于开工判定）。 */
    private boolean conditionsMet(ReactorRecipe recipe) {
        if (!recipe.heatMatches(highestHeatLevel)) return false;
        return recipe.pressureMatches(getPressureLevel());
    }

    /**
     * 当前这一批是否仍可完成：硬条件 + 配方热源 / 压力条件。
     *
     * <p>需求 #32：这是<b>完成瞬间</b>的校验（沿用原有中断逻辑：不满足就整批作废、不扣输入），
     * 与处理中的 {@link #canContinueHard(ReactorRecipe)} 区分开——处理中条件不满足只降速，
     * 不在中途清零进度。</p>
     */
    private boolean currentRecipeValid() {
        return currentRecipe != null && canContinueHard(currentRecipe) && conditionsMet(currentRecipe);
    }

    /**
     * 所有产物是否都放得下：物品输出槽 + 每个产物罐（与 {@link #completeProcessing()} 的写入位置一一对应）。
     *
     * <p>s4b 修复：旧实现对「空产物罐」直接 {@code continue}，跳过了容量检查；产物量大于单罐容量
     * 时 {@code fill} 只吃下能装的部分，剩下的静默丢弃。现在无论罐里有没有流体都检查
     * {@code getSpace() >= 产物量}，并且把「结构缩容后容量变小」这类中途变小的情形也覆盖到。
     */
    private boolean hasOutputSpace(ReactorRecipe recipe) {
        if (!recipe.outputItem().isEmpty()) {
            ItemStack out = recipe.outputItem();
            ItemStack outSlot = itemInventory.getStackInSlot(ITEM_OUTPUT_SLOT);
            int existing = outSlot.isEmpty() ? 0 : outSlot.getCount();
            if (existing + out.getCount() > out.getMaxStackSize()) return false;
            if (existing > 0 && !outSlot.is(out.getItem())) return false;
        }

        List<FluidStack> outputs = recipe.outputFluids();
        if (outputs.size() > OUTPUT_TANKS) return false;
        for (int i = 0; i < outputs.size(); i++) {
            SmartFluidTank tank = outputTanks[i];
            FluidStack output = outputs.get(i);
            FluidStack existing = tank.getFluid();
            // 罐里已有流体时必须同种才能叠；空罐也要查容量，否则 fill 会把超出部分静默丢掉
            if (!existing.isEmpty() && !FluidStack.isSameFluid(existing, output)) return false;
            if (tank.getSpace() < output.getAmount()) return false;
        }
        return true;
    }

    /**
     * 开一炉。
     *
     * <p><b>需求 #32</b>：基准时长 = 配方 {@code processing_time}；机器侧<b>不再</b>按转速
     * {@code speedLevel} 线性折算（旧实现让高转速接近瞬发），实际速度由 {@link ReactorRate}
     * 的速率因子 f 决定，并且保底 {@link ReactorRate#MIN_TICKS} tick。搅拌子由速率方程里的
     * {@link ReactorRate#STIRRING_MULTIPLIER} 表达（等价于旧的「时间减半」）。</p>
     */
    private void tryStartProcessing() {
        ReactorRecipe recipe = findRecipe();
        if (recipe == null) return;
        if (!canProcess(recipe)) return;
        currentRecipe = recipe;

        float factor = ReactorRate.factor(highestHeatLevel, getStructureSpeed(), recipe, hasStirringRod());
        rateFactor = factor;
        // processingDuration 仍是「配方基准 tick」（不含速率），progress / processingTime 才是实际进度与剩余
        processingDuration = Math.max(1, recipe.processingTime());
        processingTime = ReactorRate.remainingTicks(0f, recipe, factor);
        progress = 0f;
        setChanged();
        sendData();
    }

    /** 催化剂槽是否放着搅拌子（速率 ×2，见 {@link ReactorRate#STIRRING_MULTIPLIER}）。 */
    private boolean hasStirringRod() {
        return itemInventory.getStackInSlot(CATALYST_SLOT).is(SynthesisItems.STIRRING_ROD.get());
    }

    /**
     * 完成一批：<b>先检查所有产物是否都放得下</b>（物品输出槽 + 每个产物罐），放得下才扣输入、
     * 写产物并清零；放不下就停在 100% 等待（{@code processingTime} 保持 0、{@code progress} 保持 1f，
     * {@link #tick()} 下一 tick 会再次调用本方法重试）。
     *
     * <p>s4b 修复：旧实现无条件扣输入后直接 {@code outputTanks[i].fill(...)}，
     * 罐里空间不够时 Create 的 {@code fill} 只吃下能装的部分、超出部分静默丢弃。
     * 现在空间检查放在「消耗任何输入之前」，不满足就原路返回 —— 不消耗输入、不丢弃产物。
     */
    private void completeProcessing() {
        if (level == null || level.isClientSide) return;
        ReactorRecipe recipe = currentRecipe;
        if (recipe == null) {
            resetProcessing();
            return;
        }

        // ★ 产物空间守卫（改前没有）：任何一项放不下 → 停在 100% 等待，本 tick 不消耗、不丢弃
        if (!hasOutputSpace(recipe)) {
            processingTime = 0;
            progress = 1f;
            setChanged();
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

        // 消耗输入流体：按「实际物态」匹配（mol 配方喂气体 / 液化气消耗的物质的量相同，
        // 抽取的 mB 按罐里那股流体自己的 mol/桶 折算；旧 mB 配方抽原值）。
        // 完成瞬间重算一次抽取方案：tick 里 currentRecipeValid() 刚校验过，正常不会为 null；
        // 真有竞态则整批作废（不消耗、不产出），比「扣一半输入」安全。
        List<ReactorRecipe.FluidDraw> draws = recipe.matchFluidInputs(inputTankContents());
        if (draws == null) {
            resetProcessing();
            return;
        }
        for (ReactorRecipe.FluidDraw draw : draws) {
            SmartFluidTank tank = inputTanks[draw.tank()];
            tank.drain(draw.amountMb(), IFluidHandler.FluidAction.EXECUTE);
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
        // ===== 多方块（m4）：部件委托控制器，显示整结构数据 =====
        // 尺寸 / 容量 / 热 / 结构速度都只在 controller 上（m3），部件本地数据基本是空的；
        // 直接显示部件本地数据会让玩家误以为「结构里每一格都是独立的 1×1×1 反应器」。
        // 控制器解析不到（结构残缺 / 跨 chunk 未加载）或本格就是控制器时，保持原有单块信息展示。
        ReactorBlockEntity controller = getControllerBE();
        // controller.isController() 额外校验：只有真控制器才接受委托，避免异常状态下
        // （两个部件的 controller 互相指向）委托链成环导致栈溢出。
        if (controller != null && controller != this && controller.isController()) {
            return controller.addToGoggleTooltip(tooltip, isPlayerSneaking);
        }
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        PressureLevel pressure = getPressureLevel();
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.pressure",
                        Component.translatable("info.synthesis.reactor.pressure." + pressure.name)
                                .withStyle(pressure.color)).withStyle(ChatFormatting.GRAY)));

        // 需求 #28：热源行必须写清状态 —— 只有「燃烧中」的燃烧室算普通加热，只有 SEETHING 的燃烧室
        // 算超级加热，被动热/无热一律显示「无热源」。措辞见 heatSourceKey()。
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable(heatSourceKey(highestHeatLevel))));

        // ===== 结构信息（m4）：controller 在现有信息后追加 =====
        // 「结构 3×3×4（36 格）」：宽×宽×高（ConnectivityHandler 的正方截面方柱）
        int structureWidth = Math.max(1, getWidth());
        int structureHeight = Math.max(1, getHeight());
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.structure",
                                structureWidth, structureWidth, structureHeight, getBlockCount())
                        .withStyle(ChatFormatting.GRAY)));

        // 「每罐容量 64000 mB」：2 进 + 2 出共 4 个共享罐同容量（min(上限, 每块容量 × N)）
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.tank_capacity",
                                tankCapacityForBlocks(getBlockCount()))
                        .withStyle(ChatFormatting.GRAY)));

        // 需求 #28：被动热源（未点燃/无燃料的烈焰人燃烧室等）不算热源。玩家最常见的困惑是
        // 「我明明放了燃烧室怎么还是不热」——只在「检测到被动热但没有任何主动热」时提示一次。
        if (passiveHeat && highestHeatLevel == BlazeBurnerBlock.HeatLevel.NONE) {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.heat.passive_ignored")));
        }

        // 「结构速度 x RPM」：v3 起 = 所有加压阀上报转速的绝对值最大者（可为负，表示反向）
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.structure_speed",
                                String.format(Locale.ROOT, "%.1f", getStructureSpeed()))
                        .withStyle(ChatFormatting.GRAY)));

        // v3：没有加压阀 = 没有转速来源。hasValve 随同步包下发，客户端也能判断。
        if (!hasValve) {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.no_valve")
                            .withStyle(ChatFormatting.RED)));
        }

        // 需求 #32：处理中显示进度 + 速率因子 + 预估剩余；条件不足时另起一行提示「反应极慢」。
        // 注意条件不能写 currentRecipe != null：currentRecipe 只在服务端有，客户端护目镜永远看不到。
        if (processingTime > 0) {
            int pct = (int) (progress * 100);
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.progress", pct)
                            .withStyle(ChatFormatting.YELLOW)));
            addRateLines(tooltip);
        }

        // s4b：进度停在 100% 等产物空间（completeProcessing 的空间守卫会置 processingTime=0 / progress=1f）。
        // 客户端不同步 currentRecipe，所以这里按 processingTime/progress 判断、复用现有 no_space 文案
        // （不新增 lang 键，避免越界改 resources）。
        if (processingTime == 0 && progress >= 1f) {
            tooltip.add(Component.translatable("info.synthesis.reactor.no_space").withStyle(ChatFormatting.RED));
        }

        // ===== 未处理诊断 =====
        if (processingTime < 0) {
            ReactorRecipe candidate = findRecipe();
            // 与 canProcess / tick 同一判据：开工看「结构速度」而不是本格转速
            // （诊断判据只改这一处；尺寸/容量/结构速度等信息行已在上方统一展示，m4）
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

    /**
     * 需求 #32：处理中显示「反应速率 / 预估剩余」；条件不足（f &lt; 1）时明确提示「反应极慢」。
     *
     * <p>客户端不能自己算速率（配方条件 {@code currentRecipe} 不同步），直接读服务端每 tick
     * 同步下来的 {@link #rateFactor} 与剩余 tick 估计 {@link #processingTime}（NBT 键
     * {@code RateFactor} / {@code ProcessingTime}）。</p>
     */
    private void addRateLines(List<Component> tooltip) {
        tooltip.add(Component.literal(SPACING)
                .append(Component.translatable("info.synthesis.reactor.rate",
                        ReactorRate.formatFactor(rateFactor)).withStyle(ChatFormatting.GRAY)));
        if (rateFactor < 1f) {
            // 无热源是最常见的原因（f_heat 直接 0.001），单独给一条不用玩家自己推断
            String key = highestHeatLevel == BlazeBurnerBlock.HeatLevel.NONE
                    ? "info.synthesis.reactor.rate.slow.no_heat"
                    : "info.synthesis.reactor.rate.slow";
            tooltip.add(Component.translatable(key, ReactorRate.formatDuration(processingTime))
                    .withStyle(ChatFormatting.RED));
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.rate.hint")
                            .withStyle(ChatFormatting.DARK_GRAY)));
        } else {
            tooltip.add(Component.literal(SPACING)
                    .append(Component.translatable("info.synthesis.reactor.eta",
                            ReactorRate.formatDuration(processingTime)).withStyle(ChatFormatting.YELLOW)));
        }
    }

    private static String heatKey(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> "info.synthesis.reactor.heat.kindled";
            case SEETHING -> "info.synthesis.reactor.heat.seething";
            default -> "info.synthesis.reactor.heat.none";
        };
    }

    /**
     * 护目镜「热源」行的措辞（需求 #28）：kindled 必须写明「燃烧中」，便于玩家区分
     * 「未点燃/无燃料」的被动热（显示为无热源）与真正在燃烧的燃烧室。
     * 注意：{@link #heatKey} 仍给 JEI 配方标注用（「热度要求」），不要混用。
     */
    private static String heatSourceKey(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> "info.synthesis.reactor.heat.source.kindled";
            case SEETHING -> "info.synthesis.reactor.heat.source.seething";
            default -> "info.synthesis.reactor.heat.source.none";
        };
    }

    // ========== NBT ==========

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        // ===== 多方块容器数据（键名与 Create 储罐完全一致，便于对照排查）=====
        if (updateConnectivity) tag.putBoolean("Uninitialized", true);
        if (lastKnownPos != null) tag.put("LastKnownPos", NbtUtils.writeBlockPos(lastKnownPos));
        if (!isController()) tag.put("Controller", NbtUtils.writeBlockPos(controller));
        if (isController()) {
            tag.putInt("Size", width);
            tag.putInt("Height", height);
        }
        tag.putInt("ProcessingTime", processingTime);
        tag.putInt("ProcessingDuration", processingDuration);
        tag.putFloat("Progress", progress);
        // 需求 #32：速率因子 f 随同步包下发（护目镜显示「反应速率 / 预估剩余 / 条件不足」，
        // 客户端没有 currentRecipe，无法自己重算）。
        tag.putFloat("RateFactor", rateFactor);
        if (isController()) {
            // 结构速度由服务端算好随同步包下发（客户端算不准：阀可能未加载 / 转速未同步）。
            // 用 getter 而不是裸字段：缓存可能还没重算（valveSpeeds 刚被改过），
            // 直接写字段会把旧速度发给客户端。
            tag.putFloat("StructureSpeed", getStructureSpeed());
            // v3：护目镜「缺少加压阀」提示要在客户端判断，而 valveSpeeds 不同步 → 同步布尔量
            tag.putBoolean("HasValve", hasValve);
        }
        tag.put("ItemInventory", itemInventory.serializeNBT(registries));
        tag.putInt("HeatLevel", highestHeatLevel.ordinal());
        // 需求 #28：被动热源标记（仅护目镜提示用，与 HeatLevel 一起同步，客户端直接读）。
        // 旧版同步过的 "ActiveHeat"（主动热累加值）已废弃：热等级改按单格 findHeat 判定，不再累加。
        tag.putBoolean("PassiveHeat", passiveHeat);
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
        // ===== 多方块容器数据（与 Create 储罐键名一致）=====
        // 旧存档没有这些键：controller 读成 null、宽高缺省为 1 → 视为 1×1×1 控制器，
        // 行为与旧版单方块反应器完全一致（不崩、不重建结构）。
        updateConnectivity = tag.contains("Uninitialized");
        lastKnownPos = tag.contains("LastKnownPos")
                ? NbtUtils.readBlockPos(tag, "LastKnownPos").orElse(null)
                : null;
        controller = tag.contains("Controller")
                ? NbtUtils.readBlockPos(tag, "Controller").orElse(null)
                : null;
        if (isController()) {
            width = tag.contains("Size") ? Math.max(1, Math.min(MAX_WIDTH, tag.getInt("Size"))) : 1;
            height = tag.contains("Height") ? Math.max(1, Math.min(MAX_HEIGHT, tag.getInt("Height"))) : 1;
        } else {
            width = 1;
            height = 1;
        }
        processingTime = tag.getInt("ProcessingTime");
        processingDuration = tag.getInt("ProcessingDuration");
        progress = tag.getFloat("Progress");
        // 需求 #32：速率因子（旧存档没有该键 → 0，服务端下一次同步会覆盖；空闲时本来就是 0）
        rateFactor = tag.getFloat("RateFactor");
        if (tag.contains("ItemInventory")) {
            itemInventory.deserializeNBT(registries, tag.getCompound("ItemInventory"));
        }
        if (tag.contains("HeatLevel")) {
            highestHeatLevel = BlazeBurnerBlock.HeatLevel.values()[tag.getInt("HeatLevel")];
        }
        // 需求 #28：旧存档没有 PassiveHeat 键（或旧版只写了已废弃的 ActiveHeat）→ 默认无被动热，
        // 下一次 detectHeat 重算后覆盖。旧版 "ActiveHeat" 键直接忽略（热等级不再按累加值判定）。
        passiveHeat = tag.contains("PassiveHeat") && tag.getBoolean("PassiveHeat");
        // v3：护目镜提示用的「是否有加压阀」（旧存档 / 部件没有该键 → false，服务端会重新同步）
        hasValve = tag.contains("HasValve") && tag.getBoolean("HasValve");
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
        // m3：结构尺寸已从 NBT 读出 → 把控制器的 4 个共享罐容量对齐到 min(上限, 每块容量 × N)。
        // 旧存档没有 StructureSpeed / Size / Height 键 → 1×1×1 容量，行为与旧版一致。
        applyStructureCapacity();
        if (tag.contains("StructureSpeed")) {
            structureSpeed = tag.getFloat("StructureSpeed");
            structureSpeedDirty = false;   // 先采用服务端下发的值；本格转速变化时 onSpeedChanged 会再置脏
        } else {
            structureSpeedDirty = true;
        }
        // 注意：此时 controller 已从 NBT 读出 → 能力缓存按「控制器 / 部件」重新路由。
        // 部件在客户端可能还没拿到控制器 BE（跨 chunk 未同步），路由会走 0 兜底；
        // 之后收到控制器的包 / 结构回调时会再次 refreshCapability。
        refreshCapability();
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
