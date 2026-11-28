package com.zhushi.synthesis.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.zhushi.synthesis.content.liquefier.column.LiquefierData;
import com.zhushi.synthesis.content.liquefier.column.LiquefierDataHolder;
import com.zhushi.synthesis.content.liquefier.column.LiquefierLayerRefresher;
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
 * 工业反应釜 —— 把 {@link ReactorData} 挂到 <b>Create 流体储罐的 controller</b> 上。
 *
 * <p><b>不替换任何方块</b>：储罐保持 Create 原样（连续纹理 / 窗户 / 流体能力全部原生），
 * 手持 {@code synthesis:reactor_controller} 右键任意一格储罐 → 该结构 controller 的 BE 上
 * 多挂一份 {@link ReactorData}（2 输入 + 2 产物罐 + 3 物品槽），结构本身一个 blockstate 都不改。
 *
 * <p>注入点（全部 javap 6.0.10-280 取证）：
 * <ul>
 *   <li>{@code tick()V} TAIL —— 仅 controller 且已激活时驱动 {@link ReactorData#tick}；
 *       方法里有「位置漂移提前 return」的分支，但最后一个 RETURN 就是主路径末尾，TAIL 安全。</li>
 *   <li>{@code write(CompoundTag, Provider, boolean)} —— <b>@At("RETURN")</b>：
 *       该方法有 2 个 return（磁盘写会在中途提前 return），用 TAIL 会漏掉存档。</li>
 *   <li>{@code read(CompoundTag, Provider, boolean)} TAIL —— 反序列化 ReactorData。</li>
 *   <li>{@code handlerForCapability()} —— <b>private</b> 方法：用 MixinExtras
 *       {@code @ModifyReturnValue} 在返回处把原版储罐 handler 换成 4 罐包装视图。
 *       注意能力注册 lambda 读的是 {@code fluidCapability} 字段而不是直接调本方法，
 *       所以激活 / 读档后还要走一遍 {@code refreshCapability()} 把字段换掉。</li>
 *   <li>{@code addToGoggleTooltip(List, boolean)} RETURN —— 追加工业反应釜信息。</li>
 * </ul>
 *
 * <p>Remap：Create 6.0.10 使用官方映射（方法名可读），且我们注入的是 Create 自己的类
 * （不是 Minecraft 类），因此 {@code remap = false}。
 */
@Mixin(value = FluidTankBlockEntity.class, remap = false)
public abstract class FluidTankBlockEntityMixin implements ReactorDataHolder, LiquefierDataHolder,
        LiquefierLayerRefresher {

    /** 工业反应数据：只有「被控制器激活过的储罐 controller」才有；普通储罐为 null。 */
    @Unique
    private ReactorData synthesis$reactorData;

    /**
     * 液化精馏柱数据：同样只有「被控制器激活过的储罐 controller」才有；普通储罐为 null。
     * 与 {@link #synthesis$reactorData} <b>互斥</b>（同一座储罐不能同时是反应釜和精馏柱）。
     */
    @Unique
    private LiquefierData synthesis$liquefierData;

    /** Create 自己的「下一次 tick 刷新能力缓存」标记（read 之后延迟刷新用）。 */
    @Shadow
    protected boolean updateCapability;

    /**
     * Create 的能力缓存刷新（包私有）：{@code fluidCapability = handlerForCapability(); invalidateCapabilities();}。
     * 激活时直接调用它，把 {@code fluidCapability} 字段换成包装后的 4 罐视图。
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

    /**
     * 把储罐 controller 激活为液化精馏柱（只写数据，<b>不替换任何方块</b>）。
     *
     * <p>与工业反应釜互斥：已经挂过激活态 {@link ReactorData} 的储罐直接拒绝（由控制器物品先行检查，
     * 这里再兜底一次，避免任何路径把两种数据同时挂上去）。
     */
    @Override
    public void synthesis$activateLiquefier(int width, int height) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        // 结构数据只挂在 controller 上；部件不承载任何逻辑
        if (!self.isController()) return;
        if (synthesis$reactorData != null && synthesis$reactorData.isActive()) return;
        // 尺寸按 data 内部上限夹取（控制器物品已做用户提示）
        LiquefierData data = synthesis$liquefierData;
        if (data == null) {
            data = new LiquefierData(self);
            synthesis$liquefierData = data;
        }
        // 储罐原有流体按气体/液体分灌进顶层/底层，并把储罐本体清空：
        // ① 包装后的能力只暴露各层的层罐，不清空的话这部分流体会变成「看不见也拿不到」；
        // ② 结构被拆时 Create 会按 tankInventory 内容给各格分流体，留着会凭空复制。
        FluidTank inventory = self.getTankInventory();
        FluidStack preserved = inventory.getFluid().copy();
        inventory.setFluid(FluidStack.EMPTY);
        data.activate(width, height);
        if (!preserved.isEmpty()) {
            data.distributeInitialFluid(preserved);
        }
        self.setChanged();
        // 能力 lambda 读的是 fluidCapability 字段：controller 与**整结构每一格**都要重算，
        // 否则贴着结构部件的管道会继续用激活前的原版储罐 handler（全结构共用一个罐）
        synthesis$refreshLiquefierCapabilities(data.getWidth(), data.getHeight());
        self.sendData();
    }

    /**
     * 刷新整结构每一格的层能力缓存：先把每格 BE 的 {@code fluidCapability} 重算成它所在层的层罐
     * （{@code refreshCapability()} → {@code handlerForCapability()} → HEAD 注入），
     * 再作废该位置对外暴露的能力缓存（管道 / 漏斗 / 溜槽 / 机械臂可能贴在任意一格上）。
     */
    @Unique
    private void synthesis$refreshLiquefierCapabilities(int width, int height) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null) return;
        BlockPos base = self.getBlockPos();
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                for (int z = 0; z < w; z++) {
                    BlockPos pos = base.offset(x, y, z);
                    if (level.getBlockEntity(pos) instanceof LiquefierLayerRefresher refresher) {
                        refresher.synthesis$refreshLayerCapability();
                    }
                    level.invalidateCapabilities(pos);
                }
            }
        }
    }

    @Override
    public void synthesis$refreshLayerCapability() {
        // 走 Create 自己的 refreshCapability：它会重新调用 handlerForCapability()，
        // 而 HEAD 注入会按本格相对 controller 的 Y 偏移返回对应层的层罐
        refreshCapability();
    }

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
        // 结构数据只挂在 controller 上：部位 tick 不跑任何冷凝逻辑
        if (!self.isController()) return;
        // 结构被拆 / 扩之后宽高会变：重建层罐，并把整结构的层能力缓存刷新到新尺寸
        if (synthesis$liquefierData.syncStructure(self)) {
            synthesis$refreshLiquefierCapabilities(synthesis$liquefierData.getWidth(),
                    synthesis$liquefierData.getHeight());
        }
        synthesis$liquefierData.tick(self);
    }

    // ========== 注入：NBT ==========

    @Inject(method = "write", at = @At("RETURN"))
    private void synthesis$writeIndustrialReactor(CompoundTag tag, HolderLookup.Provider registries,
                                                  boolean clientPacket, CallbackInfo ci) {
        if (synthesis$reactorData != null && synthesis$reactorData.isActive()) {
            tag.put("Reactor", synthesis$reactorData.write(registries));
        }
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void synthesis$readIndustrialReactor(CompoundTag tag, HolderLookup.Provider registries,
                                                 boolean clientPacket, CallbackInfo ci) {
        if (tag.contains("Reactor")) {
            synthesis$reactorData = ReactorData.read(registries, tag.getCompound("Reactor"),
                    (FluidTankBlockEntity) (Object) this);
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
        if (tag.contains("Liquefier")) {
            synthesis$liquefierData = LiquefierData.read(registries, tag.getCompound("Liquefier"),
                    (FluidTankBlockEntity) (Object) this);
        } else {
            synthesis$liquefierData = null;
        }
        if (synthesis$liquefierData != null && synthesis$liquefierData.isActive()) {
            // read 期间不直接 refreshCapability（位置/level 未必就绪），交给 Create 自己的
            // updateCapability 标记 → 下一次 tick 统一刷新（服务端与客户端都走这条路）。
            // Create 的 read 本身也会置 updateCapability，这里显式再置一次只为语义明确。
            updateCapability = true;
        }
    }

    // ========== 注入：流体能力包装 ==========

    /**
     * 液化精馏柱的<b>按层能力</b>：每一格储罐返回「它自己所在层」的层罐
     * （层号 = 该格 Y − controller Y；controller 是最小角，所以 0 = 底层、height-1 = 顶层）。
     *
     * <p>为什么用 HEAD 注入而不是像反应釜那样 {@code @ModifyReturnValue}：
     * 原版 {@code handlerForCapability()} 在<b>部件</b>上会递归调用 controller 的同名方法，
     * {@code @ModifyReturnValue} 只会在 controller 实例上执行（拿不到「调用者是哪一格」）；
     * 在 HEAD 直接给本格算好返回并 cancel，既不会递归、也不可能包两层。
     */
    @Inject(method = "handlerForCapability", at = @At("HEAD"), cancellable = true)
    private void synthesis$serveLiquefierLayer(CallbackInfoReturnable<IFluidHandler> cir) {
        FluidTankBlockEntity self = (FluidTankBlockEntity) (Object) this;
        FluidTankBlockEntity controller = self.getControllerBE();
        if (controller == null) return;
        if (!(controller instanceof LiquefierDataHolder holder)) return;
        LiquefierData data = holder.synthesis$getLiquefierData();
        if (data == null || !data.isActive()) return;
        // 两种数据互斥，但读档万一撞车时让反应釜优先（避免静默覆盖）
        if (controller instanceof ReactorDataHolder reactorHolder
                && reactorHolder.synthesis$getReactorData() != null
                && reactorHolder.synthesis$getReactorData().isActive()) {
            return;
        }
        int layer = self.getBlockPos().getY() - controller.getBlockPos().getY();
        FluidTank layerTank = data.getLayerTank(layer);
        if (layerTank == null) return;
        cir.setReturnValue(layerTank);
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
        // 任意一格储罐被看向时都显示整根精馏柱的每层信息
        if (controller instanceof LiquefierDataHolder liquefierHolder) {
            LiquefierData column = liquefierHolder.synthesis$getLiquefierData();
            if (column != null && column.isActive()) {
                column.addToGoggleTooltip(tooltip);
            }
        }
    }
}
