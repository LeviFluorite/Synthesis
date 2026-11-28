package com.zhushi.synthesis.content.liquefier.column;

import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.Nullable;

/**
 * 单格储罐的「分层层罐」接口 —— 由 {@code mixin/FluidTankBlockEntityMixin} 让 Create 的
 * {@code FluidTankBlockEntity} 实现。
 *
 * <p><b>为什么把罐放到每一格方块自己的 BE 上（#15 / 2026-11-28 用户要求）</b>：
 * 旧实现把所有层罐全挂在 controller 的 {@code LiquefierData} 里，
 * ① 结构被拆/扩时所有流体都在 controller 上，拆一格就可能整柱丢液；
 * ② 管道接到非 controller 格时只能借 controller 的数组，BE 生命周期与流体不匹配。
 * 现在每格 BE 自己保存属于本格的「气体罐 + 液体罐」（容量 = Create 单块储罐容量，默认 8000 mB，
 * 与 {@code FluidTankBlockEntity#getCapacityMultiplier()} 一致），controller 只保存
 * 层数 / 结构倍率 / 进度 / 层快照。
 *
 * <p><b>为什么要两个罐</b>（#16 流向反转）：精馏柱里气体自下而上、液体自上而下，同一层
 * （同一格）可能同时存在「向上穿过的气体」与「本层冷凝出的液体」，一个 {@link FluidTank}
 * 只能装一种流体，所以每格必须分开存气罐与液罐。对外能力按槽位暴露（0 = 气体，1 = 液体，
 * 见 {@link LiquefierLayerFluidHandler}），同时 fill/drain 也按流体种类路由（气体进 0 槽、
 * 液体进 1 槽），这样管道不需要知道槽位语义也能用。
 */
public interface LiquefierLayerTanks {

    /** 本格的气体层罐；本格不属于激活中的精馏柱时返回 {@code null}。 */
    @Nullable
    FluidTank synthesis$getLayerGasTank();

    /** 本格的液体层罐；本格不属于激活中的精馏柱时返回 {@code null}。 */
    @Nullable
    FluidTank synthesis$getLayerLiquidTank();

    /**
     * 确保本格有气/液两个层罐（容量 = Create 单块储罐容量），已有则按当前配置校正容量。
     * 只在「本格属于激活中的精馏柱」时由能力刷新 / 结构对齐调用。
     */
    void synthesis$ensureLayerTanks();

    /**
     * 清掉本格的层罐（本格离开精馏柱结构时调用）。
     * 调用方负责先把里面的流体回收（例如并回 controller 的 {@code tankInventory}），
     * 本方法只丢引用，避免离开结构的方块继续对外暴露「幽灵层罐」。
     */
    void synthesis$clearLayerTanks();

    /**
     * 本格对外暴露的流体能力：{@code getTanks() == 2}，槽位 0 = 气体罐、1 = 液体罐。
     * 每次能力刷新时新建一个轻量包装（能力本身会被 Create 缓存在 {@code fluidCapability} 里）。
     */
    IFluidHandler synthesis$getLayerFluidHandler();
}
