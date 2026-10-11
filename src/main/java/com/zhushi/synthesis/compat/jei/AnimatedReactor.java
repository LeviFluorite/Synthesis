package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.zhushi.synthesis.SynthesisBlocks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;

/**
 * JEI 界面中的 3D 反应器动画。
 *
 * ★ 渲染方式：使用已烘焙的方块 {@code BlockState}（blockElement(BlockState)），
 *   而不是 Flywheel {@code PartialModel}——方块状态模型在游戏内必然已烘焙成功，
 *   从根本上绕开 PartialModel 注册/烘焙问题（曾导致 JEI 动画显示紫黑立方体）。
 *
 * 组成：机壳（用户自绘模型）+ 顶部传动轴（Create 轴模型，绕自身中心持续旋转，
 * 表现应力输入）。
 */
public class AnimatedReactor extends AnimatedKinetics {

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, yOffset, 201);
        matrixStack.mulPose(Axis.XP.rotationDegrees(-15.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));
        int scale = 23;

        // 机壳（用户自绘模型）
        blockElement(SynthesisBlocks.REACTOR.get().defaultBlockState())
                .atLocal(0, 0, 0)
                .scale(scale)
                .render(graphics);

        // 传动杆 — 立在机壳顶部（屏幕上方 1 格）。
        // JEI 屏幕坐标系 +Y 指向屏幕下方 → 机壳顶部在 y=-scale/2，杆中心在 y=-scale。
        // 使用 GuiRenderBuilder.rotateBlock() 绕模型自身中心旋转，旋转圆心天然正确
        //（不再手动 PoseStack 平移旋转，避免圆心偏移）。
        matrixStack.pushPose();
        matrixStack.translate(0, -scale, 0);          // 到杆中心（机壳顶部上方 1 格）
        blockElement(shaft(Direction.Axis.Y))
                .rotateBlock(0, getCurrentAngle(), 0)
                .atLocal(0, 0, 0)
                .scale(scale)
                .render(graphics);
        matrixStack.popPose();

        matrixStack.popPose();
    }
}
