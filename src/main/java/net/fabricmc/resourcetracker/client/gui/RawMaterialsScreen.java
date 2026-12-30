package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.client.ResourceTrackerClient;
import net.fabricmc.resourcetracker.client.render.HudRenderCache;
import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.config.TrackerHistory;
import net.fabricmc.resourcetracker.util.PngIcons;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** Manage collected and pinned marks on all materials in the current plan. */
public final class RawMaterialsScreen extends PagedDataScreen {
    private final TrackerConfig.TrackingList list;
    private final ResourceViewState view = new ResourceViewState();
    private EditBox searchField;
    private List<TrackerConfig.TrackedItem> displayedItems;

    RawMaterialsScreen(Screen parent, TrackerConfig.TrackingList list) {
        super(parent, Component.translatable("gui.resourcetracker.raw.marks"));
        this.list = list;
    }

    @Override protected TrackerConfig.TrackingList undoList() { return list; }

    @Override protected void init() {
        boolean searching = searchField != null && searchField.isFocused();
        int cursor = searchField == null ? view.query.length() : searchField.getCursorPosition();
        layout(60);
        showPanel();
        searchField = new EditBox(font, left, 32, contentWidth, 20, Component.translatable("gui.resourcetracker.raw.search"));
        searchField.setHint(Component.translatable("gui.resourcetracker.raw.search"));
        searchField.setMaxLength(120);
        searchField.setValue(view.query);
        searchField.setCursorPosition(Math.min(cursor, view.query.length()));
        searchField.setResponder(value -> {
            view.query = value; page = 0;
            if (minecraft != null) minecraft.execute(() -> { init(); setFocused(searchField); });
        });
        addRenderableWidget(searchField);
        if (searching) setFocused(searchField);
        displayedItems = list.getRawItems();
        String filter = view.query.toLowerCase(Locale.ROOT).trim();
        List<TrackerConfig.TrackedItem> items = displayedItems.stream()
                .filter(item -> GatheringUi.matches(item, filter)).toList();
        boolean wide = width >= 620 && height >= 300;
        int tableWidth = wide ? contentWidth - 220 : contentWidth;
        pagination(items.size());
        for (int i = page * pageSize; i < Math.min(items.size(), (page + 1) * pageSize); i++) {
            TrackerConfig.TrackedItem item = items.get(i);
            int y = rowTop + (i % pageSize) * 24;
            String status = Component.translatable("gui.resourcetracker.raw.accounted",
                    format(item, Math.min(item.cachedCount, item.targetCount)), format(item, item.targetCount)).getString();
            String marks = Component.translatable("gui.resourcetracker.raw.manual", state(item.isManuallyCollected())).getString() + ", "
                    + Component.translatable("gui.resourcetracker.raw.pinned", state(item.pinned)).getString();
            String full = item.getDisplayName() + " — " + GatheringUi.quantityDetails(item).getString() + ", " + marks;
            String indicators = (item.itemId.equals(view.selectedItemId) ? "▶ " : "")
                    + (item.pinned ? "★ " : "");
            var help = Component.literal(item.getDisplayName()).append("\n").append(GatheringUi.details(list, item))
                    .append("\n").append(marks);
            TrackerButton.Builder row = TrackerButton.builder(Component.empty(), b -> {
                view.selectedItemId = item.itemId;
                if (wide) init(); else open(new DetailScreen(this, list, item));
            }).bounds(left, y, tableWidth, 20)
                    .leadingIcon(item.isManuallyCollected() ? PngIcons.Icon.CHECK_SMALL : null)
                    .createNarration(s -> Component.literal(full))
                    .tooltip(Tooltip.create(help));
            if (item.itemId.equals(view.selectedItemId)) row.primary();
            addRenderableWidget(row.build());
            int countWidth = Math.min(tableWidth / 2, font.width(status) + 8);
            int checkWidth = item.isManuallyCollected() ? PngIcons.SMALL_CHECK_ADVANCE : 0;
            label(Component.literal(indicators + item.getDisplayName()), left + 4 + checkWidth, y + 5,
                    tableWidth - countWidth - 8 - checkWidth);
            label(Component.literal(status), left + tableWidth - countWidth, y + 5, countWidth - 4);
        }
        if (items.isEmpty()) label(Component.translatable("gui.resourcetracker.raw.empty"), left, rowTop + 5, tableWidth);
        if (wide) {
            TrackerConfig.TrackedItem selected = selectedItem(list, view.selectedItemId);
            int detailX = left + tableWidth + 8;
            if (selected == null) wrappedLabel(Component.translatable("gui.resourcetracker.raw.select"), detailX, rowTop + 4, 212, UiTheme.MUTED);
            else selectedControls(selected, detailX, rowTop, 212);
        }
        int half = (contentWidth - 6) / 2;
        button(Component.translatable("gui.resourcetracker.undo"), left, height - 26, half,
                b -> { if (TrackerHistory.undo(list)) init(); }).active = TrackerHistory.canUndo(list);
        button(Component.translatable("gui.back"), left + half + 6, height - 26, half, b -> onClose());
    }

