package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.recipe.DistillationRecipe;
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
 * 分馏配方的 JEI 类别 — 流体/物品输入 + 加热要求 → 上/中/下三层输出。
 *
 * 界面风格与反应器类别一致（参考机械动力：柴油动力模组）：
 * - 画布 177×100
 * - 槽位使用 Create 的 {@link AllGuiTextures#JEI_SLOT} 背景
 * - 中央绘制 3D 分馏塔动画（{@link AnimatedDistillationTower}，塔层数随输出数变化）
 * - 需要热源时绘制烈焰人加热器 + 底部热度条（JEI_HEAT_BAR / JEI_NO_HEAT_BAR）
 */
public class DistillationRecipeCategory implements IRecipeCategory<DistillationRecipe> {

    private static final int WIDTH = 177;
    private static final int HEIGHT = 108;

    // 输入槽（左侧，流体或物品）
    private static final int INPUT_X = 6, INPUT_Y = 38;

    // 箭头（中间偏左）
    private static final int ARROW_X = 32, ARROW_Y = 40;

    // 分馏塔动画（中央）
    private static final int MACHINE_X = 90, MACHINE_Y = 12;
    private static final int SHADOW_X = 80;

    // 输出槽（右侧，从上到下最多 3 个：顶层/中层/底层）
    private static final int OUT_X = 145;
    private static final int[] OUT_Y = {14, 40, 66};
    /** 每层产物的标注（左对齐于输出槽左侧） */
    private static final String[] OUT_LAYER_KEYS = {
            "jei.synthesis.layer_top", "jei.synthesis.layer_middle", "jei.synthesis.layer_bottom"
    };

    // 底部热度条与文字
    private static final int HEAT_BAR_X = 6, HEAT_BAR_Y = 88;
    private static final int HEAT_TEXT_X = 11, HEAT_TEXT_Y = 94;

    private final RecipeType<DistillationRecipe> recipeType;
    private final Component title;
    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable slot;
    private final AnimatedDistillationTower tower = new AnimatedDistillationTower();

    public DistillationRecipeCategory(IGuiHelper guiHelper) {
        this.recipeType = SynthesisRecipeTypes.DISTILLATION;
        this.title = Component.translatable("recipecategory.synthesis.distillation");
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = guiHelper.createDrawableItemStack(
                new ItemStack(SynthesisItems.DISTILLATION_CONTROLLER.get()));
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
    public RecipeType<DistillationRecipe> getRecipeType() { return recipeType; }
    @Override
    public Component getTitle() { return title; }
    @Override
    public IDrawable getBackground() { return background; }
    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, DistillationRecipe recipe, IFocusGroup focuses) {
        // 输入（流体或物品）
        if (recipe.input() instanceof DistillationRecipe.FluidInput fi) {
            builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y)
                    .setBackground(slot, -1, -1)
                    .addFluidStack(fi.displayFluid(), fi.amount())
                    .setFluidRenderer(1000, false, 16, 16);
        } else if (recipe.input() instanceof DistillationRecipe.ItemInput ii) {
            builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y)
                    .setBackground(slot, -1, -1)
                    .addItemStacks(ii.displayStacks());
        }

        // 输出（上层/中层/下层，从上到下排列）
        addOutputSlot(builder, recipe.top(), OUT_X, OUT_Y[0]);
        addOutputSlot(builder, recipe.middle(), OUT_X, OUT_Y[1]);
        addOutputSlot(builder, recipe.bottom(), OUT_X, OUT_Y[2]);
    }

    private void addOutputSlot(IRecipeLayoutBuilder builder, DistillationRecipe.Fraction frac, int x, int y) {
        if (frac == null || frac.isEmpty()) return;
        var slotBuilder = builder.addSlot(RecipeIngredientRole.OUTPUT, x, y)
                .setBackground(slot, -1, -1);

        if (frac.isItem()) {
            slotBuilder.addItemStack(frac.toItemStack());
        } else {
            slotBuilder.addFluidStack(frac.asFluid(), frac.amount())
                    .setFluidRenderer(1000, false, 16, 16);
        }
    }

    @Override
    public void draw(DistillationRecipe recipe, IRecipeSlotsView slotsView,
                     GuiGraphics guiGraphics, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;

        boolean noHeat = recipe.acceptsNoHeat();

        // 输入→分馏塔 箭头
        AllGuiTextures.JEI_ARROW.render(guiGraphics, ARROW_X, ARROW_Y);

        // 分馏塔下方的光/影
        AllGuiTextures shadow = noHeat ? AllGuiTextures.JEI_SHADOW : AllGuiTextures.JEI_LIGHT;
        shadow.render(guiGraphics, SHADOW_X, 56);

        // 3D 分馏塔动画（层数随输出数变化，烈焰人加热器作为 3D 方块紧贴塔基下方）
        tower.draw(guiGraphics, MACHINE_X, MACHINE_Y, towerHeight(recipe), noHeat ? null : recipe.minHeat());

        // 动画进出位置标注
        guiGraphics.drawString(font, Component.translatable("jei.synthesis.feed_bottom"),
                MACHINE_X - 42, MACHINE_Y + 58, 0xFF55FF55, false);
        guiGraphics.drawString(font, Component.translatable("jei.synthesis.out_layers"),
                MACHINE_X - 42, MACHINE_Y + 70, 0xFFFFAA00, false);

        // 每层产物标注（贴在对应输出槽左侧）
        DistillationRecipe.Fraction[] fractions = {recipe.top(), recipe.middle(), recipe.bottom()};
        for (int i = 0; i < fractions.length; i++) {
            DistillationRecipe.Fraction frac = fractions[i];
            if (frac == null || frac.isEmpty()) continue;
            Component label = Component.translatable(OUT_LAYER_KEYS[i]);
            guiGraphics.drawString(font, label, OUT_X - font.width(label) - 3, OUT_Y[i] + 4, 0xFFAAAAAA, false);
        }

        // 底部热度条
        AllGuiTextures heatBar = noHeat ? AllGuiTextures.JEI_NO_HEAT_BAR : AllGuiTextures.JEI_HEAT_BAR;
        heatBar.render(guiGraphics, HEAT_BAR_X, HEAT_BAR_Y);

        // 热度要求
        Component heatText = noHeat
                ? Component.translatable("jei.synthesis.any_heat")
                : Component.translatable("jei.synthesis.need_heat", Component.translatable(heatKey(recipe.minHeat())));
        guiGraphics.drawString(font, heatText, HEAT_TEXT_X, HEAT_TEXT_Y, 0xFFCC6600, false);

        // 处理时间（右上角）
        Component time = Component.translatable("jei.synthesis.time", recipe.processingTime() / 20);
        guiGraphics.drawString(font, time, WIDTH - font.width(time) - 4, 4, 0xFF888888, false);
    }

    /** 塔层数 = 非空输出数（最少 1 层，最多 3 层） */
    private int towerHeight(DistillationRecipe recipe) {
        int count = 0;
        if (recipe.top() != null && !recipe.top().isEmpty()) count++;
        if (recipe.middle() != null && !recipe.middle().isEmpty()) count++;
        if (recipe.bottom() != null && !recipe.bottom().isEmpty()) count++;
        return Math.max(1, count);
    }

    private static String heatKey(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> "info.synthesis.reactor.heat.kindled";
            case SEETHING -> "info.synthesis.reactor.heat.seething";
            default -> "info.synthesis.reactor.heat.none";
        };
    }
}
