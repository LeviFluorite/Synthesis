package com.zhushi.synthesis.compat.jei;

import com.zhushi.synthesis.util.ChemUnits;
import com.zhushi.synthesis.util.FluidEquivalence;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * JEI 流体槽「mol / 物态」标注的<b>唯一产出点</b>（A③：全类目统一）。
 *
 * <p><b>为什么要抽出来</b>：此前各类目各写一套 —— 反应釜已有「{@code X mol} + 各物态
 * {@code ≈ Y mB（物态）}」，其它类目要么只有旧格式「{@code mB ≈ mol}」、要么连 mol 都没有，
 * 同一模组在 JEI 里出现三种口径。现在所有类目都只调本类，显示格式改一处即全类目生效。</p>
 *
 * <p><b>统一格式</b>（槽位悬浮提示，共 2~3 行）：</p>
 * <ol>
 *   <li>{@code X mol} —— 主信息：物质的量（与物态无关）。少量样品按
 *       {@link ChemUnits#formatMolTooltip} 保留有效位（如 {@code 0.00446}），不会显示成 {@code 0.00}；</li>
 *   <li>{@code 流体名：≈ Y mB（气体/液体）} —— 配方声明物态下的体积；</li>
 *   <li>{@code 另一物态流体名：≈ Z mB（气体/液体）} —— 仅当存在物态变体
 *       （{@link FluidEquivalence#phaseVariant}，如氮气 ↔ 液氮）时追加，让玩家看到同一 mol 数
 *       在另一物态下占多少 mB。</li>
 * </ol>
 *
 * <p><b>物态口径</b>：一律走 {@link FluidEquivalence#isGaseous}（流体 {@code FluidType.density < 0}
 * 为气体），与机器侧 {@link ChemUnits#mBForMol} 的换算判据完全一致。文字全部走 lang key，
 * 不在代码里硬编码中英文。</p>
 *
 * <p><b>mol 来源分两种</b>：
 * <ul>
 *   <li>配方<b>声明</b>了 mol（反应釜 {@code input_mols}/{@code output_mols}）→
 *       {@link #attachDeclared}，主行一律显示（mol 与流体是否在摩尔表内无关）；</li>
 *   <li>只有 mB、mol 由 {@link ChemUnits#molOf} <b>反算</b> → {@link #attach}，
 *       表外流体（药水等无物质的量概念）自动省略 mol 主行，只留物态体积行。</li>
 * </ul>
 */
public final class JeiFluidAmounts {

    private JeiFluidAmounts() {
    }

    /** 物态名（gas / liquid 两个 lang key）。 */
    public static Component phaseName(Fluid fluid) {
        return Component.translatable(FluidEquivalence.isGaseous(fluid)
                ? "jei.synthesis.phase.gas" : "jei.synthesis.phase.liquid");
    }

    /** 主行：{@code X mol}。 */
    public static Component molLine(double mol) {
        return Component.translatable("jei.synthesis.mol_primary", ChemUnits.formatMolTooltip(mol));
    }

    /**
     * 副行：{@code 流体名：≈ Y mB（物态）}。
     *
     * <p>mB 按该流体<b>自己的物态</b>用 {@link ChemUnits#mBForMol} 重算，
     * 所以同一 mol 数在气体 / 液化气下会得到相差 2~3 个数量级的体积。</p>
     */
    public static Component mbLine(Fluid fluid, double mol) {
        Component name = Component.translatable(fluid.getFluidType().getDescriptionId(new FluidStack(fluid, 1)));
        return Component.translatable("jei.synthesis.mol_mb_line",
                name, ChemUnits.formatMb(ChemUnits.mBForMol(fluid, mol)), phaseName(fluid));
    }

    /**
     * 完整提示行：主行（可选）+ 声明物态体积 + （若存在）另一物态体积。
     *
     * @param withMolLine 是否输出 {@code X mol} 主行（表外流体的反算 mol 无化学意义，传 {@code false}）
     */
    public static List<Component> tooltipLines(Fluid fluid, double mol, boolean withMolLine) {
        List<Component> lines = new ArrayList<>(3);
        if (withMolLine) {
            lines.add(molLine(mol));
        }
        lines.add(mbLine(fluid, mol));
        Fluid variant = FluidEquivalence.phaseVariant(fluid);
        if (variant != null && variant != fluid) {
            lines.add(mbLine(variant, mol));
        }
        return List.copyOf(lines);
    }

    /**
     * 给已有流体槽挂上「mol / 物态」提示；mol 由槽内 mB 反算。
     *
     * <p>用法：{@code JeiFluidAmounts.attach(addFluidSlot(builder, role, x, y, stack), stack);}</p>
     */
    public static void attach(IRecipeSlotBuilder slot, FluidStack stack) {
        if (stack == null || stack.isEmpty()) return;
        Fluid fluid = stack.getFluid();
        attach0(slot, fluid, ChemUnits.molOf(stack), ChemUnits.hasMolTableEntry(fluid));
    }

    /**
     * 给已有流体槽挂上「mol / 物态」提示；mol 为配方<b>声明</b>的物质的量（与物态无关）。
     *
     * <p>反应釜的 {@code FluidDisplay} 这类「按 mol 声明」的配方用本方法：主行恒显示。</p>
     */
    public static void attachDeclared(IRecipeSlotBuilder slot, Fluid fluid, double mol) {
        if (fluid == null || fluid == Fluids.EMPTY) return;
        attach0(slot, fluid, mol, true);
    }

    private static void attach0(IRecipeSlotBuilder slot, Fluid fluid, double mol, boolean withMolLine) {
        if (fluid == null || fluid == Fluids.EMPTY) return;
        List<Component> lines = tooltipLines(fluid, mol, withMolLine);
        slot.addRichTooltipCallback((slotView, tooltip) -> tooltip.addAll(lines));
    }

    /**
     * 画布上的单行紧凑标注：{@code X mol（物态）}。
     *
     * <p>只用于电解类目那种「mol 旁注直接画在配方页上」的场合（槽位悬浮提示仍走
     * {@link #attach}）；带物态是为了让同一页上的气体产物 / 液体电解液一眼可区分。</p>
     */
    public static Component molPhaseNote(FluidStack stack) {
        return Component.translatable("jei.synthesis.mol_phase_short",
                ChemUnits.formatMolTooltip(ChemUnits.molOf(stack)), phaseName(stack.getFluid()));
    }
}
