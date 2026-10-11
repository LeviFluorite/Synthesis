package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.recipe.LiquefactionRecipe;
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

/**
 * 液化配方的 JEI 类别 — 气体输入 → 液化器 → 液体输出。
 *
 * 界面风格与反应器类别一致（参考机械动力：柴油动力模组）：
 * - 画布 177×100
 * - 槽位使用 Create 的 {@link AllGuiTextures#JEI_SLOT} 背景
 * - 中央绘制 3D 液化器动画（{@link AnimatedLiquefier}）
 * - 气体输入槽在上方、液体输出槽在下方（气体上升、液体下沉）
 */
public class LiquefactionRecipeCategory implements IRecipeCategory<LiquefactionRecipe> {

    private static final int WIDTH = 177;
    private static final int HEIGHT = 108;

    // 输入槽（左侧顶部，气体上升）
    private static final int INPUT_X = 6, INPUT_Y = 24;

    // 箭头（中间偏左）
    private static final int ARROW_X = 32, ARROW_Y = 40;

    // 液化器动画（中央）
    private static final int MACHINE_X = 90, MACHINE_Y = 14;
    private static final int SHADOW_X = 80;

    // 输出槽（右侧底部，液体下沉）
    private static final int OUTPUT_X = 145, OUTPUT_Y = 62;

    // 底部标注
    private static final int LABEL_X = 6, LABEL_Y = 94;

    private final RecipeType<LiquefactionRecipe> recipeType;
    private final Component title;
    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable slot;
    private final AnimatedLiquefier liquefier = new AnimatedLiquefier();

    public LiquefactionRecipeCategory(IGuiHelper guiHelper) {
        this.recipeType = SynthesisRecipeTypes.LIQUEFACTION;
        this.title = Component.translatable("recipecategory.synthesis.liquefaction");
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = guiHelper.createDrawableItemStack(
                new ItemStack(SynthesisItems.LIQUEFIER_CONTROLLER.get()));
        // Create 风格的深色槽位背景（JEI_SLOT）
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
    public RecipeType<LiquefactionRecipe> getRecipeType() { return recipeType; }
    @Override
    public Component getTitle() { return title; }
    @Override
    public IDrawable getBackground() { return background; }
    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, LiquefactionRecipe recipe, IFocusGroup focuses) {
        // 输入槽：气体（放到顶部，因为气体会上升）
        builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y)
                .setBackground(slot, -1, -1)
                .addFluidStack(recipe.input().getFluid(), recipe.input().getAmount())
                .setFluidRenderer(1000, false, 16, 16);

        // 输出槽：液体（放到底部，因为液体下沉）
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUTPUT_X, OUTPUT_Y)
                .setBackground(slot, -1, -1)
                .addFluidStack(recipe.output().getFluid(), recipe.output().getAmount())
                .setFluidRenderer(1000, false, 16, 16);
    }

    @Override
    public void draw(LiquefactionRecipe recipe, IRecipeSlotsView recipeSlotsView,
                     GuiGraphics guiGraphics, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;

        // 输入→液化器 箭头
        AllGuiTextures.JEI_ARROW.render(guiGraphics, ARROW_X, ARROW_Y);

        // 液化器下方的阴影
        AllGuiTextures.JEI_SHADOW.render(guiGraphics, SHADOW_X, 56);

        // 3D 液化器动画（主体 + 旋转传动轴）
        liquefier.draw(guiGraphics, MACHINE_X, MACHINE_Y);

        // 动画进出位置标注
        guiGraphics.drawString(font, Component.translatable("jei.synthesis.gas_in"),
                MACHINE_X - 42, MACHINE_Y + 26, 0xFF55FF55, false);
        guiGraphics.drawString(font, Component.translatable("jei.synthesis.liquid_out"),
                MACHINE_X - 42, MACHINE_Y + 40, 0xFFFFAA00, false);

        // 底部标注：液化说明
        guiGraphics.drawString(font, Component.translatable("jei.synthesis.cooling"),
                LABEL_X, LABEL_Y, 0xFF88BBCC, false);

        // 处理时间（右上角）
        Component time = Component.translatable("jei.synthesis.time", recipe.processingTime() / 20);
        guiGraphics.drawString(font, time, WIDTH - font.width(time) - 4, 4, 0xFF888888, false);
    }
}
