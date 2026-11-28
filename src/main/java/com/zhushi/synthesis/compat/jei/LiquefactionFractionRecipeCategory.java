package com.zhushi.synthesis.compat.jei;

import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.recipe.LiquefactionFractionRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * 液化分层分离配方 — 混合气体从塔顶进入，逐层向下冷凝，各层产出不同液体。
 *
 * <p>布局（画布 177×128，比标准 108 高，因为最多 6 层产物）：</p>
 * <pre>
 *  ⏱ 10s           [第 6 层] ← [液氮]
 *  [输入 ]  ↑顶部进气  [第 5 层] ← [产物]
 *            ▓ 塔      [第 4 层] ← [液氧]
 *            ▓        [第 3 层] ← [产物]
 *            ▓        [第 2 层] ← [产物]
 *            ▓        [第 1 层] ← [产物]
 *  层号自下而上（1 = 最底层）
 * </pre>
 *
 * <p><b>层号约定</b>：右侧输出槽按层号<b>从大到小</b>（= 从塔顶到塔底）从上到下排列，
 * 与 {@link LiquefactionFractionRecipe} 的「1 = 从下往上第 1 层」一致；
 * 未列出的层不冷凝（气体原样穿过，因此不画槽）。</p>
 *
 * <p>塔身按配方最高层号绘制（{@link AnimatedLiquefier#drawFromBottom} 自动缩放），
 * 与机器方块层数一一对应；mol 显示沿用 {@code addFluidSlotWithMol}（ChemUnits）。</p>
 */
public class LiquefactionFractionRecipeCategory extends SynthesisRecipeCategory<LiquefactionFractionRecipe> {

    /**
     * 自定义画布高度：右侧 6 个产物槽（18px 步距）从 y=6 排到 y=114，
     * 底部 12px 留给「层号约定」说明。标准 108 放不下 6 层。
     */
    private static final int CANVAS_HEIGHT = 128;

    // 输入槽（左上：气体从塔顶进入）
    private static final int INPUT_Y = 30;

    // 输出槽（右侧，自塔顶层的层号往下排，单个槽步距 = JEI 标准 18）
    private static final int OUT_STEP = 18;
    private static final int OUT_FIRST_Y = 6;

    // 液化塔（塔底锚点由 drawFromBottom 按层数反推，保证塔底落在投影上）
    private static final int SHADOW_Y = 96;

    private final AnimatedLiquefier liquefier = new AnimatedLiquefier();

    public LiquefactionFractionRecipeCategory(IGuiHelper guiHelper) {
        super(SynthesisRecipeTypes.LIQUEFACTION_FRACTION,
                Component.translatable("recipecategory.synthesis.liquefaction_fraction"),
                guiHelper,
                new ItemStack(SynthesisItems.LIQUEFIER_CONTROLLER.get()),
                CANVAS_HEIGHT);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, LiquefactionFractionRecipe recipe, IFocusGroup focuses) {
        // 输入：混合气体（顶部进气）
        addFluidSlotWithMol(builder, RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y, recipe.input());

        // 产物：按配方层号从大到小（= JEI 从上到下）依次排右侧
        List<LiquefactionFractionRecipe.LayerOutput> layers = recipe.layers();
        int count = Math.min(layers.size(), LiquefactionFractionRecipe.MAX_LAYERS);
        for (int i = 0; i < count; i++) {
            FluidStack output = layers.get(i).output();
            addFluidSlotWithMol(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUT_FIRST_Y + i * OUT_STEP, output);
        }
    }

    @Override
    public void draw(LiquefactionFractionRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     GuiGraphics guiGraphics, double mouseX, double mouseY) {
        drawArrow(guiGraphics);
        drawShadow(guiGraphics, SHADOW_Y);

        // 塔层数 = 配方最高层号（未列出的层是空层，但仍属于塔身，所以画到最高层为止）
        int columnHeight = Math.max(AnimatedLiquefier.HEIGHT, recipe.maxLayer());
        liquefier.drawFromBottom(guiGraphics, MACHINE_X, SHADOW_Y, columnHeight);

        // 处理时间：放左上角（右上角被产物槽占满）
        Component time = Component.translatable("jei.synthesis.time", recipe.processingTime() / 20);
        drawText(guiGraphics, time, 4, 4, COLOR_GRAY);

        // 输入标注：贴在机器禁区左侧、输入槽下方
        drawLabelLeftOfMachine(guiGraphics, Component.translatable("jei.synthesis.gas_in"), 18, COLOR_IN);

        // 每层产物标注：「第 N 层」右对齐贴在对应输出槽左侧
        List<LiquefactionFractionRecipe.LayerOutput> layers = recipe.layers();
        int count = Math.min(layers.size(), LiquefactionFractionRecipe.MAX_LAYERS);
        for (int i = 0; i < count; i++) {
            Component label = Component.translatable("jei.synthesis.layer_number", layers.get(i).layer());
            drawRightAligned(guiGraphics, label, OUT_X - 3, OUT_FIRST_Y + i * OUT_STEP + 5, COLOR_LAYER);
        }

        // 底部：层号约定说明（画布加高腾出的一行）
        drawText(guiGraphics, Component.translatable("jei.synthesis.fraction_layer_hint"),
                6, CANVAS_HEIGHT - 12, COLOR_HINT);
    }
}
