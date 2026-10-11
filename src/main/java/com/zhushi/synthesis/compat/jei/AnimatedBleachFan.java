package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;

/**
 * JEI 界面中的 3D 鼓风机动画 —— 机壳（已烘焙方块状态）+ 顶部随时间旋转的传动轴。
 *
 * <p>沿用 {@link AnimatedReactor} 的做法：只用必然已烘焙成功的 BlockState 模型，
 * 不引入 PartialModel，从根本上避免紫黑方块。</p>
 */
public class AnimatedBleachFan extends AnimatedKinetics {

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, yOffset, 201);
        matrixStack.mulPose(Axis.XP.rotationDegrees(-15.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));
        int scale = 23;

        // 鼓风机机壳
        blockElement(AllBlocks.ENCASED_FAN.get().defaultBlockState())
                .atLocal(0, 0, 0)
                .scale(scale)
                .render(graphics);

        // 顶部传动轴 —— 表达「鼓风机需要转速」
        matrixStack.pushPose();
        matrixStack.translate(0, -scale, 0);
        blockElement(shaft(Direction.Axis.Y))
                .rotateBlock(0, getCurrentAngle(), 0)
                .atLocal(0, 0, 0)
                .scale(scale)
                .render(graphics);
        matrixStack.popPose();

        matrixStack.popPose();
    }
}
