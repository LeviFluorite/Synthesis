package com.zhushi.synthesis.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.content.liquefier.column.LiquefierData;
import com.zhushi.synthesis.content.liquefier.column.LiquefierDataHolder;
import com.zhushi.synthesis.content.liquefier.column.LiquefierLayerFluidHandler;
import com.zhushi.synthesis.content.liquefier.column.LiquefierLayerRefresher;
import com.zhushi.synthesis.content.liquefier.column.LiquefierLayerTanks;
import com.zhushi.synthesis.content.reactor.industrial.ReactorData;
import com.zhushi.synthesis.content.reactor.industrial.ReactorDataHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 工业反应釜 + 液化精馏柱 —— 把 {@link ReactorData} / {@link LiquefierData} 挂到
 * <b>Create 流体储罐的 controller</b> 上，并把「每格储罐自己的层罐」能力路由暴露出去。
 *
 * <p><b>不替换任何方块</b>：储罐保持 Create 原样（连续纹理 / 窗户 / 流体能力全部原生），
 * 手持控制器右键任意一格储罐 → 该结构 controller 的 BE 上多挂一份数据，结构本身一个 blockstate 都不改。
 *
 * <h2>2026-11-28 v3 变化（#15 / #16 / #17 / #18）</h2>
 * <ul>
 *   <li><b>#15 容量分层</b>：新增 {@code @Unique FluidTank synthesis$layerGasTank /
 *       synthesis$layerLiquidTank}（每格 BE 自己的气罐 + 液罐），
 *       {@code handlerForCapability} 返回本格的两个罐（{@link LiquefierLayerFluidHandler}，
 *       0 = 气、1 = 液），controller 只持有层数/倍率/进度/快照。</li>
 *   <li><b>#15 纹理分层</b>：{@code notifyMultiUpdated} TAIL 把整柱每格改成
 *       {@code TOP = BOTTOM = true}（每层独立 1 格高储罐段）。</li>
 *   <li><b>#17 护目镜</b>：补上 {@code write} 注入 —— 旧代码只读了 {@code "Liquefier"} 标签却
 *       从来没写过，客户端永远是 null 数据，护目镜自然什么都不显示。</li>
 *   <li><b>#18 幽灵方块 / 拆除残留</b>：结构拆分时 {@code setController} TAIL 把数据从旧 controller
 *       迁到新 controller；{@code tick} TAIL 清掉「已不属于任何激活精馏柱」的残留层罐；
 *       所有 blockstate 写入都只发生在服务端、且只改「仍是同一座柱的储罐格」，不可能在空气处写出方块。</li>
 * </ul>
 *
 * <p>Remap：Create 6.0.10 使用官方映射（方法名可读），且我们注入的是 Create 自己的类
 * （不是 Minecraft 类），因此 {@code remap = false}。
 */
