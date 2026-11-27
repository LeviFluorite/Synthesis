package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.compat.jei.category.animations.AnimatedBlazeBurner;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.content.reactor.ReactorBlockEntity.PressureLevel;
import com.zhushi.synthesis.recipe.ReactorRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * 反应釜配方 — 物品 + 双流体输入 → 多流体/物品输出。
 *
 * <p>布局（画布 {@link SynthesisRecipeCategory#WIDTH}×{@link SynthesisRecipeCategory#HEIGHT}）：</p>
 * <pre>
 *   [催化剂]                       [产物 1]
 *   [物品  ]      3D 反应釜         [产物 2]
 *   [流体 1]      (+加热器)         [产物 3]
 *   [流体 2]
 *   [=====热度条: 热度要求…… 压力要求=====]
 * </pre>
 *
 * <p>条件信息（热度/压力/时间）全部收纳在底部热度条与右上角，
 * 机器两侧不再放浮动文字 —— 机械动力的类别页从不把说明文字摆在机器身边。</p>
 */
public class ReactorRecipeCategory extends SynthesisRecipeCategory<ReactorRecipe> {

    // 左列四槽（自上而下：催化剂 / 物品 / 流体 1 / 流体 2）
    private static final int CATALYST_Y = 4;
    private static final int ITEM_IN_Y = 25;
    private static final int FLUID_IN_Y = 47;
    private static final int FLUID_IN2_Y = 69;

    // 机器与加热器（垂直位置）
    private static final int MACHINE_Y = 14;
    private static final int HEATER_Y = 48;
    private static final int SHADOW_Y = 46;

    // 右列产物槽（最多 3 个）
    private static final int[] OUT_Y = {18, 42, 66};

    private final AnimatedReactor reactor = new AnimatedReactor();
    private final AnimatedBlazeBurner heater = new AnimatedBlazeBurner();

    public ReactorRecipeCategory(IGuiHelper guiHelper) {
        super(SynthesisRecipeTypes.REACTOR,
                Component.translatable("recipecategory.synthesis.reactor"),
                guiHelper,
                new ItemStack(SynthesisBlocks.REACTOR.get()));
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, ReactorRecipe recipe, IFocusGroup focuses) {
        // 催化剂（不消耗；可配置按耐久消耗）
        if (!recipe.catalystItem().isEmpty()) {
            addItemSlot(builder, RecipeIngredientRole.CATALYST, INPUT_X, CATALYST_Y, recipe.catalystItem());
        }

        // 物品输入（消耗性原料；无则不占槽）
        if (!recipe.inputItem().isEmpty()) {
            addItemSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, ITEM_IN_Y, recipe.inputItem());
        }

        // 流体输入（内部储罐按种类自动分罐，最多 2 种）
        // 槽位悬浮提示带「X mB ≈ Y mol」（docs/流体摩尔表.md → ChemUnits）
        List<FluidStack> inputs = recipe.inputFluids();
        if (!inputs.isEmpty()) {
            addFluidSlotWithMol(builder, RecipeIngredientRole.INPUT, INPUT_X, FLUID_IN_Y, inputs.get(0));
        }
        if (inputs.size() > 1) {
            addFluidSlotWithMol(builder, RecipeIngredientRole.INPUT, INPUT_X, FLUID_IN2_Y, inputs.get(1));
        }

        // 产物：流体按序占行，物品产物接在最后一个流体之后
        List<FluidStack> outputs = recipe.outputFluids();
        int row = 0;
        for (int i = 0; i < outputs.size() && row < OUT_Y.length; i++, row++) {
            addFluidSlotWithMol(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[row], outputs.get(i));
        }
        if (!recipe.outputItem().isEmpty() && row < OUT_Y.length) {
            addItemSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[row], recipe.outputItem());
        }
    }

    @Override
    public void draw(ReactorRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     net.minecraft.client.gui.GuiGraphics guiGraphics, double mouseX, double mouseY) {
        BlazeBurnerBlock.HeatLevel heat = recipe.minHeat();
        boolean noHeat = heat == BlazeBurnerBlock.HeatLevel.NONE;

        drawArrow(guiGraphics);

        // 机器 + 可选加热器（光影画在机器正下方）
        if (noHeat) drawShadow(guiGraphics, SHADOW_Y);
        else drawLight(guiGraphics, SHADOW_Y);
        reactor.draw(guiGraphics, MACHINE_X, MACHINE_Y);
        if (!noHeat)
            heater.withHeat(heat).draw(guiGraphics, MACHINE_X, HEATER_Y);

        // 底部条件条：左「热度要求」右「压力要求」（右对齐，不再写死 x=112）
        drawHeatBar(guiGraphics, noHeat);
        drawHeatRequirement(guiGraphics, noHeat, Component.translatable(heatKey(heat)));
        Component pressText = Component.translatable(switch (recipe.minPressure()) {
            case HIGH_PRESSURE -> "jei.synthesis.pressure.high_pressure";
            case PRESSURIZED -> "jei.synthesis.pressure.pressurized";
            default -> "jei.synthesis.pressure.idle";
        });
        drawRightAligned(guiGraphics, pressText, WIDTH - 5, HEAT_BAR_Y + 6, COLOR_GRAY);

        // 处理时间（右上角）
        drawTimeTopRight(guiGraphics, recipe.processingTime());
    }

    private static String heatKey(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> "info.synthesis.reactor.heat.kindled";
            case SEETHING -> "info.synthesis.reactor.heat.seething";
            default -> "info.synthesis.reactor.heat.none";
        };
    }
}
