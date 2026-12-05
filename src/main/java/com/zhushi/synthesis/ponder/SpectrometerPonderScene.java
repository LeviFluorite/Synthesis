package com.zhushi.synthesis.ponder;

import com.simibubi.create.AllBlocks;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisItems;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * 第一批 Ponder 场景 ③：核磁共振氢谱仪（{@code synthesis:nmr_spectrometer}）。
 *
 * <p>机制以 {@code NmrSpectrometerBlockEntity} / {@code AbstractSpectrometerBlockEntity} 的实现为准：
 * <ul>
 *   <li>单方块检测机，背面接传动轴；处理时间 = 基础 300 tick ÷ max(1, round(|RPM|/16))；</li>
 *   <li>正下方必须有热源（{@code BoilerHeater.findHeat > 0}）；</li>
 *   <li>运行时持续消耗<b>冷却剂</b>：内部 4000 mB 罐、每 4 tick 消耗 1 mB，只接受
 *       {@code synthesis:spectrometer_coolant} 标签里的流体（目前 = 液氮）；管道任意一面可输入；</li>
 *   <li>输入槽放<b>装好样</b>的样品瓶（空样品瓶右键流体容器抽 100 mB），完成后消耗 1 瓶、
 *       回收 1 个空瓶，产出「核磁共振氢谱笔记」；</li>
 *   <li>质谱仪（{@code mass_spectrometer}）流程相同，但不需要热源和冷却剂。</li>
 * </ul>
 *
 * <p>{@code .text()} 的调用顺序 = 生成的 {@code synthesis.ponder.nmr_spectrometer.text_N} 编号顺序。
 */
public final class SpectrometerPonderScene {

    private static final int BASE_PLATE = 5;

    private SpectrometerPonderScene() {
    }

    public static void scene(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("nmr_spectrometer", "NMR Spectrometer");
        scene.configureBasePlate(0, 0, BASE_PLATE);
        PonderSceneUtil.buildBasePlate(scene, util, BASE_PLATE);
        scene.idle(5);

        // ---- 放主机（正面朝北 = 朝向镜头；传动轴接在背面/南面） ----
        BlockPos machinePos = util.grid().at(2, 2, 2);
        scene.world().setBlock(machinePos, SynthesisBlocks.NMR_SPECTROMETER.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.NORTH), false);
        scene.world().showSection(util.select().position(machinePos), Direction.DOWN);
        scene.idle(10);

        // ---- text_1：这台机器是干什么的 ----
        scene.overlay().showText(80)
                .text("The NMR Spectrometer is a single-block detector that identifies molecular structure - the isomers that mass spectrometry cannot tell apart.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(machinePos));
        scene.idle(70);

        // ---- text_2：正下方热源 ----
        BlockPos heatPos = util.grid().at(2, 1, 2);
        scene.world().setBlock(heatPos, Blocks.CAMPFIRE.defaultBlockState(), false);
        scene.world().showSection(util.select().position(heatPos), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(70)
                .text("It needs a heat source right below it (blaze burner, campfire...).")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(heatPos));
        scene.idle(60);

        // ---- text_3：背面传动轴（转速档位） ----
        BlockPos shaftPos = util.grid().at(2, 2, 3);
        scene.world().setBlock(shaftPos, PonderSceneUtil.shaftState(Direction.Axis.Z), false);
        scene.world().showSection(util.select().position(shaftPos), Direction.SOUTH);
        scene.idle(10);
        scene.overlay().showText(80)
                .text("Connect a shaft to its back: every 16 RPM adds one speed tier and shortens the analysis.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(shaftPos));
        scene.idle(70);

        // ---- text_4：侧面管道输入液氮冷却剂 ----
        BlockPos coolantPos = util.grid().at(4, 1, 2);
        scene.world().setBlock(coolantPos, AllBlocks.FLUID_TANK.getDefaultState(), false);
        scene.world().showSection(util.select().position(coolantPos), Direction.UP);
        Vec3 coolantFrom = util.vector().topOf(coolantPos).add(-0.2, 0.6, 0.0);
        Vec3 coolantTo = util.vector().blockSurface(machinePos, Direction.EAST).add(0.1, 0.0, 0.0);
        scene.overlay().showLine(PonderPalette.INPUT, coolantFrom, coolantTo, 120);
        scene.idle(10);
        scene.overlay().showText(90)
                .text("Pipe liquid nitrogen into the side as coolant: 4000 mB buffer, consumed while it runs.")
                .attachKeyFrame()
                .colored(PonderPalette.INPUT)
                .placeNearTarget()
                .pointAt(coolantTo);
        scene.idle(80);

        // ---- text_5：装样（空样品瓶右键流体容器抽 100 mB 后放进输入槽） ----
        Vec3 sampleSpot = util.vector().blockSurface(machinePos, Direction.NORTH);
        scene.overlay().showControls(sampleSpot, Pointing.RIGHT, 50)
                .rightClick()
                .withItem(new ItemStack(SynthesisItems.SAMPLE_VIAL.get()));
        scene.idle(8);
        scene.overlay().showText(90)
                .text("Load a sample: right-click a fluid container with an empty Sample Vial to take 100 mB, then insert the vial.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(sampleSpot);
        scene.idle(80);

        // ---- text_6：产出氢谱笔记与空瓶；顺带对比质谱仪 ----
        scene.overlay().showText(90)
                .text("It outputs an NMR note and returns the empty vial. The Mass Spectrometer works the same way but needs no heat or coolant.")
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(machinePos, Direction.WEST));
        scene.idle(80);
    }
}
