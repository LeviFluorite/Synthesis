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
 *   ≈ 27.778 mol（贴左边界）        [产物 2]
 *                 3D 电解装置
 *              （电解器在上、电解槽在下，中间隔一格放电）
 *   「电解槽 + 电解器」                   ≈ 0.4445 mol
 *   「（隔一格放电）」                    ≈ 0.2222 mol
 * </pre>
 *
 * <p><b>1.0.87 用户截图反馈：mol 文字压在电解槽模型上、底部说明贴近模型。</b>
 * 实测定位：3D 动画以 {@code MACHINE_X} 为「方块左下角」锚点（不是中心），
 * 1 个方块投影约 30px 宽、每层 23px 高，所以<b>整组装置实际占 x≈90..122、y≈-2..73</b>，
 * 底部投影（{@code JEI_SHADOW}，52×11）占 x∈[80,132]、y∈[68,79] —— 旧版：
 * <ul>
 *   <li>产物 mol 旁注右对齐到 {@code WIDTH-5}=172、y=OUT_Y+19（45/73）：1.2 倍宽约 72px，
 *       左缘在 x≈100，正好压在 x90..122 的槽体上；第二个还压在投影上；</li>
 *   <li>输入 mol 旁注从 x=6 左对齐，宽 86px 时右缘到 x≈92，也蹭到模型；</li>
 *   <li>底部说明 y=84，离投影底边（79）只有 5px，看起来「贴着模型」。</li>
 * </ul>
 * 现在把文字全部挪出模型/投影带：</p>
 * <ol>
 *   <li><b>输入 mol</b>：仍在输入槽下方，但<b>宽度按左列留白上限（x6..74）动态缩放</b>，
 *       右缘永远 ≤ {@value #MOL_INPUT_RIGHT}（模型带左界 76 之前）；</li>
 *   <li><b>产物 mol</b>：移到底部两行右侧（与底部说明同一行，右对齐到 172，
 *       左缘不低于 {@value #MOL_OUTPUT_MIN_LEFT}=84），完全落在投影下方，颜色保持加深后的深青；</li>
 *   <li><b>底部两行说明</b>：下移到 y=88/98（投影底边 79 之下留 9px 间距），仍在左列；</li>
 *   <li>槽位坐标 {@link #INPUT_Y}/{@link #OUT_Y} 保持不变，只重排文字。</li>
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
    //   - mol 旁注：用户指定深青 {@link #COLOR_MOL}；
    //   - 底部说明：比 mol 旁注再深一档的深蓝灰 {@link #COLOR_NOTE}；
    //   - 「输入/产物」标签：同步换成深绿 / 深琥珀（原来亮绿/亮橙在浅灰底上对比不足）。
    private static final int COLOR_MOL = 0xFF206080;
    private static final int COLOR_NOTE = 0xFF14394A;
    private static final int COLOR_IN_DARK = 0xFF1E6B1E;
    private static final int COLOR_OUT_DARK = 0xFF8A4A00;

    /**
     * mol 旁注的基准放大倍数（用户要求「加大」）。实际绘制时还会按可用宽度
     * 再缩一次（{@link #fitScale}），保证文字永远不越过预留的留白区。
     */
    private static final float MOL_SCALE = 1.2f;

    /**
     * 输入 mol 旁注允许达到的最右缘（x）：机器实际投影带从 x≈90 起，
     * 基线常量 {@link #MACHINE_LEFT}=76，这里留 2px 呼吸位。
     */
    private static final int MOL_INPUT_RIGHT = MACHINE_LEFT - 2;

    /**
     * 产物 mol 旁注最左允许到 x=84：底部说明第二行（缩进 10px）右缘约 79，
     * 再留 5px 间隔；同时 84 远在模型带（x≥90）和投影（x≥80 但只到 y79）之外。
     */
    private static final int MOL_OUTPUT_MIN_LEFT = 84;

    /**
     * 底部两行（说明 + 产物 mol）的起始行位：
     * 画布高 {@link SynthesisRecipeCategory#HEIGHT}=108，第一行 y=88、行距 10 → 第二行 98（字高 8，不越界）；
     * 投影底边约 79，所以第一行距离投影还有 9px 间距，不再「贴着模型」。
     */
    private static final int NOTE_FIRST_Y = 88;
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

        // 左列：电解液输入（槽位上方标注；mol 旁注在槽位下方，宽度按左列留白自动收缩，
        // 右缘不超过 MOL_INPUT_RIGHT，绝不进入模型带）
        drawText(guiGraphics, Component.translatable("jei.synthesis.input"), INPUT_X, INPUT_Y - 11, COLOR_IN_DARK);
        drawScaledTextFit(guiGraphics, molNote(recipe.input()), INPUT_X, INPUT_Y + 19,
                MOL_SCALE, MOL_INPUT_RIGHT - INPUT_X, COLOR_MOL);

        // 右列：产物标签（贴在产物槽左侧）
        drawRightAligned(guiGraphics, Component.translatable("jei.synthesis.output"),
                OUT_X - 3, OUT_Y[0] + 4, COLOR_OUT_DARK);

        // 底部两行：左边是装置说明，右边是产物 mol 旁注 —— 整块落在模型/投影下方，互不重叠。
        // 说明先画（左列 x6/16），mol 后画（右对齐，最左 84），两者水平方向也不相交；
        // 说明文字过长（例如英文 "Cell + electrolyzer …"）时按左列留白自适应收缩，绝不顶到 mol。
        Component[] noteLines = electrodesNoteLines();
        for (int i = 0; i < noteLines.length; i++) {
            int noteX = HEAT_BAR_X + (i == 0 ? 0 : 10);
            drawScaledTextFit(guiGraphics, noteLines[i], noteX,
                    NOTE_FIRST_Y + i * NOTE_LINE_HEIGHT,
                    1f, MOL_OUTPUT_MIN_LEFT - 4 - noteX, COLOR_NOTE);
        }
        List<FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size() && i < OUT_Y.length; i++) {
            drawScaledRightAlignedFit(guiGraphics, molNote(outputs.get(i)), WIDTH - 5,
                    NOTE_FIRST_Y + i * NOTE_LINE_HEIGHT,
                    MOL_SCALE, WIDTH - 5 - MOL_OUTPUT_MIN_LEFT, COLOR_MOL);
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

    // ========== 文字工具：放大 / 自适应收缩（只在电解类目内使用，不动基类行为） ==========

    /**
     * 计算不超过 maxWidth 的最大绘制缩放：优先用 preferredScale，
     * 文本太长时按比例收缩（保证任何配方数值都不会顶进模型带）。
     */
    private static float fitScale(Component text, float preferredScale, int maxWidth) {
        int width = Minecraft.getInstance().font.width(text);
        if (width <= 0 || maxWidth <= 0) return preferredScale;
        return Math.min(preferredScale, maxWidth / (float) width);
    }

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

    /** 左对齐 + 按 maxWidth 自适应收缩（不越过左列留白右缘） */
    private static void drawScaledTextFit(GuiGraphics graphics, Component text, int x, int y,
                                          float preferredScale, int maxWidth, int color) {
        drawScaledText(graphics, text, x, y, fitScale(text, preferredScale, maxWidth), color);
    }

    /** 右对齐 + 按 maxWidth 自适应收缩（不越过右列留白左缘） */
    private static void drawScaledRightAlignedFit(GuiGraphics graphics, Component text, int rightX, int y,
                                                  float preferredScale, int maxWidth, int color) {
        float scale = fitScale(text, preferredScale, maxWidth);
        drawScaledRightAligned(graphics, text, rightX, y, scale, color);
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
