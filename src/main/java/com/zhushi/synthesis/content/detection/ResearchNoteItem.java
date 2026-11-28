package com.zhushi.synthesis.content.detection;

import com.zhushi.synthesis.SynthesisItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * 研究笔记 —— 质谱笔记（{@code synthesis:mass_spec_note}）/ 氢谱笔记（{@code synthesis:nmr_note}）。
 *
 * <p>本批只做「数据载体 + tooltip」：NBT（CUSTOM_DATA）里记 {@code substanceId}，
 * tooltip 从 {@link SynthesisSubstances} 查表显示该物质的谱图摘要。
 * 后续批次由质谱仪 / 氢谱仪检测产出（消耗 50 mB 样品，成功才产出），
 * 学术期刊 GUI 再校验「两张笔记齐全」后消耗并解锁。
 *
 * <p>获取方式（本批）：创造模式物品栏（每种物质各一对，见 {@code SynthesisCreativeTab}）或
 * {@code /give @s synthesis:mass_spec_note[synthesis:custom_data={substanceId:"synthesis:ethanol"}]}。
 */
public class ResearchNoteItem extends Item {

    /** 笔记种类：决定 tooltip 显示质谱还是氢谱摘要。 */
    public enum Kind {
        MASS_SPEC,
        NMR
    }

    /** CUSTOM_DATA 里的物质 id 键名。 */
    public static final String NBT_SUBSTANCE_ID = "substanceId";

    private final Kind kind;

    public ResearchNoteItem(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public static ResearchNoteItem massSpec(Properties properties) {
        return new ResearchNoteItem(Kind.MASS_SPEC, properties);
    }

    public static ResearchNoteItem nmr(Properties properties) {
        return new ResearchNoteItem(Kind.NMR, properties);
    }

    public Kind kind() {
        return kind;
    }

    // ==================== NBT ====================

    @Nullable
    public static ResourceLocation getSubstanceId(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        String value = data.copyTag().getString(NBT_SUBSTANCE_ID);
        if (value.isEmpty()) return null;
        return ResourceLocation.tryParse(value);
    }

    public static void setSubstanceId(ItemStack stack, ResourceLocation substanceId) {
        CompoundTag tag = new CompoundTag();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) tag = data.copyTag();
        tag.putString(NBT_SUBSTANCE_ID, substanceId.toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /** 生成一张指定物质 + 指定种类的笔记（创造物品栏 / 命令 / 后续机器产出共用）。 */
    public static ItemStack create(Item item, ResourceLocation substanceId) {
        ItemStack stack = new ItemStack(item);
        setSubstanceId(stack, substanceId);
        return stack;
    }

    // ==================== 背包校验 / 消耗（学术期刊服务端校验用） ====================

    /** 玩家背包（含副手）里是否有该物质的指定笔记。 */
    public static boolean hasNote(Player player, Item noteItem, ResourceLocation substanceId) {
        return findNote(player, noteItem, substanceId) != null;
    }

    /** 玩家是否同时持有该物质的质谱笔记 + 氢谱笔记。 */
    public static boolean hasBothNotes(Player player, ResourceLocation substanceId) {
        return hasNote(player, SynthesisItems.MASS_SPEC_NOTE.get(), substanceId)
                && hasNote(player, SynthesisItems.NMR_NOTE.get(), substanceId);
    }

    /**
     * 校验并消耗该物质的「质谱笔记 + 氢谱笔记」各一张。
     *
     * @return 两张都在则消耗并返回 {@code true}；缺任意一张返回 {@code false}（不消耗任何东西）
     */
    public static boolean consumeIdentificationNotes(Player player, ResourceLocation substanceId) {
        ItemStack massSpec = findNote(player, SynthesisItems.MASS_SPEC_NOTE.get(), substanceId);
        if (massSpec == null) return false;
        ItemStack nmr = findNote(player, SynthesisItems.NMR_NOTE.get(), substanceId);
        if (nmr == null) return false;
        massSpec.shrink(1);
        nmr.shrink(1);
        return true;
    }

    @Nullable
    private static ItemStack findNote(Player player, Item noteItem, ResourceLocation substanceId) {
        for (ItemStack stack : player.getInventory().items) {
            if (matches(stack, noteItem, substanceId)) return stack;
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (matches(stack, noteItem, substanceId)) return stack;
        }
        return null;
    }

    private static boolean matches(ItemStack stack, Item noteItem, ResourceLocation substanceId) {
        return !stack.isEmpty() && stack.is(noteItem) && substanceId.equals(getSubstanceId(stack));
    }

    // ==================== Tooltip ====================

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ResourceLocation substanceId = getSubstanceId(stack);
        if (substanceId == null) {
            tooltip.add(Component.translatable("tooltip.synthesis.research_note.empty").withStyle(ChatFormatting.GRAY));
            return;
        }

        Substance substance = SynthesisSubstances.get(substanceId);
        if (substance == null) {
            // 客户端物质表还没同步（极少见）或该物质已被数据包删除：退化成显示 id
            tooltip.add(Component.literal(substanceId.toString()).withStyle(ChatFormatting.GRAY));
            return;
        }

        // 物质名走翻译键（客户端按当前语言显示），分子式保持原样
        tooltip.add(substance.displayName().copy()
                .append(Component.literal("  " + substance.formula()))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.synthesis.research_note.mass", substance.mass())
                .withStyle(ChatFormatting.GRAY));
        // #22：顺带显示常温密度（气体是气态密度，量级 0.002 左右）。没填密度就不显示这一行。
        if (substance.hasDensity()) {
            tooltip.add(Component.translatable("tooltip.synthesis.research_note.density",
                            formatDensity(substance.density()))
                    .withStyle(ChatFormatting.GRAY));
        }

        if (kind == Kind.MASS_SPEC) {
            tooltip.add(Component.translatable("tooltip.synthesis.mass_spec_note.title")
                    .withStyle(ChatFormatting.YELLOW));
            if (substance.msPeaks().isEmpty()) {
                tooltip.add(Component.translatable("tooltip.synthesis.research_note.no_data")
                        .withStyle(ChatFormatting.DARK_GRAY));
            } else {
                for (Substance.MassPeak peak : substance.msPeaks()) {
                    tooltip.add(Component.literal("  m/z " + peak.mz() + "  (" + peak.intensity() + "%)")
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        } else {
            tooltip.add(Component.translatable("tooltip.synthesis.nmr_note.title")
                    .withStyle(ChatFormatting.YELLOW));
            if (substance.nmrGroups().isEmpty()) {
                tooltip.add(Component.translatable("tooltip.synthesis.research_note.no_data")
                        .withStyle(ChatFormatting.DARK_GRAY));
            } else {
                for (Substance.NmrGroup group : substance.nmrGroups()) {
                    tooltip.add(Component.literal(String.format(Locale.ROOT, "  %.2f ppm  · %dH",
                                    group.shift(), group.integral()))
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        }
    }

    /**
     * 密度显示格式（#22）：常规保留 3 位小数（{@code 0.792}、{@code 1.070}）；
     * 气体量级（{@code < 0.01}）用 4 位小数（{@code 0.0021}），避免显示成 {@code 0.002}。
     */
    private static String formatDensity(double density) {
        return String.format(Locale.ROOT, density < 0.01 ? "%.4f" : "%.3f", density);
    }
}
