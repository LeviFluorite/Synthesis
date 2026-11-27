package com.zhushi.synthesis.compat.jei;

import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.recipe.ElectrolysisRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import com.zhushi.synthesis.util.ChemUnits;
import com.mojang.blaze3d.vertex.PoseStack;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * 电解配方 — 电解液输入 → 电解槽/电解器 → 至多 2 种产物。
 *
 * <p>布局（{@link SynthesisRecipeCategory#WIDTH}×{@link SynthesisRecipeCategory#HEIGHT}）：</p>
 * <pre>
 *   「输入」                           「产物」
 *   [输入 ]                        [产物 1]
 *   ≈ 27.778 mol                   ≈ 0.0223 mol
 *                 3D 电解装置       [产物 2]
 *              （电解器在上、电解槽在下，中间隔一格放电）  ≈ 0.0112 mol
 *   「电解槽 + 电解器（隔一格放电）」
 * </pre>
 *
 * <p><b>本次修正（用户截图反馈）：</b></p>
 * <ol>
 *   <li><b>模型锚点</b>：以前固定 {@code MACHINE_Y = 14} 把 3 格高的装置硬塞进画布顶部，
 *       电解器被画到 y&lt;0（裁掉），电解槽底离投影还差 4px，看起来"模型飘、投影对不上"。
 *       现在与分馏塔/液化器同一套算法：{@code MACHINE_Y = 投影Y - 电解槽格偏移 * BLOCK_STEP}，
 *       让<b>电解槽底面正好落在投影上</b>，整组装置完整可见，缩放保持 {@code scale = 23} 不变。</li>
 *   <li><b>文字</b>：底部两行同色小字（装置形态 + 转速提示）不再上下叠放 ——
 *       底部只留一行「电解槽 + 电解器（隔一格放电）」（加亮颜色），
 *       完整两行说明改成<b>鼠标悬停机器时</b>的 tooltip（{@link #getTooltip}）。</li>
 *   <li><b>摩尔数</b>：流体槽悬浮提示带「X mB ≈ Y mol」（基类 {@code addFluidSlotWithMol}），
 *       槽位下方再画一条常驻旁注「≈ Y mol」（数据来自 {@link ChemUnits}，基准 B：1 mB = 1 mL）。</li>
 * </ol>
 */
public class ElectrolysisRecipeCategory extends SynthesisRecipeCategory<ElectrolysisRecipe> {

    // 输入槽（左侧，电解液）——位置沿用旧布局，不重排
    private static final int INPUT_Y = 38;

    // 投影（装置组的最底层 = 电解槽底面落点）
    private static final int SHADOW_Y = 68;

    /**
     * 电解装置动画的绘制锚点（{@code yOffset}）：
     * 动画内部电解槽在 {@link AnimatedElectrolyzer#CELL_LOCAL_Y} 格，所以要把锚点抬高相应格数，
     * 槽底才会落在 {@link #SHADOW_Y} 的投影上（与蒸馏塔 / 液化器的反推公式一致）。
     */
    private static final int MACHINE_Y = SHADOW_Y - AnimatedElectrolyzer.CELL_LOCAL_Y * BLOCK_STEP;

    // 产物槽（右侧，最多 2 个）——位置沿用旧布局
    private static final int[] OUT_Y = {26, 54};

    // 常驻旁注 / 底部说明的配色
    //
    // 1.0.83 用户反馈：原来 mol 旁注 0xFF8FD4E8、底部说明 0xFFB8E2F2 都是浅蓝，JEI 配方页底色是
    // 浅灰（Create 类目页），浅蓝小字几乎看不清。这里统一改成深色系：
    //   - mol 旁注：用户指定深青 {@link #COLOR_MOL}，并放大 {@link #MOL_SCALE} 倍（「加深/加大」）；
    //   - 底部说明：比 mol 旁注再深一档的深蓝灰 {@link #COLOR_NOTE}，拆两行错开画；
    //   - 「输入/产物」标签：同步换成深绿 / 深琥珀（原来亮绿/亮橙在浅灰底上对比不足）。
    private static final int COLOR_MOL = 0xFF206080;
    private static final int COLOR_NOTE = 0xFF14394A;
    private static final int COLOR_IN_DARK = 0xFF1E6B1E;
    private static final int COLOR_OUT_DARK = 0xFF8A4A00;

    /** mol 旁注放大倍数（用户要求「加大」；1.2 倍后仍不会碰到机器禁区 / 右侧边界） */
    private static final float MOL_SCALE = 1.2f;

    /**
     * 底部说明的行位（两行错开，避免和模型/槽位重叠）：
     * 画布高 {@link SynthesisRecipeCategory#HEIGHT}=108，第一行 y=84、行距 10，第二行落到 94（字高 8，不越界）；
     * 水平方向整体在机器投影（y≥68 时投影底边约 79）下方，且第一行从 x=6 起、第二行缩进 10px。
     */
    private static final int NOTE_FIRST_Y = 84;
    private static final int NOTE_LINE_HEIGHT = 10;

    // 悬停判定区（覆盖整组 3D 装置；坐标是画布坐标）
    private static final int HOVER_LEFT = MACHINE_LEFT - 8;
    private static final int HOVER_RIGHT = MACHINE_RIGHT + 14;
    private static final int HOVER_TOP = 0;
    private static final int HOVER_BOTTOM = SHADOW_Y + 4;

    private final AnimatedElectrolyzer electrolyzer = new AnimatedElectrolyzer();

    public ElectrolysisRecipeCategory(IGuiHelper guiHelper) {
        super(SynthesisRecipeTypes.ELECTROLYSIS,
                Component.translatable("recipecategory.synthesis.electrolysis"),
                guiHelper,
                new ItemStack(SynthesisBlocks.ELECTROLYZER.get()));
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ElectrolysisRecipe recipe, IFocusGroup focuses) {
        // 电解液输入
        addFluidSlotWithMol(builder, RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y,
                recipe.input());

        // 产物（最多 2 个）
        List<FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size() && i < OUT_Y.length; i++) {
            addFluidSlotWithMol(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[i], outputs.get(i));
        }
    }

    @Override
    public void draw(ElectrolysisRecipe recipe, IRecipeSlotsView slotsView,
                     GuiGraphics guiGraphics, double mouseX, double mouseY) {
        drawArrow(guiGraphics);
        drawShadow(guiGraphics, SHADOW_Y);
        // 电解槽底面钉在投影上（以前这里是固定 14，导致电解器被画到画布外、槽底悬空）
        electrolyzer.draw(guiGraphics, MACHINE_X, MACHINE_Y);

        // 左列：电解液输入（槽位上方标注，槽位下方画 mol 旁注）——深色 + 放大，浅灰底上才看得清
        drawText(guiGraphics, Component.translatable("jei.synthesis.input"), INPUT_X, INPUT_Y - 11, COLOR_IN_DARK);
        drawScaledText(guiGraphics, molNote(recipe.input()), INPUT_X, INPUT_Y + 19, MOL_SCALE, COLOR_MOL);

        // 右列：产物（每个槽位下方画 mol 旁注）
        List<FluidStack> outputs = recipe.outputFluids();
        drawRightAligned(guiGraphics, Component.translatable("jei.synthesis.output"),
                OUT_X - 3, OUT_Y[0] + 4, COLOR_OUT_DARK);
        for (int i = 0; i < outputs.size() && i < OUT_Y.length; i++) {
            drawScaledRightAligned(guiGraphics, molNote(outputs.get(i)), WIDTH - 5, OUT_Y[i] + 19,
                    MOL_SCALE, COLOR_MOL);
        }

        // 底部说明：拆两行、第二行缩进错开，整块落在模型投影下方（不与模型/槽位重叠）；
        // 完整两行说明仍可在悬停机器时从 tooltip 看到（见 getTooltip）
        Component[] noteLines = electrodesNoteLines();
        for (int i = 0; i < noteLines.length; i++) {
            drawText(guiGraphics, noteLines[i],
                    HEAT_BAR_X + (i == 0 ? 0 : 10),
                    NOTE_FIRST_Y + i * NOTE_LINE_HEIGHT,
                    COLOR_NOTE);
        }

        // 处理时间
        drawTimeTopRight(guiGraphics, recipe.processingTime());
    }

    /**
     * 悬停整组 3D 装置时的说明 tooltip —— 把原来挤在底部的两行拆成独立两行显示。
     */
    @Override
    public void getTooltip(ITooltipBuilder tooltip, ElectrolysisRecipe recipe, IRecipeSlotsView slotsView,
                           double mouseX, double mouseY) {
        if (mouseX >= HOVER_LEFT && mouseX <= HOVER_RIGHT
                && mouseY >= HOVER_TOP && mouseY <= HOVER_BOTTOM) {
            tooltip.add(Component.translatable("jei.synthesis.electrodes").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("jei.synthesis.speed_hint").withStyle(ChatFormatting.GRAY));
        }
    }

    /** 槽位下方常驻旁注：「≈ Y mol」 */
    private static Component molNote(FluidStack fluid) {
        return Component.translatable("jei.synthesis.mol_short",
                ChemUnits.formatMol(ChemUnits.molOf(fluid)));
    }

    // ========== 文字工具：放大 / 两行拆分（只在电解类目内使用，不动基类行为） ==========

    /** 以 (x, y) 为左上角、按 scale 放大绘制文字（放大后用 pose 缩放，不改字体本身） */
    private static void drawScaledText(GuiGraphics graphics, Component text, int x, int y, float scale, int color) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1f);
        graphics.drawString(Minecraft.getInstance().font, text, 0, 0, color, false);
        pose.popPose();
    }

    /** 右对齐 + 放大：文本右缘贴在 rightX（按放大后的实际宽度反推左起点） */
    private static void drawScaledRightAligned(GuiGraphics graphics, Component text, int rightX, int y,
                                               float scale, int color) {
        int width = Math.round(Minecraft.getInstance().font.width(text) * scale);
        drawScaledText(graphics, text, rightX - width, y, scale, color);
    }

    /**
     * 把「电解槽 + 电解器（隔一格放电）」拆成两行（在括号前断开）：
     * 中文断开在「（」、英文断开在「(」，找不到括号则原样单行 —— 不新增语言键，
     * 避免和其它并行改动抢 lang 文件。
     */
    private static Component[] electrodesNoteLines() {
        String full = Component.translatable("jei.synthesis.electrodes").getString();
        int cut = full.indexOf('（');
        if (cut < 0) cut = full.indexOf('(');
        if (cut <= 0) {
            return new Component[]{Component.literal(full)};
        }
        String head = full.substring(0, cut).trim();
        String tail = full.substring(cut).trim();
        if (head.isEmpty()) {
            return new Component[]{Component.literal(tail)};
        }
        if (tail.isEmpty()) {
            return new Component[]{Component.literal(head)};
        }
        return new Component[]{Component.literal(head), Component.literal(tail)};
    }
}
