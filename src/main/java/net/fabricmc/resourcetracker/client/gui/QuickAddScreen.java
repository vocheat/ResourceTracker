package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.client.ResourceTrackerClient;
import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.config.TrackerHistory;
import net.fabricmc.resourcetracker.util.InventoryUtils;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Explicit confirmation; cancelling or closing never modifies a tracking list. */
public final class QuickAddScreen extends PagedDataScreen implements OpeningKeyGuard {
    private static final String TEXT = "gui.resourcetracker.quick_add.";
    private static final int NOTICE_SPACING = 14;
    private static final int WARNING = 0xFFFFBB77;

    private final TrackerConfig.TrackedItem hoveredItem;
    private final String contextKey;
    private final AbstractContainerMenu originalMenu;
    private final List<TrackerConfig.TrackingList> lists = new ArrayList<>();
    private int openingKey;
    private EditBox countField;
    private String quantity;
    private String newListName;
    private int selected;
    private int inventoryCount;
    private int inventoryTicks;
    private EditBox status;
    private EditBox hiddenNotice;
    private EditBox manualNotice;
    private EditBox inventoryNotice;
    private Button accept;
    private boolean returningToParent;
    private boolean parentRemoved;
    private boolean openingListPicker;

    public QuickAddScreen(AbstractContainerScreen<?> parent, String itemId, int count, String contextKey, int openingKey) {
        super(parent, Component.translatable(TEXT + "title"));
        this.hoveredItem = new TrackerConfig.TrackedItem(itemId, count);
        this.quantity = Integer.toString(count);
        this.contextKey = contextKey;
        this.openingKey = openingKey;
        this.originalMenu = parent.getMenu();
        this.newListName = Component.translatable(TEXT + "default_list").getString();
        for (TrackerConfig.TrackingList list : TrackerConfig.INSTANCE.lists) {
            if (list != null) lists.add(list);
        }
    }

    @Override
    protected void init() {
        layout(height, title, 420, 10);
        showPanel();
        label(Component.literal(hoveredItem.getDisplayName()), left, 29, contentWidth);
        Component countLabel = Component.translatable(TEXT + "count");
        label(countLabel, left, 49, contentWidth);
        EditBox count = new EditBox(font, left, 65, contentWidth, 20, countLabel);
        countField = count;
        // Keep one extra character so an oversized paste is shown as invalid instead of truncated to a valid count.
        count.setMaxLength(QuickAddPreview.MAX_AMOUNT_LENGTH + 1);
        count.setValue(quantity);
        count.setResponder(value -> { quantity = value; refreshStatus(); });
        addRenderableWidget(count);
        if (lists.isEmpty()) {
            Component nameLabel = Component.translatable(TEXT + "new_list");
            label(nameLabel, left, 91, contentWidth);
            EditBox name = new EditBox(font, left, 107, contentWidth, 20, nameLabel);
            name.setMaxLength(120);
            name.setValue(newListName);
            name.setResponder(value -> { newListName = value; refreshStatus(); });
            addRenderableWidget(name);
        } else {
            label(Component.translatable(TEXT + "destination"), left, 91, contentWidth);
            Component name = Component.literal(selectedList().name);
            Button picker = button(name, left, 107, contentWidth, b -> openListPicker());
            picker.setTooltip(Tooltip.create(name));
            picker.active = lists.size() > 1;
        }
        status = label(Component.empty(), left, 132, contentWidth);
        hiddenNotice = label(Component.empty(), left, 0, contentWidth);
        manualNotice = label(Component.empty(), left, 0, contentWidth);
        inventoryNotice = label(Component.empty(), left, 0, contentWidth);
        int half = (contentWidth - 6) / 2;
        accept = addRenderableWidget(TrackerButton.builder(Component.translatable(TEXT + "add"), b -> confirm())
                .bounds(left, height - 26, half, 20).primary().build());
        button(Component.translatable("gui.cancel"), left + half + 6, height - 26,
                contentWidth - half - 6, b -> onClose());
        if (validSession()) updateInventoryCount();
        refreshStatus();
        if (openingKey < 0) setFocused(count);
    }

    @Override protected void setInitialFocus() {
        if (openingKey < 0) super.setInitialFocus();
    }

    @Override public int openingKey() { return openingKey; }

    @Override public void releaseOpeningKey() {
        openingKey = -1;
        // A printable shortcut can send a separate text input event while held.
        if (getFocused() == null) setFocused(countField);
    }

    private void openListPicker() {
        if (!validSession()) return;
        openingListPicker = true;
        try {
            VersionCompat.setScreen(minecraft, new ChoiceScreen<>(this,
                    Component.translatable(TEXT + "choose_list"), lists, selectedList(),
                    list -> list.isVisible ? Component.literal(list.name)
                            : Component.translatable(TEXT + "hidden_destination", list.name),
                    list -> selected = lists.indexOf(list)) {
                private boolean returningToQuickAdd;
                @Override public boolean isPauseScreen() { return false; }
                @Override public void tick() {
                    if (!validSession()) { onClose(); return; }
                    super.tick();
                }
                @Override public void onClose() {
                    returningToQuickAdd = validSession();
                    if (returningToQuickAdd) super.onClose();
                    else QuickAddScreen.this.onClose();
                }
                @Override public void removed() {
                    if (!returningToQuickAdd) removePreservedParent();
                    super.removed();
                }
            });
        } finally {
            openingListPicker = false;
        }
    }