    private void selectedControls(TrackerConfig.TrackedItem item, int x, int y, int w) {
        label(Component.literal(item.getDisplayName()), x, y, w);
        label(GatheringUi.accounted(item), x, y + 14, w);
        label(Component.translatable("gui.resourcetracker.raw.deficit", GatheringUi.deficit(item)), x, y + 27, w);
        ((TrackerButton) button(Component.translatable("gui.resourcetracker.raw.manual", state(item.isManuallyCollected())), x, y + 40, w,
                b -> { TrackerHistory.record(list); item.toggleCollected(); changed(); init(); }))
                .setLeadingIcon(item.isManuallyCollected() ? PngIcons.Icon.CHECK : null)
                .setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.raw.manual_hint")));
        button(Component.translatable("gui.resourcetracker.raw.pinned", state(item.pinned)), x, y + 64, w,
                b -> { TrackerHistory.record(list); item.pinned = !item.pinned; changed(); init(); });
        button(Component.translatable("gui.resourcetracker.raw.recipe_details"), x, y + 88, w,
                b -> GatheringUi.choices(this, list, item));
    }
    private void open(Screen screen) { if (minecraft != null) VersionCompat.setScreen(minecraft, screen); }
    static Component state(boolean enabled) { return Component.translatable(enabled ? "gui.resourcetracker.raw.on" : "gui.resourcetracker.raw.off"); }
    static void changed() { ResourceTrackerClient.invalidateTargetItemCache(); }
    private static TrackerConfig.TrackedItem selectedItem(TrackerConfig.TrackingList list, String id) {
        return list.getRawItems().stream().filter(item -> item.itemId.equals(id)).findFirst().orElse(null);
    }
    private String format(TrackerConfig.TrackedItem item, int count) {
        return item.isValid() ? HudRenderCache.formatCount(list, item, count) : Integer.toString(count);
    }
    @Override public void tick() { super.tick(); if (displayedItems != list.getRawItems()) init(); }

    private static final class DetailScreen extends PagedDataScreen {
        private final TrackerConfig.TrackingList list;
        private final String id;
        private List<TrackerConfig.TrackedItem> displayed;
        private DetailScreen(RawMaterialsScreen parent, TrackerConfig.TrackingList list, TrackerConfig.TrackedItem item) {
            super(parent, Component.literal(item.getDisplayName()));
            this.list = list;
            this.id = item.itemId;
        }
        @Override protected TrackerConfig.TrackingList undoList() { return list; }
        @Override protected void init() {
            layout(38);
            displayed = list.getRawItems();
            TrackerConfig.TrackedItem item = selectedItem(list, id);
            if (item == null) label(Component.translatable("gui.resourcetracker.raw.absent"), left, 40, contentWidth);
            else {
                label(GatheringUi.quantityDetails(item), left, 38, contentWidth);
                ((TrackerButton) button(Component.translatable("gui.resourcetracker.raw.manual", state(item.isManuallyCollected())), left, 62, contentWidth,
                        b -> { TrackerHistory.record(list); item.toggleCollected(); changed(); init(); }))
                        .setLeadingIcon(item.isManuallyCollected() ? PngIcons.Icon.CHECK : null)
                        .setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.raw.manual_hint")));
                button(Component.translatable("gui.resourcetracker.raw.pinned", state(item.pinned)), left, 86, contentWidth,
                        b -> { TrackerHistory.record(list); item.pinned = !item.pinned; changed(); init(); });
                button(Component.translatable("gui.resourcetracker.raw.recipe_details"), left, 110, contentWidth,
                        b -> GatheringUi.choices(this, list, item));
            }
            int half = (contentWidth - 6) / 2;
            button(Component.translatable("gui.resourcetracker.undo"), left, height - 26, half,
                    b -> { if (TrackerHistory.undo(list)) init(); }).active = TrackerHistory.canUndo(list);
            button(Component.translatable("gui.back"), left + half + 6, height - 26, half, b -> onClose());
        }
        @Override public void tick() { super.tick(); if (displayed != list.getRawItems()) init(); }
    }
}
