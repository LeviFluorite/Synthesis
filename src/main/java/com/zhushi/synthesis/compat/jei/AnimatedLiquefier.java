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

    /** 单个方块在屏幕 Y 方向的默认间距（与 {@code scale(23)} 对应，见 {@code SynthesisRecipeCategory#BLOCK_STEP}） */
    private static final int DEFAULT_SCALE = 23;

    /** 分层分离类目里塔身可用的竖直像素上限：层数多时按比例缩小方块，保证整塔落在画布内 */
    private static final int MAX_COLUMN_PIXELS = 96;
    /** 自动缩放的下限（再小就糊成一片了） */
    private static final int MIN_SCALE = 10;

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        drawColumn(graphics, xOffset, yOffset, HEIGHT, DEFAULT_SCALE);
    }

    /**
     * 以「塔底」为锚点按层数绘制液化塔（分层分离 JEI 类目用）。
     *
     * <p>塔底 = {@code bottomY}，层数越多方块越小（自动缩放到
     * {@link #MAX_COLUMN_PIXELS} 内）。层数与 {@code LiquefierData} 一致：
     * 第 1 层在最下、最高层在最上。</p>
     *
     * @param layers 塔层数（1..8；调用方传配方最高层号，至少 2）
     */
    public void drawFromBottom(GuiGraphics graphics, int xOffset, int bottomY, int layers) {
        int height = Math.max(1, Math.min(8, layers));
        int scale = Math.max(MIN_SCALE, Math.min(DEFAULT_SCALE, MAX_COLUMN_PIXELS / height));
        int topY = bottomY - (height - 1) * scale;
        drawColumn(graphics, xOffset, topY, height, scale);
    }

    /**
     * @param topY  顶层方块在屏幕上的锚点 Y（塔底随层数下移 {@code (height-1)*scale}）
     * @param scale 每格方块的像素尺寸；方块在屏幕 Y 方向的间距近似等于它
     */
    private void drawColumn(GuiGraphics graphics, int xOffset, int topY, int height, int scale) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, topY, 201);
        matrixStack.mulPose(Axis.XP.rotationDegrees(-15.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));

        // 储罐塔（自下而上 j=0..height-1）：底层 BOTTOM + 上层 PLAIN
        // 注意：JEI 屏幕坐标系 +Y 指向屏幕下方，底层在最下方（y 最大），顶层在最上方（y=0）
        for (int j = 0; j < height; j++) {
            BlockState state = (j == 0) ? baseState() : middleState();
            blockElement(state)
                    .atLocal(0, height - 1 - j, 0)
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