    private TrackerConfig.TrackingList selectedList() {
        return lists.isEmpty() ? null : lists.get(selected);
    }

    private TrackerConfig.TrackedItem existingItem(TrackerConfig.TrackingList list) {
        if (list == null) return null;
        for (TrackerConfig.TrackedItem item : list.items) {
            if (item != null && hoveredItem.itemId.equals(item.itemId)) return item;
        }
        return null;
    }

    private boolean validSession() {
        return minecraft != null && minecraft.player != null && minecraft.level != null
                && minecraft.player.isAlive()
                && minecraft.player.containerMenu == originalMenu
                && Objects.equals(contextKey, TrackerConfig.getActiveContextKey())
                && originalMenu.stillValid(minecraft.player);
    }

    private void updateInventoryCount() {
        inventoryCount = InventoryUtils.countItems(minecraft.player, hoveredItem.getItem());
        inventoryTicks = 0;
    }

    /** Returns the same validated target shown in the preview, or zero when it cannot be applied. */
    private int refreshStatus() {
        TrackerConfig.TrackingList list = selectedList();
        TrackerConfig.TrackedItem existing = existingItem(list);
        QuickAddPreview preview = QuickAddPreview.calculate(quantity, existing, inventoryCount);
        String error = null;
        if (TrackerConfig.isGlobalWriteBlocked()) error = "gui.resourcetracker.settings.write_blocked";
        else if (preview.addition() <= 0) error = TEXT + "invalid_count";
        else if (preview.target() > TrackerConfig.MAX_TARGET_COUNT) error = TEXT + "overflow";
        else if (list == null && newListName.isBlank()) error = TEXT + "empty_name";
        else if (list != null && !TrackerConfig.INSTANCE.lists.contains(list)) error = TEXT + "unavailable_list";

        Component summary = error != null ? Component.translatable(error)
                : existing == null ? Component.translatable(TEXT + "new_target", preview.target())
                : Component.translatable(TEXT + "target_equation", existing.targetCount, preview.addition(), preview.target());
        setNotice(status, summary, status.getY(), error == null ? UiTheme.TEXT : UiTheme.DANGER);
        int y = status.getY() + NOTICE_SPACING;
        y = setNotice(hiddenNotice, list != null && !list.isVisible
                ? Component.translatable(TEXT + "hidden_list") : null, y, WARNING);
        y = setNotice(manualNotice, error == null && preview.clearsManualMark()
                ? Component.translatable(TEXT + "clears_mark") : null, y, WARNING);
        setNotice(inventoryNotice, error == null && preview.enoughInInventory()
                ? Component.translatable(TEXT + "enough_inventory", inventoryCount) : null, y, UiTheme.ACCENT);
        accept.active = error == null && validSession();
        return accept.active ? (int) preview.target() : 0;
    }

    private static int setNotice(EditBox field, Component message, int y, int color) {
        field.setVisible(message != null);
        if (message == null) return y;
        field.setY(y);
        field.setValue(message.getString());
        field.setCursorPosition(0);
        field.setHighlightPos(0);
        field.setTooltip(Tooltip.create(message));
        field.setTextColorUneditable(color);
        return y + NOTICE_SPACING;
    }

    private void confirm() {
        int target = refreshStatus();
        if (target == 0) return;
        TrackerConfig.TrackingList list = selectedList();
        TrackerConfig.TrackedItem existing = existingItem(list);
        if (list == null) {
            list = TrackerConfig.createList(newListName.trim());
            TrackerConfig.INSTANCE.lists.add(list);
        }
        TrackerHistory.record(list);
        if (existing == null) {
            list.items.add(new TrackerConfig.TrackedItem(hoveredItem.itemId, target));
        } else {
            existing.setTargetCount(target);
            existing.manuallyCollectedTarget = 0;
        }
        TrackerConfig.saveList(list);
        ResourceTrackerClient.invalidateTargetItemCache();
        onClose();
    }

    @Override
    protected boolean editorKeyPressed(int keyCode) {
        if ((keyCode == 257 || keyCode == 335) && getFocused() instanceof EditBox) {
            confirm();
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
        if (++inventoryTicks >= 10) {
            updateInventoryCount();
            refreshStatus();
        }
        super.tick();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft == null) return;
        returningToParent = validSession();
        VersionCompat.setScreen(minecraft, returningToParent ? parent : null);
    }

    private void removePreservedParent() {
        if (!parentRemoved) {
            parentRemoved = true;
            parent.removed();
        }
    }

    @Override
    public void removed() {
        // If the server disconnects/closes the menu, run the cleanup deferred at opening.
        if (!openingListPicker && !returningToParent) removePreservedParent();
        super.removed();
    }
}
