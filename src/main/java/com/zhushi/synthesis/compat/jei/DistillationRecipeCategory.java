package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.recipe.DistillationRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * 分馏配方 — 流体/物品输入 + 加热要求 → 上/中/下三层输出。
 *
 * <p>布局：</p>
 * <pre>
 *   [输入 ]                       [上层] ←「上层」
 *              3D 分馏塔           [中层] ←「中层」
 *              (层数随输出变化)      [底层] ←「底层」
 *   「底部进料」
 *   [=====热度条: 热度要求============]
 * </pre>
 *
 * <p>层标注贴在对应输出槽左侧（右对齐，随文本宽度自适应）；
 * 「各层出料」说明文字与层标注语义重复，已删除。</p>
 *
 * <p><b>A③：</b>流体输入 / 流体产物槽的悬浮提示统一由 {@link JeiFluidAmounts} 产出
 * （{@code X mol} 主行 + 各物态 {@code ≈ Y mB（物态）} 副行）——蒸馏此前完全没有 mol 标注。
 * 物品产物（如石蜡）与其它类目的物品槽一致，不显示 mol（物品无物态、也不属于流体计量）。</p>
 */
public class DistillationRecipeCategory extends SynthesisRecipeCategory<DistillationRecipe> {

    // 输入槽（左侧，流体或物品）
    private static final int INPUT_Y = 38;

    // 分馏塔动画（塔底锚点由 draw() 按层数反推，不再用固定 MACHINE_Y）
    private static final int SHADOW_Y = 56;

    // 输出槽（右侧，从上到下最多 3 个：顶层/中层/底层）
    private static final int[] OUT_Y = {14, 40, 66};
    private static final String[] OUT_LAYER_KEYS = {
            "jei.synthesis.layer_top", "jei.synthesis.layer_middle", "jei.synthesis.layer_bottom"
    };

    private final AnimatedDistillationTower tower = new AnimatedDistillationTower();

    public DistillationRecipeCategory(IGuiHelper guiHelper) {
        super(SynthesisRecipeTypes.DISTILLATION,
                Component.translatable("recipecategory.synthesis.distillation"),
                guiHelper,
                new ItemStack(SynthesisItems.DISTILLATION_CONTROLLER.get()));
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, DistillationRecipe recipe, IFocusGroup focuses) {
        // 输入（流体或物品）
        if (recipe.input() instanceof DistillationRecipe.FluidInput fi) {
            // A③：蒸馏此前完全没有 mol 标注，这里给流体输入补上「X mol + 各物态 ≈ mB」提示
            FluidStack input = new FluidStack(fi.displayFluid(), fi.amount());
            JeiFluidAmounts.attach(addFluidSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y, input), input);
        } else if (recipe.input() instanceof DistillationRecipe.ItemInput ii) {
            addSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y).addItemStacks(ii.displayStacks());
        }

        // 输出（上层/中层/下层，从上到下）
        addOutput(builder, recipe.top(), OUT_Y[0]);
        addOutput(builder, recipe.middle(), OUT_Y[1]);
        addOutput(builder, recipe.bottom(), OUT_Y[2]);
    }

    private void addOutput(IRecipeLayoutBuilder builder, DistillationRecipe.Fraction frac, int y) {
        if (frac == null || frac.isEmpty()) return;
        var slot = addSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, y);
        if (frac.isItem()) {
            slot.addItemStack(frac.toItemStack());
        } else {
            // A③：流体产物同样补 mol + 物态提示（与其它类目同一格式）
            FluidStack output = frac.toFluidStack();
            slot.addFluidStack(output.getFluid(), output.getAmount())
                    .setFluidRenderer(1000, false, 16, 16);
            JeiFluidAmounts.attach(slot, output);
        }
    }

    @Override
    public void draw(DistillationRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     net.minecraft.client.gui.GuiGraphics guiGraphics, double mouseX, double mouseY) {
        boolean noHeat = recipe.acceptsNoHeat();

        drawArrow(guiGraphics);

        if (noHeat) drawShadow(guiGraphics, SHADOW_Y);
        else drawLight(guiGraphics, SHADOW_Y);

        // 塔层数 = 非空输出数（1~3），动画高度随之变化。
        // ★ 锚点必须钉在「塔底」：动画内部是按 y = height-1-j 向下堆的，直接传固定 MACHINE_Y
        //   会让少层配方（1~2 层）的塔底悬空、投影留在下方。这里按层数反推 y，保证塔底始终落在
        //   投影/光晕上；有加热器时塔底再抬高 1 格给烈焰人让位。
        int height = towerHeight(recipe);
        int towerY = SHADOW_Y - (noHeat ? 0 : BLOCK_STEP) - (height - 1) * BLOCK_STEP;
        tower.draw(guiGraphics, MACHINE_X, towerY, height, noHeat ? null : recipe.minHeat());

        // 进料位置标注：放在箭头下方的自由标注带（不再挂在塔身旁边，层数变化也不会错位）
        drawText(guiGraphics, Component.translatable("jei.synthesis.feed_bottom"), ARROW_X, LABEL_ZONE_Y, COLOR_IN);

        // 每层产物标注：右对齐贴在对应输出槽左侧（空层跳过）
        DistillationRecipe.Fraction[] fractions = {recipe.top(), recipe.middle(), recipe.bottom()};
        for (int i = 0; i < fractions.length; i++) {
            DistillationRecipe.Fraction frac = fractions[i];
            if (frac == null || frac.isEmpty()) continue;
            Component label = Component.translatable(OUT_LAYER_KEYS[i]);
            drawRightAligned(guiGraphics, label, OUT_X - 3, OUT_Y[i] + 4, COLOR_LAYER);
        }

        // 底部热度条 + 热度要求
        drawHeatBar(guiGraphics, noHeat);
        drawHeatRequirement(guiGraphics, noHeat, Component.translatable(heatKey(recipe.minHeat())));

        // 处理时间
        drawTimeTopRight(guiGraphics, recipe.processingTime());
    }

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
