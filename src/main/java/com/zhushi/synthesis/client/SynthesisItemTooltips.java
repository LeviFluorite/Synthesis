package com.zhushi.synthesis.client;

import com.zhushi.synthesis.SynthesisBlocks;
import com.zhushi.synthesis.SynthesisMod;
import com.zhushi.synthesis.util.ChemUnits;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * 物品描述追加「物质的量：X mol」。
 *
 * <p>只在客户端、只对 {@code synthesis} 命名空间的物品生效（{@link ChemUnits#molPerItem} 内部判定），
 * 因此不会影响其他模组 / 原版物品。mol 数来自 {@link ChemUnits} 的两张常量表：</p>
 * <ul>
 *   <li>方块物品 = 9 mol；</li>
 *   <li>本模组流体桶 = 1 桶该流体的 mol（基准 B：水桶 55.556 mol、氢气桶 0.0446 mol）；</li>
 *   <li>一般物品 = 1 mol；工具/机器/容器不显示。</li>
 * </ul>
 *
 * <p>注册在游戏事件总线（NeoForge 21 已把 MOD/游戏总线统一，默认即 GAME 总线），
 * 并通过 {@code value = Dist.CLIENT} 限定只在客户端加载。</p>
 */
@EventBusSubscriber(modid = SynthesisMod.MOD_ID, value = Dist.CLIENT)
public final class SynthesisItemTooltips {

    private SynthesisItemTooltips() {
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        appendMachineHints(event);
        Double perItem = ChemUnits.molPerItem(event.getItemStack());
        if (perItem == null) return;

        // 整堆显示：1 个 = perItem mol，count 个就乘起来（例如 64 个焦炭 = 64 mol）
        int count = Math.max(1, event.getItemStack().getCount());
        String mol = ChemUnits.formatMolCompact(perItem * count);

        event.getToolTip().add(Component
                .translatable("tooltip.synthesis.substance_amount", mol)
                .withStyle(ChatFormatting.GRAY));
    }

    /** 机器类的固定提示（与「物质的量」无关，单独一条）。 */
    private static void appendMachineHints(ItemTooltipEvent event) {
        if (event.getItemStack().is(SynthesisBlocks.NMR_SPECTROMETER.get().asItem())) {
            event.getToolTip().add(Component
                    .translatable("tooltip.synthesis.nmr_spectrometer.coolant")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
