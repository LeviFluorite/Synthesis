package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.block.state.BlockState;

/**
 * JEI 界面中的 3D 液化器动画。
 *
 * 液化器（冷却器）为被动气体冷凝，无需 RPM/热源——因此不绘制传动杆，
 * 只显示多层储罐塔（底层 BOTTOM + 上层 PLAIN）。
 */
public class AnimatedLiquefier extends AnimatedKinetics {

    /** 液化器最小高度 2 层（控制器转换要求 getMinHeight()=2）；JEI 类目用它把塔底锚到投影上 */
    public static final int HEIGHT = 2;

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, yOffset, 201);
        matrixStack.mulPose(Axis.XP.rotationDegrees(-15.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));
        int scale = 23;

        // 储罐塔（自下而上 j=0..HEIGHT-1）：底层 BOTTOM + 上层 PLAIN
        // 注意：JEI 屏幕坐标系 +Y 指向屏幕下方，底层在最下方（y 最大），顶层在最上方（y=0）
        for (int j = 0; j < HEIGHT; j++) {
            BlockState state = (j == 0) ? baseState() : middleState();
            blockElement(state)
                    .atLocal(0, HEIGHT - 1 - j, 0)
                    .scale(scale)
                    .render(graphics);
        }

        matrixStack.popPose();
    }

    /** 底层储罐（实心底座） */
    private static BlockState baseState() {
        return SynthesisBlocks.LIQUEFIER_TANK.get().defaultBlockState()
                .setValue(SynthesisTankBlock.BOTTOM, true);
    }

    /** 上层储罐（无窗边框） */
    private static BlockState middleState() {
        return SynthesisBlocks.LIQUEFIER_TANK.get().defaultBlockState()
                .setValue(SynthesisTankBlock.SHAPE, FluidTankBlock.Shape.PLAIN);
    }
}
