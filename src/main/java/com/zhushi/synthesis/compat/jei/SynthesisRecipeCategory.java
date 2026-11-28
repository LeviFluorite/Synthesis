package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.zhushi.synthesis.util.ChemUnits;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * 本模组 JEI 配方类别的公共基座 —— 仿照机械动力 {@code CreateRecipeCategory} 的分层思路：
 *
 * <p>① 基类只管「画布尺寸 + 三列布局骨架 + 共享小部件（槽位底图/箭头/光影/热度条）+ 防重叠的文字工具」，
 * 各类别只声明自己的槽位坐标和机器动画，不再各自手搓一遍槽位包装器；</p>
 *
 * <p>② 文字定位一律以「锚点 + 文本实际宽度」计算（右对齐/居中），不允许出现
 * 「机器坐标 + 手调魔法偏移」这种在语言切换后必然错位的写法；</p>
 *
 * <p>③ 中央机器动画在 x∈[76,104] 一带渲染（{@link #MACHINE_LEFT}/{@link #MACHINE_RIGHT}），
 * 任何文字工具都会把该区间视为禁区，标注只能贴在禁区左侧或右侧。</p>
 */
public abstract class SynthesisRecipeCategory<T> implements IRecipeCategory<T> {

    // ================= 画布与布局骨架 =================

    /** 画布尺寸：与机械动力的配方页一致（177 宽），高度容纳底部条件条 */
    public static final int WIDTH = 177;
    public static final int HEIGHT = 108;

    /** 左列：输入/催化剂槽 */
    protected static final int INPUT_X = 6;
    /** 右列：产物槽（槽位 18 宽，145+18=163，右侧留 14px 呼吸位） */
    protected static final int OUT_X = 145;
    /** 输入→机器 的箭头 */
    protected static final int ARROW_X = 32;
    protected static final int ARROW_Y = 40;

    /** 中央机器动画的水平中心（各类别机器都以它对齐） */
    protected static final int MACHINE_X = 90;
    /**
     * 3D 动画里「每层方块」在屏幕 Y 方向的间距（与 {@code AnimatedKinetics#blockElement().scale(23)} 对应）。
     * 多层的塔类动画要用它把「塔底」锚到投影上：{@code y = shadowY - (height-1) * BLOCK_STEP}。
     */
    protected static final int BLOCK_STEP = 23;
    /** 机器动画的实际渲染区间（含等轴测倾斜的外扩），文字不得进入 */
    protected static final int MACHINE_LEFT = 76;
    protected static final int MACHINE_RIGHT = 104;

    /** 箭头之下、底部条件条之上的自由标注带 */
    protected static final int LABEL_ZONE_Y = 72;
    /** 底部条件条（热度条）的位置 */
    protected static final int HEAT_BAR_X = 6;
    protected static final int HEAT_BAR_Y = 88;

    // ================= 配色（全模组统一） =================

    /** 输入类标注 */
    protected static final int COLOR_IN = 0xFF55FF55;
    /** 产物类标注 */
    protected static final int COLOR_OUT = 0xFFFFAA00;
    /** 装置说明类标注 */
    protected static final int COLOR_HINT = 0xFF88BBCC;
    /** 中性灰（时间等） */
    protected static final int COLOR_GRAY = 0xFF888888;
    /** 热度要求 */
    protected static final int COLOR_HEAT = 0xFFCC6600;
    /** 层级标注（分馏上层/中层/底层） */
    protected static final int COLOR_LAYER = 0xFFAAAAAA;

    /** 共享的 Create 风格槽位底图（全模组只画一份，对齐 CreateRecipeCategory.BASIC_SLOT 的做法） */
    private static final IDrawable SLOT_BG = new IDrawable() {
        @Override
        public int getWidth() { return AllGuiTextures.JEI_SLOT.getWidth(); }

        @Override
        public int getHeight() { return AllGuiTextures.JEI_SLOT.getHeight(); }

        @Override
        public void draw(GuiGraphics graphics, int xOffset, int yOffset) {
            AllGuiTextures.JEI_SLOT.render(graphics, xOffset, yOffset);
        }
    };

    protected final RecipeType<T> recipeType;
    protected final Component title;
    protected final IDrawable background;
    protected final IDrawable icon;

    protected SynthesisRecipeCategory(RecipeType<T> recipeType, Component title, IGuiHelper guiHelper, ItemStack iconItem) {
        this(recipeType, title, guiHelper, iconItem, HEIGHT);
    }

    /**
     * 更高画布的变体：分层分离这类「产物层数最多 6」的类目需要比标准 108 更高的画布。
     * 宽度仍固定 {@link #WIDTH}（三列骨架与机器禁区坐标全部沿用）。
     */
    protected SynthesisRecipeCategory(RecipeType<T> recipeType, Component title, IGuiHelper guiHelper,
                                      ItemStack iconItem, int height) {
        this.recipeType = recipeType;
        this.title = title;
        this.background = guiHelper.createBlankDrawable(WIDTH, height);
        this.icon = guiHelper.createDrawableItemStack(iconItem);
    }

    @Override
    public RecipeType<T> getRecipeType() { return recipeType; }

    @Override
    public Component getTitle() { return title; }

    @Override
    public IDrawable getBackground() { return background; }

    @Override
    public IDrawable getIcon() { return icon; }

    // ================= 槽位工具 =================

    /** 槽位（带 Create 深色底图，-1,-1 让底图外扩 1px 包住物品） */
    protected static IRecipeSlotBuilder addSlot(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y) {
        return builder.addSlot(role, x, y).setBackground(SLOT_BG, -1, -1);
    }

    /** 物品槽 */
    protected static IRecipeSlotBuilder addItemSlot(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y, ItemStack stack) {
        return addSlot(builder, role, x, y).addItemStack(stack);
    }

    /** 流体槽（统一使用 1000mB 视口、满格渲染） */
    protected static IRecipeSlotBuilder addFluidSlot(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y, FluidStack fluid) {
        return addFluidSlot(builder, role, x, y, fluid.getFluid(), fluid.getAmount());
    }

    /** 流体槽（流体 + 数量的形式） */
    protected static IRecipeSlotBuilder addFluidSlot(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y,
                                                     net.minecraft.world.level.material.Fluid fluid, int amount) {
        return addSlot(builder, role, x, y)
                .addFluidStack(fluid, amount)
                .setFluidRenderer(1000, false, 16, 16);
    }

    /**
     * 流体槽 + 悬浮提示「X mB ≈ Y mol」（基准 B：1 mB = 1 mL）。
     *
     * <p>换算走 {@link ChemUnits}（docs/流体摩尔表.md 的每桶 mol 常量表 ÷1000），
     * 只给槽位挂 tooltip 回调，<b>不改变槽位坐标与排版</b>。</p>
     */
    protected static IRecipeSlotBuilder addFluidSlotWithMol(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y,
                                                            FluidStack fluid) {
        int amount = fluid.getAmount();
        Component molLine = Component.translatable("jei.synthesis.fluid_mol",
                ChemUnits.formatMb(amount), ChemUnits.formatMol(ChemUnits.molOf(fluid)));
        return addFluidSlot(builder, role, x, y, fluid)
                .addRichTooltipCallback((slotView, tooltip) -> tooltip.add(molLine));
    }

    // ================= 装饰工具 =================

    /** 输入→机器 箭头 */
    protected static void drawArrow(GuiGraphics graphics) {
        AllGuiTextures.JEI_ARROW.render(graphics, ARROW_X, ARROW_Y);
    }

    /** 机器脚下的投影（无热源） */
    protected static void drawShadow(GuiGraphics graphics, int y) {
        AllGuiTextures.JEI_SHADOW.render(graphics, 80, y);
    }

    /** 机器脚下的光晕（有热源） */
    protected static void drawLight(GuiGraphics graphics, int y) {
        AllGuiTextures.JEI_LIGHT.render(graphics, 80, y);
    }

    /** 底部热度条：noHeat 时画「无热度」版本 */
    protected static void drawHeatBar(GuiGraphics graphics, boolean noHeat) {
        AllGuiTextures heatBar = noHeat ? AllGuiTextures.JEI_NO_HEAT_BAR : AllGuiTextures.JEI_HEAT_BAR;
        heatBar.render(graphics, HEAT_BAR_X, HEAT_BAR_Y);
    }

    // ================= 文字工具（防重叠的关键） =================

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    /** 普通左对齐文字 */
    protected static void drawText(GuiGraphics graphics, Component text, int x, int y, int color) {
        graphics.drawString(font(), text, x, y, color, false);
    }

    /** 居中文字（以 centerX 为中心） */
    protected static void drawCentered(GuiGraphics graphics, Component text, int centerX, int y, int color) {
        Font font = font();
        graphics.drawString(font, text, centerX - font.width(text) / 2, y, color, false);
    }

    /** 右对齐文字（文本右缘贴在 rightX） */
    protected static void drawRightAligned(GuiGraphics graphics, Component text, int rightX, int y, int color) {
        Font font = font();
        graphics.drawString(font, text, rightX - font.width(text), y, color, false);
    }

    /** 贴在机器禁区左侧的右对齐标注（留 gap 呼吸位） */
    protected static void drawLabelLeftOfMachine(GuiGraphics graphics, Component text, int y, int color) {
        drawRightAligned(graphics, text, MACHINE_LEFT - 4, y, color);
    }

    /** 处理时间，画在画布右上角 */
    protected static void drawTimeTopRight(GuiGraphics graphics, int totalTicks) {
        Font font = font();
        Component time = Component.translatable("jei.synthesis.time", totalTicks / 20);
        graphics.drawString(font, time, WIDTH - font.width(time) - 4, 4, COLOR_GRAY, false);
    }

    /** 热度要求文字，画在底部热度条内左侧 */
    protected static void drawHeatRequirement(GuiGraphics graphics, boolean noHeat, Component heatName) {
        Component heatText = noHeat
                ? Component.translatable("jei.synthesis.any_heat")
                : Component.translatable("jei.synthesis.need_heat", heatName);
        drawText(graphics, heatText, HEAT_BAR_X + 5, HEAT_BAR_Y + 6, COLOR_HEAT);
    }

    @Override
    public void draw(T recipe, IRecipeSlotsView slotsView, GuiGraphics guiGraphics, double mouseX, double mouseY) {
        // 由子类完整接管绘制；此处在基类留空以保持签名兼容
    }
}
