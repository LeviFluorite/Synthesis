package com.zhushi.synthesis.content.detection;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 学术期刊 —— 物品形态的独立 GUI（不是方块、不受方块位置限制）。
 *
 * <p>右键打开 {@link AcademicJournalMenu}：列出全部可检测物质与鉴定状态，
 * 玩家同时持有该物质的「质谱笔记 + 氢谱笔记」时可点「确认鉴定」，
 * 由服务端校验背包、消耗两张笔记并写入玩家 {@link JournalProgress}。
 */
public class AcademicJournalItem extends Item {

    public static final String TITLE_KEY = "gui.synthesis.academic_journal.title";

    public AcademicJournalItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // GUI 只由服务端打开：客户端收到 OpenScreen 包后会用注册的 MenuType 自建菜单
        if (!level.isClientSide) {
            player.openMenu(new SimpleMenuProvider(
                    (windowId, inventory, p) -> new AcademicJournalMenu(windowId, inventory),
                    Component.translatable(TITLE_KEY)));
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.synthesis.academic_journal.hint")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.synthesis.academic_journal.count",
                        SynthesisSubstances.size())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
