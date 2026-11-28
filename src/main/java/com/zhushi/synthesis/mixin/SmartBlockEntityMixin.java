package com.zhushi.synthesis.mixin;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.zhushi.synthesis.content.liquefier.column.LiquefierData;
import com.zhushi.synthesis.content.liquefier.column.LiquefierDataHolder;
import com.zhushi.synthesis.content.liquefier.column.LiquefierLayerTanks;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * BE 拆除钩子 —— 液化精馏柱 / 工业反应釜的 controller/部件被拆掉时的收尾（#18 幽灵方块第三轮加固）。
 *
 * <h2>为什么注入 {@code SmartBlockEntity#remove()} 而不是 {@code setRemoved()}</h2>
 * <ul>
 *   <li>Create 的 {@code SmartBlockEntity#setRemoved()} 是 <b>final</b>，且它同时服务于
 *       「方块被拆」和「区块卸载」两种语义（内部用 {@code chunkUnloaded} 区分）；</li>
 *   <li>{@code setRemoved()} 只有在 {@code chunkUnloaded == false} 时才调用虚方法
 *       {@link SmartBlockEntity#remove()} —— 也就是说 {@code remove()} 是 Create 官方留给
 *       「真·方块移除」的 BE 清理回调，区块卸载不会走到这里（卸载时层罐 NBT 必须保留，不能清）。</li>
 * </ul>
 *
 * <h2>调用时序（这是幽灵方块的关键）</h2>
 * <p>拆掉 controller 那一格时：</p>
 * <ol>
 *   <li>MC {@code LevelChunk.setBlockState}：区块状态先变成空气；</li>
 *   <li>{@code FluidTankBlock.onRemove}：{@code level.removeBlockEntity(pos)} →
 *       {@code setRemoved()} → <b>本注入</b>（此时同柱其它格子的 controller 引用仍指向被拆的
 *       controller，层罐仍可回收）；</li>
 *   <li>同一方法里紧接着 {@code ConnectivityHandler.splitMulti(tankBE)}：把所有残存格子
 *       {@code removeController(true)} 成单格储罐，并把 controller 原罐里的流体分给它们；</li>
 *   <li>下一 tick 各残存格子 formMulti 重新成形。</li>
 * </ol>
 *
 * <p>旧实现没有这一步：被拆 controller 上的 {@code LiquefierData} 直接随 BE 一起消失，
 * 既不回收层罐流体、也不给客户端补发「层罐已清空」的 BE 数据包，残存格子的客户端 NBT
 * 里还留着 {@code SynthesisGasTank/SynthesisLiquidTank} —— 窗户会持续渲染已经不存在的
 * 液体；而孤儿清理逻辑在 controller 引用指向已拆坐标时又会直接 return，
 * 于是"拆掉了但还显示着"的残留就永久留在客户端。这里在最早的可回收时刻做收尾。</p>
 *
 * <p>边界：只处理 {@link FluidTankBlockEntity}（本模组的两种「挂数据」机器都挂在 Create 储罐上），
 * 其它 {@link SmartBlockEntity} 一律零影响；客户端不做任何事。</p>
 */
@Mixin(value = SmartBlockEntity.class, remap = false)
public abstract class SmartBlockEntityMixin {

    @Inject(method = "remove", at = @At("TAIL"))
    private void synthesis$onRemoved(CallbackInfo ci) {
        if (!((Object) this instanceof FluidTankBlockEntity tank)) return;
        Level level = tank.getLevel();
        if (level == null || level.isClientSide) return;
        if (!(tank instanceof LiquefierDataHolder holder)) return;

        LiquefierData data = holder.synthesis$getLiquefierData();
        if (data != null && data.isActive() && data.isOwnedBy(tank)) {
            // 本 BE 是数据宿主（controller）：整柱收尾（回收流体 + 清每格层罐 + 补发包，
            // 不写任何方块状态 —— 残存方块的外观交给 Create splitMulti 重置）。
            data.deactivateForRemoval(level);
        } else if (tank instanceof LiquefierLayerTanks layerTanks) {
            // 本 BE 是部件：把本格层罐残余并回现 controller 的 tankInventory，
            // 避免随 BE 一起凭空消失（随后 Create splitMulti 还会再分配一次，不冲突）。
            FluidTankBlockEntity controller = tank.getControllerBE();
            if (controller != null && controller != tank && !controller.isRemoved()) {
                synthesis$recover(layerTanks.synthesis$getLayerGasTank(), controller);
                synthesis$recover(layerTanks.synthesis$getLayerLiquidTank(), controller);
            }
        }
        // 本 BE 已死：层罐引用一律丢掉（不允许随 BE 的任何残留被再次使用）
        if (tank instanceof LiquefierLayerTanks layerTanks) {
            layerTanks.synthesis$clearLayerTanks();
        }
        holder.synthesis$setLiquefierData(null);
    }

    /** 把残留层罐里的流体往目标储罐的 tankInventory 里倒（只接受同种流体，装不下的丢弃）。 */
    @Unique
    private static void synthesis$recover(@Nullable FluidTank tank, FluidTankBlockEntity target) {
        if (tank == null || tank.isEmpty()) return;
        FluidStack fluid = tank.getFluid().copy();
        int accepted = target.getTankInventory().fill(fluid, IFluidHandler.FluidAction.EXECUTE);
        if (accepted > 0) {
            tank.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
        }
    }
}
