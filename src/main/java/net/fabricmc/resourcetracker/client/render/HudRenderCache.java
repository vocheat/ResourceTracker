package net.fabricmc.resourcetracker.client.render;

import net.fabricmc.resourcetracker.client.gui.GatheringUi;
import net.fabricmc.resourcetracker.client.gui.UiTheme;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.crafting.CraftingRuntime;
import net.fabricmc.resourcetracker.model.CountFormatter;
import net.fabricmc.resourcetracker.model.HudLayout;
import net.fabricmc.resourcetracker.model.HudPlacement;
import net.fabricmc.resourcetracker.model.HudSelection;
import net.fabricmc.resourcetracker.util.PngIcons;
import net.fabricmc.resourcetracker.util.RenderUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static net.fabricmc.resourcetracker.model.HudLayout.BOTTOM_PADDING;
import static net.fabricmc.resourcetracker.model.HudLayout.COLUMN_GAP;
import static net.fabricmc.resourcetracker.model.HudLayout.ICON_SIZE;
import static net.fabricmc.resourcetracker.model.HudLayout.PADDING;
import static net.fabricmc.resourcetracker.model.HudLayout.ROW_TOP;

/** Shared card geometry for the game HUD, editor preview and positioning screen. */
public final class HudRenderCache {
    private static final int MAX_NAME_WIDTH = 180;
    private static final int MAX_GROUP_WIDTH = 120;
    private static final int COUNT_GAP = 6;
    private static final int PROGRESS_WIDTH = 30;
    private static final Map<TrackerConfig.TrackingList, Entry> CACHE = new IdentityHashMap<>();
    private HudRenderCache() {}

    public static Resolved resolve(TrackerConfig.TrackingList list, Font font, int width, int height) {
        return resolve(list, font, width, height, list.x, list.y);
    }

    /** Resolve a requested origin without changing the list's saved coordinates. */
    public static Resolved resolve(TrackerConfig.TrackingList list, Font font, int width, int height,
                                   double desiredX, double desiredY) {
        Appearance appearance = Appearance.of(list);
        Entry entry = CACHE.get(list);
        if (entry == null || entry.font != font || !entry.appearance.equals(appearance)) {
            entry = new Entry(font, appearance, measure(list, font));
            CACHE.put(list, entry);
        }

        int columns = TrackerConfig.clampColumns(list.columns);
        float scale = TrackerConfig.clampScale(list.scale);
        if (columns == 0) scale = TrackerConfig.clampScale(scale * HudLayout.autoScale(height));
        Request request = new Request(width, height, desiredX, desiredY, columns, scale);
        if (request.equals(entry.request)) return entry.resolved;

        HudLayout.Resolved fitted = entry.content.layout.resolve(request.columns, request.x, request.y,
                request.scale, request.width, request.height);
        HudRenderModel model = entry.resolved == null ? null : entry.resolved.model;
        if (model == null || model.columns != fitted.grid().columns()) {
            model = build(list, entry.content, fitted.grid(), font.lineHeight);
        }
        entry.request = request;
        entry.resolved = new Resolved(model, fitted.placement());
        return entry.resolved;
    }

    public static void clear() { CACHE.clear(); }

    public record Resolved(HudRenderModel model, HudPlacement placement) { }

