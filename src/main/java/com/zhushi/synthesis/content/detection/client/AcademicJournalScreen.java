package com.zhushi.synthesis.content.detection.client;

import com.zhushi.synthesis.SynthesisItems;
import com.zhushi.synthesis.content.detection.AcademicJournalMenu;
import com.zhushi.synthesis.content.detection.ResearchNoteItem;
import com.zhushi.synthesis.content.detection.Substance;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * 学术期刊 GUI（{@link AbstractContainerScreen}，无槽位、纯物品 GUI，不依赖方块纹理）。
 *
 * <p>列表每页 7 行，显示：物质名（当前语言）/ 分子式 / 状态（未鉴定 / 已鉴定 / 已工业化）
 * / 「质谱笔记」「氢谱笔记」两列持有状态（✓ 持有 / ✗ 缺失 / — 已鉴定无需笔记）。
 * 笔记列在客户端扫描玩家背包得出，让玩家一眼看出还差哪张笔记；
 * 未鉴定且玩家身上同时带「质谱笔记 + 氢谱笔记」时右侧「确认鉴定」按钮可点。
 * 点击后发原版容器按钮包，服务端 {@link AcademicJournalMenu#clickMenuButton} 重新校验并消耗笔记。
 *
 * <p>背景用 {@link GuiGraphics#fill} 绘制（不新增 GUI 贴图资源）。
 */
public class AcademicJournalScreen extends AbstractContainerScreen<AcademicJournalMenu> {

    private static final int PANEL_WIDTH = 340;
    private static final int PANEL_HEIGHT = 200;

    private static final int ROWS_PER_PAGE = 7;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_TOP = 32;

    // ---- 列 X（宽度 340：右侧 268..332 留给「确认鉴定」按钮）----
    private static final int COL_NAME_X = 10;
    private static final int COL_FORMULA_X = 96;
    private static final int COL_STATUS_X = 138;
    /** 「质谱笔记」持有状态列。 */
    private static final int COL_MASS_NOTE_X = 206;
    /** 「氢谱笔记」持有状态列。 */
    private static final int COL_NMR_NOTE_X = 236;

    private static final int BUTTON_WIDTH = 64;
    private static final int BUTTON_HEIGHT = 14;

    private static final int COLOR_PANEL = 0xF0181B20;
    private static final int COLOR_BORDER = 0xFF6B7280;
    private static final int COLOR_ROW_ALT = 0x30FFFFFF;
    private static final int COLOR_TEXT = 0xFFE8E8E8;
    private static final int COLOR_TEXT_DIM = 0xFF9AA0A6;
    private static final int COLOR_SEPARATOR = 0x60FFFFFF;
    private static final int COLOR_BUTTON = 0xFF2E7D32;
    private static final int COLOR_BUTTON_HOVER = 0xFF43A047;
    private static final int COLOR_BUTTON_OFF = 0xFF3A3F46;
    private static final int COLOR_NOTE_HAVE = 0xFF66BB6A;
    private static final int COLOR_NOTE_MISSING = 0xFFEF5350;

    /** 笔记持有标记（原版字体自带这些符号，无需额外贴图）。 */
    private static final String MARK_HAVE = "✓";
    private static final String MARK_MISSING = "✗";
    private static final String MARK_NOT_NEEDED = "—";

    private int page;

    public AcademicJournalScreen(AcademicJournalMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = PANEL_WIDTH;
        this.imageHeight = PANEL_HEIGHT;
        this.titleLabelX = 8;
        this.titleLabelY = 7;
    }

    // ==================== 布局 ====================

    private List<Substance> substances() {
        return menu.substances();
    }

    private int totalPages() {
        int count = substances().size();
        return Math.max(1, (count + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
    }

    private int buttonX() {
        return imageWidth - BUTTON_WIDTH - 8;
    }

    private int rowY(int row) {
        return ROW_TOP + row * ROW_HEIGHT;
    }

    @Override
    protected void init() {
        super.init();
        page = Math.max(0, Math.min(page, totalPages() - 1));
    }

    // ==================== 绘制：面板 / 行 / 按钮底 ====================

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;

        guiGraphics.fill(x, y, x + imageWidth, y + imageHeight, COLOR_PANEL);
        guiGraphics.fill(x, y, x + imageWidth, y + 1, COLOR_BORDER);
        guiGraphics.fill(x, y + imageHeight - 1, x + imageWidth, y + imageHeight, COLOR_BORDER);
        guiGraphics.fill(x, y, x + 1, y + imageHeight, COLOR_BORDER);
        guiGraphics.fill(x + imageWidth - 1, y, x + imageWidth, y + imageHeight, COLOR_BORDER);

        // 标题分隔线 / 表头分隔线
        guiGraphics.fill(x + 8, y + 18, x + imageWidth - 8, y + 19, COLOR_SEPARATOR);
        guiGraphics.fill(x + 8, y + 28, x + imageWidth - 8, y + 29, COLOR_SEPARATOR);
        // 页脚分隔线
        guiGraphics.fill(x + 8, y + imageHeight - 24, x + imageWidth - 8, y + imageHeight - 23, COLOR_SEPARATOR);

        List<Substance> list = substances();
        int start = page * ROWS_PER_PAGE;
        for (int row = 0; row < ROWS_PER_PAGE; row++) {
            int index = start + row;
            if (index >= list.size()) break;
            int rowY = y + rowY(row);
            if (row % 2 == 1) {
                guiGraphics.fill(x + 6, rowY, x + imageWidth - 6, rowY + ROW_HEIGHT - 2, COLOR_ROW_ALT);
            }
            drawRowButton(guiGraphics, x, rowY, index, list.get(index), mouseX, mouseY);
        }
    }

    private void drawRowButton(GuiGraphics guiGraphics, int panelX, int rowY, int index,
                               Substance substance, int mouseX, int mouseY) {
        // 已鉴定 / 已工业化：不再显示按钮（状态列已表达）
        if (menu.isIdentified(index) || menu.isIndustrialized(index)) return;

        int bx = panelX + buttonX();
        int by = rowY + 3;
        boolean hovering = mouseX >= bx && mouseX < bx + BUTTON_WIDTH
                && mouseY >= by && mouseY < by + BUTTON_HEIGHT;
        boolean usable = menu.canIdentify(substance, index);
        int color = !usable ? COLOR_BUTTON_OFF : (hovering ? COLOR_BUTTON_HOVER : COLOR_BUTTON);
        guiGraphics.fill(bx, by, bx + BUTTON_WIDTH, by + BUTTON_HEIGHT, color);
        guiGraphics.fill(bx, by, bx + BUTTON_WIDTH, by + 1, 0x40FFFFFF);
    }

    // ==================== 绘制：文字 ====================

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        guiGraphics.drawString(this.font, this.title, (imageWidth - this.font.width(this.title)) / 2, 7,
                0xFFFFFFFF, false);

        // 表头
        guiGraphics.drawString(this.font, Component.translatable("gui.synthesis.academic_journal.header.name"),
                COL_NAME_X, 21, COLOR_TEXT_DIM, false);
        guiGraphics.drawString(this.font, Component.translatable("gui.synthesis.academic_journal.header.formula"),
                COL_FORMULA_X, 21, COLOR_TEXT_DIM, false);
        guiGraphics.drawString(this.font, Component.translatable("gui.synthesis.academic_journal.header.status"),
                COL_STATUS_X, 21, COLOR_TEXT_DIM, false);
        guiGraphics.drawString(this.font, Component.translatable("gui.synthesis.academic_journal.header.mass_note"),
                COL_MASS_NOTE_X, 21, COLOR_TEXT_DIM, false);
        guiGraphics.drawString(this.font, Component.translatable("gui.synthesis.academic_journal.header.nmr_note"),
                COL_NMR_NOTE_X, 21, COLOR_TEXT_DIM, false);
        guiGraphics.drawString(this.font, Component.translatable("gui.synthesis.academic_journal.header.action"),
                buttonX() + 4, 21, COLOR_TEXT_DIM, false);

        List<Substance> list = substances();
        if (list.isEmpty()) {
            guiGraphics.drawString(this.font,
                    Component.translatable("gui.synthesis.academic_journal.empty"),
                    (imageWidth - this.font.width(
                            Component.translatable("gui.synthesis.academic_journal.empty"))) / 2,
                    ROW_TOP + 20, COLOR_TEXT_DIM, false);
        } else {
            int start = page * ROWS_PER_PAGE;
            for (int row = 0; row < ROWS_PER_PAGE; row++) {
                int index = start + row;
                if (index >= list.size()) break;
                drawRowText(guiGraphics, list.get(index), index, row);
            }
        }

        drawFooter(guiGraphics);
    }

    private void drawRowText(GuiGraphics guiGraphics, Substance substance, int index, int row) {
        int y = rowY(row) + 6;

        // 物质名走翻译键（按当前语言显示）/ 分子式与语言无关
        guiGraphics.drawString(this.font, substance.displayName(), COL_NAME_X, y, COLOR_TEXT, false);
        guiGraphics.drawString(this.font, Component.literal(substance.formula()), COL_FORMULA_X, y, COLOR_TEXT_DIM, false);

        // 状态
        if (menu.isIndustrialized(index)) {
            guiGraphics.drawString(this.font,
                    Component.translatable("gui.synthesis.academic_journal.status.industrialized"),
                    COL_STATUS_X, y, 0xFFFFC107, false);
        } else if (menu.isIdentified(index)) {
            guiGraphics.drawString(this.font,
                    Component.translatable("gui.synthesis.academic_journal.status.identified"),
                    COL_STATUS_X, y, 0xFF66BB6A, false);
        } else {
            guiGraphics.drawString(this.font,
                    Component.translatable("gui.synthesis.academic_journal.status.unknown"),
                    COL_STATUS_X, y, COLOR_TEXT_DIM, false);
        }

        // 笔记持有状态：客户端扫玩家背包（已鉴定的物质不再需要笔记，显示 —）
        drawNoteColumns(guiGraphics, substance, index, y);

        // 按钮文字
        if (!menu.isIdentified(index) && !menu.isIndustrialized(index)) {
            boolean usable = menu.canIdentify(substance, index);
            Component label = Component.translatable(usable
                    ? "gui.synthesis.academic_journal.confirm"
                    : "gui.synthesis.academic_journal.need_notes");
            int color = usable ? 0xFFFFFFFF : 0xFF9AA0A6;
            int textX = buttonX() + (BUTTON_WIDTH - this.font.width(label)) / 2;
            guiGraphics.drawString(this.font, label, textX, y, color, false);
        }
    }

    /** 画「质谱笔记 / 氢谱笔记」两列的 ✓ / ✗ / —。 */
    private void drawNoteColumns(GuiGraphics guiGraphics, Substance substance, int index, int y) {
        if (menu.isIdentified(index) || menu.isIndustrialized(index)) {
            guiGraphics.drawString(this.font, Component.literal(MARK_NOT_NEEDED),
                    COL_MASS_NOTE_X, y, COLOR_TEXT_DIM, false);
            guiGraphics.drawString(this.font, Component.literal(MARK_NOT_NEEDED),
                    COL_NMR_NOTE_X, y, COLOR_TEXT_DIM, false);
            return;
        }

        Player player = this.minecraft != null ? this.minecraft.player : null;
        boolean hasMassNote = player != null && ResearchNoteItem.hasNote(
                player, SynthesisItems.MASS_SPEC_NOTE.get(), substance.id());
        boolean hasNmrNote = player != null && ResearchNoteItem.hasNote(
                player, SynthesisItems.NMR_NOTE.get(), substance.id());

        guiGraphics.drawString(this.font, Component.literal(hasMassNote ? MARK_HAVE : MARK_MISSING),
                COL_MASS_NOTE_X, y, hasMassNote ? COLOR_NOTE_HAVE : COLOR_NOTE_MISSING, false);
        guiGraphics.drawString(this.font, Component.literal(hasNmrNote ? MARK_HAVE : MARK_MISSING),
                COL_NMR_NOTE_X, y, hasNmrNote ? COLOR_NOTE_HAVE : COLOR_NOTE_MISSING, false);
    }

    private void drawFooter(GuiGraphics guiGraphics) {
        int arrowY = imageHeight - 16;
        boolean hasPrev = page > 0;
        boolean hasNext = page < totalPages() - 1;

        guiGraphics.drawString(this.font, Component.literal("◀"), 10, arrowY,
                hasPrev ? COLOR_TEXT : 0xFF55595F, false);
        guiGraphics.drawString(this.font, Component.literal("▶"), imageWidth - 18, arrowY,
                hasNext ? COLOR_TEXT : 0xFF55595F, false);

        Component pageText = Component.translatable("gui.synthesis.academic_journal.page",
                page + 1, totalPages());
        guiGraphics.drawString(this.font, pageText,
                (imageWidth - this.font.width(pageText)) / 2, arrowY, COLOR_TEXT_DIM, false);
    }

    // ==================== 交互 ====================

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            double localX = mouseX - leftPos;
            double localY = mouseY - topPos;

            // 翻页箭头
            if (inRect(localX, localY, 8, imageHeight - 18, 24, imageHeight - 4)) {
                if (page > 0) page--;
                return true;
            }
            if (inRect(localX, localY, imageWidth - 24, imageHeight - 18, imageWidth - 8, imageHeight - 4)) {
                if (page < totalPages() - 1) page++;
                return true;
            }

            // 「确认鉴定」按钮
            List<Substance> list = substances();
            int start = page * ROWS_PER_PAGE;
            for (int row = 0; row < ROWS_PER_PAGE; row++) {
                int index = start + row;
                if (index >= list.size()) break;
                int bx = buttonX();
                int by = rowY(row) + 3;
                if (!inRect(localX, localY, bx, by, bx + BUTTON_WIDTH, by + BUTTON_HEIGHT)) continue;
                if (menu.isIdentified(index) || menu.isIndustrialized(index)) return true;
                if (menu.canIdentify(list.get(index), index) && this.minecraft != null
                        && this.minecraft.gameMode != null) {
                    // 原版容器按钮包 → 服务端 AcademicJournalMenu#clickMenuButton 权威校验
                    this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, index);
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private static boolean inRect(double x, double y, int x1, int y1, int x2, int y2) {
        return x >= x1 && x < x2 && y >= y1 && y < y2;
    }
}
