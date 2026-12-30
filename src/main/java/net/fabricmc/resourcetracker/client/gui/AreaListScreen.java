package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.client.ResourceTrackerClient;
import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.config.TrackerHistory;
import net.fabricmc.resourcetracker.selection.AreaScan;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** An unsaved area capture: replacing/removing materials only changes this draft. */
public final class AreaListScreen extends PagedDataScreen {
    private final TrackerConfig.TrackingList draft;
    private final ClientLevel level;
    private final String contextKey;
    private final long scannedBlocks;
    private final long skippedBlocks;
    private final Map<String, Integer> unsupported;
    private final ResourceViewState view = new ResourceViewState();
    private boolean detail;
    private boolean focusSearch;
    private boolean focusActions;
    private EditBox searchField;
    private EditBox nameField;
    private Button undoButton;
    private Button accept;
    private int multiplier = 1;
    private boolean undoShortcutDown;

    public AreaListScreen(AreaScan scan, ClientLevel level, String contextKey) {
        super(null, Component.translatable("gui.resourcetracker.area.title"));
        this.level = level;
        this.contextKey = contextKey;
        this.scannedBlocks = scan.totalBlocks();
        this.skippedBlocks = scan.skippedBlocks();
        this.unsupported = scan.unsupportedBlockIds();
        draft = TrackerConfig.createList(Component.translatable("gui.resourcetracker.area.default_name").getString());
        scan.materials().forEach((id, count) -> draft.items.add(new TrackerConfig.TrackedItem(id, count)));
        draft.items.sort(Comparator.comparing(TrackerConfig.TrackedItem::getDisplayName, String.CASE_INSENSITIVE_ORDER));
        TrackerHistory.registerDraft(draft, () -> multiplier, value -> multiplier = value);
    }

    @Override
    protected void init() {
        boolean naming = nameField != null && nameField.isFocused();
        int nameCursor = nameField == null ? draft.name.length() : nameField.getCursorPosition();
        boolean searching = searchField != null && searchField.isFocused();
        int cursor = searchField == null ? view.query.length() : searchField.getCursorPosition();
        layout(108, Component.translatable("gui.resourcetracker.draft.title"));
        showPanel();
        undoShortcutDown = minecraft != null && VersionCompat.isUndoPressed(minecraft);
        Component details = Component.translatable("gui.resourcetracker.draft.details");
        int detailsWidth = Math.max(70, font.width(details) + 12);
        EditBox name = new EditBox(font, left, 30, contentWidth - detailsWidth - 6, 20,
                Component.translatable("gui.resourcetracker.edit.list_name"));
        name.setMaxLength(120);
        name.setValue(draft.name);
        name.setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.edit.list_name")));
        name.setResponder(value -> { draft.name = value; updateControls(); });
        addRenderableWidget(name);
        nameField = name;
        name.setCursorPosition(Math.min(nameCursor, draft.name.length()));
        button(details, left + contentWidth - detailsWidth, 30, detailsWidth, b -> showNotes());
        long total = draft.items.stream().mapToLong(this::scaledCount).sum();
        int summaryBottom = wrappedLabel(Component.translatable("gui.resourcetracker.draft.area_totals",
                draft.items.size(), multiplier, total), left, 58, contentWidth - 2, UiTheme.TEXT);
        if (skippedBlocks > 0) {
            Component warning = Component.translatable("gui.resourcetracker.area.skipped_short", skippedBlocks);
            EditBox skipped = label(warning, left, summaryBottom + 2, contentWidth);
            skipped.setTextColorUneditable(UiTheme.DANGER);
            StringBuilder description = new StringBuilder(
                    Component.translatable("gui.resourcetracker.area.skipped", skippedBlocks).getString());
            unsupported.forEach((id, count) -> description.append('\n').append(id).append(" × ").append(count));
            skipped.setTooltip(Tooltip.create(Component.literal(description.toString())));
            summaryBottom += 14;
        }
        int searchTop = summaryBottom + 10;
        rowTop = searchTop + 28;
        pageSize = Math.max(1, (height - rowTop - 62) / 24);
        TrackerConfig.TrackedItem selected = draft.items.stream()
                .filter(item -> item.itemId.equals(view.selectedItemId)).findFirst().orElse(null);
        boolean wide = contentWidth >= 540;
        if (detail && !wide && selected != null) {
            button(Component.translatable("gui.resourcetracker.compact.back_resources"), left, searchTop, contentWidth,
                    b -> { detail = false; init(); });
            selectedPanel(selected, left, rowTop, contentWidth);
        } else {
            detail = false;
            Component actions = Component.translatable("gui.resourcetracker.compact.list_actions");
            int actionWidth = font.width(actions) + 12;
            boolean separateActions = contentWidth - actionWidth - 6 < 92;
            if (separateActions) {
                rowTop += 24;
                pageSize = Math.max(1, (height - rowTop - 62) / 24);
            }
            searchField = DraftMaterialsTable.search(this, view, left, searchTop,
                    separateActions ? contentWidth : contentWidth - actionWidth - 6, () -> {
                focusSearch = true;
                if (minecraft != null) minecraft.execute(this::init);
            });
            searchField.setCursorPosition(Math.min(cursor, view.query.length()));
            if (searching || focusSearch) setFocused(searchField);
            Button actionsButton = button(actions, separateActions ? left : left + contentWidth - actionWidth,
                    separateActions ? searchTop + 24 : searchTop,
                    separateActions ? contentWidth : actionWidth, b -> showActions());
            if (focusActions) setFocused(actionsButton);
            int tableWidth = wide ? contentWidth - 192 : contentWidth;
            DraftMaterialsTable.rows(this, draft.items, view, tableWidth,
                    DraftMaterialsTable.Capability.SELECT_RESOURCE,
                    item -> Component.literal(item.getDisplayName() + " × " + scaledCount(item)), item -> {
                        view.selectedItemId = item.itemId;
                        detail = !wide;
                        focusSearch = false;
                        init();
                    });
            if (wide && selected != null) selectedPanel(selected, left + tableWidth + 8, rowTop, 184);
        }
        undoButton = button(Component.translatable("gui.resourcetracker.undo"), left + 138, height - 52,
                contentWidth - 138, b -> undo());
        undoButton.setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.undo_hint")));
        int half = (contentWidth - 6) / 2;
        accept = button(Component.translatable("gui.resourcetracker.area.create"), left, height - 26, half, b -> create());
        button(Component.translatable("gui.cancel"), left + half + 6, height - 26, contentWidth - half - 6, b -> onClose());
        updateControls();
        if (naming && !focusActions) setFocused(nameField);
        focusActions = false;
    }

