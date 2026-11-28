package com.zhushi.synthesis.compat.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.zhushi.synthesis.SynthesisBlocks;
import net.minecraft.client.gui.GuiGraphics;

/**
 * JEI 界面里的「鼓风机 + 悬浮漂白液」动画 —— 画法与 Create 官方
 * {@code ProcessingViaFanCategory#draw} 保持一致（用户要求向原版吹风类目看齐）：
 *
 * <ol>
 *   <li><b>扇叶</b>：{@link AllPartialModels#ENCASED_FAN_INNER}（Create 自家的 partial model），
 *       绕自身中心按渲染时间旋转 {@code getCurrentAngle() * 16}，这是「吹气」动画的来源；</li>
 *   <li><b>机壳</b>：{@code create:block/encased_fan} 已烘焙方块状态，绕 Y 轴转 180°
 *       让圆形护网朝向观察者（官方写法）；</li>
 *   <li><b>悬浮漂白液</b>：风扇正前方 {@link #FLUID_DISTANCE} 格的漂白液方块。
 *       用 {@code SynthesisBlocks.BLEACH_BLOCK} 的 BlockState 交给 {@code GuiGameElement}，
 *       它会先画空模型、再调用流体渲染，从而得到 Create JEI 常用的<b>半透明流体方块</b>效果
 *       （官方洗涤类目里的水方块就是这么画的）。</li>
 * </ol>
 *
 * <p><b>锚点约定</b>（与蒸馏塔 / 液化器 / 分层分离一致）：传入的 {@code yOffset} 是「机壳所在格
 * 的<b>底面</b>」在屏幕上的 Y。漂白液在 {@code atLocal(0,0,2)}，投影方向为屏幕右下，
 * 在 {@code scale = 24}、俯角 {@code -12.5°} 下整组模型的最低点（漂白液方块的底角）位于
 * {@code yOffset + 14}；调用方按此把最低点钉到投影中心线上，模型不会悬空。</p>
 *
 * <p><b>为什么不自己写 PartialModel？</b>本模组其它类目刻意只使用已烘焙的 BlockState，
 * 是为了绕开自建 PartialModel 烘焙失败导致的紫黑方块；这里用的是 Create 官方
 * {@code AllPartialModels}，它由 Create 客户端初始化时统一烘焙，官方 JEI 类目同样直接引用，
 * 属于「必然已烘焙」的模型。</p>
 */
public class AnimatedBleachFan extends AnimatedKinetics {

    /** 每格方块的像素尺寸 —— 与 Create 官方 {@code ProcessingViaFanCategory.SCALE} 相同 */
    public static final int SCALE = 24;

    /** 漂白液方块与风扇的距离（格）：官方洗涤类目把水方块放在风扇正前方 2 格 */
    public static final int FLUID_DISTANCE = 2;

    /**
     * 整组模型最低点相对 {@code yOffset} 的屏幕下移量（像素）。
     *
     * <p>推导：屏幕 Y 方向的投影系数为 {@code 0.2}（俯角 -12.5° 时
     * {@code sin12.5° × cos22.5° ≈ 0.2}），漂白液前移 2 格 → {@code 0.2×2×24 ≈ 9.6}，
     * 方块自身底角再低 {@code 0.2×24 ≈ 4.8}，合计约 14.4，取整 14。</p>
     */
    public static final int FLUID_BOTTOM_OFFSET = 14;

    @Override
    public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
        PoseStack matrixStack = graphics.pose();
        matrixStack.pushPose();
        matrixStack.translate(xOffset, yOffset, 201);
        // 官方风扇类目用的是 -12.5°（比本模组其它类目的 -15.5° 略平），照抄以还原原版观感
        matrixStack.mulPose(Axis.XP.rotationDegrees(-12.5f));
        matrixStack.mulPose(Axis.YP.rotationDegrees(22.5f));

        // ① 扇叶：绕自身中心持续旋转 = 「吹风」动画
        blockElement(AllPartialModels.ENCASED_FAN_INNER)
                .rotateBlock(180, 0, getCurrentAngle() * 16)
                .scale(SCALE)
                .render(graphics);

        // ② 机壳：默认朝北；模型绕 Y 轴转 180° 让护网朝向观察者，底面落在锚点上
        blockElement(AllBlocks.ENCASED_FAN.get().defaultBlockState())
                .rotateBlock(0, 180, 0)
                .atLocal(0, 0, 0)
                .scale(SCALE)
                .render(graphics);

        // ③ 悬浮漂白液：风扇正前方 2 格（屏幕上位于风扇右下方），半透明流体方块
        blockElement(SynthesisBlocks.BLEACH_BLOCK.get().defaultBlockState())
                .atLocal(0, 0, FLUID_DISTANCE)
                .scale(SCALE)
                .render(graphics);

        matrixStack.popPose();
    }
}
