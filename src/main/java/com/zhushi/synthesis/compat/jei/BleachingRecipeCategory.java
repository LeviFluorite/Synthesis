package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.AllBlocks;
import com.zhushi.synthesis.recipe.BleachingRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 风扇漂白配方 — 物品在漂白液气流中穿过被漂白。
 *
 * <p>布局：</p>
 * <pre>
 *                              [产物]
 *   [输入 ]  「输入」 3D 鼓风机 「输出」
 *   「风扇下方放置漂白液」
 * </pre>
 */
public class BleachingRecipeCategory extends SynthesisRecipeCategory<BleachingRecipe> {

    private static final int INPUT_Y = 38;
    private static final int OUTPUT_Y = 40;
    private static final int MACHINE_Y = 14;

    private final AnimatedBleachFan fan = new AnimatedBleachFan();

    public BleachingRecipeCategory(IGuiHelper guiHelper) {
        super(SynthesisRecipeTypes.BLEACHING,
                Component.translatable("recipecategory.synthesis.bleaching"),
                guiHelper,
                new ItemStack(AllBlocks.ENCASED_FAN.get()));
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, BleachingRecipe recipe, IFocusGroup focuses) {
        addSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, INPUT_Y)
                .addIngredients(recipe.ingredient());
        addItemSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUTPUT_Y, recipe.result());
    }

    @Override
    public void draw(BleachingRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     net.minecraft.client.gui.GuiGraphics guiGraphics, double mouseX, double mouseY) {
        drawArrow(guiGraphics);
        drawShadow(guiGraphics, 56);
        fan.draw(guiGraphics, MACHINE_X, MACHINE_Y);

        // 进出料标注：贴机器禁区两侧
        drawLabelLeftOfMachine(guiGraphics, Component.translatable("jei.synthesis.input"), MACHINE_Y + 6, COLOR_IN);
        drawText(guiGraphics, Component.translatable("jei.synthesis.output"), MACHINE_RIGHT + 4, MACHINE_Y + 6, COLOR_OUT);

        // 底部标注：装置说明
        drawText(guiGraphics, Component.translatable("jei.synthesis.bleach_fan_hint"), HEAT_BAR_X, LABEL_ZONE_Y + 11, COLOR_HINT);

        // 处理时间
        drawTimeTopRight(guiGraphics, recipe.processingTime());
    }
}
