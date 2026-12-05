package com.zhushi.synthesis.ponder;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Ponder 场景搭建小工具。
 *
 * <p>本模组<b>没有</b>随包提供 {@code assets/synthesis/ponder/*.nbt} 蓝图（本次改动边界只到
 * {@code ponder/**} 这个 Java 包），而 Ponder 的场景必须从蓝图加载底板：
 * {@code PonderSceneRegistry.loadSchematic} 找不到 {@code ponder/<path>.nbt} 时只会打一条 error
 * 并返回一个空 {@code StructureTemplate}，所以 {@code showBasePlate()} 什么都不会显示。
 *
 * <p>因此第一批场景一律「程序化搭场景」：底板用 Create 蓝图里同款的
 * 白混凝土/雪块棋盘格自己铺，机器方块用 {@code world().setBlocks(...)} 现放。
 * 好处是零资源依赖；代价是方块必须全部在场景里显式摆出来。
 */
public final class PonderSceneUtil {

    private PonderSceneUtil() {
    }

    /**
     * 铺一块 {@code size × size} 的 Ponder 底板（Create 原版蓝图的 y=0 层就是
     * {@code white_concrete} / {@code snow_block} 棋盘格），并整块淡入显示。
     *
     * <p>必须先调用 {@code scene.configureBasePlate(0, 0, size)}，否则相机取景和
     * 「底板之外不影响缩放」的判定会按空蓝图的 0 尺寸来算。
     */
    public static void buildBasePlate(SceneBuilder scene, SceneBuildingUtil util, int size) {
        Selection light = null;
        Selection dark = null;
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                Selection pos = util.select().position(x, 0, z);
                if ((x + z) % 2 == 0) {
                    light = light == null ? pos : light.add(pos);
                } else {
                    dark = dark == null ? pos : dark.add(pos);
                }
            }
        }
        if (light != null) {
            scene.world().setBlocks(light, Blocks.WHITE_CONCRETE.defaultBlockState(), false);
        }
        if (dark != null) {
            scene.world().setBlocks(dark, Blocks.SNOW_BLOCK.defaultBlockState(), false);
        }
        Selection all = light == null ? dark : (dark == null ? light : light.add(dark));
        if (all != null) {
            scene.world().showSection(all, Direction.UP);
        }
    }

    /**
     * 摆一根 Create 流体储罐柱（1 格宽、{@code height} 层高）。
     *
     * <p>储罐的 {@code TOP}/{@code BOTTOM} 必须手动按层写：Ponder 的
     * {@code SchematicLevel.setBlock} 不跑方块邻居更新，所以 Create 不会帮我们算
     * 「这一段是哪一层」，只能按蓝图里的写法逐格指定。
     *
     * @param bottom 最底下一格的坐标
     * @param height 层数（液化柱 2..8、反应釜 1..8）
     */
    public static void placeTankColumn(SceneBuilder scene, BlockPos bottom, int height) {
        for (int y = 0; y < height; y++) {
            BlockState state = AllBlocks.FLUID_TANK.getDefaultState()
                    .setValue(FluidTankBlock.TOP, y == height - 1)
                    .setValue(FluidTankBlock.BOTTOM, y == 0);
            scene.world().setBlock(bottom.above(y), state, false);
        }
    }

    /** Create 传动轴的方块状态（轴 = 给定方向轴）。 */
    public static BlockState shaftState(Direction.Axis axis) {
        return AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, axis);
    }
}
