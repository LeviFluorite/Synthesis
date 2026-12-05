package com.zhushi.synthesis.ponder;

import com.zhushi.synthesis.SynthesisItems;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * 第一批 Ponder 场景 ①：液化精馏柱（{@code synthesis:liquefier_controller}）。
 *
 * <p>机制以 {@code LiquefierData} 的实现为准（不是企划稿）：
 * <ul>
 *   <li>控制器右键任意一格 <b>Create 普通流体储罐</b> → 整座结构就地激活，固定消耗 1 个控制器；</li>
 *   <li>尺寸：宽 1..3、高 2..8（{@code LiquefierData.MIN_HEIGHT/MAX_WIDTH/MAX_HEIGHT}）；</li>
 *   <li>正方向：气体从<b>最底层</b>进，逐层向上冷凝，冷凝液留在本层、超过半层就向下溢流，
 *       每层都能被管道抽走（{@code tickColumn}）；</li>
 *   <li>反方向：底部进液、气化后从顶部出气（{@code Mode.EVAPORATE}）；</li>
 *   <li>分层分离配方按层号产出不同馏分（{@code LiquefactionFractionRecipe}）；</li>
 *   <li>结构倍率 = 宽² ×（高−1），最小塔 1×1×2 = 1 倍、3×3×8 = 63 倍。</li>
 * </ul>
 *
 * <p>分镜里的文字一律走 Ponder 的 {@code text(String)} 默认文案：Ponder 会按调用顺序自动生成
 * {@code synthesis.ponder.liquefier.text_1..N} 的 lang key，所以<b>本类 {@code .text()} 的调用顺序
 * 就是 lang key 的编号顺序</b>，改顺序必须同步改语言文件。
 */
public final class LiquefierPonderScene {

    /** 储罐柱层数：2..8 都是合法值，演示用 4 层。 */
    private static final int COLUMN_HEIGHT = 4;
    private static final int BASE_PLATE = 5;

    private LiquefierPonderScene() {
    }

    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("liquefier", "Liquefaction Rectification Column");
        scene.configureBasePlate(0, 0, BASE_PLATE);
        PonderSceneUtil.buildBasePlate(scene, util, BASE_PLATE);
        scene.idle(5);

        // ---- 搭一座 4 层高的 Create 流体储罐柱 ----
        BlockPos columnBottom = util.grid().at(2, 1, 2);
        Selection column = util.select().fromTo(2, 1, 2, 2, COLUMN_HEIGHT, 2);
        PonderSceneUtil.placeTankColumn(scene, columnBottom, COLUMN_HEIGHT);
        scene.world().showSection(column, Direction.UP);
        scene.idle(10);

        // ---- text_1：用控制器右键激活整座结构 ----
        Vec3 controllerSpot = util.vector().blockSurface(util.grid().at(2, 2, 2), Direction.NORTH);
        scene.overlay().showControls(controllerSpot, Pointing.RIGHT, 40)
                .rightClick()
                .withItem(new ItemStack(SynthesisItems.LIQUEFIER_CONTROLLER.get()));
        scene.idle(8);
        scene.overlay().showText(80)
                .text("Right-click any block of a Create fluid tank with the Liquefier Controller to make the whole structure a rectification column.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(controllerSpot);
        scene.idle(70);

        // ---- text_2：尺寸与消耗 ----
        scene.overlay().showText(70)
                .text("The whole structure costs a single controller. Width 1-3 blocks, height 2-8 layers.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(util.grid().at(2, COLUMN_HEIGHT, 2)));
        scene.idle(60);

        // 柱体西侧画两条流动指示线：进料（蓝）自下而上、出料（橙）自上而下
        Vec3 laneBottom = util.vector().centerOf(util.grid().at(2, 1, 2)).add(-0.55, -0.25, -0.55);
        Vec3 laneTop = util.vector().centerOf(util.grid().at(2, COLUMN_HEIGHT, 2)).add(-0.55, 0.25, -0.55);

        // ---- text_3：气体自下而上 ----
        scene.overlay().showBigLine(PonderPalette.INPUT, laneBottom, laneTop, 110);
        scene.idle(10);
        scene.overlay().showText(80)
                .text("Gas is fed into the bottom layer. As it rises, condensable parts condense on the matching layer.")
                .attachKeyFrame()
                .colored(PonderPalette.INPUT)
                .placeNearTarget()
                .pointAt(util.vector().centerOf(util.grid().at(2, 2, 2)).add(-0.55, 0.0, 0.0));
        scene.idle(70);

        // ---- text_4：冷凝液自上而下溢流、每层可抽 ----
        scene.overlay().showBigLine(PonderPalette.OUTPUT, laneTop, laneBottom, 110);
        scene.overlay().showText(80)
                .text("Condensate stays on its layer; when that layer fills up it overflows downward, and pipes can drain any layer.")
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .placeNearTarget()
                .pointAt(util.vector().centerOf(util.grid().at(2, 3, 2)).add(-0.55, 0.0, 0.0));
        scene.idle(70);

        // ---- text_5：反向运行（液体进、气体出） ----
        Vec3 reverseIn = util.vector().centerOf(util.grid().at(2, 1, 2)).add(0.55, 0.0, 0.55);
        Vec3 reverseOut = util.vector().centerOf(util.grid().at(2, COLUMN_HEIGHT, 2)).add(0.55, 0.3, 0.55);
        scene.overlay().showLine(PonderPalette.INPUT, reverseIn, reverseIn.add(0.0, 0.7, 0.0), 80);
        scene.overlay().showLine(PonderPalette.OUTPUT, reverseOut, reverseOut.add(0.0, 0.9, 0.0), 80);
        scene.overlay().showText(80)
                .text("It also runs in reverse: feed liquid at the bottom and it evaporates, leaving gas at the top.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(reverseOut);
        scene.idle(70);

        // ---- text_6：分层分离 ----
        for (int layer = 0; layer < COLUMN_HEIGHT; layer++) {
            PonderPalette color = layer % 2 == 0 ? PonderPalette.GREEN : PonderPalette.BLUE;
            scene.overlay().showOutline(color, new Object(),
                    util.select().fromTo(2, 1 + layer, 2, 2, 1 + layer, 2), 70);
        }
        scene.overlay().showText(80)
                .text("Fraction recipes give different layers different products, so one column can split a mixture.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(util.grid().at(2, 2, 2)).add(0.0, 0.0, 0.7));
        scene.idle(70);

        // ---- text_7：结构倍率 ----
        scene.overlay().showOutline(PonderPalette.GREEN, new Object(), column, 70);
        scene.overlay().showText(80)
                .text("Throughput multiplier = width x width x (layers - 1): a 3x3x8 column is 63 times faster than a 1x1x2 one.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(util.grid().at(2, COLUMN_HEIGHT, 2)).add(0.0, 0.0, 0.7));
        scene.idle(70);
    }
}
