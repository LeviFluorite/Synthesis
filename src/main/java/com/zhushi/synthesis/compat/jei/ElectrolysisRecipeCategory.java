package com.zhushi.synthesis.compat.jei;

import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.recipe.ElectrolysisRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import com.zhushi.synthesis.util.ChemUnits;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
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

    // 常驻旁注 / 底部单行说明的配色（比原来的 0xFF88BBCC 更亮、更实）
    private static final int COLOR_MOL = 0xFF8FD4E8;
    private static final int COLOR_NOTE = 0xFFB8E2F2;

    /** 底部单行说明的行位：与其它类目的热度条（{@link SynthesisRecipeCategory#HEAT_BAR_Y}）同一行，视觉上对齐 */
    private static final int NOTE_Y = HEAT_BAR_Y;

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

        // 左列：电解液输入（槽位上方标注，槽位下方画 mol 旁注）
        drawText(guiGraphics, Component.translatable("jei.synthesis.input"), INPUT_X, INPUT_Y - 11, COLOR_IN);
        drawText(guiGraphics, molNote(recipe.input()), INPUT_X, INPUT_Y + 19, COLOR_MOL);

        // 右列：产物（每个槽位下方画 mol 旁注）
        List<FluidStack> outputs = recipe.outputFluids();
        drawRightAligned(guiGraphics, Component.translatable("jei.synthesis.output"),
                OUT_X - 3, OUT_Y[0] + 4, COLOR_OUT);
        for (int i = 0; i < outputs.size() && i < OUT_Y.length; i++) {
            drawRightAligned(guiGraphics, molNote(outputs.get(i)), WIDTH - 5, OUT_Y[i] + 19, COLOR_MOL);
        }

        // 底部单行说明：不再和「转速」那行挤在一起（完整两行见悬停 tooltip）
        drawText(guiGraphics, Component.translatable("jei.synthesis.electrodes"),
                HEAT_BAR_X, NOTE_Y, COLOR_NOTE);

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
}
