package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.AllBlocks;
import com.zhushi.synthesis.SynthesisFluids;
import com.zhushi.synthesis.recipe.BleachingRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * 风扇漂白配方 —— 物品穿过漂白液上方的气流时被漂白。
 *
 * <p>布局（向 Create 官方的「风扇处理」类目看齐：机器模型 + 悬浮流体层 + 动画）：</p>
 * <pre>
 *  ⏱ 5s                          [产物]
 *  [物品 ]   ╔═ 鼓风机（扇叶旋转）══╗
 *  [漂白液] → ╚═ 悬浮漂白液方块 ═══╝
 *  「风扇下方放置漂白液，物品穿过气流被漂白」   ← 投影下方
 * </pre>
 *
 * <p><b>相对旧版的改动</b>（旧版只有静态机壳 + 顶部传动轴，没有流体层也没有动画）：</p>
 * <ol>
 *   <li>机器模型换成 Create 官方风扇画法：
 *       {@code create:block/encased_fan} 机壳 + {@code ENCASED_FAN_INNER} 扇叶（持续旋转），
 *       见 {@link AnimatedBleachFan}；</li>
 *   <li>新增悬浮漂白液层：风扇正前方 2 格的半透明漂白液方块（官方洗涤类目的水方块同款画法）；</li>
 *   <li>左列改为「输入物品槽 + 漂白液流体槽」，流体槽沿用 {@code addFluidSlotWithMol}
 *       （{@code ChemUnits}，2 位小数）显示「mB ≈ mol」；</li>
 *   <li>整组模型的<b>最低点</b>（漂白液底角）按 {@code SHADOW_Y} 反推锚点，钉在投影中心线上，
 *       不再像旧版那样把静态方块画在画布顶部、和投影脱节。</li>
 * </ol>
 */
public class BleachingRecipeCategory extends SynthesisRecipeCategory<BleachingRecipe> {

    // ================= 左列：输入物品 + 漂白液 =================

    /** 输入物品槽（配方 ingredient） */
    private static final int ITEM_IN_Y = 28;
    /**
     * 漂白液流体槽。
     *
     * <p>漂白配方 JSON 不带流体字段 —— 漂白液不是被消耗的原料，而是「风扇下方必须有一格漂白液」
     * 的气流介质（机器端见 {@code BleachingFanType#isValidAt}）。这里按<b>催化剂</b>角色展示，
     * 用量固定取 1 桶（1000 mB）仅用于「mB ≈ mol」换算显示，不代表实际消耗量。</p>
     */
    private static final int FLUID_IN_Y = 50;
    /** 展示用的漂白液体积（mB）：1 桶，仅用于 mol 换算显示 */
    private static final int BLEACH_DISPLAY_MB = 1000;

    // ================= 右侧：产物 =================

    private static final int OUTPUT_Y = 40;

    // ================= 投影与风扇锚点 =================

    /**
     * 投影（{@code JEI_SHADOW} 精灵 52×11）的绘制 Y。
     * 与反应釜 / 电解类目取同一口径（68）：精灵占 y∈[68,79]，投影中心线 y≈73.5，
     * 距画布底部还有充足空间放下方说明文字。
     */
    private static final int SHADOW_Y = 68;

    /** 投影精灵高 11，中心线 = 顶边 + 5（取整；精确值 5.5） */
    private static final int SHADOW_CENTER = 5;

