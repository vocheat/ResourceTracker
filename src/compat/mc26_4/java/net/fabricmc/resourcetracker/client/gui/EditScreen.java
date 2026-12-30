/*
 * MIT License
 *
 * Copyright (c) 2026 vocheat
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.config.TrackerHistory;
import net.fabricmc.resourcetracker.client.render.HudRenderCache;
import net.fabricmc.resourcetracker.client.render.HudRenderModel;
import net.fabricmc.resourcetracker.client.render.HudRenderer;
import net.fabricmc.resourcetracker.util.RenderUtils;
import net.fabricmc.resourcetracker.util.PngIcons;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

/** A list editor session with target, gathering and HUD views. */
public class EditScreen extends EditorInputScreen {
    private final Screen parent;
    private final TrackerConfig.TrackingList list;
    private final ResourceViewState resources = new ResourceViewState();
    private final ResourceViewState materials = new ResourceViewState();
    private final ResourceViewState catalogState = new ResourceViewState();
    private final List<Item> catalogItems = new ArrayList<>();
    private final Map<Item, String> catalogNames = new HashMap<>();
    private final Map<Item, String> catalogSearch = new HashMap<>();
    private final Map<Item, net.minecraft.world.item.ItemStack> catalogStacks = new HashMap<>();
    private final Map<String, AbstractWidget> controls = new LinkedHashMap<>();
    private final Map<AbstractWidget, Integer> scrollWidgets = new IdentityHashMap<>();
    private final Map<EditBox, Component> invalidFields = new IdentityHashMap<>();
    private final Map<String, String> invalidDrafts = new HashMap<>();
    private final Map<String, Integer> scrollPositions = new HashMap<>();
    private String activeScrollContext;
    private boolean discardInvalidDrafts;
    private final List<LabelData> labels = new ArrayList<>();
    private final List<LabelData> scrollingLabels = new ArrayList<>();
    private final List<RowData> rows = new ArrayList<>();
    private final List<Button> rowButtons = new ArrayList<>();
    private final Map<Button, RowStatus> rowStatuses = new IdentityHashMap<>();
    private List<String> tableIds = List.of();
    private record LabelData(Component text, int x, int y, int color) {}
    private record RowData(TrackerConfig.TrackedItem tracked, Item catalogItem, int y, String missing,
                           Component catalogAction, boolean catalogExisting, int amountWidth) {}
    private record RowStatus(String name, int target, int stock, boolean collected, boolean pinned) {}
    private String tab = "resources", hudGroup = "content", focusKey, lastFocusKey;
    private String countDraft, catalogSelectionQuery, catalogAmountDraft;
    private Item catalogAmountItem;
    private final Set<Integer> heldEditorKeys = new HashSet<>();
    private boolean catalog, detail, fullPreview, advancedPosition;
    private boolean wide;
    private int left, contentWidth, contentTop, footerY, tableX, tableWidth, rowTop, pageSize;
    private int stockX, statusX;
    private boolean compactStatuses;
    private int styleX, styleTop, styleWidth, styleHeight, styleScroll, styleContentHeight;
    private int previewX, previewY, previewWidth, previewHeight, previewZoom = 2;
    private EditBox countField;
    private EditBox amountField;
    private Button undoButton;
    private LabelData stockLabel;
    private int displayedStockCount;
    private List<TrackerConfig.TrackedItem> displayedMaterials = List.of();

    public EditScreen(Screen parent, TrackerConfig.TrackingList list) {
        super(Component.translatable("gui.resourcetracker.edit.title"));
        this.parent = parent;
        this.list = list;
    }

    private Component text(String key, Object... args) {
        return Component.translatable("gui.resourcetracker.compact." + key, args);
    }

    private Component rawText(String key, Object... args) {
        return Component.translatable("gui.resourcetracker.raw." + key, args);
    }

    private boolean showingMaterials() {
        return list.hudRaw && tab.equals("resources") && !catalog;
    }

    private ResourceViewState rowView() {
        if (catalog) return catalogState;
        return showingMaterials() ? materials : resources;
    }

    @Override
    protected void init() {
        if (activeScrollContext != null) scrollPositions.put(activeScrollContext, styleScroll);
        activeScrollContext = null;
        String restore = focusKey == null ? lastFocusKey : focusKey;
        int cursor = -1;
        if (discardInvalidDrafts) invalidDrafts.clear();
        // Capture every invalid field even when the focused control appears earlier in the tab order.
        for (var entry : controls.entrySet()) {
            if (!discardInvalidDrafts && entry.getValue() instanceof EditBox field && field != countField && field != amountField) {
                if (invalidFields.containsKey(field)) invalidDrafts.put(entry.getKey(), field.getValue());
                else invalidDrafts.remove(entry.getKey());
            }
            if (entry.getValue() == getFocused() && (restore == null || restore.equals(entry.getKey()))) {
                restore = entry.getKey();
                if (entry.getValue() instanceof EditBox field) cursor = field.getCursorPosition();
            }
        }
        discardInvalidDrafts = false;
        setFocused(null);
        clearWidgets(); controls.clear(); labels.clear(); rows.clear(); rowButtons.clear(); rowStatuses.clear();
        scrollWidgets.clear(); scrollingLabels.clear(); stockLabel = null; invalidFields.clear();
        countField = null; amountField = null; undoButton = null; tableIds = List.of();
        contentWidth = Math.max(80, Math.min(900, width - 24));
        left = (width - contentWidth) / 2;
        footerY = height - 28;
        wide = width >= 620 && height >= 300;
        if (selected() == null) detail = false;
        if (fullPreview) {
            previewX = left; previewY = 8; previewWidth = contentWidth; previewHeight = Math.max(50, footerY - 14);
            zoomButton(previewX + 8, previewY + 18, previewWidth - 16);
            button("back.preview", text("back_hud"), left, footerY, contentWidth, b -> { fullPreview = false; init(); });
        } else if (catalogAmountItem != null) {
            buildCatalogAmount();
        } else if (catalog) {
            buildCatalog();
        } else if (detail && !wide) {
            label(text("resource_detail"), left, 12, UiTheme.TEXT);
            button("back.detail", text("back_resources"), left, 30, contentWidth, b -> {
                if (commitCountDraft()) closeResourceDetail();
            });
            styleX = left; styleTop = 56; styleWidth = contentWidth; styleHeight = Math.max(24, footerY - 64);
            beginScroll("detail." + resources.selectedItemId);
            buildDetail(left + 8, styleTop + 4, contentWidth - 16, true);
            finishScroll(); footer();
        } else {
            buildHeader();
            if (tab.equals("hud")) buildHud();
            else if (showingMaterials()) buildMaterials();
            else buildResources();
            footer();
        }
        if (restore != null && controls.containsKey(restore)) {
            AbstractWidget target = controls.get(restore);
            if (target.active) {
                setFocused(target);
                if (cursor >= 0 && target instanceof EditBox field) {
                    field.setCursorPosition(Math.min(cursor, field.getValue().length()));
                    field.setHighlightPos(Math.min(cursor, field.getValue().length()));
                }
            }
        }
        focusKey = null;
    }

    private void buildHeader() {
        int titleWidth = font.width(title) + 12;
        boolean inline = contentWidth >= titleWidth + 160;
        int nameY = inline ? 8 : 24;
        int nameOffset = inline ? titleWidth : 0;
        label(title, left, inline ? 14 : 10, UiTheme.TEXT);
        EditBox name = new EditBox(font, left + nameOffset, nameY, contentWidth - nameOffset, 20,
                Component.translatable("gui.resourcetracker.edit.list_name"));
        name.setMaxLength(32767); name.setValue(list.name); name.setResponder(value -> list.name = value);
        register("name", name);
        int tabWidth = (contentWidth - 4) / 2;
        int tabY = nameY + 26;
        contentTop = tabY + 28;
        button("tab.resources", Component.translatable("gui.resourcetracker.ui.resources"),
                left, tabY, tabWidth, b -> openTab("resources"));
        button("tab.hud", Component.translatable("gui.resourcetracker.ui.hud"),
                left + tabWidth + 4, tabY, contentWidth - tabWidth - 4, b -> openTab("hud"));
    }

