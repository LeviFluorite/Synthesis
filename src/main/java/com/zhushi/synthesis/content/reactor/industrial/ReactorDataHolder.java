package com.zhushi.synthesis.content.reactor.industrial;

import org.jetbrains.annotations.Nullable;

/**
 * 工业反应釜数据宿主接口 —— 由 {@code mixin/FluidTankBlockEntityMixin} 让 Create 的
 * {@code FluidTankBlockEntity} 实现。
 *
 * <p>为什么用接口而不是直接往 Create 类里加方法：mixin 注入的方法名带 {@code synthesis$}
 * 前缀、外部代码无法在编译期访问；一个普通接口 + {@code instanceof} 是最干净的跨类访问方式
 * （加压阀、控制器物品、能力注册都需要拿 {@link ReactorData}）。
 *
 * <p><b>只有被激活过的储罐 controller 才有非 null 的 {@link ReactorData}</b>；
 * 普通储罐返回 {@code null}，这样护目镜 / 能力查询这类高频路径不会无谓地创建数据对象。
 */
public interface ReactorDataHolder {

    /** 已挂载的工业反应数据；普通储罐 / 未激活返回 {@code null}。 */
    @Nullable
    ReactorData synthesis$getReactorData();

    /**
     * 把本储罐 controller 激活为工业反应釜（只写反应数据，<b>不替换任何方块</b>）：
     * 建 {@link ReactorData}、把储罐原有流体迁进输入罐、按 宽²×高 设置容量、刷新能力缓存。
     *
     * <p>调用方（{@code ReactorControllerItem}）负责尺寸校验与控制器物品消耗。
     *
     * @param width  储罐宽（1..3）
     * @param height 储罐高（1..8）
     */
    void synthesis$activateReactor(int width, int height);
}