    private void selectedPanel(TrackerConfig.TrackedItem selected, int x, int y, int w) {
        label(Component.literal(selected.getDisplayName()), x, y, w);
        label(Component.literal("× " + scaledCount(selected)), x, y + 14, w);
        boolean sideBySide = y + 78 > height - 52;
        int replaceWidth = sideBySide ? (w - 6) / 2 : w;
        Component replace = Component.translatable("gui.resourcetracker.compact.replace");
        button(replace, x, y + 32, replaceWidth, b -> {
            if (validSession()) VersionCompat.setScreen(minecraft, new ItemPickerScreen(this, draft, selected,
                    () -> { view.selectedItemId = null; detail = false; }, multiplier));
        }).setTooltip(Tooltip.create(replace));
        int removeOffset = sideBySide ? replaceWidth + 6 : 0;
        Component remove = Component.translatable("gui.resourcetracker.compact.remove_resource");
        button(remove, x + removeOffset, sideBySide ? y + 32 : y + 58, w - removeOffset, b -> {
            if (!validSession()) return;
            TrackerHistory.record(draft);
            draft.items.remove(selected);
            view.selectedItemId = null;
            detail = false;
            init();
        }).setTooltip(Tooltip.create(remove));
    }

    private void showActions() {
        if (!validSession()) return;
        VersionCompat.setScreen(minecraft, new ChoiceScreen<>(this,
                Component.translatable("gui.resourcetracker.compact.list_actions"), List.of("copies", "family"), null,
                value -> Component.translatable(value.equals("copies") ? "gui.resourcetracker.area.multiplier" : "gui.resourcetracker.family.button"),
                value -> {
                    if (!validSession()) return;
                    VersionCompat.setScreen(minecraft, value.equals("copies") ? new MultiplierScreen()
                            : new FamilyReplacementScreen(this, draft, multiplier));
                }));
    }

    private void showNotes() {
        List<Component> notes = new ArrayList<>();
        notes.add(Component.translatable("gui.resourcetracker.area.summary_copies", scannedBlocks, draft.items.size(), multiplier));
        notes.add(Component.translatable("gui.resourcetracker.area.edit_hint"));
        if (skippedBlocks > 0) notes.add(Component.translatable("gui.resourcetracker.area.skipped", skippedBlocks));
        unsupported.forEach((id, count) -> notes.add(Component.literal(id + " × " + count)));
        if (validSession()) VersionCompat.setScreen(minecraft, new NotesScreen(this,
                Component.translatable("gui.resourcetracker.draft.details"), notes));
    }

    private final class MultiplierScreen extends PagedDataScreen {
        private EditBox field;
        private EditBox status;
        private Button applyButton;

        MultiplierScreen() {
            super(AreaListScreen.this, Component.translatable("gui.resourcetracker.area.multiplier")
                    .append(Integer.toString(AreaListScreen.this.multiplier)));
        }