    /**
     * 风扇动画锚点（传入 {@link AnimatedBleachFan#draw} 的 x/y）。
     *
     * <p><b>Y 的公式</b>：官方把漂白液放在风扇正前方 2 格，该方块最低点在锚点下方
     * {@link AnimatedBleachFan#FLUID_BOTTOM_OFFSET} 像素处，令它落在投影中心线上：</p>
     * <pre>FAN_Y = SHADOW_Y + SHADOW_CENTER - FLUID_BOTTOM_OFFSET  = 68 + 5 - 14 = 59</pre>
     * <p>于是机壳占屏幕 y≈33.6~63.8、漂白液占 y≈43.2~73.4，最低点 73.4 正好压在投影中心线
     * （73.5）上 —— 与蒸馏塔「塔底钉投影」、液化器「塔底反推锚点」是同一条约定。</p>
     *
     * <p><b>X 的选择</b>：机壳方块屏幕占 x∈[FAN_X, FAN_X+31]，漂白液再向右偏 18px，
     * 整组 bbox 中心 = FAN_X + 25；取 80 让整组中心落在 105，正好是 {@code drawShadow}
     * （x=80，52 宽，中心 106）覆盖的位置，也与反应釜等单方块类目的机器视觉中心一致。</p>
     */
    private static final int FAN_Y = SHADOW_Y + SHADOW_CENTER - AnimatedBleachFan.FLUID_BOTTOM_OFFSET;
    private static final int FAN_X = 80;

    /**
     * 装置说明文字加深版。
     *
     * <p>JEI 配方页底色是浅灰（见 {@link ElectrolysisRecipeCategory} 的同类修复），
     * 基类 {@link #COLOR_HINT}（0xFF88BBCC）的浅蓝小字在浅灰上对比不足 —— 按用户要求
     * 「颜色加深」改成深青，仍属说明类配色，不和输入/产物标签抢注意力。</p>
     */
    private static final int COLOR_HINT_DEEP = 0xFF1C4E5C;

    private final AnimatedBleachFan fan = new AnimatedBleachFan();

    public BleachingRecipeCategory(IGuiHelper guiHelper) {
        super(SynthesisRecipeTypes.BLEACHING,
                Component.translatable("recipecategory.synthesis.bleaching"),
                guiHelper,
                new ItemStack(AllBlocks.ENCASED_FAN.get()));
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, BleachingRecipe recipe, IFocusGroup focuses) {
        // 输入物品（被气流漂白的物品）
        addSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, ITEM_IN_Y)
                .addIngredients(recipe.ingredient());

        // 漂白液：按<b>输入</b>角色展示（需求 #10：漂白液也是这台机器的输入条件之一，
        // 否则在 JEI 里查漂白液的「用途」根本查不到漂白配方）。它不是被消耗的原料，
        // 而是「风扇正下方必须有一格漂白液」的气流介质（机器端见 {@code BleachingFanType#isValidAt}），
        // 用量固定取 1 桶（1000 mB）仅用于「mB ≈ mol」换算显示。
        addFluidSlotWithMol(builder, RecipeIngredientRole.INPUT, INPUT_X, FLUID_IN_Y, bleachDisplayFluid());

        // 产物
        addItemSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUTPUT_Y, recipe.result());
    }

    /** 槽位展示用的漂白液（1 桶；配方本身不定义用量，见 {@link #FLUID_IN_Y}） */
    private static FluidStack bleachDisplayFluid() {
        return new FluidStack(SynthesisFluids.BLEACH.get(), BLEACH_DISPLAY_MB);
    }

    @Override
    public void draw(BleachingRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     net.minecraft.client.gui.GuiGraphics guiGraphics, double mouseX, double mouseY) {
        drawArrow(guiGraphics);
        drawShadow(guiGraphics, SHADOW_Y);
        // 机壳 + 旋转扇叶 + 悬浮漂白液，三层共用一个等轴测 PoseStack；锚点已把最低点钉到投影上
        fan.draw(guiGraphics, FAN_X, FAN_Y);

        // 进出料标注：贴机器禁区两侧。取 y=20 —— 位于模型顶边（≈33.6）之上，不压风扇/流体
        drawLabelLeftOfMachine(guiGraphics, Component.translatable("jei.synthesis.input"), 20, COLOR_IN);
        drawText(guiGraphics, Component.translatable("jei.synthesis.output"), MACHINE_RIGHT + 4, 20, COLOR_OUT);

        // 底部说明：保留原文，颜色加深；投影底边 y=79，这里 y=83 在投影下方且不压模型
        drawText(guiGraphics, Component.translatable("jei.synthesis.bleach_fan_hint"),
                HEAT_BAR_X, 83, COLOR_HINT_DEEP);

        // 处理时间
        drawTimeTopRight(guiGraphics, recipe.processingTime());
    }
}