    private int buildSourceToggle() {
        Component caption = rawText("table_and_hud");
        Component targets = rawText("view_targets");
        Component remaining = rawText("view_materials");
        int captionWidth = font.width(caption) + 10;
        int targetsWidth = font.width(targets) + 24;
        int remainingWidth = font.width(remaining) + 24;
        boolean inline = captionWidth + targetsWidth + remainingWidth + 4 <= tableWidth;
        int x = inline ? tableX + captionWidth : tableX;
        int y = inline ? contentTop : contentTop + 15;
        label(caption, tableX, contentTop + (inline ? 6 : 1), UiTheme.MUTED);
        targetsWidth = Math.min(targetsWidth, (tableWidth - (inline ? captionWidth : 0) - 4) / 2);
        remainingWidth = Math.min(remainingWidth, tableX + tableWidth - x - targetsWidth - 4);
        button("view.targets", targets, x, y, targetsWidth, b -> switchSource(false))
                .setLeadingIcon(list.hudRaw ? null : PngIcons.Icon.CHECK_SMALL);
        button("view.materials", remaining, x + targetsWidth + 4, y, remainingWidth, b -> switchSource(true))
                .setLeadingIcon(list.hudRaw ? PngIcons.Icon.CHECK_SMALL : null);
        return y + 24;
    }

    private void switchSource(boolean raw) {
        if (list.hudRaw == raw) return;
        if (!commitCountDraft()) return;
        list.hudRaw = raw;
        detail = false;
        invalidate();
        init();
    }

    private void openTab(String next) {
        if (!commitCountDraft()) return;
        catalog = false; detail = false; fullPreview = false;
        tab = next;
        focusKey = "tab." + tab;
        init();
    }

    private void footer() {
        int w = (contentWidth - 6) / 2;
        undoButton = button("undo", Component.translatable("gui.resourcetracker.undo"), left, footerY, w, b -> undo());
        undoButton.active = countDraft != null || TrackerHistory.canUndo(list);
        undoButton.setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.undo_hint")));
        button("done", Component.translatable("gui.resourcetracker.done"), left + w + 6, footerY, w, b -> {
            if (!commitCountDraft()) return;
            detail = false;
            onClose();
        })
                .setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.edit.save_on_exit")));
    }

    private void buildResources() {
        tableX = left;
        tableWidth = wide ? contentWidth - 216 : contentWidth;
        int toolY = buildSourceToggle();
        int actionsWidth = font.width(text("list_actions")) + 12;
        int addWidth = font.width(text("add")) + 12;
        boolean inline = tableWidth >= actionsWidth + addWidth + 104;
        int searchWidth = inline ? tableWidth - actionsWidth - addWidth - 12 : tableWidth;
        search("resources.search", resources, left, toolY, searchWidth);
        int actionY = inline ? toolY : toolY + 24;
        int actionX = inline ? left + searchWidth + 6 : left;
        boolean separateActions = addWidth + actionsWidth + 6 > tableWidth;
        button("catalog.open", text("add"), actionX, actionY, Math.min(addWidth, tableWidth), b -> openCatalog());
        button("list.actions", text("list_actions"), separateActions ? left : actionX + addWidth + 6,
                separateActions ? actionY + 24 : actionY, separateActions ? tableWidth : actionsWidth, b -> openListActions());
        int headerY = actionY + (separateActions ? 50 : 26);
        int countWidth = font.width(Integer.toString(TrackerConfig.MAX_TARGET_COUNT));
        int stockWidth = Math.max(countWidth, font.width(text("stock"))) + 8;
        int targetWidth = Math.max(countWidth, font.width(text("target_items"))) + 8;
        int statusWidth = Math.max(font.width(text("resource_status")),
                Math.max(font.width(text("manual_short")), font.width(text("complete_short"))) + font.width("  ★")) + 8;
        compactStatuses = tableWidth < 100 + stockWidth + targetWidth + statusWidth;
        if (compactStatuses) {
            statusWidth = Math.max(font.width(text("resource_status")),
                    Math.max(font.width(text("manual_symbol")), PngIcons.SMALL_CHECK_ADVANCE) + font.width("  ★")) + 8;
        }
        statusX = tableX + tableWidth - statusWidth;
        stockX = statusX - stockWidth;
        label(text("target_items"), stockX - 8 - font.width(text("target_items")), headerY, UiTheme.MUTED);
        label(text("stock"), statusX - 8 - font.width(text("stock")), headerY, UiTheme.MUTED);
        label(text("resource_status"), statusX, headerY, UiTheme.MUTED);
        rowTop = headerY + 14;
        String filter = resources.query.trim().toLowerCase(Locale.ROOT);
        List<TrackerConfig.TrackedItem> filtered = list.items.stream().filter(item ->
                (item.getDisplayName() + " " + item.itemId).toLowerCase(Locale.ROOT).contains(filter)).toList();
        buildRows(filtered, null, resources);
        if (wide) {
            beginScroll("detail." + resources.selectedItemId);
            styleX = left + tableWidth + 8; styleTop = contentTop; styleWidth = 208; styleHeight = Math.max(24, footerY - 8 - styleTop);
            if (selected() == null) {
                scrollingLabels.add(new LabelData(text("select_resource"), styleX + 8, styleTop + 8, UiTheme.MUTED));
                styleContentHeight = 32;
            } else buildDetail(styleX + 8, styleTop + 8, styleWidth - 16, true);
            finishScroll();
        }
    }

    private void buildMaterials() {
        displayedMaterials = list.getRawItems();
        tableX = left;
        tableWidth = contentWidth;
        int toolY = buildSourceToggle();
        int actionsWidth = Math.min(font.width(text("list_actions")) + 12, tableWidth);
        boolean inline = tableWidth >= actionsWidth + 82;
        search("materials.search", materials, left, toolY, inline ? tableWidth - actionsWidth - 6 : tableWidth);
        button("list.actions", text("list_actions"), inline ? left + tableWidth - actionsWidth : left,
                inline ? toolY : toolY + 24, actionsWidth, b -> openListActions());

        int headingY = toolY + (inline ? 26 : 50);
        boolean hasMissing = displayedMaterials.stream().anyMatch(item -> !item.isCompleted());
        Component missing = rawText("missing");
        int summaryWidth = hasMissing ? contentWidth - font.width(missing) - 14 : contentWidth - 8;
        GatheringUi.Status summary = GatheringUi.status(list);
        label(Component.literal(RenderUtils.shortenText(font, summary.heading().getString(), Math.max(1, summaryWidth))),
                left + 4, headingY, UiTheme.MUTED);
        rowTop = headingY + 14;
        if (!hasMissing) {
            label(summary.detail(), left + 4, rowTop, UiTheme.TEXT);
            if (summary.reviewMarks()) {
                button("materials.marks", rawText("marks"), left, rowTop + 16,
                        Math.min(tableWidth, font.width(rawText("marks")) + 12), b -> {
                            if (minecraft != null) VersionCompat.setScreen(minecraft, new RawMaterialsScreen(this, list));
                        });
            }
            return;
        }
        label(missing, left + contentWidth - font.width(missing) - 6, headingY, UiTheme.MUTED);
        String filter = materials.query.trim().toLowerCase(Locale.ROOT);
        List<TrackerConfig.TrackedItem> missingItems = displayedMaterials.stream()
                .filter(item -> !item.isCompleted())
                .filter(item -> GatheringUi.matches(item, filter))
                .toList();
        buildRows(missingItems, null, materials);
    }

    private String formatMissing(TrackerConfig.TrackedItem item) {
        return item.isValid() ? HudRenderCache.formatCount(list, item, item.remaining()) : Integer.toString(item.remaining());
    }

    private void openMaterial(TrackerConfig.TrackedItem item) {
        TrackerHistory.endCountChange(list);
        focusKey = "row." + item.itemId;
        GatheringUi.choices(this, list, item);
    }

    private void search(String id, ResourceViewState state, int x, int y, int w) {
        Component hint = state == materials ? rawText("search") : text(state == catalogState ? "catalog_search" : "list_search");
        EditBox field = new EditBox(font, x, y, Math.max(1, w), 20, hint);
        field.setMaxLength(32767); field.setValue(state.query);
        field.setHint(hint);
        field.setResponder(value -> { state.query = value; state.page = 0; focusKey = id; refreshSoon(); });
        register(id, field);
    }

