package com.zhushi.synthesis.compat.jei;

import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.recipe.ElectrolysisRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 电解配方 — 电解液输入 → 电解槽/电解器 → 至多 2 种产物。
 *
 * <p>布局：</p>
 * <pre>
 *                              [产物 1]
 *   [输入 ]  「输入」3D 电解装置「输出」
 *                              [产物 2]
 *   「电解槽 + 电解器（隔一格放电）」
 *   「⚙ 转速决定处理速度（无需热源）」
 * </pre>
 *
 * <p>装置左右各一条进出料标注，以机器禁区边缘为锚右对齐/左对齐。</p>
 */
public class ElectrolysisRecipeCategory extends SynthesisRecipeCategory<ElectrolysisRecipe> {

    // 输入槽（左侧，电解液）
    private static final int INPUT_Y = 38;

    // 电解装置动画
    private static final int MACHINE_Y = 14;
    private static final int SHADOW_Y = 62;

    // 产物槽（右侧，最多 2 个）
    private static final int[] OUT_Y = {26, 54};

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
        addFluidSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y, recipe.input().getFluid(), recipe.input().getAmount());

        // 产物（最多 2 个）
        List<net.neoforged.neoforge.fluids.FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size() && i < OUT_Y.length; i++) {
            addFluidSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[i], outputs.get(i));
        }
    }

    @Override
    public void draw(ElectrolysisRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     net.minecraft.client.gui.GuiGraphics guiGraphics, double mouseX, double mouseY) {
        drawArrow(guiGraphics);
        drawShadow(guiGraphics, SHADOW_Y);
        electrolyzer.draw(guiGraphics, MACHINE_X, MACHINE_Y);

        // 进出料标注：机器左侧上下各一条，右对齐到禁区边缘
        drawLabelLeftOfMachine(guiGraphics, Component.translatable("jei.synthesis.input"), MACHINE_Y + 6, COLOR_IN);
        drawLabelLeftOfMachine(guiGraphics, Component.translatable("jei.synthesis.output"), MACHINE_Y + 52, COLOR_OUT);

        // 底部标注：装置形态 + 转速决定速度（电解无热源，底部条带整条可用）
        drawText(guiGraphics, Component.translatable("jei.synthesis.electrodes"), HEAT_BAR_X, LABEL_ZONE_Y + 11, COLOR_HINT);
        drawText(guiGraphics, Component.translatable("jei.synthesis.speed_hint"), HEAT_BAR_X, LABEL_ZONE_Y + 22, COLOR_HINT);

        // 处理时间
        drawTimeTopRight(guiGraphics, recipe.processingTime());
    }
}
