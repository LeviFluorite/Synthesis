package com.zhushi.synthesis.content.liquefier.column;

import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.recipe.LiquefactionFractionRecipe;
import com.zhushi.synthesis.recipe.LiquefactionRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 液化精馏柱数据 —— 挂在 <b>Create 流体储罐 controller</b> 的 {@link FluidTankBlockEntity} 上
 * （见 {@code mixin/FluidTankBlockEntityMixin}），储罐本身<b>一个方块都不替换</b>。
 *
 * <h2>2026-11-28 v3 数据结构（#15 容量分层）</h2>
 * <p>层罐<b>不再</b>是 controller 上的一整个 {@code FluidTank[]}，而是：
 * <ul>
 *   <li>每一格储罐 BE 自己持有一对罐（{@link LiquefierLayerTanks}）：
 *       <b>气体罐</b> + <b>液体罐</b>，容量都 = Create 单块储罐容量（默认 8000 mB）；</li>
 *   <li>controller 上的本类只保存：{@code active} / {@code width} / {@code height} /
 *       结构倍率（由宽高算出）/ 进度 / 每层气液快照（护目镜与客户端显示用）/ 每层换算零头；</li>
 *   <li>「一层」= 一个 Y 高度的 width×width 格；一层的气罐合计 8000×width²，
 *       液罐合计 8000×width²（= 旧实现「每层容量」，只是拆分到每格 BE 上）。</li>
 * </ul>
 *
 * <h2>#16 流向反转后的处理循环（每 tick，仅 controller 服务端）</h2>
 * <ol>
 *   <li><b>气体自下而上</b>：从 layer 0（最底层，管道在这里打气）开始逐层向上：
 *       本层气体按配方冷凝出液体<b>留在本层液罐</b>；没冷凝完的气体整层挪到上一层；</li>
 *   <li><b>液体自上而下</b>：最顶层进料/回流液 + 各层冷凝液，每层保留
 *       {@link #LIQUID_KEEP_RATIO} × 层液体容量，超出的部分溢流到下一层；每层都可被管道抽走；</li>
 *   <li>最顶层冷凝不完的余气留顶层气罐（等管道抽走）。</li>
 * </ol>
 * <p>每层每 tick 的冷凝预算 = 结构倍率 M × 配方进气量 / 配方时长 / 层数，
 * 于是整柱总吞吐仍等于 {@code 液化塔产率调整.md} 的「M × 单批产率」表
 * （M = 宽² ×（高-1），最小塔 1×1×2 = 1 倍，3×3×8 = 63 倍）。
 *
 * <h2>#15 纹理不跨层合并</h2>
 * <p>激活 / 结构变化时把整柱每个储罐格写成「每层独立 1 格高储罐段」：
 * {@code TOP = true 且 BOTTOM = true}（层高恒为 1，所以两者都 true），
 * 水平 {@code SHAPE} 仍交给 Create 按层内相邻连续性计算 —— 见
 * {@link #applyLayerBlockStates(Level, com.simibubi.create.content.fluids.tank.FluidTankBlockEntity)}。
 *
 * <h2>#17 护目镜</h2>
 * <p>本类现在会写进 NBT（旧实现只有 {@code ReactorData} 有 write 注入，LiquefierData 从来没写过，
 * 导致客户端永远拿到 {@code null} 数据 → 护目镜什么也不显示；这就是 #17 的根因）。
 */
public class LiquefierData {

    // ========== 结构限制 ==========

    /** 宽上限：Create 储罐本身就是 3 宽 */
    public static final int MAX_WIDTH = 3;
    /** 高上限：与配置 distillationColumnHeight 的默认 8 层一致 */
    public static final int MAX_HEIGHT = 8;
    /** 精馏柱最小高度：至少「进气层 + 冷凝层」两层 */
    public static final int MIN_HEIGHT = 2;

    private static final String SPACING = "    ";
    private static final int SYNC_RATE = 8;
    /** 单层单 tick 冷凝量上限（纯防御，正常配方远达不到） */
    private static final int MAX_GAS_PER_TICK = 1_000_000;
    /**
     * 每层液体的保留比例（#16 液体自上而下）：一层最多留 50% 液体容量，
     * 超出部分溢流到下一层。这样冷凝液会「留在本层」等管道抽取，
     * 同时顶层持续进料时又能逐层往下走。
     */
    private static final double LIQUID_KEEP_RATIO = 0.5d;

    private static final String TAG_ACTIVE = "Active";
    private static final String TAG_WIDTH = "Width";
    private static final String TAG_HEIGHT = "Height";
    private static final String TAG_PROGRESS = "Progress";
    private static final String TAG_CARRY = "Carry";
    private static final String TAG_GAS = "LayerGas";
    private static final String TAG_LIQUID = "LayerLiquid";
    private static final String TAG_FLUID = "Fluid";
    private static final String TAG_MODE = "Mode";
    private static final String TAG_VAPOR_CARRY = "VaporCarry";

    // ========== 宿主 ==========

    /** 宿主储罐 controller（构造 / NBT 反序列化 / 结构迁移时更新；不写进 NBT） */
    private FluidTankBlockEntity owner;

    // ========== 状态 ==========

    private boolean active;
    private int width = 1;
    private int height = MIN_HEIGHT;
    /** 处理进度（0..1，仅护目镜显示；按实际冷凝的进气批次累积） */
    private float progress;

    /** 每层液体的比例换算零头（避免 0.5 mB 被反复截断丢掉） */
    private double[] liquidCarry = new double[0];
    /** 每层「液体→气体」的比例换算零头（反向气化用） */
    private double[] vaporCarry = new double[0];
    /** 当前方向：AUTO 未定 / CONDENSE 冷凝（气→液）/ EVAPORATE 气化（液→气） */
    private Mode mode = Mode.AUTO;
    /** 每层气液快照（服务端每 tick 更新，写进 NBT 供客户端护目镜显示） */
    private LayerSnapshot[] snapshots = new LayerSnapshot[0];

    private int syncCooldown;
    /** 定期补建层罐（读档 / 结构外因丢罐时兜底），每 20 tick 一次 */
    private int ensureCooldown;

    // ========== 构造 ==========

    public LiquefierData(FluidTankBlockEntity owner) {
        this.owner = owner;
    }

    // ========== 查询 ==========

    /** 液化器方向。同一台机器既能把气体冷凝成液体，也能把液体气化成气体。 */
    public enum Mode { AUTO, CONDENSE, EVAPORATE }

    /** 当前方向（护目镜/调试用）。 */
    public Mode getMode() {
        return mode;
    }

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
        return height;
    }

    /**
     * 本数据当前挂载的 controller BE（结构迁移后由 {@link #rebind(FluidTankBlockEntity)} 更新）。
     *
     * <p><b>#18 幽灵方块深挖</b>：结构拆分时 Create 会先给旧 controller 调 {@code removeController}、
     * 再在下一 tick / 同 tick 的 formMulti 里给新 controller 调 {@code setController}。
     * 这一段窗口里「数据还活着、但 owner 已经不是当前结构的 controller」。
     * 所有对世界写方块状态的路径都必须先用 {@link #isOwnedBy(FluidTankBlockEntity)} 校验归属，
     * 否则就会拿旧 controller 的坐标/尺寸去覆盖新结构的方块状态（客户端显示与服务器不一致的根源）。
     */
    public FluidTankBlockEntity getOwner() {
        return owner;
    }

    /** 本数据是否仍由给定 BE 承载（不是它 → 说明结构已迁移或被拆掉，禁止再写世界）。 */
    public boolean isOwnedBy(FluidTankBlockEntity be) {
        return be != null && owner == be;
    }

    /** 每格单罐容量（mB） = Create 单块储罐容量（默认 8000，跟配置走）。 */
    public static int perBlockCapacity() {
        return Math.max(1, FluidTankBlockEntity.getCapacityMultiplier());
    }

    /** 每层容量 = 单块容量 × 宽² mB（每层的气罐、液罐各自都是这个容量）。 */
    public int getLayerCapacity() {
        int w = Math.max(1, width);
        return perBlockCapacity() * w * w;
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

    /**
     * 本格是否属于本柱声明的结构（严格校验，避免结构拆分后把相邻储罐/别的柱子当成自己人）。
     * 供 {@code FluidTankBlockEntityMixin#handlerForCapability} 能力路由使用。
     */
    public boolean isPartOfStructure(FluidTankBlockEntity be) {
        if (owner == null || be == null) return false;
        // 已从世界移除的 BE / 已经不再是 controller 的宿主：一律不算本柱成员
        // （#18 幽灵方块终局防御：拆掉的 controller 不能再把任何格子认成自己的结构）
        if (owner.isRemoved() || !owner.isController()) return false;
        if (be.isRemoved()) return false;
        if (!(be.getBlockState().getBlock() instanceof FluidTankBlock)) return false;
        BlockPos base = owner.getBlockPos();
        if (!be.getController().equals(base)) return false;
        BlockPos pos = be.getBlockPos();
        int dx = pos.getX() - base.getX();
        int dy = pos.getY() - base.getY();
        int dz = pos.getZ() - base.getZ();
        return dx >= 0 && dx < width && dz >= 0 && dz < width && dy >= 0 && dy < height;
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
        this.liquidCarry = new double[height];
        this.vaporCarry = new double[height];
        this.snapshots = new LayerSnapshot[height];
        this.progress = 0f;
        this.active = true;
        this.syncCooldown = 0;
        this.ensureCooldown = 20;

        Level level = owner.getLevel();
        if (level != null && !level.isClientSide && !owner.isRemoved()) {
            ensureStructureTanks(level);
            // 用 controller 上的**真实结构尺寸**写方块状态（不再用本类字段拼一个"声明尺寸"）
            applyLayerBlockStates(level, owner);
            refreshStructureCapabilities(level, 0, 0, width, height);
            updateSnapshots(level);
        }
        markDirty();
    }

    /**
     * 激活时把储罐原有流体迁进层罐（#16 流向反转后）：
     * 气体从<b>最底层</b>往上灌、液体从<b>最顶层</b>往下灌；
     * 装不下的部分退回 controller 原罐，避免凭空消失。
     */
    public void distributeInitialFluid(FluidStack fluid) {
        if (fluid.isEmpty()) return;
        Level level = owner.getLevel();
        if (level == null || level.isClientSide) return;
        FluidStack remaining = fluid.copy();
        boolean gas = LiquefierLayerFluidHandler.isGas(remaining);
        for (int i = 0; i < height && !remaining.isEmpty(); i++) {
            int layer = gas ? i : (height - 1 - i);
            LiquefierLayerStorage storage = LiquefierLayerStorage.of(level, owner.getBlockPos(), width, layer);
            if (storage == null) continue;
            int accepted = gas ? storage.fillGas(remaining) : storage.fillLiquid(remaining);
            if (accepted > 0) remaining.shrink(accepted);
        }
        if (!remaining.isEmpty()) {
            owner.getTankInventory().fill(remaining, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    // ========== tick（只由储罐 controller 调用，且只在服务端跑逻辑） ==========

    public void tick(FluidTankBlockEntity tank) {
        if (owner == null || tank == null) return;
        Level level = owner.getLevel();
        if (level == null || level.isClientSide) return;
        if (!active) return;
        // 兜底：数据应该随 controller 迁移（见 Mixin 的 setController 注入），
        // 若这里发现自己已不是 controller / 已被删除 / 脚下已不是储罐方块，
        // 停止一切世界写入（#18 幽灵方块防护：绝不往空气/别的方块上刷状态）
        if (owner.isRemoved() || !owner.isController()
                || !(owner.getBlockState().getBlock() instanceof FluidTankBlock)) {
            active = false;
            return;
        }

        int newWidth = Math.max(1, Math.min(MAX_WIDTH, tank.getWidth()));
        int newHeight = Math.max(0, Math.min(MAX_HEIGHT, tank.getHeight()));
        if (newHeight < MIN_HEIGHT) {
            // 结构已经拆到不足两层：不再是一条精馏柱，回收流体并恢复原版储罐外观。
            // （旧实现这里会把 height 夹到 2 继续「假装」是两层的柱子，是幽灵状态的来源之一）
            //
            // #18 深挖 · 关键顺序修正：**先把本类字段对齐到现存结构的真实宽高，再 deactivate()**。
            // 旧顺序用拆之前缓存的 height（可能是 8）去 restoreTankBlockStates，会把残存方块
            // 写成一栋"还没拆完"的错误 TOP/BOTTOM（表现为顶盖缺失/多层盖板，客户端看起来像
            // 拆掉的位置仍有一块方块）。对齐到 1×1（或现存真实尺寸）后，恢复出来的是
            // "它现在到底是什么结构"的正确外观。
            width = newWidth;
            height = Math.max(1, newHeight);
            deactivate();
            return;
        }

        boolean changed = false;
        if (newWidth != width || newHeight != height) {
            int oldWidth = width;
            int oldHeight = height;
            width = newWidth;
            height = newHeight;
            resizeLayers(level, oldWidth, oldHeight);
            applyLayerBlockStates(level, owner);
            refreshStructureCapabilities(level, oldWidth, oldHeight, width, height);
            ensureCooldown = 20;
            changed = true;
        } else if (ensureCooldown <= 0) {
            // 兜底：读档后 / 个别格子层罐缺失时周期性补建（不改变已有内容）
            ensureStructureTanks(level);
            ensureCooldown = 20;
        } else {
            ensureCooldown--;
        }

        changed |= tickColumn(level);
        // 快照只服务护目镜显示：每 tick 全量重建 72 格的副本没必要，有变化或每 4 tick 刷一次即可
        if (changed || level.getGameTime() % 4L == 0L) {
            updateSnapshots(level);
        }
        // 每格层罐的 BE 数据同步（#21 渲染用）：
        // 层罐挂在**每一格自己的 BE** 上，而 Create 的 sendData() 只发本 BE 的数据，
        // 非 controller 格不会自己发包 —— 不主动刷的话客户端只有区块首次下发时的旧 NBT，
        // 每格窗口液面会一直看不到液体（直到区块重载）。
        // 机器自身有变化时立刻刷；管道 fill/drain 这类绕过 tick 的变化靠每 8 tick 的周期刷兜底。
        // Create 的 FluidTankBlockEntity#sendData 自带 8 tick 节流（syncCooldown/queuedSync），不会每 tick 都真发。
        if (changed || level.getGameTime() % 8L == 0L) {
            syncLayerTankData(level);
        }

        if (changed) markDirty();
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
     * 停用本柱：把各格层罐里的流体尽量并回 controller 的 {@code tankInventory}
     * （恢复成普通 Create 储罐后仍然看得见），清掉层罐，恢复 Create 原版的顶层/底层外观。
     *
     * <p><b>#18 防御</b>：所有世界写入都要求「宿主仍在、仍是 controller、仍是储罐方块」。
     * 已从世界移除的 BE 一律不写方块状态（它脚下的方块已经被玩家拆掉/换成别的方块了，
     * 再写就是往空气/别的方块上刷状态，客户端会留下一块"拆不掉"的假方块）。
     */
    public void deactivate() {
        if (!active) return;
        Level level = owner == null ? null : owner.getLevel();
        boolean canTouchWorld = level != null && !level.isClientSide && owner != null
                && !owner.isRemoved() && owner.isController()
                && owner.getBlockState().getBlock() instanceof FluidTankBlock;
        if (canTouchWorld) {
            recoverLayersIntoInventory(level);
            // 用 controller 上的**真实结构尺寸**恢复（不再用本类里可能已经过期的 width/height）
            restoreTankBlockStates(level, owner);
            // 层罐已被清空/回收：把「没有层罐」这个结果也推给客户端，
            // 否则客户端会继续按旧 NBT 渲染窗户液面（直到区块重载）
            syncLayerTankData(level);
        }
        active = false;
        progress = 0f;
        liquidCarry = new double[0];
        vaporCarry = new double[0];
        mode = Mode.AUTO;
        snapshots = new LayerSnapshot[0];
        if (owner != null && !owner.isRemoved()) {
            markDirty();
        }
        if (canTouchWorld) {
            sendData();
        }
    }

    /**
     * <b>拆除专用停用</b>：controller 这一格正在被拆掉（BE 已被 {@code removeBlockEntity} 标记移除，
     * 方块已经被换成空气/别的方块），调用点见 {@code mixin/SmartBlockEntityMixin#synthesis$onRemoved}。
     *
     * <p>与 {@link #deactivate()} 的区别 —— 这是 #18 幽灵方块的关键一步：</p>
     * <ol>
     *   <li><b>绝不写方块状态</b>：本格已是空气；其余格子的 TOP/BOTTOM 由 Create 紧接着的
     *       {@code ConnectivityHandler.splitMulti()} → {@code removeController(true)} 统一重置成
     *       "单格储罐"，下一 tick 的 formMulti 再按新结构重算。我们插进来写只会用旧尺寸覆盖它。</li>
     *   <li><b>先把层罐流体并回 controller 的 tankInventory</b>：{@code splitMulti} 紧接着会按
     *       Create 原生逻辑把这部分流体分给残存格子；不回收就随 BE 一起消失。</li>
     *   <li><b>清掉每格层罐并向客户端补发包</b>：否则残存格子的 BE NBT 里还留着
     *       {@code SynthesisGasTank/SynthesisLiquidTank}，客户端窗户会一直画已经不存在的液体。</li>
     * </ol>
     * <p>调用时机：{@code SmartBlockEntity.setRemoved()} 内（chunkUnloaded=false 时才调 {@code remove()}），
     * 早于 Create 的 {@code splitMulti}，所以此时同柱其它格子的 controller 引用还指向本格、可以安全回收。</p>
     */
    public void deactivateForRemoval(Level level) {
        if (!active) return;
        if (owner != null && level != null && !level.isClientSide) {
            // ① 回收：此时同柱各格 controller 引用仍指向 owner，LiquefierLayerStorage 能取到层罐
            recoverLayersIntoInventory(level);
            // ② 层罐引用已清，给每一格补发一次 BE 数据包（Create 自带 8t 节流，不会刷屏）
            syncLayerTankData(level);
        }
        active = false;
        progress = 0f;
        liquidCarry = new double[0];
        snapshots = new LayerSnapshot[0];
        // 不 markDirty/sendData：宿主 BE 正在被移除，写它没有任何意义（也不该再碰 world）
    }

    /** 结构不再成立时，把结构内还存在的层罐流体并回 controller 原罐（best effort，只收一种流体）。 */
    private void recoverLayersIntoInventory(Level level) {
        BlockPos base = owner.getBlockPos();
        for (int y = 0; y < height; y++) {
            LiquefierLayerStorage storage = LiquefierLayerStorage.of(level, base, width, y);
            if (storage == null) continue;
            recoverIntoInventory(owner, storage.drainAllGas());
            recoverIntoInventory(owner, storage.drainAllLiquid());
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    BlockPos pos = base.offset(x, y, z);
                    if (level.getBlockEntity(pos) instanceof LiquefierLayerTanks layerTanks) {
                        layerTanks.synthesis$clearLayerTanks();
                    }
                }
            }
        }
    }

    private void recoverIntoInventory(FluidTankBlockEntity tank, List<FluidStack> fluids) {
        for (FluidStack fluid : fluids) {
            if (fluid.isEmpty()) continue;
            int accepted = tank.getTankInventory().fill(fluid.copy(), IFluidHandler.FluidAction.EXECUTE);
            if (accepted > 0) fluid.shrink(accepted);
        }
    }

    // ========== 每 tick 的柱内循环 ==========

    private boolean tickColumn(Level level) {
        BlockPos base = owner.getBlockPos();
        int h = height;
        LiquefierLayerStorage[] layers = new LiquefierLayerStorage[h];
        for (int y = 0; y < h; y++) {
            layers[y] = LiquefierLayerStorage.of(level, base, width, y);
        }
        updateMode(h, layers);
        boolean changed = false;
        if (mode == Mode.EVAPORATE) {
            // 反向：液体（从下层喂入）→ 气体（往上升、从顶层抽走）
            for (int y = 0; y < h; y++) {
                LiquefierLayerStorage current = layers[y];
                if (current == null) continue;
                changed |= evaporateLayer(level, y, current);
            }
        } else {
            // 正向：每层先冷凝，再把没冷凝完的气体整体抬到上一层
            for (int y = 0; y < h; y++) {
                LiquefierLayerStorage current = layers[y];
                if (current == null) continue;
                changed |= condenseLayer(level, y, current);
            }
        }
        // 气体始终自下而上（两个方向都适用：气化出来的气体靠这条往上走）
        for (int y = 0; y < h - 1; y++) {
            if (layers[y] == null || layers[y + 1] == null) continue;
            changed |= layers[y].moveGasTo(layers[y + 1]) > 0;
        }
        // 液体自上而下：每层只保留 LIQUID_KEEP_RATIO 的液体容量，超出溢流到下一层
        for (int y = h - 1; y > 0; y--) {
            if (layers[y] == null || layers[y - 1] == null) continue;
            int keep = Math.max(1, (int) (layers[y].liquidCapacity() * LIQUID_KEEP_RATIO));
            changed |= layers[y].moveLiquidExcessTo(layers[y - 1], keep) > 0;
        }
        return changed;
    }

    /**
     * 方向判定（带回滞，避免两种模式来回抖）：
     * <ul>
     *   <li>顶层有气体 → 这是「进气」或气化产物；若底部还有液体且当前不是冷凝，就切气化；</li>
     *   <li>当前在气化：底部液体没抽干就一直气化（哪怕气体已经堆到顶层）；</li>
     *   <li>当前在冷凝：只要顶部还有气体就继续冷凝（产物液体堆在底部也不会被自己气化回去）。</li>
     * </ul>
     */
    private void updateMode(int h, LiquefierLayerStorage[] layers) {
        if (h <= 0) return;
        boolean topGas = layers[h - 1] != null && layers[h - 1].hasGas();
        boolean bottomLiquid = layers[0] != null && !layers[0].snapshotLiquid().isEmpty();
        if (mode == Mode.EVAPORATE) {
            if (!bottomLiquid && topGas) mode = Mode.CONDENSE;
        } else if (mode == Mode.CONDENSE) {
            if (!topGas && bottomLiquid) mode = Mode.EVAPORATE;
        } else {
            mode = topGas ? Mode.CONDENSE : (bottomLiquid ? Mode.EVAPORATE : Mode.CONDENSE);
        }
    }

    /**
     * 某一层的气化结算（冷凝的反向）：拿本层第一种液体，找「它的产物就是这种液体」的液化配方，
     * 按配方比例把液体变回气体，写回本层气罐；气体在 {@link #tickColumn} 里继续往上走。
     */
    private boolean evaporateLayer(Level level, int layer, LiquefierLayerStorage storage) {
        FluidStack liquid = storage.snapshotLiquid().copy();
        if (liquid.isEmpty()) return false;

        LiquefactionRecipe recipe = findVaporizeRecipe(level, liquid);
        if (recipe == null) return false;
        FluidStack gasProduct = recipe.input().copy();       // 液化配方的「输入」= 气化产物
        int liquidInput = recipe.output().getAmount();       // 液化配方的「输出」= 气化原料
        int gasAmountPerBatch = gasProduct.getAmount();
        if (liquidInput <= 0 || gasAmountPerBatch <= 0) return false;

        double carry = layer < vaporCarry.length ? vaporCarry[layer] : 0d;
        int budget = perLayerLiquidBudget(liquidInput, recipe.processingTime(), layer);
        int gasSpace = storage.spaceForGas(gasProduct);
        int maxBySpace = (int) Math.floor((double) gasSpace * liquidInput / gasAmountPerBatch);
        int convert = Math.min(Math.min(storage.liquidAmountOf(liquid), budget), Math.max(0, maxBySpace));
        if (convert <= 0) return false;

        int drained = storage.drainLiquid(liquid, convert);
        if (drained <= 0) return false;

        double exact = (double) drained * gasAmountPerBatch / liquidInput + carry;
        int gasAmount = (int) Math.floor(exact + 1e-9d);
        if (layer < vaporCarry.length) {
            vaporCarry[layer] = Math.max(0d, Math.min(1d, exact - gasAmount));
        }
        if (gasAmount > 0) {
            storage.fillGas(new FluidStack(gasProduct.getFluid(), gasAmount));
        }
        progress += (float) drained / liquidInput;
        if (progress >= 1f) progress -= (float) Math.floor(progress);
        return true;
    }

    /** 找「产物是指定液体」的液化配方（气化的反向查询）。 */
    @Nullable
    private LiquefactionRecipe findVaporizeRecipe(Level level, FluidStack liquid) {
        if (level == null || liquid.isEmpty()) return null;
        for (RecipeHolder<LiquefactionRecipe> holder :
                level.getRecipeManager().getAllRecipesFor(SynthesisRecipes.LIQUEFACTION_TYPE.get())) {
            LiquefactionRecipe recipe = holder.value();
            if (recipe.output().getFluid() == liquid.getFluid()) {
                return recipe;
            }
        }
        return null;
    }

    /** 每层每 tick 可气化的液体量（mB）= 结构倍率 × 每批液体 / 时长，按层均分。 */
    private int perLayerLiquidBudget(int liquidAmount, int processingTime, int layer) {
        long total = (long) getStructureMultiplier() * Math.max(1, liquidAmount)
                / Math.max(1, processingTime);
        if (total <= 0) return layer == 0 ? 1 : 0;
        long base = total / Math.max(1, height);
        long remainder = total % Math.max(1, height);
        long quota = base + (layer < remainder ? 1L : 0L);
        return (int) Math.max(0L, Math.min(MAX_GAS_PER_TICK, quota));
    }

    /**
     * 某一层的冷凝结算：按本层第一种气体找配方（分层分离配方优先），
     * 本 tick 最多冷凝 {@code 每层预算} 的进气，按配方比例把液体写进本层液罐。
     * 冷凝液「留在本层」——这是 #16 的核心语义。
     */
    private boolean condenseLayer(Level level, int layer, LiquefierLayerStorage storage) {
        // FluidTank#getFluid 返回内部对象、drain 会原地 shrink，先 copy 再用于匹配/计量
        FluidStack gas = storage.firstGas().copy();
        if (gas.isEmpty()) return false;

        FluidStack product;
        int inputAmount;
        int processingTime;
        LiquefactionFractionRecipe fraction = findFractionRecipe(level, gas);
        if (fraction != null) {
            // 分层分离：只有配方列出的层出液，其余层气体原样穿过（继续向上）
            product = fraction.outputForLayer(layer);
            inputAmount = fraction.inputAmount();
            processingTime = fraction.processingTime();
        } else {
            LiquefactionRecipe recipe = findRecipe(level, gas);
            if (recipe == null) return false;
            product = recipe.output();
            inputAmount = recipe.input().getAmount();
            processingTime = recipe.processingTime();
        }
        if (product.isEmpty() || inputAmount <= 0 || product.getAmount() <= 0) return false;

        double carry = layer < liquidCarry.length ? liquidCarry[layer] : 0d;
        int budget = perLayerGasBudget(inputAmount, processingTime, layer);
        // 液罐空间能容纳的进气上限（不含零头，保证 floor(进气×产出/进气 + carry) <= 可填空间，
        // 不会出现「吞了气却没地方出液」把气体凭空消耗掉）
        int liquidSpace = storage.liquidSpaceFor(product);
        int maxBySpace = (int) Math.floor((double) liquidSpace * inputAmount / product.getAmount());
        int convert = Math.min(Math.min(storage.gasAmountOf(gas), budget), Math.max(0, maxBySpace));
        if (convert <= 0) return false;

        int drained = storage.drainGas(gas, convert);
        if (drained <= 0) return false;

        double exact = (double) drained * product.getAmount() / inputAmount + carry;
        int liquidAmount = (int) Math.floor(exact + 1e-9d);
        if (layer < liquidCarry.length) {
            liquidCarry[layer] = Math.max(0d, Math.min(1d, exact - liquidAmount));
        }
        if (liquidAmount > 0) {
            int accepted = storage.fillLiquid(new FluidStack(product.getFluid(), liquidAmount));
            if (accepted < liquidAmount) {
                // 兜底（理论上 maxBySpace 已保证放得下）：放不下的部分折回气体，不凭空吞料
                int refund = (int) Math.ceil((double) (liquidAmount - accepted)
                        * inputAmount / product.getAmount());
                if (refund > 0) {
                    storage.fillGas(new FluidStack(gas.getFluid(), Math.min(refund, drained)));
                }
            }
        }
        progress += (float) drained / inputAmount;
        if (progress >= 1f) progress -= (float) Math.floor(progress);
        return true;
    }

    /**
     * 整柱每 tick 可冷凝的进气量（mB）= 结构倍率 M × 配方进气量 / 配方时长。
     * 与 {@code 液化塔产率调整.md} 的产率表一致（1×1×2 = 1 倍，3×3×8 = 63 倍）。
     */
    private int columnGasBudget(int inputAmount, int processingTime) {
        long total = (long) getStructureMultiplier() * Math.max(1, inputAmount)
                / Math.max(1, processingTime);
        return (int) Math.max(1L, Math.min(MAX_GAS_PER_TICK, total));
    }

    /**
     * 某一层每 tick 可冷凝的进气量：把整柱预算按层数均分，余数给下面几层
     * （这样「整柱合计」严格等于 {@link #columnGasBudget}，不会因为层层 max(1) 而翻倍）。
     */
    private int perLayerGasBudget(int inputAmount, int processingTime, int layer) {
        long total = (long) getStructureMultiplier() * Math.max(1, inputAmount)
                / Math.max(1, processingTime);
        if (total <= 0) return layer == 0 ? 1 : 0;
        long base = total / Math.max(1, height);
        long remainder = total % Math.max(1, height);
        long quota = base + (layer < remainder ? 1L : 0L);
        return (int) Math.max(0L, Math.min(MAX_GAS_PER_TICK, quota));
    }

    // ========== 结构变化：按 Y 重新分配层罐内容 ==========

    /**
     * 结构宽高变化后把层罐内容「按 Y 重新分配」：
     * 先把新结构里仍然存在的每一层内容抽干汇总，再按层号回填到新结构；
     * 高出来（层数变少）的部分并进新的顶层（气体）/ 顶层液罐（液体，之后自然向下溢流）；
     * 实在装不下的并回 controller 原罐，不凭空消失。
     */
    private void resizeLayers(Level level, int oldWidth, int oldHeight) {
        BlockPos base = owner.getBlockPos();
        int scanHeight = Math.max(oldHeight, height);
        List<List<FluidStack>> gasByLayer = new ArrayList<>(scanHeight);
        List<List<FluidStack>> liquidByLayer = new ArrayList<>(scanHeight);
        for (int y = 0; y < scanHeight; y++) {
            LiquefierLayerStorage storage = LiquefierLayerStorage.of(level, base, width, y);
            gasByLayer.add(storage == null ? List.of() : storage.drainAllGas());
            liquidByLayer.add(storage == null ? List.of() : storage.drainAllLiquid());
        }
        liquidCarry = Arrays.copyOf(liquidCarry, height);
        ensureStructureTanks(level);

        for (int y = 0; y < height; y++) {
            for (FluidStack gas : gasByLayer.get(y)) fillLayerGas(level, y, gas);
            for (FluidStack liquid : liquidByLayer.get(y)) fillLayerLiquid(level, y, liquid);
        }
        // 层数变少：多出来的高层并进新的顶层（气体向上、液体下溢都会自然继续走）
        for (int y = height; y < scanHeight; y++) {
            for (FluidStack gas : gasByLayer.get(y)) fillLayerGas(level, height - 1, gas);
            for (FluidStack liquid : liquidByLayer.get(y)) fillLayerLiquid(level, height - 1, liquid);
        }
        updateSnapshots(level);
    }

    /** 从第 {@code startLayer} 层开始往上填气体，超出柱顶的并回 controller 原罐。 */
    private void fillLayerGas(Level level, int startLayer, FluidStack stack) {
        if (stack.isEmpty()) return;
        FluidStack remaining = stack.copy();
        BlockPos base = owner.getBlockPos();
        for (int y = Math.max(0, startLayer); y < height && !remaining.isEmpty(); y++) {
            LiquefierLayerStorage storage = LiquefierLayerStorage.of(level, base, width, y);
            if (storage == null) continue;
            remaining.shrink(storage.fillGas(remaining));
        }
        if (!remaining.isEmpty()) recoverIntoInventory(owner, List.of(remaining));
    }

    /** 从第 {@code startLayer} 层开始往下填液体，超出柱底的并回 controller 原罐。 */
    private void fillLayerLiquid(Level level, int startLayer, FluidStack stack) {
        if (stack.isEmpty()) return;
        FluidStack remaining = stack.copy();
        BlockPos base = owner.getBlockPos();
        for (int y = Math.min(height - 1, startLayer); y >= 0 && !remaining.isEmpty(); y--) {
            LiquefierLayerStorage storage = LiquefierLayerStorage.of(level, base, width, y);
            if (storage == null) continue;
            remaining.shrink(storage.fillLiquid(remaining));
        }
        if (!remaining.isEmpty()) recoverIntoInventory(owner, List.of(remaining));
    }

    /** 给当前结构每一格 BE 建层罐（新加入结构的格子）。 */
    private void ensureStructureTanks(Level level) {
        BlockPos base = owner.getBlockPos();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    BlockEntity be = level.getBlockEntity(base.offset(x, y, z));
                    if (be instanceof LiquefierLayerTanks layerTanks) {
                        layerTanks.synthesis$ensureLayerTanks();
                    }
                }
            }
        }
    }

    /**
     * 把本柱每一格层罐的 BE 数据同步给客户端（#21「每格窗口液面」渲染依赖它）。
     *
     * <p>层罐按 #15 挂在<b>每一格自己的 BE</b> 上，而 Create 的 {@code sendData()} 只发本 BE 的数据；
     * 非 controller 格平时没有发包时机，客户端上它们的层罐会停留在「区块首次下发时的旧 NBT」，
     * 表现就是窗户里看不到液体（直到区块重载）。这里由 controller 统一替结构内每一格发包，
     * Create 自带的 8 tick 节流（{@code syncCooldown}/{@code queuedSync}）会合并重复请求。
     * controller 自己那格不在这里发 —— 由 tick 末尾的 {@link #sendData()} 统一处理。
     */
    private void syncLayerTankData(Level level) {
        if (level == null || owner == null) return;
        // 用 controller 的实时尺寸（拆/合过程中 data 字段可能还停在旧尺寸，用旧尺寸遍历会漏格）
        int[] dims = liveDims(owner);
        int w = dims == null ? Math.max(1, width) : dims[0];
        int h = dims == null ? Math.max(1, height) : dims[1];
        BlockPos base = owner.getBlockPos();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < w; z++) {
                    BlockEntity be = level.getBlockEntity(base.offset(x, y, z));
                    if (!(be instanceof FluidTankBlockEntity tankBE) || tankBE == owner) continue;
                    if (!tankBE.getController().equals(base)) continue;
                    tankBE.sendData();
                }
            }
        }
    }

    /**
     * 刷新结构内每一格的层能力缓存（并 invalidation 对外能力缓存）。
     * 结构变化后必须立刻做：管道/漏斗/机械臂可能贴在任意一格，且缓存了旧的能力视图。
     */
    private void refreshStructureCapabilities(Level level, int oldWidth, int oldHeight,
                                              int newWidth, int newHeight) {
        BlockPos base = owner.getBlockPos();
        int scanWidth = Math.max(Math.max(1, oldWidth), Math.max(1, newWidth));
        int scanHeight = Math.max(Math.max(1, oldHeight), Math.max(1, newHeight));
        for (int y = 0; y < scanHeight; y++) {
            for (int x = 0; x < scanWidth; x++) {
                for (int z = 0; z < scanWidth; z++) {
                    BlockPos pos = base.offset(x, y, z);
                    if (level.getBlockEntity(pos) instanceof LiquefierLayerRefresher refresher) {
                        refresher.synthesis$refreshLayerCapability();
                    }
                    level.invalidateCapabilities(pos);
                }
            }
        }
    }

    // ========== 方块状态（#15 每层独立纹理） ==========

    /**
     * 把整柱每个 Create 储罐格写成「每层是一段独立的 1 格高储罐」：
     * 每格都 {@code TOP = true、BOTTOM = true}（层高恒为 1，所以上下都要封口），
     * 水平 {@code SHAPE}（窗户/实心）保持 Create 自己按层内相邻连续性算出的值不动。
     *
     * <p><b>安全约束（#18 幽灵方块）</b>：只在服务端跑；只改「当前方块仍是 Create 储罐、
     * 且 BE 属于本 controller 结构、且坐标在<b>controller 上的真实尺寸</b>内」的格子；
     * 用 flag 2（只发客户端、不触发邻居 updateShape），因此<b>不可能</b>在空气位置写出方块。</p>
     *
     * <p><b>为什么不传入 width/height 参数（2026-11-28 第二轮修正）</b>：结构拆分/重组时
     * Create 的 {@code notifyMultiUpdated()} 会在**同 tick** 内被调用，而 {@code LiquefierData}
     * 的 width/height 要到 controller 下一次 {@code tick()} 才更新。旧实现拿 data 里过期的
     * width/height 去遍历，一边是旧尺寸、一边是新结构，会写出"结构已经不存在的那几格"
     * 的 TOP/BOTTOM（被成员校验挡掉是运气，挡不掉就是错状态）。现在一律以 controller BE
     * 上的实时 width/height 为准 —— 它和方块/结构永远同源。</p>
     */
    public static void applyLayerBlockStates(Level level, FluidTankBlockEntity controller) {
        int[] dims = liveDims(controller);
        if (level == null || level.isClientSide || dims == null) return;
        int width = dims[0];
        int height = dims[1];
        BlockPos base = controller.getBlockPos();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    setTankCaps(level, base, base.offset(x, y, z), true, true);
                }
            }
        }
    }

    /**
     * 停用后恢复 Create 原版整列外观：只有最顶一格 TOP=true、最底一格 BOTTOM=true。
     *
     * <p>尺寸同样取 controller 的实时宽高（见 {@link #applyLayerBlockStates} 的说明）；
     * 已经是 1×1（整柱拆到只剩一格）时恢复结果就是 Create 单格储罐的 TOP=BOTTOM=true。</p>
     */
    public static void restoreTankBlockStates(Level level, FluidTankBlockEntity controller) {
        int[] dims = liveDims(controller);
        if (level == null || level.isClientSide || dims == null) return;
        int width = dims[0];
        int height = dims[1];
        BlockPos base = controller.getBlockPos();
        for (int y = 0; y < height; y++) {
            boolean top = y == height - 1;
            boolean bottom = y == 0;
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    setTankCaps(level, base, base.offset(x, y, z), top, bottom);
                }
            }
        }
    }

    /**
     * 取 controller BE 上<b>实时</b>（已夹到本模组上限）的 {width, height}；
     * controller 无效/已被移除/方块已不是储罐时返回 {@code null}，调用方直接放弃本次世界写入。
     */
    @Nullable
    private static int[] liveDims(@Nullable FluidTankBlockEntity controller) {
        if (controller == null || controller.isRemoved()) return null;
        if (!(controller.getBlockState().getBlock() instanceof FluidTankBlock)) return null;
        int width = Math.max(1, Math.min(MAX_WIDTH, controller.getWidth()));
        int height = Math.max(1, Math.min(MAX_HEIGHT, controller.getHeight()));
        // 不是 controller 的 BE（结构迁移窗口期）不做整柱写入：它自己那一格的尺寸没有意义
        if (!controller.isController()) {
            return new int[]{1, 1};
        }
        return new int[]{width, height};
    }

    /**
     * 单格 TOP/BOTTOM 写入 —— <b>唯一的方块状态写入口</b>，所有防御集中在这里：
     * <ol>
     *   <li>必须服务端；坐标所在区块必须已加载（{@code level.isLoaded(pos)}，顺带避免加载区块）；</li>
     *   <li>该坐标当前方块必须仍是 Create 储罐；</li>
     *   <li>BE 必须存在、未被移除、且缓存状态与区块状态一致（防止 BE 被换掉但残留引用）；</li>
     *   <li>BE 的 controller 必须仍是给定 controller（结构拆分后残留在旧坐标的 BE 一律不写）。</li>
     * </ol>
     * 任一条不满足就静默跳过 —— 宁可少写一块状态，也绝不往空气/别人的结构上写。
     */
    private static void setTankCaps(Level level, BlockPos controllerPos, BlockPos pos,
                                    boolean top, boolean bottom) {
        if (level == null || level.isClientSide || pos == null) return;
        if (!level.isLoaded(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof FluidTankBlock)) return;
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof FluidTankBlockEntity tank) || tank.isRemoved()) return;
        // BE 缓存状态必须与区块里的真实状态一致；不一致说明这一格正在被替换（拆/放/换方块），
        // 本轮不写，等结构稳定后的下一次 tick 再写（避免和同 tick 的方块更新打架）。
        if (!tank.getBlockState().equals(state)) return;
        if (!tank.getController().equals(controllerPos)) return;
        BlockState newState = state
                .setValue(FluidTankBlock.TOP, top)
                .setValue(FluidTankBlock.BOTTOM, bottom);
        if (!newState.equals(state)) {
            // flag 2 = 只同步客户端，不做邻居形状更新：不会触发 updateShape 连锁，也不会重建方块
            level.setBlock(pos, newState, 2);
        }
    }

    // ========== 每层快照（护目镜 / 客户端同步） ==========

    private void updateSnapshots(Level level) {
        if (level == null) return;
        LayerSnapshot[] next = new LayerSnapshot[height];
        BlockPos base = owner.getBlockPos();
        for (int y = 0; y < height; y++) {
            LiquefierLayerStorage storage = LiquefierLayerStorage.of(level, base, width, y);
            if (storage == null) {
                next[y] = LayerSnapshot.EMPTY;
            } else {
                next[y] = new LayerSnapshot(storage.snapshotGas().copy(), storage.snapshotLiquid().copy());
            }
        }
        snapshots = next;
    }

    /** 单层气液快照（护目镜用；空栈表示该层没有该相）。 */
    public record LayerSnapshot(FluidStack gas, FluidStack liquid) {
        public static final LayerSnapshot EMPTY = new LayerSnapshot(FluidStack.EMPTY, FluidStack.EMPTY);

        public boolean isEmpty() {
            return gas.isEmpty() && liquid.isEmpty();
        }
    }

    /**
     * 单层气液快照只读访问器（越界/未初始化返回 {@link LayerSnapshot#EMPTY}）。
     * 玻璃窗口渲染 / 调试可用；机器逻辑请用 {@link LiquefierLayerStorage} 直接读每格层罐。
     */
    public LayerSnapshot getLayerSnapshot(int layer) {
        if (layer < 0 || layer >= snapshots.length || snapshots[layer] == null) {
            return LayerSnapshot.EMPTY;
        }
        return snapshots[layer];
    }

    /**
     * 强制把结构内每格的层罐数据推给客户端（激活灌流 / 结构迁移 / 停用回收后调用）。
     * tick 里还有「有变化 + 每 8 tick」的周期同步；这里用于那些不等周期、需要立刻刷新客户端的时机。
     */
    public void syncLayerTanksToClients() {
        if (owner == null || owner.isRemoved()) return;
        Level level = owner.getLevel();
        if (level == null || level.isClientSide) return;
        syncLayerTankData(level);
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

    /** 护目镜「当前配方」：从下往上找第一层能匹配配方的不空气体。 */
    @Nullable
    private LiquefactionRecipe findCurrentRecipe(Level level) {
        if (level == null) return null;
        for (int layer = 0; layer < snapshots.length; layer++) {
            LayerSnapshot snapshot = snapshots[layer];
            if (snapshot == null) continue;
            FluidStack fluid = snapshot.gas();
            if (fluid.isEmpty()) continue;
            LiquefactionRecipe recipe = findRecipe(level, fluid);
            if (recipe != null) return recipe;
        }
        return null;
    }

    @Nullable
    private LiquefactionFractionRecipe findCurrentFractionRecipe(Level level) {
        if (level == null) return null;
        for (int layer = 0; layer < snapshots.length; layer++) {
            LayerSnapshot snapshot = snapshots[layer];
            if (snapshot == null) continue;
            FluidStack fluid = snapshot.gas();
            if (fluid.isEmpty()) continue;
            LiquefactionFractionRecipe recipe = findFractionRecipe(level, fluid);
            if (recipe != null) return recipe;
        }
        return null;
    }

    // ========== 护目镜（#17） ==========

    /**
     * 护目镜追加信息（结构 / 结构倍率 / 每层气液量 / 当前配方）。
     * Mixin 的 {@code addToGoggleTooltip} RETURN 处调用；数据来自 NBT 同步来的快照，
     * 所以客户端也能正确显示（旧实现缺 write 注入 → 客户端永远是 null → 什么都不显示）。
     */
    public void addToGoggleTooltip(List<Component> tooltip) {
        if (!active) return;
        Level level = owner.getLevel();
        int w = Math.max(1, width);
        int h = Math.max(MIN_HEIGHT, height);
        int perLayerCapacity = getLayerCapacity();

        tooltip.add(Component.literal(SPACING + "液化精馏柱").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal(SPACING + "结构: " + w + "×" + w + "×" + h
                        + "（" + (w * w * h) + " 格 / " + h + " 层）")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(SPACING + "结构倍率: ×" + getStructureMultiplier())
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal(SPACING + "每层容量: 气 " + perLayerCapacity
                        + " mB + 液 " + perLayerCapacity + " mB")
                .withStyle(ChatFormatting.GRAY));

        for (int layer = h - 1; layer >= 0; layer--) {
            String role = layer == 0 ? "进气层" : layer == h - 1 ? "排气层" : "冷凝层";
            LayerSnapshot snapshot = layer < snapshots.length && snapshots[layer] != null
                    ? snapshots[layer] : LayerSnapshot.EMPTY;
            tooltip.add(Component.literal(SPACING + "第" + (layer + 1) + "层（" + role + "）")
                    .withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal(SPACING + SPACING + "气: "
                            + fluidLine(snapshot.gas(), perLayerCapacity))
                    .withStyle(snapshot.gas().isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.GOLD));
            tooltip.add(Component.literal(SPACING + SPACING + "液: "
                            + fluidLine(snapshot.liquid(), perLayerCapacity))
                    .withStyle(snapshot.liquid().isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.GOLD));
        }

        tooltip.add(Component.literal(SPACING + "方向: "
                        + (mode == Mode.EVAPORATE ? "气化（下进液、上出气）" : "冷凝（上进气、下出液）"))
                .withStyle(ChatFormatting.AQUA));
        if (level != null) {
            addRecipeTooltip(tooltip, level);
        }
    }

    private void addRecipeTooltip(List<Component> tooltip, Level level) {
        LiquefactionFractionRecipe fraction = findCurrentFractionRecipe(level);
        if (fraction != null) {
            tooltip.add(Component.literal(SPACING + "当前配方: 分层分离（" + fraction.layers().size()
                            + " 层产物，整柱预算 "
                            + String.format(Locale.ROOT, "%.1f",
                            (double) columnGasBudget(fraction.inputAmount(), fraction.processingTime()))
                            + " mB/t 进气）")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        LiquefactionRecipe recipe = findCurrentRecipe(level);
        if (recipe == null) {
            tooltip.add(Component.literal(SPACING + "当前配方: 无（层内气体不匹配液化配方）")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        String inputName = Component.translatable(recipe.input().getFluid().getFluidType()
                .getDescriptionId(recipe.input())).getString();
        String outputName = Component.translatable(recipe.output().getFluid().getFluidType()
                .getDescriptionId(recipe.output())).getString();
        double gasPerTick = (double) columnGasBudget(recipe.input().getAmount(), recipe.processingTime());
        tooltip.add(Component.literal(SPACING + "当前配方: " + inputName + " → " + outputName
                        + "（整柱预算 " + String.format(Locale.ROOT, "%.1f", gasPerTick) + " mB/t 进气）")
                .withStyle(ChatFormatting.GRAY));
    }

    private static String fluidLine(FluidStack fluid, int capacity) {
        if (fluid.isEmpty()) return "空";
        String name = Component.translatable(fluid.getFluid().getFluidType().getDescriptionId(fluid))
                .getString();
        return name + " " + fluid.getAmount() + "/" + capacity + " mB";
    }

    // ========== NBT ==========

    /** 序列化（controller 专有；层罐内容由每格 BE 各自写，见 Mixin）。 */
    public CompoundTag write(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(TAG_ACTIVE, active);
        tag.putInt(TAG_WIDTH, width);
        tag.putInt(TAG_HEIGHT, height);
        tag.putFloat(TAG_PROGRESS, progress);
        ListTag carryTag = new ListTag();
        for (double carry : liquidCarry) {
            carryTag.add(DoubleTag.valueOf(carry));
        }
        tag.put(TAG_CARRY, carryTag);
        ListTag gasLayers = new ListTag();
        ListTag liquidLayers = new ListTag();
        for (int i = 0; i < height; i++) {
            LayerSnapshot snapshot = i < snapshots.length && snapshots[i] != null
                    ? snapshots[i] : LayerSnapshot.EMPTY;
            CompoundTag gasTag = new CompoundTag();
            if (!snapshot.gas().isEmpty()) gasTag.put(TAG_FLUID, snapshot.gas().save(registries));
            gasLayers.add(gasTag);
            CompoundTag liquidTag = new CompoundTag();
            if (!snapshot.liquid().isEmpty()) liquidTag.put(TAG_FLUID, snapshot.liquid().save(registries));
            liquidLayers.add(liquidTag);
        }
        tag.putString(TAG_MODE, mode.name());
        ListTag vaporTag = new ListTag();
        for (double carry : vaporCarry) {
            vaporTag.add(DoubleTag.valueOf(carry));
        }
        tag.put(TAG_VAPOR_CARRY, vaporTag);
        tag.put(TAG_GAS, gasLayers);
        tag.put(TAG_LIQUID, liquidLayers);
        return tag;
    }

    /** 反序列化（服务端读档 / 客户端同步都走这里）。{@code owner} 由 Mixin 提供。 */
    public static LiquefierData read(HolderLookup.Provider registries, CompoundTag tag,
                                     FluidTankBlockEntity owner) {
        LiquefierData data = new LiquefierData(owner);
        data.active = tag.getBoolean(TAG_ACTIVE);
        data.width = Math.max(1, Math.min(MAX_WIDTH, tag.getInt(TAG_WIDTH)));
        data.height = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, tag.getInt(TAG_HEIGHT)));
        data.progress = tag.getFloat(TAG_PROGRESS);
        ListTag carryTag = tag.getList(TAG_CARRY, Tag.TAG_DOUBLE);
        data.liquidCarry = new double[data.height];
        for (int i = 0; i < Math.min(carryTag.size(), data.liquidCarry.length); i++) {
            data.liquidCarry[i] = Math.max(0d, Math.min(1d, carryTag.getDouble(i)));
        }
        try {
            data.mode = Mode.valueOf(tag.getString(TAG_MODE));
        } catch (IllegalArgumentException ignored) {
            data.mode = Mode.AUTO;
        }
        ListTag vaporTag = tag.getList(TAG_VAPOR_CARRY, Tag.TAG_DOUBLE);
        data.vaporCarry = new double[data.height];
        for (int i = 0; i < Math.min(vaporTag.size(), data.vaporCarry.length); i++) {
            data.vaporCarry[i] = Math.max(0d, Math.min(1d, vaporTag.getDouble(i)));
        }
        LayerSnapshot[] snapshots = new LayerSnapshot[data.height];
        ListTag gasLayers = tag.getList(TAG_GAS, Tag.TAG_COMPOUND);
        ListTag liquidLayers = tag.getList(TAG_LIQUID, Tag.TAG_COMPOUND);
        for (int i = 0; i < data.height; i++) {
            FluidStack gas = readFluid(registries, gasLayers, i);
            FluidStack liquid = readFluid(registries, liquidLayers, i);
            snapshots[i] = new LayerSnapshot(gas, liquid);
        }
        data.snapshots = snapshots;
        return data;
    }

    private static FluidStack readFluid(HolderLookup.Provider registries, ListTag list, int index) {
        if (index < 0 || index >= list.size()) return FluidStack.EMPTY;
        CompoundTag entry = list.getCompound(index);
        if (!entry.contains(TAG_FLUID)) return FluidStack.EMPTY;
        return FluidStack.parseOptional(registries, entry.getCompound(TAG_FLUID));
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

    /** 把数据迁到新的 controller（储罐结构在最低角增删方块时 Create 会换 controller）。 */
    public void rebind(FluidTankBlockEntity newOwner) {
        this.owner = newOwner;
    }
}