    private void buildRows(List<TrackerConfig.TrackedItem> tracked, List<Item> available, ResourceViewState state) {
        boolean rawRows = state == materials;
        int count = tracked == null ? available.size() : tracked.size();
        tableIds = tracked == null ? available.stream().map(VersionCompat::getItemId).toList()
                : tracked.stream().map(item -> item.itemId).toList();
        pageSize = Math.max(1, (footerY - 30 - rowTop) / 28);
        int pages = Math.max(1, (count + pageSize - 1) / pageSize);
        if (state == catalogState && state.selectedItemId != null) {
            int selectedIndex = tableIds.indexOf(state.selectedItemId);
            if (selectedIndex >= 0) state.page = selectedIndex / pageSize;
        }
        state.page = Math.clamp(state.page, 0, pages - 1);
        for (int i = state.page * pageSize; i < Math.min(count, (state.page + 1) * pageSize); i++) {
            int y = rowTop + (i % pageSize) * 28;
            TrackerConfig.TrackedItem item = tracked == null ? null : tracked.get(i);
            Item choice = available == null ? null : available.get(i);
            String id = item == null ? VersionCompat.getItemId(choice) : item.itemId;
            String missing = rawRows ? formatMissing(item) : "";
            TrackerConfig.TrackedItem existing = choice == null ? null : trackedItem(id);
            Component action = choice == null ? Component.empty()
                    : existing == null ? text("catalog_add_one") : text("catalog_target", existing.targetCount);
            Component amount = text("catalog_quantity");
            int amountWidth = choice != null && existing == null ? Math.min(tableWidth / 2, font.width(amount) + 10) : 0;
            int rowWidth = amountWidth == 0 ? tableWidth : tableWidth - amountWidth - 4;
            Component narration = item == null ? Component.literal(catalogNames.get(choice)).append(". ").append(action)
                    : rawRows ? rawText("missing_row", item.getDisplayName(), missing).copy()
                        .append(". ").append(rawText("open_details"))
                    : text("row", item.getDisplayName(), item.targetCount, item.cachedCount).copy()
                        .append(". ").append(text("manual_collected", status(item.isManuallyCollected())))
                        .append(". ").append(text("pinned", status(item.pinned)));
            Button row = button("row." + id, narration, tableX, y, rowWidth, b -> {
                if (choice != null) activateCatalogItem(choice, false);
                else if (rawRows) openMaterial(item);
                else {
                    if (!commitCountDraft()) return;
                    resources.selectedItemId = item.itemId;
                    detail = !wide; styleScroll = 0;
                    focusKey = "count." + item.itemId; init();
                }
            });
            row.setAlpha(0);
            if (rawRows) row.setHeight(Math.max(1, Math.min(26, footerY - 26 - y)));
            var help = narration.copy();
            if (rawRows) {
                Component details = GatheringUi.details(list, item);
                help.append("\n").append(details);
            } else {
                help.append("\n").append(id);
            }
            row.setTooltip(Tooltip.create(help));
            if (amountWidth > 0) {
                button("amount." + id, amount, tableX + tableWidth - amountWidth, y + 3, amountWidth,
                        b -> activateCatalogItem(choice, true))
                        .setTooltip(Tooltip.create(text("catalog_quantity_for", catalogNames.get(choice))));
            }
            rowButtons.add(row); rows.add(new RowData(item, choice, y, missing, action, existing != null, amountWidth));
        }
        if (count == 0) {
            if (rawRows) {
                if (!state.query.isBlank() && displayedMaterials.stream().anyMatch(item -> !item.isCompleted()))
                    label(rawText("empty"), tableX + 4, rowTop + 8, UiTheme.MUTED);
            } else {
                label(Component.translatable(list.items.isEmpty() && !catalog
                        ? "gui.resourcetracker.edit.empty_list" : "gui.resourcetracker.edit.no_results"),
                        tableX + 4, rowTop + 8, UiTheme.MUTED);
            }
        }
        int pagerY = footerY - 26;
        Button previous = button("page.previous", Component.literal("<"), tableX, pagerY, 28,
                b -> changePage(state, -1));
        previous.active = state.page > 0;
        label(Component.literal((state.page + 1) + " / " + pages), tableX + 36, pagerY + 6, UiTheme.MUTED);
        Button next = button("page.next", Component.literal(">"), tableX + tableWidth - 28, pagerY, 28,
                b -> changePage(state, 1));
        next.active = state.page + 1 < pages;
    }

    private void changePage(ResourceViewState state, int offset) {
        int lastPage = Math.max(0, (tableIds.size() - 1) / pageSize);
        int next = Math.clamp(state.page + offset, 0, lastPage);
        if (state.page == next) return;
        state.page = next;
        if (state == catalogState) {
            state.selectedItemId = null;
            focusKey = "catalog.search";
        }
        init();
    }

    private void openCatalog() {
        if (!commitCountDraft()) return;
        catalog = true;
        focusKey = "catalog.search";
        init();
    }

    private void closeCatalog() {
        catalog = false;
        focusKey = "catalog.open";
        init();
    }