    /** Measure text and snapshot the tick-cached progress once per content change. */
    private static Content measure(TrackerConfig.TrackingList list, Font font) {
        // The materials heading already says "To gather" for all visible rows.
        String needPrefix = list.hudRaw ? "" : Component.translatable("gui.resourcetracker.overlay.need").getString();
        String collected = Component.translatable("gui.resourcetracker.collected").getString();
        CountFormatter.Unit unit = CountFormatter.Unit.valueOf(list.countUnit.name());
        CountFormatter.Labels labels = countLabels();
        String title = list.name == null ? "" : list.name;
        int rowHeight = Math.max(list.showIcons ? ICON_SIZE : 0, font.lineHeight + 3);
        int iconOffset = list.showIcons ? ICON_SIZE + 2 : 0;
        String separator = unit == CountFormatter.Unit.ITEMS ? "/" : " / ";
        List<TrackerConfig.TrackedItem> items = new ArrayList<>();
        List<TrackerConfig.TrackedItem> displayItems = list.displayItems();
        if (displayItems != null) {
            for (TrackerConfig.TrackedItem item : displayItems) {
                if (item != null && item.isValid() && (!list.hudRaw || !item.isCompleted())) items.add(item);
            }
        }
        HudSelection.Selection<TrackerConfig.TrackedItem> selection = HudSelection.select(items,
                list.hideCompleted, list.sortRemaining, list.maxVisibleRows);
        int contentWidth = 0;
        List<ItemContent> rows = new ArrayList<>(selection.rows().size());
        for (TrackerConfig.TrackedItem item : selection.rows()) {
            ItemStack stack = item.getStack();
            boolean done = item.isCompleted();
            boolean manual = item.isManuallyCollected();
            String name = hudName(font, item);
            String count;
            if (manual) {
                count = collected;
            } else if ((list.hudRaw || list.showRemaining) && !done) {
                count = needPrefix + formatCount(stack, unit, labels, item.remaining());
            } else {
                count = formatCount(stack, unit, labels, item.cachedCount) + separator
                        + formatCount(stack, unit, labels, item.targetCount);
            }
            int countWidth = font.width(count) + (done ? PngIcons.SMALL_CHECK_ADVANCE : 0);
            int nameWidth = font.width(name);
            int entryWidth = iconOffset + nameWidth + Math.max(countWidth + COUNT_GAP, PROGRESS_WIDTH + 2);
            contentWidth = Math.max(contentWidth, entryWidth);
            double progress = manual ? 1
                    : Math.max(0, Math.min(1, (double) item.cachedCount / Math.max(1, item.targetCount)));
            rows.add(new ItemContent(list.showIcons ? stack : null, name, count, countWidth, done, progress));
        }
        String summary = list.hudRaw ? GatheringUi.summary(list).getString()
                : selection.total() == 0 ? "" : selection.completed() + "/" + selection.total();
        if (selection.hiddenByLimit() > 0) summary += " · "
                + Component.translatable("gui.resourcetracker.hud.more", selection.hiddenByLimit()).getString();
        int summaryWidth = font.width(summary);
        int headerWidth = font.width(Component.literal(title).withStyle(ChatFormatting.BOLD))
                + (summary.isEmpty() ? 0 : summaryWidth + 10) + PADDING * 2;
        int summaryColor = selection.completed() == selection.total() && selection.total() > 0
                ? UiTheme.ACCENT : UiTheme.MUTED;
        HudLayout layout = new HudLayout(rows.size(), contentWidth + PADDING * 2, headerWidth, rowHeight);
        return new Content(layout, title, iconOffset, rows, summary, summaryWidth, withAlpha(summaryColor, list.nameColor >>> 24));
    }

    private static String hudName(Font font, TrackerConfig.TrackedItem item) {
        String name = item.getDisplayName();
        if (item instanceof CraftingRuntime.MaterialGroup && font.width(name) > MAX_GROUP_WIDTH) {
            // Keep the first complete example and mark alternatives. The editor retains the full name.
            int split = name.indexOf(" / ");
            if (split > 0) name = name.substring(0, split) + " / …";
        }
        return RenderUtils.shortenText(font, name, MAX_NAME_WIDTH);
    }

    private static HudRenderModel build(TrackerConfig.TrackingList list, Content content, HudLayout.Grid grid,
                                        int lineHeight) {
        int columns = grid.columns(), itemsPerColumn = grid.itemsPerColumn(), columnWidth = grid.columnWidth();
        int rowHeight = content.layout.rowHeight();
        int left = -PADDING, top = -PADDING, right = grid.right(), bottom = grid.bottom();
        List<HudRenderModel.Fill> fills = new ArrayList<>();
        List<HudRenderModel.Row> rows = new ArrayList<>(content.rows.size());
        // Each background region is painted once so semi-transparent colors keep their alpha.
        fills.add(new HudRenderModel.Fill(left, top, right, ROW_TOP,
                blend(list.backgroundColor, list.nameColor, 0.18f)));
        for (int column = 0; column < columns; column++) {
            int x = column * (columnWidth + COLUMN_GAP) - PADDING;
            for (int row = 0; row < itemsPerColumn; row++) {
                int y = ROW_TOP + row * rowHeight;
                boolean populated = column * itemsPerColumn + row < content.rows.size();
                int color = populated && (row & 1) == 0
                        ? blend(list.backgroundColor, UiTheme.PANEL, 0.25f) : list.backgroundColor;
                fills.add(new HudRenderModel.Fill(x, y, x + columnWidth, y + rowHeight, color));
            }
            if (column < columns - 1) fills.add(new HudRenderModel.Fill(x + columnWidth, ROW_TOP,
                    x + columnWidth + COLUMN_GAP, bottom - BOTTOM_PADDING, list.backgroundColor));
        }
        int columnsRight = columns * columnWidth + COLUMN_GAP * (columns - 1) - PADDING;
        if (columnsRight < right) fills.add(new HudRenderModel.Fill(columnsRight, ROW_TOP,
                right, bottom - BOTTOM_PADDING, list.backgroundColor));
        fills.add(new HudRenderModel.Fill(left, bottom - BOTTOM_PADDING, right, bottom, list.backgroundColor));
        int borderColor = withAlpha(UiTheme.BORDER, list.backgroundColor >>> 24);
        border(fills, left, top, right, bottom, borderColor);
        fills.add(new HudRenderModel.Fill(left + 1, ROW_TOP - 2, right - 1, ROW_TOP - 1,
                withAlpha(list.nameColor, list.backgroundColor >>> 24)));
        for (int i = 0; i < content.rows.size(); i++) {
            ItemContent rowContent = content.rows.get(i);
            int column = i / itemsPerColumn, row = i % itemsPerColumn;
            int x = column * (columnWidth + COLUMN_GAP), y = ROW_TOP + row * rowHeight;
            int rowRight = x + columnWidth - PADDING * 2;
            int textY = y + (rowHeight - lineHeight + 1) / 2;
            int progressY = textY + lineHeight;
            int progressX = rowRight - PROGRESS_WIDTH;
            fills.add(new HudRenderModel.Fill(progressX, progressY, rowRight, progressY + 1,
                    withAlpha(UiTheme.BORDER, list.backgroundColor >>> 24)));
            int filledWidth = rowContent.done ? PROGRESS_WIDTH : rowContent.progress <= 0 ? 0
                    : Math.clamp(Math.round(PROGRESS_WIDTH * rowContent.progress), 1, PROGRESS_WIDTH - 1);
            if (filledWidth > 0) fills.add(new HudRenderModel.Fill(progressX, progressY, progressX + filledWidth, progressY + 1,
                    withAlpha(UiTheme.ACCENT, list.textColor >>> 24)));
            int countColor = rowContent.done ? withAlpha(UiTheme.ACCENT, list.textColor >>> 24)
                    : blend(list.textColor, UiTheme.MUTED, 0.45f);
            rows.add(new HudRenderModel.Row(rowContent.stack, x, y + (rowHeight - ICON_SIZE) / 2,
                    rowContent.name, x + content.iconOffset, textY, list.textColor, rowContent.count,
                    rowRight - rowContent.countWidth, textY, countColor, rowContent.done));
        }
        return new HudRenderModel(content.title, list.nameColor, list.backgroundColor, grid, list.showIcons,
                rows, fills, content.summary, right - PADDING - content.summaryWidth, content.summaryColor);
    }

