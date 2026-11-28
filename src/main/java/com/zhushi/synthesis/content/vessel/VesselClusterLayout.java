package com.zhushi.synthesis.content.vessel;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 一格内多只容器的<b>摆放几何</b>（#33）：位置由「这一格现在放了几只」决定。
 *
 * <ul>
 *   <li>1 只 → 方块正中间 {@code (8, 8)}；</li>
 *   <li>2 只 → 对角线 {@code (5, 5)} / {@code (11, 11)}；</li>
 *   <li>3 只 → 三角形（绕中心 4.2 半径，上 1 只、下 2 只）；</li>
 *   <li>4 只 → 四等分（{@code 4.7 / 11.3} 的 2×2）。</li>
 * </ul>
 *
 * <p>坐标是<b>模型坐标</b>（0..16，和物品模型 / Blockbench 导出的坐标同一套）；容器模型本身
 * 的几何中心在 {@code (2, 2)}（作者是按轴心 2,2 画的，见 {@code models/item/beaker.json}），
 * 所以渲染时的平移量是 {@code (center - 2) / 16}。每次增删容器都会按新数量重新布局，
 * 已经放着的容器会跟着挪位——这是需求里「按个数调节位置」的字面实现。</p>
 *
 * <p>碰撞/选中形状也在这里算：每只容器按 6×6 底面、10 高近似，多个取并集。</p>
 */
public final class VesselClusterLayout {

    public static final int MAX_VESSELS = 4;

    /** 每种数量下的座位中心（模型坐标 x/z）。 */
    private static final float[][][] CENTERS = {
            {},                                                   // 0（不会用到）
            {{8f, 8f}},                                           // 1：正中
            {{5f, 5f}, {11f, 11f}},                               // 2：对角线
            {{8f, 3.8f}, {4.36f, 10.1f}, {11.64f, 10.1f}},        // 3：三角形
            {{4.7f, 4.7f}, {11.3f, 4.7f}, {4.7f, 11.3f}, {11.3f, 11.3f}} // 4：四等分
    };

    /** 容器模型在自身坐标里的几何中心（x/z），见模型 JSON。 */
    public static final float MODEL_CENTER = 2f;

    /** 用形状近似容器轮廓的半宽 / 高度（模型像素）。 */
    private static final float HALF = 3f;
    private static final float HEIGHT = 10f;

    /** 每种数量对应的方块形状（懒加载后缓存；形状只跟数量有关，与种类无关）。 */
    private static final VoxelShape[] SHAPES = new VoxelShape[MAX_VESSELS + 1];

    private VesselClusterLayout() {
    }

    /** 第 {@code index} 只容器在「共 {@code count} 只」时的中心（模型坐标 x/z）。 */
    public static float[] center(int count, int index) {
        int n = Math.max(1, Math.min(MAX_VESSELS, count));
        float[][] table = CENTERS[n];
        return table[Math.floorMod(index, table.length)];
    }

    /** 渲染平移量（方块单位）：把模型几何中心挪到这个座位中心。 */
    public static float offsetX(int count, int index) {
        return (center(count, index)[0] - MODEL_CENTER) / 16f;
    }

    public static float offsetZ(int count, int index) {
        return (center(count, index)[1] - MODEL_CENTER) / 16f;
    }

    /**
     * 命中点落在哪一只容器上（用于取液 / 塞固体 / 单独取出）：按截面 x/z 距离最近者。
     */
    public static int nearest(int count, Vec3 hitLocation, double blockX, double blockZ) {
        int n = Math.max(1, Math.min(MAX_VESSELS, count));
        float[][] table = CENTERS[n];
        double localX = (hitLocation.x - blockX) * 16.0;
        double localZ = (hitLocation.z - blockZ) * 16.0;
        int best = 0;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            double dx = localX - table[i][0];
            double dz = localZ - table[i][1];
            double dist = dx * dx + dz * dz;
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return best;
    }

    /** 方块形状：{@code count} 只容器的 6×6×10 轮廓并集。 */
    public static VoxelShape shape(int count) {
        int n = Math.max(1, Math.min(MAX_VESSELS, count));
        VoxelShape cached = SHAPES[n];
        if (cached != null) {
            return cached;
        }
        VoxelShape shape = Shapes.empty();
        for (int i = 0; i < n; i++) {
            float x = CENTERS[n][i][0];
            float z = CENTERS[n][i][1];
            shape = Shapes.or(shape, Shapes.box(
                    (x - HALF) / 16f, 0f, (z - HALF) / 16f,
                    (x + HALF) / 16f, HEIGHT / 16f, (z + HALF) / 16f));
        }
        SHAPES[n] = shape;
        return shape;
    }
}
