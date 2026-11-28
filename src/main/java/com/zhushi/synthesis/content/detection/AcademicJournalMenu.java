package com.zhushi.synthesis.content.detection;

import com.zhushi.synthesis.SynthesisMenus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 学术期刊 GUI 的服务端菜单（{@link AbstractContainerMenu}，无槽位，物品类 GUI）。
 *
 * <p>数据流：
 * <ul>
 *   <li>物质列表：双方都从 {@link SynthesisSubstances#sorted()} 取（客户端已同步整张表），
 *       顺序按 id 字典序，服务端与客户端一致；</li>
 *   <li>玩家鉴定状态：服务端每 tick 把「已鉴定 / 已工业化」压成位图写进
 *       {@link SimpleContainerData}，由原版 data slot 同步机制自动下发客户端；</li>
 *   <li>「确认鉴定」按钮：客户端发原版
 *       {@code ServerboundContainerButtonClickPacket}（{@code Minecraft#gameMode.handleInventoryButtonClick}），
 *       服务端在 {@link #clickMenuButton} 里**重新校验背包**并消耗两张笔记 ——
 *       客户端只负责显示，不作数。</li>
 * </ul>
 *
 * <p>位图上限 31 种物质（一个 int）。当前 14 种远小于上限；将来超过时改为多 int 或按物质
 * 发增量包即可（见 {@link #MAX_MASKED_SUBSTANCES}）。
 */
public class AcademicJournalMenu extends AbstractContainerMenu {

    /** 数据槽 0：已鉴定位图。 */
    public static final int DATA_IDENTIFIED = 0;
    /** 数据槽 1：已工业化位图。 */
    public static final int DATA_INDUSTRIALIZED = 1;
    public static final int DATA_COUNT = 2;

    /** 一个 int 能容纳的位图数量。 */
    public static final int MAX_MASKED_SUBSTANCES = 31;

    private final Player player;
    private final SimpleContainerData data = new SimpleContainerData(DATA_COUNT);

    /** 服务端打开（由 {@code MenuProvider} 调用）。 */
    public AcademicJournalMenu(int windowId, Inventory inventory) {
        super(SynthesisMenus.ACADEMIC_JOURNAL.get(), windowId);
        this.player = inventory.player;
        this.addDataSlots(this.data);
    }

    /** 客户端构造（{@code IMenuTypeExtension} 的工厂签名，额外数据本菜单不用）。 */
    public AcademicJournalMenu(int windowId, Inventory inventory, @Nullable RegistryFriendlyByteBuf extraData) {
        this(windowId, inventory);
    }

    // ==================== 状态读取 ====================

    /** 当前物质列表（双方顺序一致）。 */
    public List<Substance> substances() {
        return SynthesisSubstances.sorted();
    }

    /** 第 {@code index} 个物质是否已鉴定（客户端读同步数据槽）。 */
    public boolean isIdentified(int index) {
        return hasBit(data.get(DATA_IDENTIFIED), index);
    }

    /** 第 {@code index} 个物质是否已工业化（本批暂无写入方，GUI 已预留显示）。 */
    public boolean isIndustrialized(int index) {
        return hasBit(data.get(DATA_INDUSTRIALIZED), index);
    }

    private static boolean hasBit(int mask, int index) {
        return index >= 0 && index < MAX_MASKED_SUBSTANCES && (mask & (1 << index)) != 0;
    }

    /** 玩家是否有该物质的两种笔记（客户端用来决定按钮是否可点；服务端另有校验）。 */
    public boolean canIdentify(Substance substance, int index) {
        if (substance == null || isIdentified(index)) return false;
        Player localPlayer = player;
        if (localPlayer == null) return false;
        return ResearchNoteItem.hasBothNotes(localPlayer, substance.id());
    }

    // ==================== 状态同步 ====================

    @Override
    public void broadcastChanges() {
        // 只在服务端读玩家真实进度 → 写数据槽，由原版 data slot 机制比较后下发
        if (player != null && !player.level().isClientSide) {
            JournalProgress progress = player.getData(SynthesisAttachments.JOURNAL_PROGRESS);
            List<Substance> list = substances();
            data.set(DATA_IDENTIFIED, maskOf(list, progress.identified()));
            data.set(DATA_INDUSTRIALIZED, maskOf(list, progress.industrialized()));
        }
        super.broadcastChanges();
    }

    private static int maskOf(List<Substance> list, java.util.Set<net.minecraft.resources.ResourceLocation> ids) {
        int mask = 0;
        int limit = Math.min(list.size(), MAX_MASKED_SUBSTANCES);
        for (int i = 0; i < limit; i++) {
            if (ids.contains(list.get(i).id())) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    // ==================== 按钮（确认鉴定） ====================

    @Override
    public boolean clickMenuButton(Player clicker, int buttonId) {
        List<Substance> list = substances();
        if (buttonId < 0 || buttonId >= list.size()) return false;
        if (clicker.level().isClientSide) return false;

        Substance substance = list.get(buttonId);
        JournalProgress progress = clicker.getData(SynthesisAttachments.JOURNAL_PROGRESS);
        if (progress.isIdentified(substance.id())) {
            // 已鉴定（可能是别处同时解锁），不重复消耗
            return true;
        }

        // 服务端权威校验：背包里必须同时有该物质的质谱笔记 + 氢谱笔记
        if (!ResearchNoteItem.consumeIdentificationNotes(clicker, substance.id())) {
            clicker.displayClientMessage(
                    Component.translatable("gui.synthesis.academic_journal.missing_notes"), true);
            return true;
        }

        progress.markIdentified(substance.id());
        clicker.displayClientMessage(
                Component.translatable("gui.synthesis.academic_journal.identified", substance.displayName()), true);

        // 立刻刷新数据槽（下一 tick 的 broadcastChanges 也会再写一次，这里让按钮即时变灰）
        if (player != null) {
            List<Substance> current = substances();
            data.set(DATA_IDENTIFIED, maskOf(current, progress.identified()));
            data.set(DATA_INDUSTRIALIZED, maskOf(current, progress.industrialized()));
        }
        // 笔记是玩家背包里的物品，本菜单没有槽位，主动广播一次玩家背包让客户端立刻看到消耗
        if (clicker instanceof ServerPlayer serverPlayer) {
            serverPlayer.inventoryMenu.broadcastChanges();
        }
        return true;
    }

    // ==================== 其他 ====================

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        // 物品类 GUI：只要玩家还在（不依赖某个方块距离），就把界面留在打开状态
        return true;
    }
}
