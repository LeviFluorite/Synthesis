package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.zhushi.synthesis.SynthesisBlocks;
import net.minecraft.client.gui.GuiGraphics;

/**
 * JEI 界面中的 3D 电解装置动画：下位电解槽 + 上位电解器（含旋转的传动杆段）。
 *
 * <p>与"搅拌器在上、盆在下"的原版 Create 搭配一致：电解器（上）驱动电解槽（下）。</p>
 *
 * <p><b>锚点约定</b>（与蒸馏塔 / 液化器一致）：{@code draw()} 传入的 {@code yOffset} 是
 * 「电解槽（最下层方块）的底面落点」，调用方用
 * {@code yOffset = 投影Y - CELL_LOCAL_Y * BLOCK_STEP} 把槽底钉到投影上。
 * 本类内部 {@code atLocal(0, k, 0)} 的 k 是「从锚点向下数第 k 格」，因此：</p>
 * <ul>
 *   <li>电解槽（底）→ k = {@link #CELL_LOCAL_Y}（2），槽底正好落在 yOffset + 2 格；</li>
 *   <li>中间 k = 1 留空 = 「隔一格放电」；</li>
 *   <li>电解器（顶）→ k = 0，底面在 yOffset；</li>
 *   <li>整体高度 {@link #HEIGHT_IN_BLOCKS} = 3 格（电解槽 1 + 空气 1 + 电解器 1）。</li>
 * </ul>
 */
public class AnimatedElectrolyzer extends AnimatedKinetics {

    /** 电解槽（最下层）相对锚点的格数偏移 */
    public static final int CELL_LOCAL_Y = 2;

    /** 整组装置占的竖直格数：电解槽 + 隔一格 + 电解器 */
    public static final int HEIGHT_IN_BLOCKS = 3;

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, yOffset, 201);
        matrixStack.mulPose(Axis.XP.rotationDegrees(-15.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));
        int scale = 23;

        // 下：电解槽（k = CELL_LOCAL_Y，槽底落在锚点 + 2 格 = 投影上）
        // 中：放电格（k = 1 留空）
        // 上：电解器（k = 0，底面在锚点）
        // 注意：JEI 屏幕坐标系里 atLocal 的 +Y 是「向下」，k 越大越靠下
        blockElement(SynthesisBlocks.ELECTROLYSIS_CELL.get().defaultBlockState())
                .atLocal(0, CELL_LOCAL_Y, 0)
                .scale(scale)
                .render(graphics);
        blockElement(SynthesisBlocks.ELECTROLYZER.get().defaultBlockState())
                .atLocal(0, 0, 0)
                .scale(scale)
                .render(graphics);

        matrixStack.popPose();
    }
}
