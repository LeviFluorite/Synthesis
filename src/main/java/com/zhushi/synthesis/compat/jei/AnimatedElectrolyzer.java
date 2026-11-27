package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.electrolysis.ElectrolyzerBlock;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;

/**
 * JEI 界面中的 3D 电解装置动画：下位电解槽 + 上位电解器。
 *
 * <p>注意：<b>电解槽只是被动池体，不画任何传动杆</b>（1.0.83 用户反馈：池子里插一根轴很多余）；
 * 传动接口在电解器身上（{@code FACING} 恒 UP，轴从电解器顶面伸出 4px，实机由
 * {@code ElectrolyzerRenderer} 绘制）。JEI 里两者都只渲染方块模型本身。</p>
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
        // ★ 必须显式把 FACING 设成 UP：{@link DirectionalKineticBlock} 的 FACING 默认值是 NORTH，
        //   而电解器在游戏里由 getStateForPlacement/onPlace 强制为 UP（凹面朝下、轴口朝上）。
        //   1.0.83 用户反馈「图里槽口朝前/侧放」就是 defaultBlockState() 拿到 facing=north，
        //   方块模型被 blockstate 的 x:90 旋转放倒 —— 显式设 UP 后与游戏内朝向一致。
        blockElement(SynthesisBlocks.ELECTROLYZER.get().defaultBlockState()
                        .setValue(ElectrolyzerBlock.FACING, Direction.UP))
                .atLocal(0, 0, 0)
                .scale(scale)
                .render(graphics);

        matrixStack.popPose();
    }
}
