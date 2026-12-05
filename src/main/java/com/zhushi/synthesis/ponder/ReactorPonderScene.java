package com.zhushi.synthesis.ponder;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisItems;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * 第一批 Ponder 场景 ②：工业反应釜（{@code synthesis:reactor_controller}）。
 *
 * <p>机制以 {@code ReactorData} / {@code ReactorRecipe} 的实现为准：
 * <ul>
 *   <li>控制器右键任意一格 <b>Create 普通流体储罐</b> → 整座结构就地激活（不换方块），固定消耗 1 个控制器；</li>
 *   <li>尺寸：宽 1..3、高 1..8（{@code ReactorData.MAX_WIDTH/MAX_HEIGHT}）；</li>
 *   <li>热源：底面下方按 {@code BoilerHeater.findHeat} 判定，烈焰人燃烧室/营火等都能当热源；</li>
 *   <li>转速：<b>外壁加压阀</b>上报，≤64 RPM = 加压（PRESSURIZED）、&gt;64 RPM = 高压（HIGH_PRESSURE）；</li>
 *   <li>物品：3 槽（输入 / 催化剂 / 产物），催化剂不消耗；</li>
 *   <li>流体：配方用 {@code input_mols}/{@code output_mols} 按 mol 声明，机器按罐里实际物态折算成 mB
 *       （气体和液化气都认），产物进 2 个产物罐；</li>
 *   <li>结构越大容量越高（容量 = min(上限, 每块容量 × 方块数)）。</li>
 * </ul>
 *
 * <p>{@code .text()} 的调用顺序 = 生成的 {@code synthesis.ponder.reactor.text_N} 编号顺序。
 */
public final class ReactorPonderScene {

    /** 储罐柱层数（反应釜合法高度 1..8，演示用 3 层）。 */
    private static final int COLUMN_HEIGHT = 3;
    private static final int BASE_PLATE = 5;

    private ReactorPonderScene() {
    }

    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("reactor", "Industrial Reaction Kettle");
        scene.configureBasePlate(0, 0, BASE_PLATE);
        PonderSceneUtil.buildBasePlate(scene, util, BASE_PLATE);
        scene.idle(5);

        // ---- 搭一座 3 层高的 Create 流体储罐柱（最底层 y=2，下面留给热源） ----
        BlockPos columnBottom = util.grid().at(2, 2, 2);
        int columnTopY = 2 + COLUMN_HEIGHT - 1;
        Selection column = util.select().fromTo(2, 2, 2, 2, columnTopY, 2);
        PonderSceneUtil.placeTankColumn(scene, columnBottom, COLUMN_HEIGHT);
        scene.world().showSection(column, Direction.UP);
        scene.idle(10);

        // ---- text_1：用控制器右键激活整座结构 ----
        Vec3 controllerSpot = util.vector().blockSurface(util.grid().at(2, 3, 2), Direction.NORTH);
        scene.overlay().showControls(controllerSpot, Pointing.RIGHT, 40)
                .rightClick()
                .withItem(new ItemStack(SynthesisItems.REACTOR_CONTROLLER.get()));
        scene.idle(8);
        scene.overlay().showText(80)
                .text("Right-click any Create fluid tank block with the Reactor Controller to make the whole structure an industrial reaction kettle.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(controllerSpot);
        scene.idle(70);

        // ---- text_2：尺寸与容量 ----
        scene.overlay().showText(70)
                .text("Up to 3 wide and 8 tall, with a fixed cost of one controller; larger structures hold more input and product.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(util.grid().at(2, columnTopY, 2)));
        scene.idle(60);

        // ---- text_3：底面热源 ----
        BlockPos heatPos = util.grid().at(2, 1, 2);
        scene.world().setBlock(heatPos, AllBlocks.BLAZE_BURNER.getDefaultState()
                .setValue(BlazeBurnerBlock.HEAT_LEVEL, BlazeBurnerBlock.HeatLevel.KINDLED), false);
        scene.world().showSection(util.select().position(heatPos), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(80)
                .text("A heat source under the bottom face (blaze burner, campfire...) heats the kettle; recipes require a minimum heat level.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(heatPos));
        scene.idle(70);

        // ---- text_4：外壁加压阀 + 传动轴 ----
        BlockPos valvePos = util.grid().at(2, 3, 1);
        BlockPos valveShaftPos = util.grid().at(2, 3, 0);
        scene.world().setBlock(valvePos, SynthesisBlocks.PRESSURE_VALVE.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.NORTH), false);
        scene.world().setBlock(valveShaftPos, PonderSceneUtil.shaftState(Direction.Axis.Z), false);
        scene.world().showSection(util.select().position(valvePos).add(util.select().position(valveShaftPos)), Direction.NORTH);
        scene.idle(10);
        scene.overlay().showText(90)
                .text("Mount a Pressure Valve on the outer wall and drive it by shaft: up to 64 RPM is pressurized, above that is high pressure.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(valvePos, Direction.NORTH));
        scene.idle(80);

        // ---- text_5：顶部投料（输入槽 + 催化剂槽） ----
        BlockPos chutePos = util.grid().at(2, columnTopY + 1, 2);
        scene.world().setBlock(chutePos, AllBlocks.CHUTE.getDefaultState(), false);
        scene.world().showSection(util.select().position(chutePos), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(80)
                .text("Items enter through the chute on top: one input slot and one catalyst slot. Catalysts are not consumed.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(chutePos, Direction.NORTH));
        scene.idle(70);

        // ---- text_6：按 mol 投料（流体从侧面进出） ----
        Vec3 fluidInFace = util.vector().blockSurface(util.grid().at(2, 3, 2), Direction.EAST);
        Vec3 fluidIn = fluidInFace.add(0.5, 0.0, 0.0);
        scene.overlay().showLine(PonderPalette.INPUT, fluidIn, fluidInFace, 90);
        scene.overlay().showText(90)
                .text("Recipe fluids are declared in mol. The kettle converts mol to mB by the fluid state in the tank, so gas and liquefied gas both work.")
                .attachKeyFrame()
                .colored(PonderPalette.INPUT)
                .placeNearTarget()
                .pointAt(fluidInFace);
        scene.idle(80);

        // ---- text_7：产物（2 个产物罐 + 物品输出槽） ----
        Vec3 fluidOutFace = util.vector().blockSurface(util.grid().at(2, 2, 2), Direction.EAST);
        Vec3 fluidOut = fluidOutFace.add(0.5, 0.0, 0.0);
        scene.overlay().showLine(PonderPalette.OUTPUT, fluidOutFace, fluidOut, 90);
        scene.overlay().showText(90)
                .text("Products leave as two output tanks on the structure (pipe them out) plus one item output slot (take it with a funnel).")
                .attachKeyFrame()
                .colored(PonderPalette.OUTPUT)
                .placeNearTarget()
                .pointAt(fluidOut);
        scene.idle(80);
    }
}
