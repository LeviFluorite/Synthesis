package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.compat.jei.category.animations.AnimatedBlazeBurner;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity.PressureLevel;
import com.zhushi.synthesis.recipe.ReactorRecipe;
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
 * 反应器配方的 JEI 类别 — 物品 + 流体输入 → 多流体输出。
 *
 * 界面风格参考机械动力：柴油动力模组（Create: Diesel Generators）：
 * - 画布 177×100（与柴油动力 bulk_fermenting 等一致）
 * - 槽位使用 Create 的 {@link AllGuiTextures#JEI_SLOT} 背景
 * - 中央绘制 3D 反应器动画（{@link AnimatedReactor}）+ 烈焰人加热器动画
 * - 底部绘制热度条（JEI_HEAT_BAR / JEI_NO_HEAT_BAR）
 */
public class ReactorRecipeCategory implements IRecipeCategory<ReactorRecipe> {

    private static final int WIDTH = 177;
    private static final int HEIGHT = 108;

    // 输入槽（左侧一列：催化剂 / 物品 / 流体1 / 流体2）
    private static final int INPUT_X = 6;
    private static final int CATALYST_Y = 4, ITEM_IN_Y = 25, FLUID_IN_Y = 47, FLUID_IN2_Y = 69;

    // 箭头（中间偏左）
    private static final int ARROW_X = 32, ARROW_Y = 40;

    // 反应器动画 + 加热器（中央）
    private static final int MACHINE_X = 90, MACHINE_Y = 14;
    private static final int SHADOW_X = 80;
    private static final int HEATER_X = 90, HEATER_Y = 48;

    // 输出槽（右侧，从上到下最多 3 个）
    private static final int OUT_X = 145;
    private static final int[] OUT_Y = {18, 42, 66};

    // 底部热度条与文字
    private static final int HEAT_BAR_X = 6, HEAT_BAR_Y = 88;
    private static final int HEAT_TEXT_X = 11, HEAT_TEXT_Y = 94;
    private static final int PRESSURE_TEXT_X = 112, PRESSURE_TEXT_Y = 94;

    private final RecipeType<ReactorRecipe> recipeType;
    private final Component title;
    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable slot;
    private final AnimatedReactor reactor = new AnimatedReactor();
    private final AnimatedBlazeBurner heater = new AnimatedBlazeBurner();

    public ReactorRecipeCategory(IGuiHelper guiHelper) {
        this.recipeType = SynthesisRecipeTypes.REACTOR;
        this.title = Component.translatable("recipecategory.synthesis.reactor");
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(SynthesisBlocks.REACTOR.get()));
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
    public RecipeType<ReactorRecipe> getRecipeType() { return recipeType; }
    @Override
    public Component getTitle() { return title; }
    @Override
    public IDrawable getBackground() { return background; }
    @Override
    public IDrawable getIcon() { return icon; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ReactorRecipe recipe, IFocusGroup focuses) {
        // 物品输入（消耗性原料；空则不显示）
        if (!recipe.inputItem().isEmpty()) {
            builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, ITEM_IN_Y)
                    .setBackground(slot, -1, -1)
                    .addItemStack(recipe.inputItem());
        }

        // 流体输入（内部储罐按种类自动分罐，最多 2 种）
        List<FluidStack> inputs = recipe.inputFluids();
        if (!inputs.isEmpty()) {
            builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, FLUID_IN_Y)
                    .setBackground(slot, -1, -1)
                    .addFluidStack(inputs.get(0).getFluid(), inputs.get(0).getAmount())
                    .setFluidRenderer(1000, false, 16, 16);
        }
        if (inputs.size() > 1) {
            builder.addSlot(RecipeIngredientRole.INPUT, INPUT_X, FLUID_IN2_Y)
                    .setBackground(slot, -1, -1)
                    .addFluidStack(inputs.get(1).getFluid(), inputs.get(1).getAmount())
                    .setFluidRenderer(1000, false, 16, 16);
        }

        // 催化剂（物品不消耗；可配置按耐久消耗）
        if (!recipe.catalystItem().isEmpty()) {
            builder.addSlot(RecipeIngredientRole.CATALYST, INPUT_X, CATALYST_Y)
                    .setBackground(slot, -1, -1)
                    .addItemStack(recipe.catalystItem());
        }

        // 产物输出：流体按序占行，物品产物接在最后一个流体之后
        List<FluidStack> outputs = recipe.outputFluids();
        int row = 0;
        for (int i = 0; i < outputs.size() && row < OUT_Y.length; i++, row++) {
            FluidStack out = outputs.get(i);
            builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[row])
                    .setBackground(slot, -1, -1)
                    .addFluidStack(out.getFluid(), out.getAmount())
                    .setFluidRenderer(1000, false, 16, 16);
        }
        if (!recipe.outputItem().isEmpty() && row < OUT_Y.length) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[row])
                    .setBackground(slot, -1, -1)
                    .addItemStack(recipe.outputItem());
        }
    }

    @Override
    public void draw(ReactorRecipe recipe, IRecipeSlotsView slotsView,
                     GuiGraphics guiGraphics, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;

        BlazeBurnerBlock.HeatLevel heat = recipe.minHeat();
        boolean noHeat = heat == BlazeBurnerBlock.HeatLevel.NONE;

        // 输入→反应器 箭头
        AllGuiTextures.JEI_ARROW.render(guiGraphics, ARROW_X, ARROW_Y);

        // 反应器下方的光/影
        AllGuiTextures shadow = noHeat ? AllGuiTextures.JEI_SHADOW : AllGuiTextures.JEI_LIGHT;
        shadow.render(guiGraphics, SHADOW_X, 46);

        // 3D 反应器动画（机壳 + 旋转传动杆）
        reactor.draw(guiGraphics, MACHINE_X, MACHINE_Y);

        // 进出位置标注
        Component feed = Component.translatable("jei.synthesis.top_feed");
        Component out = Component.translatable("jei.synthesis.tank_out");
        guiGraphics.drawString(font, feed, MACHINE_X - 20, MACHINE_Y - 11, 0xFF55FF55, false);
        guiGraphics.drawString(font, out, MACHINE_X - 26, MACHINE_Y + 46, 0xFFFFAA00, false);

        // 需要热源时绘制烈焰人加热器
        if (!noHeat)
            heater.withHeat(heat).draw(guiGraphics, HEATER_X, HEATER_Y);

        // 底部热度条
        AllGuiTextures heatBar = noHeat ? AllGuiTextures.JEI_NO_HEAT_BAR : AllGuiTextures.JEI_HEAT_BAR;
        heatBar.render(guiGraphics, HEAT_BAR_X, HEAT_BAR_Y);

        // 热度要求
        Component heatText = noHeat
                ? Component.translatable("jei.synthesis.any_heat")
                : Component.translatable("jei.synthesis.need_heat", Component.translatable(heatKey(heat)));
        guiGraphics.drawString(font, heatText, HEAT_TEXT_X, HEAT_TEXT_Y, 0xFFCC6600, false);

        // 压力要求
        Component pressText = Component.translatable(switch (recipe.minPressure()) {
            case HIGH_PRESSURE -> "jei.synthesis.pressure.high_pressure";
            case PRESSURIZED -> "jei.synthesis.pressure.pressurized";
            default -> "jei.synthesis.pressure.idle";
        });
        guiGraphics.drawString(font, pressText, PRESSURE_TEXT_X, PRESSURE_TEXT_Y, 0xFF888888, false);

        // 处理时间（右上角）
        Component time = Component.translatable("jei.synthesis.time", recipe.processingTime() / 20);
        guiGraphics.drawString(font, time, WIDTH - font.width(time) - 4, 4, 0xFF888888, false);
    }

    private static String heatKey(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> "info.synthesis.reactor.heat.kindled";
            case SEETHING -> "info.synthesis.reactor.heat.seething";
            default -> "info.synthesis.reactor.heat.none";
        };
    }
}
