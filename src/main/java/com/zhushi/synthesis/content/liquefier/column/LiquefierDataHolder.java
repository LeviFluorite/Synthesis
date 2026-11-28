package com.zhushi.synthesis.content.liquefier.column;

import org.jetbrains.annotations.Nullable;

/**
 * 液化精馏柱数据宿主接口 —— 由 {@code mixin/FluidTankBlockEntityMixin} 让 Create 的
 * {@code FluidTankBlockEntity} 实现（与工业反应釜的 {@code ReactorDataHolder} 同一套做法）。
 *
 * <p>为什么用接口而不是直接往 Create 类里加方法：mixin 注入的方法名带 {@code synthesis$} 前缀、
 * 外部代码无法在编译期访问；一个普通接口 + {@code instanceof} 是最干净的跨类访问方式
 * （控制器物品、Mixin 的能力包装都要拿 {@link LiquefierData}）。
 *
 * <p><b>只有被激活过的储罐 controller 才有非 null 的 {@link LiquefierData}</b>；
 * 普通储罐 / 结构部件的 BE 返回 {@code null}，这样护目镜 / 能力查询这类高频路径不会无谓地创建数据对象。
 */
public interface LiquefierDataHolder {

    /** 已挂载的液化精馏柱数据；普通储罐 / 未激活 / 结构部件返回 {@code null}。 */
    @Nullable
    LiquefierData synthesis$getLiquefierData();

    /**
     * 直接替换本 BE 上的精馏柱数据 —— 只给「结构变化导致 Create 换了 controller」时迁移数据用
     * （旧 controller 把数据交给新 controller，避免整柱白拆）。传 {@code null} 表示清空。
     */
    void synthesis$setLiquefierData(@Nullable LiquefierData data);

    /**
     * 把本储罐 controller 激活为液化精馏柱（只写数据，<b>不替换任何方块</b>）：
     * 建层罐、把储罐原有流体按气体/液体分灌到最底层/最顶层、刷新整结构的层能力缓存。
     *
     * <p>调用方（{@code LiquefierControllerItem}）负责尺寸校验、已激活检查与控制器物品消耗。
     *
     * @param width  储罐宽（1..3）
     * @param height 储罐高（2..8）
     */
    void synthesis$activateLiquefier(int width, int height);
}