    private void buildCatalog() {
        if (catalogItems.isEmpty()) {
            BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).forEach(item -> {
                String name = VersionCompat.getItemName(item);
                catalogItems.add(item); catalogNames.put(item, name);
                catalogStacks.put(item, new net.minecraft.world.item.ItemStack(item));
                catalogSearch.put(item, (name + " " + VersionCompat.getItemId(item)).toLowerCase(Locale.ROOT));
            });
            catalogItems.sort(Comparator.comparing(catalogNames::get));
        }
        label(text("catalog_title"), left, 12, UiTheme.TEXT);
        label(text("catalog_search"), left, 30, UiTheme.MUTED);
        search("catalog.search", catalogState, left, 42, contentWidth);
        int helpY = 69;
        for (String line : RawTextScreen.wrap(font, text("catalog_key_hint").getString(), contentWidth)) {
            label(Component.literal(line), left, helpY, UiTheme.MUTED);
            helpY += 12;
        }
        String filter = catalogState.query.trim().toLowerCase(Locale.ROOT);
        List<Item> filtered = new ArrayList<>();
        for (Item item : catalogItems) {
            if (catalogSearch.get(item).contains(filter)) filtered.add(item);
        }
        Item exact = exactCatalogMatch(filtered, filter);
        if (exact != null) {
            filtered.remove(exact);
            filtered.addFirst(exact);
        }
        if (!filter.equals(catalogSelectionQuery)) {
            catalogSelectionQuery = filter;
            catalogState.selectedItemId = exact == null ? null : VersionCompat.getItemId(exact);
        }
        tableX = left; tableWidth = contentWidth; rowTop = helpY + 4;
        buildRows(null, filtered, catalogState);
        button("catalog.done", text("done_adding"), left, footerY, contentWidth, b -> closeCatalog());
    }

    private Item exactCatalogMatch(List<Item> filtered, String query) {
        if (query.isEmpty()) return null;
        for (Item item : filtered) if (VersionCompat.getItemId(item).equals(query)) return item;
        Item exact = null;
        for (Item item : filtered) {
            if (!catalogNames.get(item).toLowerCase(Locale.ROOT).equals(query)) continue;
            if (exact != null) return null;
            exact = item;
        }
        return exact;
    }

    private void activateCatalogItem(Item item, boolean quantity) {
        String id = VersionCompat.getItemId(item);
        catalogState.selectedItemId = id;
        TrackerConfig.TrackedItem existing = trackedItem(id);
        if (quantity || existing != null) {
            catalogAmountItem = item;
            catalogAmountDraft = Integer.toString(existing == null ? 1 : existing.targetCount);
            focusKey = "catalog.count";
            init();
            amountField.setHighlightPos(0);
        } else {
            writeCatalogTarget(id, 1);
            returnToCatalogSearch(true);
        }
    }

    private void buildCatalogAmount() {
        String id = VersionCompat.getItemId(catalogAmountItem);
        TrackerConfig.TrackedItem existing = trackedItem(id);
        label(text("catalog_quantity"), left, 12, UiTheme.TEXT);
        label(Component.literal(catalogNames.get(catalogAmountItem)), left, 30, UiTheme.TEXT);
        label(Component.literal(id), left, 43, UiTheme.MUTED);
        if (existing != null) label(text("catalog_target", existing.targetCount), left, 56, UiTheme.MUTED);
        EditBox field = new EditBox(font, left, 72, contentWidth, 20, text("target_items"));
        field.setMaxLength(16);
        field.setValue(catalogAmountDraft);
        amountField = field;
        register("catalog.count", field);
        int buttonWidth = (contentWidth - 6) / 2;
        Button apply = button("catalog.apply", text(existing == null ? "add" : "catalog_apply"),
                left, footerY, buttonWidth, b -> applyCatalogAmount());
        button("catalog.cancel", Component.translatable("gui.cancel"), left + buttonWidth + 6, footerY,
                contentWidth - buttonWidth - 6, b -> returnToCatalogSearch(false));
        field.setResponder(value -> {
            catalogAmountDraft = value;
            apply.active = validateTargetInput(field);
        });
        apply.active = validateTargetInput(field);
    }

    private void applyCatalogAmount() {
        Integer target = parseTargetCount(catalogAmountDraft);
        if (target == null) {
            setFocused(amountField);
            return;
        }
        writeCatalogTarget(VersionCompat.getItemId(catalogAmountItem), target);
        returnToCatalogSearch(true);
    }

    private void writeCatalogTarget(String id, int target) {
        TrackerConfig.TrackedItem existing = trackedItem(id);
        if (existing == null || existing.targetCount != target) {
            TrackerHistory.record(list);
            if (existing == null) list.items.add(new TrackerConfig.TrackedItem(id, target));
            else existing.setTargetCount(target);
            invalidate();
        }
        resources.selectedItemId = id;
    }

    private void returnToCatalogSearch(boolean selectQuery) {
        catalogAmountItem = null;
        catalogAmountDraft = null;
        focusKey = "catalog.search";
        init();
        if (selectQuery && controls.get("catalog.search") instanceof EditBox search) {
            search.setCursorPosition(search.getValue().length());
            search.setHighlightPos(0);
        }
    }

    private TrackerConfig.TrackedItem selected() {
        return trackedItem(resources.selectedItemId);
    }

    private TrackerConfig.TrackedItem trackedItem(String id) {
        return list.items.stream().filter(item -> item.itemId.equals(id)).findFirst().orElse(null);
    }

    private void buildDetail(int x, int y, int w, boolean scrolling) {
        TrackerConfig.TrackedItem item = selected();
        if (item == null) return;
        scrollingLabels.add(new LabelData(Component.literal(item.getDisplayName()), x, y, UiTheme.TEXT));
        scrollingLabels.add(new LabelData(text("target_items"), x, y + 22, UiTheme.MUTED));
        addCountField(item, x + w - 76, y + 18, 76, scrolling);
        displayedStockCount = item.cachedCount;
        stockLabel = new LabelData(text("stock_count", displayedStockCount), x, y + 48, UiTheme.MUTED);
        scrollingLabels.add(stockLabel);
        styleButton("collected", text("manual_collected", status(item.isManuallyCollected())), x, y + 66, w, b -> {
            if (!commitCountDraft()) return;
            TrackerHistory.record(list); item.toggleCollected(); invalidate(); init();
        }).setLeadingIcon(item.isManuallyCollected() ? PngIcons.Icon.CHECK : null)
                .setTooltip(Tooltip.create(text("manual_hint")));
        int nextY = y + 91;
        for (String line : RawTextScreen.wrap(font, text("manual_hint").getString(), w - 4)) {
            scrollingLabels.add(new LabelData(Component.literal(line), x, nextY, UiTheme.MUTED));
            nextY += 12;
        }
        nextY += 4;
        styleButton("pinned", text("pinned", status(item.pinned)), x, nextY, w, b -> {
            if (!commitCountDraft()) return;
            TrackerHistory.record(list); item.pinned = !item.pinned; invalidate(); init();
        });
        styleButton("replace", text("replace"), x, nextY + 24, w, b -> {
            if (!commitCountDraft()) return;
            Map<String, Integer> before = new HashMap<>();
            for (TrackerConfig.TrackedItem previous : list.items) before.put(previous.itemId, previous.targetCount);
            if (minecraft != null) VersionCompat.setScreen(minecraft, new ItemPickerScreen(this, list, item, () -> {
                if (!list.items.contains(item)) resources.selectedItemId = list.items.stream().filter(current ->
                        !Objects.equals(before.get(current.itemId), current.targetCount)).map(current -> current.itemId).findFirst().orElse(null);
            }));
        });
        styleButton("remove", text("remove_resource"), x, nextY + 48, w, b -> {
            if (!commitCountDraft()) return;
            TrackerHistory.record(list); list.items.remove(item);
            resources.selectedItemId = null; detail = false; invalidate(); init();
        });
        styleContentHeight = nextY + 74 - styleTop;
    }

    private void addCountField(TrackerConfig.TrackedItem item, int x, int y, int w, boolean scrolling) {
        EditBox field = new EditBox(font, x, y, w, 20, text("target_items").copy().append(": ").append(item.getDisplayName()));
        field.setMaxLength(16);
        field.setValue(countDraft == null ? Integer.toString(item.targetCount) : countDraft);
        Component validation = Component.translatable("gui.resourcetracker.validation.target_count");
        field.setTooltip(Tooltip.create(validation.copy().append("\n").append(item.getDisplayName()).append("\n").append(item.itemId)));
        field.setResponder(value -> {
            countDraft = value.equals(Integer.toString(item.targetCount)) ? null : value;
            validateTargetInput(field);
            refreshUndoButton();
        });
        validateTargetInput(field);
        register("count." + item.itemId, field); countField = field;
        if (scrolling) addScrolling(field);
    }

    private Integer parseTargetCount(String value) {
        if (value.isEmpty() || !value.chars().allMatch(c -> c >= '0' && c <= '9')) return null;
        Integer parsed = parseInteger(value);
        return parsed != null && parsed >= 1 && parsed <= TrackerConfig.MAX_TARGET_COUNT ? parsed : null;
    }

    private boolean validateTargetInput(EditBox field) {
        boolean valid = parseTargetCount(field.getValue()) != null;
        markFieldValidity(field, valid, Component.translatable("gui.resourcetracker.validation.target_count"));
        return valid;
    }

    private boolean commitCountDraft() {
        if (countDraft == null) return true;
        TrackerConfig.TrackedItem item = selected();
        if (item == null) {
            countDraft = null;
            return true;
        }
        Integer target = parseTargetCount(countDraft);
        if (target == null) {
            focusCountField();
            return false;
        }
        countDraft = null;
        if (item.targetCount != target) {
            TrackerHistory.record(list);
            item.setTargetCount(target);
            invalidate();
            if (controls.get("collected") instanceof TrackerButton collected) {
                collected.setMessage(text("manual_collected", status(item.isManuallyCollected())));
                collected.setLeadingIcon(item.isManuallyCollected() ? PngIcons.Icon.CHECK : null);
            }
        }
        if (countField != null) countField.setValue(Integer.toString(target));
        refreshRowMessages();
        refreshUndoButton();
        return true;
    }

    private boolean cancelCountDraft() {
        if (countDraft == null) return false;
        countDraft = null;
        TrackerConfig.TrackedItem item = selected();
        if (countField != null && item != null) {
            countField.setValue(Integer.toString(item.targetCount));
            focusCountField();
        }
        refreshUndoButton();
        return true;
    }

    private void focusCountField() {
        if (countField == null) return;
        // Mouse dispatch may try to focus the clicked button after its action returns.
        focusKey = "count." + resources.selectedItemId;
        init();
    }

    private void closeResourceDetail() {
        detail = false;
        focusKey = "row." + resources.selectedItemId;
        init();
    }

    private void openListActions() {
        if (!commitCountDraft()) return;
        if (minecraft != null) VersionCompat.setScreen(minecraft, new EditorActionsScreen());
    }

    private final class EditorActionsScreen extends PagedDataScreen {
        private EditorActionsScreen() { super(EditScreen.this, EditScreen.this.text("list_actions")); }
        @Override protected void init() {
            layout(40);
            if (list.hudRaw) {
                button(rawText("marks"), left, rowTop, contentWidth, b -> open(new RawMaterialsScreen(this, list)));
                button(rawText("rules"), left, rowTop + 26, contentWidth, b -> open(new RawRulesScreen(this, list)));
                button(Component.translatable("gui.resourcetracker.recipe.title"), left, rowTop + 52, contentWidth,
                        b -> open(new RecipeOptionsScreen(this, list, null)));
                Component notes = Component.translatable("gui.resourcetracker.recipe.diagnostics", list.rawDiagnostics.size());
                button(notes, left, rowTop + 78, contentWidth,
                        b -> open(new RawTextScreen(this, notes, list.rawDiagnostics.stream().map(DiagnosticText::of).toList())));
            } else {
                button(Component.translatable("gui.resourcetracker.family.button"), left, rowTop, contentWidth,
                        b -> open(new FamilyReplacementScreen(EditScreen.this, list)));
                button(Component.translatable("gui.resourcetracker.edit.clear"), left, rowTop + 26, contentWidth, b -> confirmClear(selectionKey()));
            }
            button(Component.translatable("gui.back"), left, height - 26, contentWidth, b -> onClose());
        }

        private void open(Screen screen) {
            if (minecraft != null) VersionCompat.setScreen(minecraft, screen);
        }
    }

    private void confirmClear(int openingKey) {
        if (minecraft == null) return;
        VersionCompat.setScreen(minecraft, new OpeningKeyGuard.Confirmation(confirmed -> {
            if (confirmed) { TrackerHistory.record(list); list.items.clear(); resources.selectedItemId = null;
                resources.page = 0; invalidate(); }
            VersionCompat.setScreen(minecraft, this);
        }, Component.translatable("gui.resourcetracker.edit.clear"), Component.translatable("gui.resourcetracker.edit.clear_confirm"), openingKey));
    }

    private Component status(boolean enabled) { return text(enabled ? "on" : "off"); }

    private void buildHud() {
        beginScroll("hud." + hudGroup);
        styleX = left; styleTop = contentTop;
        styleWidth = wide ? Math.min(290, contentWidth / 2) : contentWidth;
        styleHeight = Math.max(24, footerY - 8 - styleTop);
        if (!wide) {
            button("preview.open", text("preview"), left, contentTop, contentWidth, b -> { fullPreview = true; init(); });
            styleTop += 26; styleHeight -= 26;
        } else {
            previewX = styleX + styleWidth + 10; previewY = styleTop;
            previewWidth = contentWidth - styleWidth - 10; previewHeight = styleHeight;
            zoomButton(previewX + 8, previewY + 18, previewWidth - 16);
        }
        int x = styleX + 8, w = styleWidth - 16, y = styleTop + 4;
        for (String group : List.of("content", "appearance", "position")) {
            styleButton("group." + group, text("group." + group).copy().append(group.equals(hudGroup) ? " ▾" : " ▸"), x, y, w,
                    b -> { hudGroup = group; styleScroll = 0; focusKey = "group." + group; init(); });
            y += 24;
            if (!hudGroup.equals(group)) continue;
            if (group.equals("content")) {
                if (!list.hudRaw) {
                    choice("mode", text("mode", Component.translatable(list.showRemaining ? "gui.resourcetracker.edit.mode_need" : "gui.resourcetracker.edit.mode_count")), x, y, w,
                            List.of(false, true), list.showRemaining, v -> Component.translatable(v ? "gui.resourcetracker.edit.mode_need" : "gui.resourcetracker.edit.mode_count"), v -> list.showRemaining = v); y += 24;
                }
                choice("units", Component.translatable("gui.resourcetracker.edit.units." + list.countUnit.name().toLowerCase(Locale.ROOT)), x, y, w,
                        Arrays.asList(TrackerConfig.CountUnit.values()), list.countUnit,
                        v -> Component.translatable("gui.resourcetracker.edit.units." + v.name().toLowerCase(Locale.ROOT)).append(" · ").append(text("unit_example." + v.name().toLowerCase(Locale.ROOT))), v -> list.countUnit = v); y += 24;
                if (!list.hudRaw) {
                    styleButton("hide", text("hide_completed", status(list.hideCompleted)), x, y, w,
                            b -> { list.hideCompleted = !list.hideCompleted; init(); }); y += 24;
                }
                choice("sort", Component.translatable(list.sortRemaining ? "gui.resourcetracker.edit.sort_remaining" : "gui.resourcetracker.edit.sort_original"), x, y, w,
                        List.of(false, true), list.sortRemaining, v -> Component.translatable(v ? "gui.resourcetracker.edit.sort_remaining" : "gui.resourcetracker.edit.sort_original"), v -> list.sortRemaining = v); y += 24;
                scrollingLabels.add(new LabelData(text("row_limit"), x, y + 5, UiTheme.MUTED));
                EditBox limit = createIntField(x + w - 56, y, 56, list.maxVisibleRows, 0, 100000,
                        Component.translatable("gui.resourcetracker.validation.max_rows"), v -> list.maxVisibleRows = v);
                register("row_limit", limit); addScrolling(limit); y += 24;
            } else if (group.equals("appearance")) {
                styleButton("icons", text("icons", status(list.showIcons)), x, y, w, b -> { list.showIcons = !list.showIcons; init(); }); y += 24;
                choice("columns", columnsText(list.columns), x, y, w, List.of(0,1,2,3,4,5), list.columns, this::columnsText, v -> list.columns = v); y += 24;
                scrollingLabels.add(new LabelData(text("hud_scale"), x, y + 5, UiTheme.MUTED));
                EditBox scale = createFloatField(x + w - 56, y, 56, list.scale, TrackerConfig.MIN_SCALE, TrackerConfig.MAX_SCALE,
                        Component.translatable("gui.resourcetracker.validation.scale"), v -> list.scale = v);
                register("scale", scale); addScrolling(scale); y += 24;
                String[] keys = {"gui.resourcetracker.color.text", "gui.resourcetracker.color.title", "gui.resourcetracker.color.background"};
                for (int i = 0; i < keys.length; i++) {
                    int index = i; String key = keys[i];
                    styleButton("color." + i, Component.translatable(key), x, y, w, b -> {
                        if (minecraft != null) VersionCompat.setScreen(minecraft, new ColorPickerScreen(this,
                                Component.translatable(key), getColorForIndex(index), color -> setColorForIndex(index, color)));
                    }); y += 24;
                }
                styleButton("reset", Component.translatable("gui.resourcetracker.edit.reset"), x, y, w, b -> confirmReset()); y += 24;
            } else {
                styleButton("move", text("move_hud"), x, y, w, b -> { if (minecraft != null) VersionCompat.setScreen(minecraft, new HudMoveScreen(this)); }); y += 24;
                styleButton("advanced", text("exact_position").copy().append(advancedPosition ? " ▾" : " ▸"), x, y, w,
                        b -> { advancedPosition = !advancedPosition; init(); }); y += 24;
                if (advancedPosition) {
                    scrollingLabels.add(new LabelData(Component.literal("X"), x, y + 4, UiTheme.MUTED));
                    EditBox xf = createIntField(x + 18, y, w / 2 - 24, list.x, null, null, Component.translatable("gui.resourcetracker.validation.integer"), v -> list.x = v);
                    register("x", xf); addScrolling(xf);
                    scrollingLabels.add(new LabelData(Component.literal("Y"), x + w / 2, y + 4, UiTheme.MUTED));
                    EditBox yf = createIntField(x + w / 2 + 18, y, w / 2 - 18, list.y, null, null, Component.translatable("gui.resourcetracker.validation.integer"), v -> list.y = v);
                    register("y", yf); addScrolling(yf); y += 24;
                }
            }
        }
        styleContentHeight = y - styleTop + 4;
        finishScroll();
    }

    private Component columnsText(Integer columns) {
        return Component.translatable(columns == 0 ? "gui.resourcetracker.edit.columns_auto" : "gui.resourcetracker.edit.columns", columns);
    }

    private void confirmReset() {
        if (minecraft != null) VersionCompat.setScreen(minecraft, new ConfirmScreen(confirmed -> {
            if (confirmed) {
                boolean raw = list.hudRaw;
                TrackerConfig.applyDefaults(list);
                list.hudRaw = raw;
                styleScroll = 0;
                discardInvalidDrafts = true;
            }
            VersionCompat.setScreen(minecraft, this);
        }, Component.translatable("gui.resourcetracker.edit.reset"), text("reset_scope")));
    }

    private <T> void choice(String id, Component label, int x, int y, int w, List<T> values, T selected,
                            Function<T, Component> display, Consumer<T> onSelect) {
        styleButton(id, label.copy().append(" ▾"), x, y, w, b -> {
            if (minecraft != null) VersionCompat.setScreen(minecraft, new ChoiceScreen<>(this, label, values, selected, display, onSelect));
        });
    }

    private void zoomButton(int x, int y, int w) {
        button("preview.zoom", Component.translatable("gui.resourcetracker.edit.preview_zoom", previewZoom * 100).append(" ▾"), x, y, w, b -> {
            if (minecraft != null) VersionCompat.setScreen(minecraft, new ChoiceScreen<>(this, text("preview_zoom_title"),
                    List.of(1,2,3), previewZoom, v -> Component.literal(v * 100 + "%"), v -> previewZoom = v));
        });
    }

    private TrackerButton button(String id, Component label, int x, int y, int w, Button.OnPress onPress) {
        TrackerButton result = TrackerButton.builder(label, b -> { focusKey = id; onPress.onPress(b); }).bounds(x, y, Math.max(1, w), 20).tooltip(Tooltip.create(label)).build();
        register(id, result); return result;
    }
    private TrackerButton styleButton(String id, Component label, int x, int y, int w, Button.OnPress onPress) {
        TrackerButton result = button(id, label, x, y, w, onPress); addScrolling(result); return result;
    }
    private void register(String id, AbstractWidget widget) {
        if (widget instanceof EditBox field && invalidDrafts.containsKey(id)) field.setValue(invalidDrafts.get(id));
        controls.put(id, widget); addRenderableWidget(widget);
    }
    private void label(Component label, int x, int y, int color) { labels.add(new LabelData(label, x, y, color)); }
    private void addScrolling(AbstractWidget widget) { scrollWidgets.put(widget, widget.getY()); addWidget(new StyleFocusTarget(widget)); }

    private void finishScroll() {
        styleScroll = Math.clamp(styleScroll, 0, Math.max(0, styleContentHeight - styleHeight));
        for (var entry : scrollWidgets.entrySet()) {
            AbstractWidget widget = entry.getKey(); widget.setY(entry.getValue() - styleScroll);
            widget.setVisible(widget.getY() >= styleTop && widget.getY() + widget.getHeight() <= styleTop + styleHeight);
        }
    }
    private void beginScroll(String context) {
        activeScrollContext = context; styleScroll = scrollPositions.getOrDefault(context, 0);
    }

    private static final class StyleFocusTarget implements net.minecraft.client.gui.components.events.GuiEventListener,
            net.minecraft.client.gui.narration.NarratableEntry {
        private final AbstractWidget widget;
        private StyleFocusTarget(AbstractWidget widget) { this.widget = widget; }
        @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) {
            return event instanceof FocusNavigationEvent.TabNavigation && widget.active && !widget.isVisible() && !widget.isFocused()
                    ? ComponentPath.leaf(widget) : null;
        }
        @Override public void setFocused(boolean focused) {}
        @Override public boolean isFocused() { return false; }
        @Override public boolean isActive() { return false; }
        @Override public NarrationPriority narrationPriority(net.minecraft.client.gui.narration.NarrationTrigger trigger) { return NarrationPriority.NONE; }
        @Override public void updateNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {}
    }

    @Override public void setFocused(net.minecraft.client.gui.components.events.GuiEventListener focused) {
        // Native mouse dispatch can focus the old button after its callback rebuilt this screen.
        if (focused instanceof AbstractWidget widget && !controls.containsValue(widget)) return;
        if (focused != null && focused != countField && getFocused() == countField
                && countDraft != null && !invalidFields.containsKey(countField)) commitCountDraft();
        for (var entry : controls.entrySet()) {
            if (entry.getValue() != focused) continue;
            lastFocusKey = entry.getKey();
            if (catalog && lastFocusKey.startsWith("row.")) catalogState.selectedItemId = lastFocusKey.substring(4);
            else if (catalog && lastFocusKey.startsWith("amount.")) catalogState.selectedItemId = lastFocusKey.substring(7);
            break;
        }
        if (focused instanceof AbstractWidget widget && scrollWidgets.containsKey(widget)) {
            int y = scrollWidgets.get(widget);
            if (y - styleScroll < styleTop) styleScroll = y - styleTop;
            else if (y + widget.getHeight() - styleScroll > styleTop + styleHeight)
                styleScroll = y + widget.getHeight() - styleTop - styleHeight;
            finishScroll();
        }
        super.setFocused(focused);
    }

    @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) {
        if (catalog) return super.nextFocusPath(event);
        int focusedIndex = -1;
        for (int i = 0; i < rowButtons.size(); i++) if (rowButtons.get(i).isFocused()) focusedIndex = i;
        if (focusedIndex >= 0) {
            if (event instanceof FocusNavigationEvent.TabNavigation navigation && navigation.forward()) {
                if (countField != null) { setFocused(countField); return ComponentPath.leaf(countField); }
                return ComponentPath.leaf(controls.get("page.next").active ? controls.get("page.next") : controls.get("done"));
            }
            if (event instanceof FocusNavigationEvent.ArrowNavigation arrow
                    && (arrow.direction() == ScreenDirection.UP || arrow.direction() == ScreenDirection.DOWN)) {
                ResourceViewState state = rowView();
                int next = state.page * pageSize + focusedIndex + (arrow.direction() == ScreenDirection.DOWN ? 1 : -1);
                if (next >= 0 && next < tableIds.size()) {
                    String id = tableIds.get(next); state.page = next / pageSize; focusKey = "row." + id; init();
                    return ComponentPath.leaf(controls.get("row." + id));
                }
            }
        }
        return super.nextFocusPath(event);
    }

    @Override protected boolean editorKeyPressed(int keyCode, boolean shift, boolean control) {
        if (keyCode == 90 && control) {
            if (heldEditorKeys.add(keyCode)) undo();
            return true;
        }
        boolean enter = keyCode == 257 || keyCode == 335;
        if ((enter || keyCode == 256) && !heldEditorKeys.add(keyCode)) return true;
        if (enter && getFocused() == countField && countField != null) {
            commitCountDraft();
            return true;
        }
        if (catalogAmountItem != null) {
            if (enter && getFocused() == amountField) {
                applyCatalogAmount();
                return true;
            }
            return false;
        }
        if (catalog && handleCatalogKey(keyCode, enter, shift)) return true;
        if (keyCode == 32 && !catalog && !showingMaterials()) {
            for (int i = 0; i < rowButtons.size(); i++) if (rowButtons.get(i).isFocused()) {
                TrackerConfig.TrackedItem item = rows.get(i).tracked;
                if (item != null && commitCountDraft()) {
                    TrackerHistory.record(list); item.toggleCollected(); invalidate(); init();
                }
                return true;
            }
        }
        return false;
    }

    @Override protected void editorKeyReleased(int keyCode) {
        heldEditorKeys.remove(keyCode);
    }

    @Override public void removed() {
        heldEditorKeys.clear();
        super.removed();
    }

    private boolean handleCatalogKey(int keyCode, boolean enter, boolean shift) {
        boolean searchFocused = controls.get("catalog.search") == getFocused();
        if (!searchFocused && (getFocused() == null || lastFocusKey == null
                || !(lastFocusKey.startsWith("row.") || lastFocusKey.startsWith("amount.")))) return false;
        if (enter) {
            for (RowData row : rows) {
                if (VersionCompat.getItemId(row.catalogItem).equals(catalogState.selectedItemId)) {
                    activateCatalogItem(row.catalogItem, shift || !searchFocused && lastFocusKey.startsWith("amount."));
                    break;
                }
            }
            return true;
        }
        if (keyCode == 264 || keyCode == 265) {
            moveCatalogSelection(keyCode == 264 ? 1 : -1, searchFocused);
            return true;
        }
        if (keyCode == 266 || keyCode == 267) {
            changePage(catalogState, keyCode == 266 ? -1 : 1);
            return true;
        }
        return false;
    }

    private void moveCatalogSelection(int offset, boolean keepSearchFocus) {
        if (tableIds.isEmpty()) return;
        int selectedIndex = catalogState.selectedItemId == null ? -1 : tableIds.indexOf(catalogState.selectedItemId);
        int next = selectedIndex >= 0 ? Math.clamp(selectedIndex + offset, 0, tableIds.size() - 1)
                : offset > 0 ? catalogState.page * pageSize : Math.min((catalogState.page + 1) * pageSize, tableIds.size()) - 1;
        catalogState.selectedItemId = tableIds.get(next);
        catalogState.page = next / pageSize;
        focusKey = keepSearchFocus ? "catalog.search" : "row." + catalogState.selectedItemId;
        init();
    }

    private void refreshSoon() { if (minecraft != null) minecraft.execute(this::init); }
    private void invalidate() { net.fabricmc.resourcetracker.client.ResourceTrackerClient.invalidateTargetItemCache(); }
    private void undo() {
        if (catalogAmountItem != null) { returnToCatalogSearch(false); return; }
        if (!cancelCountDraft() && TrackerHistory.undo(list)) init();
    }
    private void refreshUndoButton() {
        if (undoButton != null) undoButton.active = countDraft != null || TrackerHistory.canUndo(list);
    }
    @Override public void tick() {
        super.tick();
        refreshUndoButton();
        refreshStockLabel();
        if (showingMaterials()) {
            if (displayedMaterials != list.getRawItems()) init();
        } else {
            refreshRowMessages();
        }
    }

    /** Keep keyboard narration and hover help in sync with the same cached data as the table. */
    private void refreshRowMessages() {
        for (int i = 0; i < rows.size(); i++) {
            TrackerConfig.TrackedItem item = rows.get(i).tracked;
            if (item == null) continue;
            Button button = rowButtons.get(i);
            String name = item.getDisplayName();
            boolean collected = item.isManuallyCollected();
            RowStatus old = rowStatuses.get(button);
            if (old != null && old.target == item.targetCount && old.stock == item.cachedCount
                    && old.collected == collected && old.pinned == item.pinned && old.name.equals(name)) continue;
            Component narration = text("row", name, item.targetCount, item.cachedCount).copy()
                    .append(". ").append(text("manual_collected", status(collected)))
                    .append(". ").append(text("pinned", status(item.pinned)));
            button.setMessage(narration);
            button.setTooltip(Tooltip.create(narration.copy().append("\n").append(item.itemId)));
            rowStatuses.put(button, new RowStatus(name, item.targetCount, item.cachedCount, collected, item.pinned));
        }
    }

    /** Read the tick-cached stock without rebuilding focused inputs or recounting inventory. */
    private void refreshStockLabel() {
        if (stockLabel == null) return;
        TrackerConfig.TrackedItem item = selected();
        if (item == null || displayedStockCount == item.cachedCount) return;
        int index = scrollingLabels.indexOf(stockLabel);
        if (index < 0) return;
        displayedStockCount = item.cachedCount;
        stockLabel = new LabelData(text("stock_count", displayedStockCount), stockLabel.x, stockLabel.y, stockLabel.color);
        scrollingLabels.set(index, stockLabel);
    }

    @Override public void extractBackground(GuiGraphicsExtractor context) {}
    @Override public void extractRenderState(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        context.fill(0, 0, width, height, 0xA0000000);
        context.fill(left - 8, 4, left + contentWidth + 8, height - 4, UiTheme.WINDOW);
        if (fullPreview || (!catalog && !detail && tab.equals("hud") && wide)) renderPreview(context);
        if (!scrollWidgets.isEmpty() || !scrollingLabels.isEmpty()) {
            context.fill(styleX, styleTop, styleX + styleWidth, styleTop + styleHeight, UiTheme.PANEL);
        }
        for (int i = 0; i < rows.size(); i++) {
            RowData row = rows.get(i); TrackerConfig.TrackedItem tracked = row.tracked;
            String id = tracked == null ? VersionCompat.getItemId(row.catalogItem) : tracked.itemId;
            boolean selected = catalog ? id.equals(catalogState.selectedItemId)
                    : !showingMaterials() && id.equals(resources.selectedItemId);
            Button rowButton = rowButtons.get(i);
            context.fill(tableX, row.y, tableX + tableWidth, row.y + 26,
                    selected || rowButton.isHovered() || rowButton.isFocused() ? UiTheme.HOVER : UiTheme.PANEL);
            if (selected) context.fill(tableX, row.y, tableX + 2, row.y + 26, UiTheme.ACCENT);
            if (tracked == null) context.item(catalogStacks.get(row.catalogItem), tableX + 4, row.y + 5);
            else if (tracked.isValid()) context.item(tracked.getStack(), tableX + 4, row.y + 5);
            String name = tracked == null ? catalogNames.get(row.catalogItem) : tracked.getDisplayName();
            if (showingMaterials()) {
                int nameX = tableX + 24;
                int indicatorX = tableX + tableWidth - font.width("›") - 8;
                int right = indicatorX - 6;
                if (tracked.pinned) {
                    context.text(font, "\u2605", right - font.width("\u2605"), row.y + 8, UiTheme.ACCENT, false);
                    right -= font.width("\u2605") + 6;
                }
                String missing = RenderUtils.shortenText(font, row.missing, Math.max(1, (right - nameX) / 2));
                int quantityX = right - font.width(missing);
                context.text(font, RenderUtils.shortenText(font, name, Math.max(0, quantityX - nameX - 8)),
                        nameX, row.y + 8, UiTheme.TEXT, false);
                context.text(font, missing, quantityX, row.y + 8, UiTheme.TEXT, false);
                context.text(font, "›", indicatorX, row.y + 8, UiTheme.ACCENT, false);
                continue;
            }
            String target = tracked == null ? "" : Integer.toString(tracked.targetCount);
            int targetStart = stockX - 8 - font.width(target);
            int amountSpace = row.amountWidth == 0 ? 0 : row.amountWidth + 4;
            int actionRight = tableX + tableWidth - amountSpace - 8;
            String action = tracked == null ? RenderUtils.shortenText(font, row.catalogAction.getString(),
                    Math.max(1, (actionRight - tableX - 20) / 2)) : "";
            int actionX = actionRight - font.width(action);
            int nameWidth = tracked == null ? actionX - tableX - (row.catalogExisting ? 48 : 30) : targetStart - tableX - 28;
            context.text(font, RenderUtils.shortenText(font, name, Math.max(0, nameWidth)), tableX + 24, row.y + 8, UiTheme.TEXT, false);
            if (tracked != null) {
                String stock = Integer.toString(tracked.cachedCount);
                context.text(font, target, targetStart, row.y + 8, UiTheme.TEXT, false);
                context.text(font, stock, statusX - 8 - font.width(stock), row.y + 8, UiTheme.TEXT, false);
                context.fill(statusX - 5, row.y + 4, statusX - 4, row.y + 22, UiTheme.BORDER);
                boolean manual = tracked.isManuallyCollected();
                if (manual) {
                    context.text(font, text(compactStatuses ? "manual_symbol" : "manual_short"), statusX, row.y + 8, UiTheme.ACCENT, false);
                } else if (tracked.isCompleted()) {
                    if (compactStatuses) RenderUtils.drawPngIconInBox(context, PngIcons.Icon.CHECK_SMALL,
                            statusX, row.y + 8, PngIcons.SMALL_CHECK_ADVANCE, font.lineHeight, UiTheme.ACCENT);
                    else context.text(font, text("complete_short"), statusX, row.y + 8, UiTheme.ACCENT, false);
                }
                if (tracked.pinned) context.text(font, "★", tableX + tableWidth - font.width("★") - 6,
                        row.y + 8, UiTheme.ACCENT, false);
            } else {
                if (row.catalogExisting && actionX >= tableX + 44) RenderUtils.drawPngIconInBox(context, PngIcons.Icon.CHECK,
                        actionX - 18, row.y + 5, 16, 16, UiTheme.ACCENT);
                context.text(font, action, actionX, row.y + 8, row.catalogExisting ? UiTheme.ACCENT : UiTheme.MUTED, false);
            }
        }
        super.extractRenderState(context);
        for (int i = 0; i < 3; i++) {
            AbstractWidget color = controls.get("color." + i);
            if (color != null && color.isVisible()) ColorPickerScreen.drawSwatch(context,
                    color.getX() + color.getWidth() - 22, color.getY() + 2, 16, 16, getColorForIndex(i));
        }
        for (LabelData label : labels) {
            context.text(font, RenderUtils.shortenText(font, label.text.getString(), Math.max(1, left + contentWidth - label.x)),
                    label.x, label.y, label.color, false);
        }
        if (amountField != null && invalidFields.containsKey(amountField)) {
            String message = RenderUtils.shortenText(font, invalidFields.get(amountField).getString(), contentWidth);
            context.text(font, message, left, amountField.getY() + 24, UiTheme.DANGER, false);
        }
        if (!scrollingLabels.isEmpty()) {
            context.enableScissor(styleX, styleTop, styleX + styleWidth, styleTop + styleHeight);
            for (LabelData label : scrollingLabels) {
                boolean invalidCount = label == stockLabel && countField != null && invalidFields.containsKey(countField);
                Component line = invalidCount ? text("count_previous", selected().targetCount) : label.text;
                context.text(font, RenderUtils.shortenText(font, line.getString(),
                    Math.max(1, styleX + styleWidth - label.x - 6)), label.x, label.y - styleScroll, invalidCount ? UiTheme.DANGER : label.color, false);
            }
            context.disableScissor();
        }
        if (styleContentHeight > styleHeight && !scrollWidgets.isEmpty()) RenderUtils.drawStyledScrollbar(context,
                styleX + styleWidth - 5, styleTop, styleHeight, styleContentHeight, styleScroll);
        AbstractWidget selectedTab = controls.get("tab." + tab);
        if (selectedTab != null) {
            int x = selectedTab.getX();
            context.fill(x, contentTop - 7, x + selectedTab.getWidth(), contentTop - 5, UiTheme.ACCENT);
        }
        showInvalidFieldTooltip(context, mouseX, mouseY);
    }

    @Override protected boolean editorRightClicked(double x, double y) {
        if (!showingMaterials() || x < tableX || x >= tableX + tableWidth || y < rowTop || y >= footerY - 26) return false;
        for (int i = 0; i < rows.size(); i++) {
            Button row = rowButtons.get(i);
            if (y >= row.getY() && y < row.getY() + row.getHeight()) {
                openMaterial(rows.get(i).tracked);
                return true;
            }
        }
        return false;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!scrollWidgets.isEmpty() && x >= styleX && x < styleX + styleWidth && y >= styleTop && y < styleTop + styleHeight) {
            styleScroll = Math.clamp(styleScroll - (int)(vertical * 24), 0, Math.max(0, styleContentHeight - styleHeight));
            finishScroll();
            // Wheel scrolling can hide the active input. Tab navigation uses setFocused()
            // to reveal its destination and must keep that separate auto-scroll behavior.
            if (getFocused() instanceof AbstractWidget widget && scrollWidgets.containsKey(widget) && !widget.isVisible()) {
                setFocused(null);
                lastFocusKey = null;
                focusKey = null;
            }
            return true;
        }
        if (!rows.isEmpty() && x >= tableX && x < tableX + tableWidth && y >= rowTop && y < footerY - 28 && vertical != 0) {
            ResourceViewState state = rowView();
            changePage(state, vertical < 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public void onClose() {
        if (fullPreview) { fullPreview = false; focusKey = "preview.open"; init(); return; }
        if (catalogAmountItem != null) { returnToCatalogSearch(false); return; }
        if (catalog) { closeCatalog(); return; }
        if (cancelCountDraft()) return;
        if (detail && !wide) { closeResourceDetail(); return; }
        TrackerConfig.saveList(list); invalidate();
        if (parent instanceof MainScreen main) main.init();
        if (minecraft != null) VersionCompat.setScreen(minecraft, parent);
    }

    private interface FloatSetter { void set(float value); }
    private void renderPreview(GuiGraphicsExtractor context) {
        int panelX = previewX, panelY = previewY;
        int panelWidth = previewWidth, panelHeight = previewHeight;
        context.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, UiTheme.PANEL);
        RenderUtils.drawBoxOutline(context, panelX, panelY, panelWidth, panelHeight);
        var window = minecraft.getWindow();
        HudRenderCache.Resolved hud = HudRenderCache.resolve(list, font,
                window.getGuiScaledWidth(), window.getGuiScaledHeight());
        HudRenderModel model = hud.model();
        float hudScale = hud.placement().scale();
        if (hudScale <= 0) return;
        String grid = model.rows.isEmpty() ? "" : model.columns + " × " + model.itemsPerColumn + " · ";
        String title = Component.translatable("gui.resourcetracker.edit.preview_title",
                grid + Math.round(hudScale * 100) + "%").getString();
        context.centeredText(font, RenderUtils.shortenText(font, title, panelWidth - 16),
                panelX + panelWidth / 2, panelY + 5, UiTheme.TEXT);
        int modelWidth = Math.max(1, model.backgroundMaxX - model.backgroundMinX);
        int modelHeight = Math.max(1, model.backgroundMaxY - model.backgroundMinY);
        int availableWidth = Math.max(1, panelWidth - 16);
        int availableHeight = Math.max(1, panelHeight - 55);
        float desiredScale = hudScale * previewZoom;
        float fitScale = Math.min((float) availableWidth / modelWidth, (float) availableHeight / modelHeight);
        boolean fitted = desiredScale > fitScale;
        int contentTop = panelY + 47;
        if (fitted) {
            availableHeight = Math.max(1, availableHeight - 12);
            contentTop += 12;
            fitScale = Math.min((float) availableWidth / modelWidth, (float) availableHeight / modelHeight);
        }
        float scale = Math.min(desiredScale, fitScale);
        if (fitted) {
            String message = Component.translatable("gui.resourcetracker.edit.preview_fit_reason",
                    Math.round(scale / hudScale * 100)).getString();
            context.text(font, RenderUtils.shortenText(font, message, panelWidth - 16),
                    panelX + 8, panelY + 42, UiTheme.MUTED, false);
        }
        float originX = panelX + 8 + (availableWidth - modelWidth * scale) / 2 - model.backgroundMinX * scale;
        float originY = contentTop + (availableHeight - modelHeight * scale) / 2 - model.backgroundMinY * scale;

        context.enableScissor(panelX + 1, contentTop, panelX + panelWidth - 1, contentTop + availableHeight);
        VersionCompat.push(context);
        VersionCompat.translate(context, originX, originY);
        VersionCompat.scale(context, scale, scale);
        HudRenderer.render(context, font, model);
        VersionCompat.pop(context);
        context.disableScissor();
    }

    private EditBox createIntField(int x, int y, int w, int value, Integer min, Integer max, Component tooltip, java.util.function.IntConsumer onChange) {
        EditBox field = new EditBox(font, x, y, w, 20, Component.empty());
        field.setValue(String.valueOf(value));
        field.setResponder(text -> {
            Integer parsed = parseInteger(text);
            boolean valid = parsed != null && (min == null || parsed >= min) && (max == null || parsed <= max);
            markFieldValidity(field, valid, tooltip);
            if (valid) onChange.accept(parsed);
        });
        return field;
    }

    private EditBox createFloatField(int x, int y, int w, float value, float min, float max, Component tooltip, FloatSetter onChange) {
        EditBox field = new EditBox(font, x, y, w, 20, Component.empty());
        field.setValue(String.valueOf(value));
        field.setResponder(text -> {
            Float parsed = parseFloat(text);
            boolean valid = parsed != null && Float.isFinite(parsed) && parsed >= min && parsed <= max;
            markFieldValidity(field, valid, tooltip);
            if (valid) onChange.set(parsed);
        });
        return field;
    }

    private Integer parseInteger(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private Float parseFloat(String text) {
        try {
            return Float.parseFloat(text.trim());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private void markFieldValidity(EditBox field, boolean valid, Component tooltip) {
        field.setTextColor(valid ? 0xFFFFFFFF : 0xFFFF5555);
        if (valid) invalidFields.remove(field);
        else invalidFields.put(field, tooltip);
    }

    private void showInvalidFieldTooltip(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        for (Map.Entry<EditBox, Component> entry : invalidFields.entrySet()) {
            EditBox field = entry.getKey();
            if (field.isVisible() && (field.isFocused() || isFieldHovered(field, mouseX, mouseY))) {
                VersionCompat.setTooltip(context, font, entry.getValue(), mouseX, mouseY);
                return;
            }
        }
    }

    private boolean isFieldHovered(EditBox field, int mouseX, int mouseY) {
        return field.isVisible() && mouseX >= field.getX() && mouseX < field.getX() + field.getWidth()
                && mouseY >= field.getY() && mouseY < field.getY() + field.getHeight();
    }

    private int getColorForIndex(int index) {
        return switch (index) {
            case 0 -> list.textColor;
            case 1 -> list.nameColor;
            case 2 -> list.backgroundColor;
            default -> 0xFFFFFF;
        };
    }

    private void setColorForIndex(int index, int color) {
        switch (index) {
            case 0 -> list.textColor = color;
            case 1 -> list.nameColor = color;
            case 2 -> list.backgroundColor = color;
            default -> throw new IllegalArgumentException("Unknown color index: " + index);
        }
    }

}
