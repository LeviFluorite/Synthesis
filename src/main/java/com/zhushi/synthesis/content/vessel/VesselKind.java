package com.zhushi.synthesis.content.vessel;

import org.jetbrains.annotations.Nullable;

/**
 * 两种「双形态」实验容器的种类参数（#13）。
 *
 * <p>方块 / 方块实体 / 物品三类对象共用同一套实现，只有容量与内部固体槽位数不同；</p>
 * <ul>
 *   <li>圆底烧瓶 {@code synthesis:round_bottom_flask}：4000 mB，8 格固体；</li>
 *   <li>烧杯 {@code synthesis:beaker}：2000 mB，4 格固体。</li>
 * </ul>
 */
public enum VesselKind {

    ROUND_BOTTOM_FLASK("round_bottom_flask", 4000, 8),
    BEAKER("beaker", 2000, 4);

    private final String id;
    private final int capacity;
    private final int slots;

    VesselKind(String id, int capacity, int slots) {
        this.id = id;
        this.capacity = capacity;
        this.slots = slots;
    }

    /** 注册名（不含命名空间）。 */
    public String id() {
        return id;
    }

    /** 按注册名反查（NBT 读取用）；未知 / 空串回退到圆底烧瓶，保证数据永远能读回来。 */
    public static VesselKind byId(@Nullable String id) {
        if (id != null) {
            for (VesselKind kind : values()) {
                if (kind.id.equals(id)) {
                    return kind;
                }
            }
        }
        return ROUND_BOTTOM_FLASK;
    }

    /** 流体容量（mB）。 */
    public int capacity() {
        return capacity;
    }

    /** 内部固体物品槽位数。 */
    public int slots() {
        return slots;
    }
}