@Mixin(value = FluidTankBlockEntity.class, remap = false)
public abstract class FluidTankBlockEntityMixin implements ReactorDataHolder, LiquefierDataHolder,
        LiquefierLayerRefresher, LiquefierLayerTanks {

    // ========== 装置数据 ==========

    /** 工业反应数据：只有「被控制器激活过的储罐 controller」才有；普通储罐为 null。 */
    @Unique
    private ReactorData synthesis$reactorData;

    /** 液化精馏柱数据：只有「被控制器激活过的储罐 controller」才有；普通储罐为 null。与反应釜互斥。 */
    @Unique
    private LiquefierData synthesis$liquefierData;

    // ========== 分层层罐（#15：挂到每一格方块自己的 BE 上） ==========

    /** 本格的气体层罐（容量 = Create 单块储罐容量）；本格不属于激活中的精馏柱时为 null。 */
    @Unique
    private FluidTank synthesis$layerGasTank;

    /** 本格的液体层罐（同上）。 */
    @Unique
    private FluidTank synthesis$layerLiquidTank;

    // ========== Shadow ==========

    /** Create 自己的「下一次 tick 刷新能力缓存」标记（read 之后延迟刷新用）。 */
    @Shadow
    protected boolean updateCapability;

    /**
     * Create 的能力缓存刷新（包私有）：{@code fluidCapability = handlerForCapability(); invalidateCapabilities();}。
     * 激活 / 结构变化时直接调用它，把 {@code fluidCapability} 字段换成层罐视图。
     */
    @Shadow
    abstract void refreshCapability();

    // ========== ReactorDataHolder ==========

    @Override
    public @Nullable ReactorData synthesis$getReactorData() {
        return synthesis$reactorData;
    }

    @Override
    public void synthesis$activateReactor(int width, int height) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        ReactorData data = synthesis$reactorData;
        if (data == null) {
            data = new ReactorData(self);
            synthesis$reactorData = data;
        }
        // 储罐原有流体迁进反应釜输入罐，并把储罐本体清空：
        // ① 包装后的能力只暴露反应釜的 4 个罐，不清空的话这部分流体会变成「看不见也拿不到」；
        // ② 结构被拆时 Create 会按 tankInventory 内容给各格分流体，留着会凭空复制。
        FluidTank inventory = self.getTankInventory();
        FluidStack preserved = inventory.getFluid().copy();
        inventory.setFluid(FluidStack.EMPTY);
        data.activate(width, height);
        if (!preserved.isEmpty()) {
            data.getFluidHandler().fill(preserved, IFluidHandler.FluidAction.EXECUTE);
        }
        self.setChanged();
        // 能力 lambda 读的是 fluidCapability 字段，必须立刻重建缓存才能让包装生效
        refreshCapability();
        // 结构里每一格的能力缓存都要作废：漏斗 / 管道可能贴在**任意一格**上且已经缓存了
        // 「激活前 = 没有能力 / 普通储罐 handler」的结果，只作废 controller 那一格不够。
        synthesis$invalidateStructureCapabilities(width, height);
        self.sendData();
    }

    // ========== LiquefierDataHolder ==========

    @Override
    public @Nullable LiquefierData synthesis$getLiquefierData() {
        return synthesis$liquefierData;
    }

    @Override
    public void synthesis$setLiquefierData(@Nullable LiquefierData data) {
        synthesis$liquefierData = data;
    }

    /**
     * 把储罐 controller 激活为液化精馏柱（只写数据，<b>不替换任何方块</b>）。
     *
     * <p>与工业反应釜互斥：已经挂过激活态 {@link ReactorData} 的储罐直接拒绝（由控制器物品先行检查，
     * 这里再兜底一次，避免任何路径把两种数据同时挂上去）。
     */
    @Override
    public void synthesis$activateLiquefier(int width, int height) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || level.isClientSide) return;
        // 结构数据只挂在 controller 上；部件不承载任何逻辑
        if (!self.isController()) return;
        if (synthesis$reactorData != null && synthesis$reactorData.isActive()) return;
        LiquefierData data = synthesis$liquefierData;
        if (data == null) {
            data = new LiquefierData(self);
            synthesis$liquefierData = data;
        }
        // 储罐原有流体按「气体进底层、液体进顶层」分灌进层罐，并把储罐本体清空：
        // ① 层能力只暴露各格的层罐，不清空的话这部分流体会变成「看不见也拿不到」；
        // ② 结构被拆时 Create 会按 tankInventory 内容给各格分流体，留着会凭空复制。
        FluidTank inventory = self.getTankInventory();
        FluidStack preserved = inventory.getFluid().copy();
        inventory.setFluid(FluidStack.EMPTY);
        data.activate(width, height);
        if (!preserved.isEmpty()) {
            data.distributeInitialFluid(preserved);
        }
        // 层罐（每格自存）建立/灌流后立刻推给客户端，否则客户端窗户渲染要等区块重载
        data.syncLayerTanksToClients();
        self.setChanged();
        // data.activate 已经刷新过整结构的层能力；这里再补一次 controller 自己的能力缓存，
        // 保证 controller 自己那格的 fluidCapability 也是层罐视图。
        refreshCapability();
        self.sendData();
    }

    @Override
    public void synthesis$refreshLayerCapability() {
        // 走 Create 自己的 refreshCapability：它会重新调用 handlerForCapability()，
        // 而 handlerForCapability 的 HEAD 注入会按「本格属于激活中的柱」返回本格层罐视图
        refreshCapability();
    }

    // ========== LiquefierLayerTanks（每格自己的气罐 + 液罐） ==========

    @Override
    public @Nullable FluidTank synthesis$getLayerGasTank() {
        return synthesis$layerGasTank;
    }

    @Override
    public @Nullable FluidTank synthesis$getLayerLiquidTank() {
        return synthesis$layerLiquidTank;
    }

    @Override
    public void synthesis$ensureLayerTanks() {
        int capacity = LiquefierData.perBlockCapacity();
        synthesis$layerGasTank = synthesis$ensureLayerTank(synthesis$layerGasTank, capacity);
        synthesis$layerLiquidTank = synthesis$ensureLayerTank(synthesis$layerLiquidTank, capacity);
    }

    /** 建/校正一个层罐的容量；容量变小则截掉装不下的部分（不会溢出到别的格）。 */
    @Unique
    private static FluidTank synthesis$ensureLayerTank(@Nullable FluidTank tank, int capacity) {
        if (tank == null) return new FluidTank(capacity);
        if (tank.getCapacity() != capacity) {
            tank.setCapacity(capacity);
            int overflow = tank.getFluidAmount() - capacity;
            if (overflow > 0) {
                tank.drain(overflow, IFluidHandler.FluidAction.EXECUTE);
            }
        }
        return tank;
    }

    @Override
    public void synthesis$clearLayerTanks() {
        synthesis$layerGasTank = null;
        synthesis$layerLiquidTank = null;
    }

    @Override
    public IFluidHandler synthesis$getLayerFluidHandler() {
        synthesis$ensureLayerTanks();
        return new LiquefierLayerFluidHandler(synthesis$layerGasTank, synthesis$layerLiquidTank);
    }

    // ========== 注入：tick ==========

    @Inject(method = "tick", at = @At("TAIL"))
    private void synthesis$tickIndustrialReactor(CallbackInfo ci) {
        if (synthesis$reactorData == null || !synthesis$reactorData.isActive()) return;
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        // 逻辑只在 controller 上跑：部件 tick 不跑任何反应逻辑（结构数据也只在 controller 上）
        if (!self.isController()) return;
        synthesis$reactorData.tick(self);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void synthesis$tickLiquefierColumn(CallbackInfo ci) {
        if (synthesis$liquefierData == null || !synthesis$liquefierData.isActive()) return;
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        if (self.isRemoved()) return;
        // 结构数据只挂在 controller 上：部件 tick 不跑任何冷凝逻辑；
        // LiquefierData#tick 内部还会兜底校验 isRemoved / isController / 数据归属，
        // 保证「已删除/已迁移走的 controller」绝不会再往世界里写任何东西（幽灵方块防护）。
        if (!self.isController()) return;
        synthesis$liquefierData.tick(self);
    }

    /**
     * 残留层罐清理（#18）：某格 BE 上还有层罐、但它已经不属于任何「激活中的精馏柱」
     * （controller 被拆掉 / 数据迁走 / 结构拆成别的形状）时，把层罐引用清掉。
     * 这样离开结构的格子不会再对外暴露旧层罐，也不会被后续存档带成幽灵数据。
     */
    @Inject(method = "tick", at = @At("TAIL"))
    private void synthesis$cleanupOrphanLayerTanks(CallbackInfo ci) {
        if (synthesis$layerGasTank == null && synthesis$layerLiquidTank == null) return;
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || level.isClientSide) return;
        if (self.isRemoved()) return;
        FluidTankBlockEntity controller = self.getControllerBE();
        // #18 第二轮修正：controller 引用可能指向一个**已经被拆掉**的坐标（Create 的 splitMulti
        // 没覆盖到本格 / controller BE 被移除且本格没被重连）。旧实现在这里直接 return，
        // 结果这些格子的层罐引用与 NBT 永远留着 —— 客户端窗户会一直画早已不存在的液面。
        // 现在 controller 为 null 一律视为「本格不属于任何激活中的精馏柱」，清掉层罐并补发包。
        if (controller != null) {
            LiquefierData data = controller instanceof LiquefierDataHolder holder
                    ? holder.synthesis$getLiquefierData() : null;
            if (data != null && data.isActive() && data.isPartOfStructure(self)) return;
            // 本格已经不属于激活中的精馏柱：先把残留流体尽量并回它现在所属储罐的 tankInventory
            // （拆掉 controller 后剩下的格子还能保住一部分流体，不至于凭空消失），再清引用。
            if (controller != self) {
                synthesis$recoverLayerTank(synthesis$layerGasTank, controller);
                synthesis$recoverLayerTank(synthesis$layerLiquidTank, controller);
            }
        }
        synthesis$clearLayerTanks();
        self.setChanged();
        // 把「本格已经没有层罐」也同步给客户端，否则窗户渲染会留着旧液面直到区块重载
        self.sendData();
    }

    /** 把残留层罐里的流体往目标储罐的 tankInventory 里倒（只接受同种流体，装不下的直接丢）。 */
    @Unique
    private static void synthesis$recoverLayerTank(@Nullable FluidTank tank, FluidTankBlockEntity target) {
        if (tank == null || tank.isEmpty()) return;
        FluidStack fluid = tank.getFluid().copy();
        int accepted = target.getTankInventory().fill(fluid, IFluidHandler.FluidAction.EXECUTE);
        if (accepted > 0) {
            tank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    // ========== 注入：结构变化 ==========

    /**
     * 结构拆分/重组时 Create 会重新给每一格 {@code setController(pos)}：
     * <ul>
     *   <li>本格仍是 controller → 什么都不用做；</li>
     *   <li>本格从 controller 降级成部件（例如在最低角新加了储罐格）→ 把精馏柱数据
     *       <b>迁移</b>到新 controller，避免「结构一改整柱就失活」；</li>
     *   <li>新 controller 已经另有数据 → 旧数据作废（互斥）。</li>
     * </ul>
     */
    @Inject(method = "setController", at = @At("TAIL"))
    private void synthesis$migrateLiquefierData(BlockPos newController, CallbackInfo ci) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || level.isClientSide) return;
        LiquefierData data = synthesis$liquefierData;
        if (data == null || !data.isActive()) return;
        if (!data.isOwnedBy(self)) return;
        if (self.isRemoved()) return;
        if (self.isController()) return;
        FluidTankBlockEntity controller = self.getControllerBE();
        if (controller == null || controller == self || controller.isRemoved()) return;
        if (!(controller.getBlockState().getBlock() instanceof FluidTankBlock)) return;
        LiquefierData target = controller instanceof LiquefierDataHolder holder
                ? holder.synthesis$getLiquefierData() : null;
        if (controller instanceof LiquefierDataHolder holder && (target == null || !target.isActive())) {
            data.rebind(controller);
            holder.synthesis$setLiquefierData(data);
            synthesis$liquefierData = null;
            controller.setChanged();
            controller.sendData();
            // 迁移后整柱每格的层罐数据都要重发一次（新 controller 换了，客户端不知道）
            data.syncLayerTanksToClients();
        } else {
            synthesis$liquefierData = null;
            self.setChanged();
        }
    }

    /**
     * #15 纹理不跨层合并：Create 的 {@code notifyMultiUpdated()} 会把整列当成一座大储罐
     * （只有最顶一格 TOP、最底一格 BOTTOM）。激活中的精馏柱在它之后覆盖成「每层都是独立的
     * 1 格高储罐段」（{@code TOP = BOTTOM = true}；层高恒为 1）。
     * 只在服务端改，且只改属于本柱的储罐格（见 {@link LiquefierData#applyLayerBlockStates}）。
     */
    @Inject(method = "notifyMultiUpdated", at = @At("TAIL"))
    private void synthesis$applyLayerTankStates(CallbackInfo ci) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || level.isClientSide) return;
        FluidTankBlockEntity controller = self.getControllerBE();
        LiquefierData data = controller instanceof LiquefierDataHolder holder
                ? holder.synthesis$getLiquefierData() : null;
        if (data == null || !data.isActive()) return;
        // #18 幽灵方块第二轮加固（2026-11-28）：notifyMultiUpdated 会在拆/合的**同一 tick**里
        // 被 Create 对**每一格**调用，而 LiquefierData 的 width/height 要等 controller 下一次
        // tick 才更新。旧实现拿 data 里的过期尺寸遍历 —— 正是"方块状态被我们写脏"的来源。
        // 现在要求：数据仍由这个 controller 承载 + controller 没被移除 + 方块还是储罐，
        // 然后一律按 controller 上的**实时 width/height** 写（见 LiquefierData#applyLayerBlockStates）。
        if (!data.isOwnedBy(controller)) return;
        if (controller.isRemoved()) return;
        if (!(controller.getBlockState().getBlock() instanceof FluidTankBlock)) return;
        LiquefierData.applyLayerBlockStates(level, controller);
    }

    // ========== 注入：NBT ==========

    @Inject(method = "write", at = @At("RETURN"))
    private void synthesis$writeIndustrialReactor(CompoundTag tag, HolderLookup.Provider registries,
                                                  boolean clientPacket, CallbackInfo ci) {
        if (synthesis$reactorData != null && synthesis$reactorData.isActive()) {
            tag.put("Reactor", synthesis$reactorData.write(registries));
        }
    }

    /**
     * #17 根因修复：旧版只写了 {@code Reactor}，从来没写过 {@code Liquefier}，
     * 于是客户端（以及读档后的服务端）拿到的 {@code LiquefierData} 永远是 null
     * → 护目镜注入虽然跑了但没有数据可显示。这里补上 controller 数据 + 本格层罐的写入。
     */
    @Inject(method = "write", at = @At("RETURN"))
    private void synthesis$writeLiquefierColumn(CompoundTag tag, HolderLookup.Provider registries,
                                                boolean clientPacket, CallbackInfo ci) {
        if (synthesis$layerGasTank != null) {
            tag.put("SynthesisGasTank", synthesis$layerGasTank.writeToNBT(registries, new CompoundTag()));
        }
        if (synthesis$layerLiquidTank != null) {
            tag.put("SynthesisLiquidTank", synthesis$layerLiquidTank.writeToNBT(registries, new CompoundTag()));
        }
        if (synthesis$liquefierData != null && synthesis$liquefierData.isActive()) {
            tag.put("Liquefier", synthesis$liquefierData.write(registries));
        }
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void synthesis$readIndustrialReactor(CompoundTag tag, HolderLookup.Provider registries,
                                                 boolean clientPacket, CallbackInfo ci) {
        if (tag.contains("Reactor")) {
            // 需求 #32：把 clientPacket 传下去 —— 读档时在处理中的那一批要作废（currentRecipe 不持久化），
            // 但客户端同步包必须保留 ProcessingTime / RateFactor，否则护目镜的「速率 / 预估剩余」永远为空。
            synthesis$reactorData = ReactorData.read(registries, tag.getCompound("Reactor"),
                    (FluidTankBlockEntity) (Object) this, clientPacket);
        } else {
            synthesis$reactorData = null;
        }
        if (synthesis$reactorData != null && synthesis$reactorData.isActive()) {
            // read 期间不直接 refreshCapability（位置/level 未必就绪），交给 Create 自己的
            // updateCapability 标记 → 下一次 tick 统一刷新（服务端与客户端都走这条路）
            updateCapability = true;
            // 客户端刚收到同步包时，整结构的能力缓存同样要作废（漏斗 goggle / 渲染会查）
            synthesis$invalidateStructureCapabilities(synthesis$reactorData.getWidth(),
                    synthesis$reactorData.getHeight());
        }
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void synthesis$readLiquefierColumn(CompoundTag tag, HolderLookup.Provider registries,
                                               boolean clientPacket, CallbackInfo ci) {
        // 本格自己的层罐（每格自存，客户端也会收到，护目镜 / 渲染 / 结构重算用）
        if (tag.contains("SynthesisGasTank") || tag.contains("SynthesisLiquidTank")) {
            int capacity = LiquefierData.perBlockCapacity();
            if (synthesis$layerGasTank == null) synthesis$layerGasTank = new FluidTank(capacity);
            if (synthesis$layerLiquidTank == null) synthesis$layerLiquidTank = new FluidTank(capacity);
            synthesis$layerGasTank.setCapacity(capacity)
                    .readFromNBT(registries, tag.getCompound("SynthesisGasTank"));
            synthesis$layerLiquidTank.setCapacity(capacity)
                    .readFromNBT(registries, tag.getCompound("SynthesisLiquidTank"));
        } else {
            // 服务端已经没有层罐（停用/清理）时，客户端也必须跟着清掉，
            // 否则窗户渲染会一直显示旧液面直到区块重载（#18/#21 的客户端残留）
            synthesis$layerGasTank = null;
            synthesis$layerLiquidTank = null;
        }
        if (tag.contains("Liquefier")) {
            synthesis$liquefierData = LiquefierData.read(registries, tag.getCompound("Liquefier"),
                    (FluidTankBlockEntity) (Object) this);
        } else {
            synthesis$liquefierData = null;
        }
        if (synthesis$liquefierData != null && synthesis$liquefierData.isActive()) {
            // read 期间不直接 refreshCapability（位置/level 未必就绪），交给 Create 自己的
            // updateCapability 标记 → 下一次 tick 统一刷新（服务端与客户端都走这条路）。
            updateCapability = true;
        }
    }

    // ========== 注入：流体能力路由 ==========

    /**
     * 液化精馏柱的<b>按格能力</b>：每一格储罐返回「它自己的气罐 + 液罐」
     * （{@link LiquefierLayerFluidHandler}：0 = 气体、1 = 液体；fill/drain 也按流体种类路由）。
     *
     * <p>为什么用 HEAD 注入而不是像反应釜那样 {@code @ModifyReturnValue}：
     * 原版 {@code handlerForCapability()} 在<b>部件</b>上会递归调用 controller 的同名方法，
     * {@code @ModifyReturnValue} 只会在 controller 实例上执行（拿不到「调用者是哪一格」）；
     * 在 HEAD 直接给本格算好返回并 cancel，既不会递归、也不可能包两层。
     */
    @Inject(method = "handlerForCapability", at = @At("HEAD"), cancellable = true)
    private void synthesis$serveLiquefierLayer(CallbackInfoReturnable<IFluidHandler> cir) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        if (self.isRemoved()) return;
        // 防御：BE 还在但方块已经不是储罐（拆/换代窗口）时不给层能力，避免管道拿着"幽灵罐"抽液
        if (!(self.getBlockState().getBlock() instanceof FluidTankBlock)) return;
        FluidTankBlockEntity controller = self.getControllerBE();
        if (controller == null || controller.isRemoved()) return;
        if (!(controller instanceof LiquefierDataHolder holder)) return;
        LiquefierData data = holder.synthesis$getLiquefierData();
        if (data == null || !data.isActive()) return;
        // 两种数据互斥，但读档万一撞车时让反应釜优先（避免静默覆盖）
        if (controller instanceof ReactorDataHolder reactorHolder
                && reactorHolder.synthesis$getReactorData() != null
                && reactorHolder.synthesis$getReactorData().isActive()) {
            return;
        }
        // 严格校验本格是否仍属于本柱声明的结构：
        // 结构拆分后残留在旧坐标上的 BE 不允许再拿旧层罐（幽灵数据/幽灵能力的来源之一）
        if (!data.isPartOfStructure(self)) return;
        synthesis$ensureLayerTanks();
        cir.setReturnValue(synthesis$getLayerFluidHandler());
    }

    @ModifyReturnValue(method = "handlerForCapability", at = @At("RETURN"))
    private IFluidHandler synthesis$wrapIndustrialFluidHandler(IFluidHandler original) {
        if (synthesis$reactorData == null || !synthesis$reactorData.isActive()) return original;
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        // 部件不走这里：部件调 handlerForCapability 会递归到 controller，controller 的返回值
        // 已经是包装后的 handler，部件原样透传即可（否则会包两层）
        if (!self.isController()) return original;
        return synthesis$reactorData.getFluidHandler();
    }

    // ========== 注入：护目镜 ==========

    @Inject(method = "addToGoggleTooltip", at = @At("RETURN"))
    private void synthesis$appendIndustrialTooltip(List<Component> tooltip, boolean isPlayerSneaking,
                                                   CallbackInfoReturnable<Boolean> cir) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        FluidTankBlockEntity controller = self.getControllerBE();
        if (controller == null) return;
        // 任意一格储罐被看向时都显示整结构的工业反应釜信息
        if (controller instanceof ReactorDataHolder holder) {
            ReactorData data = holder.synthesis$getReactorData();
            if (data != null && data.isActive()) {
                data.addToGoggleTooltip(tooltip);
            }
        }
        // 任意一格储罐被看向时都显示整根精馏柱的结构/倍率/每层气液量/当前配方
        if (controller instanceof LiquefierDataHolder liquefierHolder) {
            LiquefierData column = liquefierHolder.synthesis$getLiquefierData();
            if (column != null && column.isActive()) {
                column.addToGoggleTooltip(tooltip);
            }
        }
    }

    // ========== 内部工具 ==========

    /**
     * 作废整结构（controller 为最小角的 width×width×height 方柱）每一格的能力缓存。
     * 激活瞬间 / 读档后调用：管道、漏斗、溜槽、机械臂可能贴在任意一格上，且可能缓存过
     * 激活前的查询结果。
     */
    @Unique
    private void synthesis$invalidateStructureCapabilities(int width, int height) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null) return;
        BlockPos base = self.getBlockPos();
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < w; z++) {
                    level.invalidateCapabilities(base.offset(x, y, z));
                }
            }
        }
    }
}
