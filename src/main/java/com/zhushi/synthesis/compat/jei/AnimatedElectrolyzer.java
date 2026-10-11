package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.zhushi.synthesis.SynthesisBlocks;
import net.minecraft.client.gui.GuiGraphics;

/**
 * JEI 界面中的 3D 电解装置动画：下位电解槽 + 上位电解器（含旋转的传动杆段）。
 *
 * <p>与"搅拌器在上、盆在下"的原版 Create 搭配一致：电解器（上）驱动电解槽（下）。
 */
public class AnimatedElectrolyzer extends AnimatedKinetics {

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, yOffset, 201);
        matrixStack.mulPose(Axis.XP.rotationDegrees(-15.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));
        int scale = 23;

        // 下：电解槽（y=2），中：放电格（y=1 留空），上：电解器（y=0）
        // JEI 屏幕坐标 +Y 向下，因此 y 值越大越靠下
        blockElement(SynthesisBlocks.ELECTROLYSIS_CELL.get().defaultBlockState())
                .atLocal(0, 2, 0)
                .scale(scale)
                .render(graphics);
        blockElement(SynthesisBlocks.ELECTROLYZER.get().defaultBlockState())
                .atLocal(0, 0, 0)
                .scale(scale)
                .render(graphics);

        matrixStack.popPose();
    }
}