    public static String formatCount(TrackerConfig.TrackingList list, TrackerConfig.TrackedItem item, long count) {
        return formatCount(item.getStack(), CountFormatter.Unit.valueOf(list.countUnit.name()), countLabels(), count);
    }

    private static CountFormatter.Labels countLabels() {
        return new CountFormatter.Labels(Component.translatable("gui.resourcetracker.unit.items").getString(),
                Component.translatable("gui.resourcetracker.unit.stacks").getString(),
                Component.translatable("gui.resourcetracker.unit.shulkers").getString());
    }

    private static String formatCount(ItemStack stack, CountFormatter.Unit unit, CountFormatter.Labels labels, long count) {
        return CountFormatter.format(count, stack.getMaxStackSize(), stack.getItem().canFitInsideContainerItems(), unit, labels);
    }
    private static void border(List<HudRenderModel.Fill> fills, int x, int y, int right, int bottom, int color) {
        fills.add(new HudRenderModel.Fill(x, y, right, y + 1, color));
        fills.add(new HudRenderModel.Fill(x, bottom - 1, right, bottom, color));
        fills.add(new HudRenderModel.Fill(x, y + 1, x + 1, bottom - 1, color));
        fills.add(new HudRenderModel.Fill(right - 1, y + 1, right, bottom - 1, color));
    }
    private static int withAlpha(int color, int alpha) { return (alpha << 24) | (color & 0xFFFFFF); }
    /** Keep the configured alpha, including a fully transparent background. */
    private static int blend(int base, int tint, float amount) {
        int red = Math.round(((base >> 16) & 255) * (1 - amount) + ((tint >> 16) & 255) * amount);
        int green = Math.round(((base >> 8) & 255) * (1 - amount) + ((tint >> 8) & 255) * amount);
        int blue = Math.round((base & 255) * (1 - amount) + (tint & 255) * amount);
        return (base & 0xFF000000) | (red << 16) | (green << 8) | blue;
    }
    private record Appearance(String name, boolean showIcons, boolean showRemaining, int textColor, int nameColor,
                              int backgroundColor, boolean hudRaw, boolean rawPlanValid,
                              TrackerConfig.CountUnit countUnit, boolean hideCompleted,
                              boolean sortRemaining, int maxVisibleRows) {
        private static Appearance of(TrackerConfig.TrackingList list) {
            return new Appearance(list.name, list.showIcons, list.showRemaining, list.textColor, list.nameColor,
                    list.backgroundColor, list.hudRaw, list.rawPlanValid, list.countUnit,
                    list.hideCompleted, list.sortRemaining, list.maxVisibleRows);
        }
    }

    private static final class Entry {
        private final Font font;
        private final Appearance appearance;
        private final Content content;
        private Request request;
        private Resolved resolved;

        private Entry(Font font, Appearance appearance, Content content) {
            this.font = font;
            this.appearance = appearance;
            this.content = content;
        }
    }

    private record Request(int width, int height, double x, double y, int columns, float scale) { }
    private record Content(HudLayout layout, String title, int iconOffset, List<ItemContent> rows,
                           String summary, int summaryWidth, int summaryColor) { }
    private record ItemContent(ItemStack stack, String name, String count, int countWidth, boolean done, double progress) { }
}
