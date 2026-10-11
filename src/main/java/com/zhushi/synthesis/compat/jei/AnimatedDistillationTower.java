package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.common.SynthesisTankBlock;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.block.state.BlockState;

/**
 * JEI 界面中的 3D 分馏塔动画。
 *
 * ★ 渲染方式：使用已烘焙的方块 {@link BlockState}（blockElement(BlockState)），
 *   而不是 Flywheel {@code PartialModel}——方块状态模型在游戏内必然已烘焙成功，
 *   从根本上绕开 PartialModel 注册/烘焙问题（曾导致 JEI 动画显示紫黑立方体）。
 *
 * 组成（自下而上）：烈焰人加热器（可选，紧贴塔基下方）+ 塔基（BOTTOM=true）
 * + 塔身（PLAIN）+ 塔顶（PLAIN），塔层数随配方输出数变化。
 */
public class AnimatedDistillationTower extends AnimatedKinetics {

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        draw(graphics, xOffset, yOffset, 3, null);
    }

    /**
     * 绘制分馏塔。
     *
     * @param height 塔层数（随配方输出数变化，至少 1）
     * @param heat   烈焰人加热器热度；null 表示不画加热器（无热源配方）
     */
    public void draw(GuiGraphics graphics, int xOffset, int yOffset, int height, BlazeBurnerBlock.HeatLevel heat) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, yOffset, 201);
        matrixStack.mulPose(Axis.XP.rotationDegrees(-15.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));
        int scale = 23;

        // 烈焰人加热器 — 塔基正下方（y 多 1），紧贴无间隔
        // 注意：JEI 屏幕坐标系 +Y 指向屏幕下方，塔底在最下方，烈焰人在塔底再下 1 格
        if (heat != null) {
            blockElement(AllBlocks.BLAZE_BURNER.get().defaultBlockState())
                    .atLocal(0, height, 0)
                    .scale(scale)
                    .render(graphics);
        }

        // 储罐塔（自下而上 j=0..height-1）：塔基 BOTTOM + 塔身 PLAIN + 塔顶 PLAIN
        // 底层（j=0）在最下方（y 最大），顶层（j=height-1）在最上方（y=0）
        for (int j = 0; j < height; j++) {
            BlockState state;
            if (j == 0) state = baseState();
            else if (j == height - 1) state = topState();
            else state = middleState();
            blockElement(state)
                    .atLocal(0, height - 1 - j, 0)
                    .scale(scale)
                    .render(graphics);
        }

        matrixStack.popPose();
    }

    /** 塔基：bottom=true（实心底座储罐） */
    private static BlockState baseState() {
        return SynthesisBlocks.DISTILLATION_TANK.get().defaultBlockState()
                .setValue(SynthesisTankBlock.BOTTOM, true);
    }

    /** 塔身：普通边框储罐（无窗） */
    private static BlockState middleState() {
        return SynthesisBlocks.DISTILLATION_TANK.get().defaultBlockState()
                .setValue(SynthesisTankBlock.SHAPE, FluidTankBlock.Shape.PLAIN);
    }

    /** 塔顶：普通边框储罐（PLAIN 无窗，避免透明窗在 JEI 渲染中显示为黑块） */
    private static BlockState topState() {
        return SynthesisBlocks.DISTILLATION_TANK.get().defaultBlockState()
                .setValue(SynthesisTankBlock.SHAPE, FluidTankBlock.Shape.PLAIN);
    }
}
