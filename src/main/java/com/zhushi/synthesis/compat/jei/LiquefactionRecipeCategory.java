package com.zhushi.synthesis.compat.jei;

import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.recipe.LiquefactionRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 液化配方 — 气体输入 → 液化器 → 液体输出（气体上升、液体下沉）。
 *
 * <p>布局：</p>
 * <pre>
 *            「↑ 顶部进气」
 *   [输入 ]      3D 液化器
 *                              [输出 ]
 *            「↓ 底部出液」
 *   「❄ 冷却液化」
 * </pre>
 *
 * <p>进出料标注贴在机器禁区左侧（右对齐），不再使用手调横坐标。</p>
 */
public class LiquefactionRecipeCategory extends SynthesisRecipeCategory<LiquefactionRecipe> {

    // 输入槽（左上：气体上升）
    private static final int INPUT_Y = 24;
    // 输出槽（右下：液体下沉）
    private static final int OUTPUT_Y = 62;
    // 液化器动画（塔底锚点由 draw() 按层数反推，不再用固定 MACHINE_Y）
    private static final int SHADOW_Y = 56;

    private final AnimatedLiquefier liquefier = new AnimatedLiquefier();

    public LiquefactionRecipeCategory(IGuiHelper guiHelper) {
        super(SynthesisRecipeTypes.LIQUEFACTION,
                Component.translatable("recipecategory.synthesis.liquefaction"),
                guiHelper,
                new ItemStack(SynthesisItems.LIQUEFIER_CONTROLLER.get()));
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, LiquefactionRecipe recipe, IFocusGroup focuses) {
        addFluidSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y, recipe.input().getFluid(), recipe.input().getAmount());
        addFluidSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUTPUT_Y, recipe.output().getFluid(), recipe.output().getAmount());
    }

    @Override
    public void draw(LiquefactionRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     net.minecraft.client.gui.GuiGraphics guiGraphics, double mouseX, double mouseY) {
        drawArrow(guiGraphics);
        drawShadow(guiGraphics, SHADOW_Y);
        // ★ 与分馏塔同理：液化器固定 2 层，但动画是按 y = HEIGHT-1-j 向下堆的，
        //   传固定 MACHINE_Y 会让塔底悬空。这里按层数反推，让塔底落在投影上。
        int liquefierY = SHADOW_Y - (AnimatedLiquefier.HEIGHT - 1) * BLOCK_STEP;
        liquefier.draw(guiGraphics, MACHINE_X, liquefierY);

        // 进出料标注：贴机器左侧，随文本宽度自适应（气体从顶部进、液体从底部出）
        drawLabelLeftOfMachine(guiGraphics, Component.translatable("jei.synthesis.gas_in"), 8, COLOR_IN);
        drawLabelLeftOfMachine(guiGraphics, Component.translatable("jei.synthesis.liquid_out"), LABEL_ZONE_Y + 2, COLOR_OUT);

        // 底部标注：冷却液化
        drawText(guiGraphics, Component.translatable("jei.synthesis.liquefaction.reverse"),
                HEAT_BAR_X, LABEL_ZONE_Y + 30, COLOR_HINT);
        drawText(guiGraphics, Component.translatable("jei.synthesis.cooling"), HEAT_BAR_X, LABEL_ZONE_Y + 22, COLOR_HINT);

        // 处理时间
        drawTimeTopRight(guiGraphics, recipe.processingTime());
    }
}
