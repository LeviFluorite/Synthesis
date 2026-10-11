package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.recipe.ElectrolysisRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * 电解配方的 JEI 类别 — 电解液输入 → 电解槽/电解器 → 至多 2 种产物。
 *
 * <p>界面风格与其余类别一致（177×100，Create 槽位贴图，中央 3D 电解装置动画）。
 */
public class ElectrolysisRecipeCategory implements IRecipeCategory<ElectrolysisRecipe> {

    private static final int WIDTH = 177;
    private static final int HEIGHT = 108;

    // 输入槽（左侧，电解液）
    private static final int INPUT_X = 6, INPUT_Y = 38;

    // 箭头
    private static final int ARROW_X = 32, ARROW_Y = 40;

    // 电解装置动画（中央，含放电格）
    private static final int MACHINE_X = 90, MACHINE_Y = 14;
    private static final int SHADOW_X = 80;

    // 产物槽（右侧，最多 2 个）
    private static final int OUT_X = 145;
    private static final int[] OUT_Y = {26, 54};

    // 底部标注
    private static final int LABEL_X = 6, LABEL_Y = 94;

    private final RecipeType<ElectrolysisRecipe> recipeType;
    private final Component title;
    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable slot;
    private final AnimatedElectrolyzer electrolyzer = new AnimatedElectrolyzer();

    public ElectrolysisRecipeCategory(IGuiHelper guiHelper) {
        this.recipeType = SynthesisRecipeTypes.ELECTROLYSIS;
        this.title = Component.translatable("recipecategory.synthesis.electrolysis");
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(SynthesisBlocks.ELECTROLYZER.get()));
        this.slot = new IDrawable() {
            @Override
            public int getWidth() { return AllGuiTextures.JEI_SLOT.getWidth(); }
            @Override
            public int getHeight() { return AllGuiTextures.JEI_SLOT.getHeight(); }
            @Override
            public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
                AllGuiTextures.JEI_SLOT.render(graphics, xOffset, yOffset);
            }
        };
    }

    @Override
    public RecipeType<ElectrolysisRecipe> getRecipeType() { return recipeType; }
    @Override
    public Component getTitle() { return title; }
    @Override
    public IDrawable getBackground() { return background; }
    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ElectrolysisRecipe recipe, IFocusGroup focuses) {
        // 电解液输入
        builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y)
                .setBackground(slot, -1, -1)
                .addFluidStack(recipe.input().getFluid(), recipe.input().getAmount())
                .setFluidRenderer(1000, false, 16, 16);

        // 产物（最多 2 个）
        List<FluidStack> outputs = recipe.outputFluids();
        for (int i = 0; i < outputs.size() && i < OUT_Y.length; i++) {
            FluidStack out = outputs.get(i);
            builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[i])
                    .setBackground(slot, -1, -1)
                    .addFluidStack(out.getFluid(), out.getAmount())
                    .setFluidRenderer(1000, false, 16, 16);
        }
    }

    @Override
    public void draw(ElectrolysisRecipe recipe, IRecipeSlotsView slotsView,
                     GuiGraphics guiGraphics, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;

        // 输入→装置 箭头
        AllGuiTextures.JEI_ARROW.render(guiGraphics, ARROW_X, ARROW_Y);

        // 装置下方的光影（电解无需热源，恒用投影）
        AllGuiTextures.JEI_SHADOW.render(guiGraphics, SHADOW_X, 62);

        // 3D 电解装置动画（电解槽 + 放电格 + 电解器）
        electrolyzer.draw(guiGraphics, MACHINE_X, MACHINE_Y);

        // 进出位置标注
        Component in = Component.translatable("jei.synthesis.input");
        Component out = Component.translatable("jei.synthesis.output");
        guiGraphics.drawString(font, in, MACHINE_X - 38, MACHINE_Y + 6, 0xFF55FF55, false);
        guiGraphics.drawString(font, out, MACHINE_X - 38, MACHINE_Y + 52, 0xFFFFAA00, false);

        // 底部标注：装置形态 + 转速决定速度
        guiGraphics.drawString(font, Component.translatable("jei.synthesis.electrodes"), LABEL_X, LABEL_Y - 11, 0xFF88BBCC, false);
        guiGraphics.drawString(font, Component.translatable("jei.synthesis.speed_hint"), LABEL_X, LABEL_Y, 0xFF88BBCC, false);

        // 处理时间（右上角，基准转速下）
        Component time = Component.translatable("jei.synthesis.time", recipe.processingTime() / 20);
        guiGraphics.drawString(font, time, WIDTH - font.width(time) - 4, 4, 0xFF888888, false);
    }
}
