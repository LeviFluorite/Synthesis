package com.zhushi.synthesis.compat.jei;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.recipe.ReactorRecipe;
import com.zhushi.synthesis.recipe.SynthesisRecipeTypes;
import com.zhushi.synthesis.util.ChemUnits;
import com.zhushi.synthesis.util.FluidEquivalence;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 反应釜配方 — 物品 + 双流体输入 → 多流体/物品输出。
 *
 * <p>布局（画布 {@link SynthesisRecipeCategory#WIDTH}×{@link SynthesisRecipeCategory#HEIGHT}）：</p>
 * <pre>
 *   [催化剂]                          [产物 1]
 *   [物品  ]    3D 反应釜（+顶部轴）    [产物 2]
 *   [流体 1]                          [产物 3]
 *   [流体 2]    （投影：光晕/阴影）
 *   [=====热度条: 热度要求…… 压力要求=====]
 * </pre>
 *
 * <p><b>1.0.88 用户截图反馈（老问题）：页面里出现「大模型 + 小模型」两个方块。</b>
 * 实测定位（复算 {@code AnimatedKinetics} 的屏幕投影，误差 &lt; 2px）：</p>
 * <ul>
 *   <li>大的确实是机器本体 {@link AnimatedReactor}（实验室反应釜 + 顶部传动杆），
 *       但旧坐标 {@code MACHINE_Y=14} 把机壳画到画布顶部 —— 机壳屏幕范围 y≈-10..20
 *       （上半截已越过画布上边界、压在页头「1/1」上），传动杆更在 y≈-33..-3，几乎全部溢出；</li>
 *   <li>「小的反应釜方块」其实是<b>烈焰人加热器</b>
 *       （{@code AnimatedBlazeBurner}）。它被画在 {@code HEATER_Y=48}，加上自身
 *       {@code atLocal(0, 1.65, 0)} 的下移量后屏幕范围 y≈60..90，远在投影（y=46..57）下方；</li>
 *   <li>于是视觉顺序变成「上方反应釜 → 中间投影 → 下方一台小方块机」，
 *       两个方块模型被投影隔开、一大一小，既像重复也不统一。</li>
 * </ul>
 *
 * <p><b>修复（1.0.89）：</b>按本模组其它类目的统一锚点约定
 * 「方块底面 = {@code yOffset + k*BLOCK_STEP}」重新定位，并只保留一台机器模型：</p>
 * <ol>
 *   <li>投影 {@link #SHADOW_Y}=68（与电解类目一致），反应釜是单方块（k=0），
 *       锚点直接取 68 —— 机壳屏幕范围 y≈43..74，最下方的等轴测角点正好压在投影中心线（y≈73.5）上；</li>
 *   <li>顶部传动杆由 {@link AnimatedReactor} 内部自行向上堆 1 格，整组模型占 y≈21..74、
 *       x 仍为 90..120（与其它类目同尺寸 scale=23），上不越画布、下不压热度条；</li>
 *   <li><b>删除多余的加热器方块</b>：页面只显示一台机器模型；热度由底部热度条的
 *       「需要超级加热」文字 + 投影样式（有热源画 {@code JEI_LIGHT} 光晕、无热源画
 *       {@code JEI_SHADOW} 阴影）表达。单方块机器在 Create 官方类目里不会额外画加热器，
 *       再画一台方块只会被读成「第二台机器」；</li>
 *   <li>槽位坐标 {@link #CATALYST_Y}/{@link #ITEM_IN_Y}/{@link #FLUID_IN_Y}/{@link #FLUID_IN2_Y}
 *       与 {@link #OUT_Y} 全部不变 —— 机器带 x∈[90,120] 与左列槽位（x≤23）、右列产物槽
 *       （x≥144）、箭头（x≤54）都不相交；模型底边 y≈74、投影底边 y=79，距热度条 y=88 还有 9px；
 *       处理时间在右上角，与模型顶部（y≈21）也不相交。</li>
 * </ol>
 */
public class ReactorRecipeCategory extends SynthesisRecipeCategory<ReactorRecipe> {

    // 左列四槽（自上而下：催化剂 / 物品 / 流体 1 / 流体 2）—— 坐标沿用旧布局，不动
    private static final int CATALYST_Y = 4;
    private static final int ITEM_IN_Y = 25;
    private static final int FLUID_IN_Y = 47;
    private static final int FLUID_IN2_Y = 69;

    /**
     * 投影（有热源画光晕、无热源画阴影）的 Y。与电解类目统一取 68：
     * 投影精灵占 y∈[68,79]，距底部热度条（y=88）留 9px 间距。
     */
    private static final int SHADOW_Y = 68;

    /**
     * 机器动画锚点 Y。约定：方块底面 = {@code yOffset + k*BLOCK_STEP}（k 为动画内部
     * {@code atLocal} 的下移格数）。反应釜是单方块（k=0），所以锚点直接等于投影位置，
     * 机壳底面正好落在投影中心线上（不再像旧版那样悬在画布顶部）。
     */
    private static final int MACHINE_Y = SHADOW_Y;

    // 右列产物槽（最多 3 个）—— 坐标沿用旧布局，不动
    private static final int[] OUT_Y = {18, 42, 66};

    private final AnimatedReactor reactor = new AnimatedReactor();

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
        // v2：mol 配方 → 每个槽显示「X mol」（主）+「各物态 ≈ Y mB」（副，标注气体/液体），
        // 顺带把另一物态（气体 ↔ 液化气）的体积也列出来 —— 解决「气体/液化气比例看不懂」（#4）
        List<ReactorRecipe.FluidDisplay> inputs = recipe.displayInputs();
        if (!inputs.isEmpty()) {
            addMolFluidSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, FLUID_IN_Y, inputs.get(0));
        }
        if (inputs.size() > 1) {
            addMolFluidSlot(builder, RecipeIngredientRole.INPUT, INPUT_X, FLUID_IN2_Y, inputs.get(1));
        }

        // 产物：流体按序占行，物品产物接在最后一个流体之后
        List<ReactorRecipe.FluidDisplay> outputs = recipe.displayOutputs();
        int row = 0;
        for (int i = 0; i < outputs.size() && row < OUT_Y.length; i++, row++) {
            addMolFluidSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[row], outputs.get(i));
        }
        if (!recipe.outputItem().isEmpty() && row < OUT_Y.length) {
            addItemSlot(builder, RecipeIngredientRole.OUTPUT, OUT_X, OUT_Y[row], recipe.outputItem());
        }
    }

    /**
     * 流体槽 + mol 悬浮提示（v2 核心展示）。
     *
     * <p>槽位沿用 {@code addFluidSlot}（画「配方声明物态」的流体 + 该物态下折算的 mB），
     * 悬浮提示按三行展开：</p>
     * <ol>
     *   <li>{@code X mol} —— <b>主信息</b>：配方声明的物质的量（与物态无关）；</li>
     *   <li>{@code 氮气：≈ 2,240 mB（气体）} —— 配方声明物态下的体积；</li>
     *   <li>{@code 液氮：≈ 3 mB（液体）} —— 另一物态（液化气 ↔ 气体）下同 mol 数的体积。</li>
     * </ol>
     * <p>没有物态变体的流体（水 / 酸 / 碱 / 有机液体）只有前两行。</p>
     */
    private static void addMolFluidSlot(IRecipeLayoutBuilder builder, RecipeIngredientRole role, int x, int y,
                                        ReactorRecipe.FluidDisplay display) {
        IRecipeSlotBuilder slot = addFluidSlot(builder, role, x, y, display.fluid(), display.amountMb());
        List<Component> lines = new ArrayList<>(3);
        lines.add(Component.translatable("jei.synthesis.mol_primary", ChemUnits.formatMol(display.mol())));
        lines.add(molMbLine(display.fluid(), display.mol()));
        Fluid variant = FluidEquivalence.phaseVariant(display.fluid());
        if (variant != null && variant != display.fluid()) {
            lines.add(molMbLine(variant, display.mol()));
        }
        slot.addRichTooltipCallback((slotView, tooltip) -> tooltip.addAll(lines));
    }

    /**
     * 「流体名：≈ Y mB（物态）」一行。
     *
     * <p>mB 一律按该流体<b>自己的物态</b>用 {@link ChemUnits#mBForMol} 重算
     * （气体 22,400 mB/mol；液化气按各自每桶 mol），所以同一行 mol 在两个物态下会得到不同体积。</p>
     */
    private static Component molMbLine(Fluid fluid, double mol) {
        Component phase = Component.translatable(FluidEquivalence.isGaseous(fluid)
                ? "jei.synthesis.phase.gas" : "jei.synthesis.phase.liquid");
        Component name = Component.translatable(fluid.getFluidType().getDescriptionId(new FluidStack(fluid, 1)));
        return Component.translatable("jei.synthesis.mol_mb_line",
                name, ChemUnits.formatMb(ChemUnits.mBForMol(fluid, mol)), phase);
    }

    @Override
    public void draw(ReactorRecipe recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slotsView,
                     net.minecraft.client.gui.GuiGraphics guiGraphics, double mouseX, double mouseY) {
        BlazeBurnerBlock.HeatLevel heat = recipe.minHeat();
        boolean noHeat = heat == BlazeBurnerBlock.HeatLevel.NONE;

        drawArrow(guiGraphics);

        // 投影 + 唯一一台机器模型（实验室反应釜 + 顶部 Create 轴）。
        // ★ 不再额外绘制烈焰人加热器：旧版把它画在 y=48（屏幕范围 y≈60..90），
        //   落在投影下方，用户看到的就是「投影底下一台小方块机器」，与上方的反应釜重复。
        if (noHeat) drawShadow(guiGraphics, SHADOW_Y);
        else drawLight(guiGraphics, SHADOW_Y);
        reactor.draw(guiGraphics, MACHINE_X, MACHINE_Y);

        // 底部条件条：左「热度要求」右「压力要求」（右对齐，不再写死 x=112）
        drawHeatBar(guiGraphics, noHeat);
        drawHeatRequirement(guiGraphics, noHeat, Component.translatable(heatKey(heat)));
        // 需求 #32：有压力要求的配方直接把「最小转速阈值」写出来（阈值见 ReactorRecipe#minRpm，
        // 缺省按压力等级映射：加压 32 RPM / 高压 65 RPM（>64 的整数档）；低于阈值反应极慢，所以
        // 必须让玩家看到）。无压力要求仍显示「无需加压」——那类配方的 f_pressure 恒 1.0，转速不影响速率。
        Component pressText = switch (recipe.minPressure()) {
            case HIGH_PRESSURE, PRESSURIZED -> Component.translatable("jei.synthesis.min_rpm",
                    (int) Math.ceil(recipe.minRpm()));
            default -> Component.translatable("jei.synthesis.pressure.idle");
        };
        drawRightAligned(guiGraphics, pressText, WIDTH - 5, HEAT_BAR_Y + 6, COLOR_GRAY);

        // 处理时间（右上角）——需求 #32：processing_time 只是「基准时间」，实际时长由速率方程
        // （热源 × 转速）决定，所以这里明确标注「基准」+「受热源/转速影响」，不再冒充固定耗时。
        // 基准秒数保留 1 位小数（50 tick = 2.5s，不能像旧版那样截断成 2s）。
        drawRightAligned(guiGraphics,
                Component.translatable("jei.synthesis.time_base", formatBaseSeconds(recipe.processingTime())),
                WIDTH - 4, 4, COLOR_GRAY);
    }

    /** tick → 基准秒数字符串：整除时给整数（5），否则保留 1 位小数（2.5）。 */
    private static String formatBaseSeconds(int ticks) {
        float seconds = Math.max(0.05f, ticks / 20f);
        if (seconds == Math.round(seconds)) return Integer.toString((int) seconds);
        return String.format(Locale.ROOT, "%.1f", seconds);
    }

    private static String heatKey(BlazeBurnerBlock.HeatLevel heat) {
        return switch (heat) {
            case KINDLED -> "info.synthesis.reactor.heat.kindled";
            case SEETHING -> "info.synthesis.reactor.heat.seething";
            default -> "info.synthesis.reactor.heat.none";
        };
    }
}