        @Override protected void init() {
            boolean firstOpen = field == null;
            String value = firstOpen ? Integer.toString(multiplier) : field.getValue();
            layout(height);
            showPanel();
            int hintBottom = wrappedLabel(Component.translatable("gui.resourcetracker.area.multiplier_hint"),
                    left, 32, contentWidth, UiTheme.MUTED);
            int fieldTop = Math.max(74, hintBottom + 6);
            field = new EditBox(font, left, fieldTop, contentWidth, 20,
                    Component.translatable("gui.resourcetracker.area.multiplier"));
            // Keep an extra digit so pasting an oversized value cannot make it valid by truncation.
            field.setMaxLength(11);
            field.setValue(value);
            addRenderableWidget(field);
            status = label(Component.empty(), left, fieldTop + 28, contentWidth);
            applyButton = button(Component.translatable("gui.resourcetracker.area.apply_multiplier"), left, height - 52,
                    contentWidth, b -> apply());
            button(Component.translatable("gui.cancel"), left, height - 26, contentWidth, b -> onClose());
            field.setResponder(text -> updateInput());
            updateInput();
            setFocused(field);
            if (firstOpen) field.setHighlightPos(0);
        }

        private Integer requestedMultiplier() {
            if (field.getValue().length() > 10) return null;
            try {
                int value = Integer.parseInt(field.getValue());
                return value > 0 ? value : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        private void updateInput() {
            Integer requested = requestedMultiplier();
            boolean valid = requested != null && fits(requested);
            applyButton.active = validSession() && valid && requested != multiplier;
            Component message;
            if (requested == null) {
                message = Component.translatable("gui.resourcetracker.area.invalid_multiplier");
            } else if (!valid) {
                message = Component.translatable("gui.resourcetracker.area.multiplier_overflow", TrackerConfig.MAX_TARGET_COUNT);
            } else {
                long baseTotal = draft.items.stream().mapToLong(item -> item.targetCount).sum();
                message = Component.translatable("gui.resourcetracker.area.multiplier_preview",
                        baseTotal * multiplier, baseTotal * requested);
            }
            status.setValue(message.getString());
            status.setCursorPosition(0);
            status.setHighlightPos(0);
            status.setTooltip(Tooltip.create(message));
            status.setTextColorUneditable(valid ? UiTheme.TEXT : UiTheme.DANGER);
        }

        private void apply() {
            Integer requested = requestedMultiplier();
            if (!validSession() || requested == null || requested == multiplier || !fits(requested)) return;
            TrackerHistory.record(draft);
            multiplier = requested;
            onClose();
        }

        @Override public void onClose() {
            focusActions = true;
            super.onClose();
        }

        @Override public void tick() {
            if (!validSession()) AreaListScreen.this.onClose();
            else super.tick();
        }

        @Override protected boolean editorKeyPressed(int keyCode) {
            if ((keyCode == 257 || keyCode == 335) && getFocused() == field) {
                apply();
                return true;
            }
            return false;
        }
    }

    private boolean validSession() {
        return minecraft != null && minecraft.player != null && minecraft.player.isAlive() && minecraft.level == level
                && TrackerConfig.hasActiveContext() && Objects.equals(contextKey, TrackerConfig.getActiveContextKey());
    }

    private long scaledCount(TrackerConfig.TrackedItem item) {
        return (long) item.targetCount * multiplier;
    }

    private boolean fits(int value) {
        return draft.items.stream().allMatch(item -> item.targetCount > 0
                && item.targetCount <= TrackerConfig.MAX_TARGET_COUNT / value);
    }

    private void updateControls() {
        if (undoButton != null) undoButton.active = TrackerHistory.canUndo(draft);
        if (accept != null) accept.active = canCreate();
    }

    private boolean canCreate() {
        return validSession() && !TrackerConfig.isGlobalWriteBlocked()
                && !draft.name.isBlank() && !draft.items.isEmpty() && fits(multiplier);
    }

    private void undo() {
        if (validSession() && TrackerHistory.undo(draft)) init();
    }

    private void create() {
        if (!canCreate()) return;
        // Prevalidated targets are committed once, after all draft edits and multiplier changes.
        for (TrackerConfig.TrackedItem item : draft.items) item.setTargetCount((int) scaledCount(item));
        draft.name = draft.name.trim();
        TrackerHistory.discardDraft(draft);
        TrackerConfig.INSTANCE.lists.add(draft);
        TrackerConfig.saveList(draft);
        ResourceTrackerClient.invalidateTargetItemCache();
        onClose();
    }

    @Override
    protected boolean editorKeyPressed(int keyCode) {
        if ((keyCode == 257 || keyCode == 335) && getFocused() == nameField) {
            create();
            return true;
        }
        return false;
    }

    @Override
    public void tick() {
        if (!validSession()) {
            onClose();
            return;
        }
        boolean down = VersionCompat.isUndoPressed(minecraft);
        if (down && !undoShortcutDown) undo();
        undoShortcutDown = down;
        updateControls();
        super.tick();
    }

    @Override
    public void onClose() {
        TrackerHistory.discardDraft(draft);
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
