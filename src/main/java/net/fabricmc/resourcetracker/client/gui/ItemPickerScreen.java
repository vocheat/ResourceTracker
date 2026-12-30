package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.util.PngIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Searchable replacement picker shared by the normal editor and area-list drafts. */
public final class ItemPickerScreen extends PagedDataScreen {
    private final TrackerConfig.TrackingList list;
    private final TrackerConfig.TrackedItem source;
    private final Runnable afterReplace;
    private final int displayMultiplier;
    private final List<Choice> choices;
    private final ClientLevel level;
    private final String contextKey;
    private EditBox searchField;
    private String query = "";
    private Component error;

    private record Choice(String id, String name, String search) { }

    public ItemPickerScreen(Screen parent, TrackerConfig.TrackingList list,
                            TrackerConfig.TrackedItem source, Runnable afterReplace) {
        this(parent, list, source, afterReplace, 1);
    }

    public ItemPickerScreen(Screen parent, TrackerConfig.TrackingList list,
                            TrackerConfig.TrackedItem source, Runnable afterReplace, int displayMultiplier) {
        super(parent, Component.translatable("gui.resourcetracker.item_picker.title"));
        this.list = list;
        this.source = source;
        this.afterReplace = afterReplace;
        this.displayMultiplier = displayMultiplier;
        this.level = Minecraft.getInstance().level;
        this.contextKey = TrackerConfig.getActiveContextKey();
        this.choices = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).map(item -> {
            String id = VersionCompat.getItemId(item);
            String name = VersionCompat.getItemName(item);
            return new Choice(id, name, (name + " " + id).toLowerCase(Locale.ROOT));
        }).sorted(Comparator.comparing(Choice::name)).toList();
    }

    @Override
    protected void init() {
        int cursor = searchField == null ? query.length() : searchField.getCursorPosition();
        boolean searching = searchField == null || searchField.isFocused();
        layout(error == null ? 90 : 116);
        showPanel();
        Component quantity = Component.translatable("gui.resourcetracker.item_picker.quantity", (long) source.targetCount * displayMultiplier);
        int quantityWidth = Math.min(contentWidth / 2, font.width(quantity) + 4);
        Component current = Component.translatable("gui.resourcetracker.item_picker.current", source.getDisplayName());
        label(current, left, 30, contentWidth - quantityWidth - 6).setTooltip(Tooltip.create(
                current.copy().append("\n").append(source.itemId).append("\n").append(Component.translatable("gui.resourcetracker.edit.replace_hint"))));
        label(quantity, left + contentWidth - quantityWidth, 30, quantityWidth);
        searchField = new EditBox(font, left, 50, contentWidth, 20,
                Component.translatable("gui.resourcetracker.edit.search"));
        searchField.setValue(query);
        searchField.setCursorPosition(Math.min(cursor, query.length()));
        searchField.setHighlightPos(Math.min(cursor, query.length()));
        searchField.setResponder(value -> {
            query = value;
            page = 0;
            error = null;
            if (minecraft != null) minecraft.execute(this::init);
        });
        searchField.setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.edit.search_hint")));
        addRenderableWidget(searchField);
        if (searching) setFocused(searchField);
        label(Component.translatable("gui.resourcetracker.item_picker.immediate_hint"), left, 74, contentWidth);
        if (error != null) {
            wrappedLabel(error, left, 88, contentWidth, UiTheme.DANGER);
        }
        String filter = query.toLowerCase(Locale.ROOT).trim();
        List<Choice> filtered = choices.stream().filter(choice -> choice.search().contains(filter)).toList();
        boolean hasEffects = list.items.stream().anyMatch(item -> item.pinned || item.isManuallyCollected());
        int rowHeight = hasEffects ? 44 : 32;
        pageSize = Math.max(1, (height - rowTop - 62) / rowHeight);
        pagination(filtered.size());
        for (int i = page * pageSize; i < Math.min(filtered.size(), (page + 1) * pageSize); i++) {
            Choice choice = filtered.get(i);
            addChoice(choice, rowTop + (i % pageSize) * rowHeight);
        }
        if (filtered.isEmpty()) label(Component.translatable("gui.resourcetracker.edit.no_results"), left, rowTop + 4, contentWidth);
        button(CommonComponents.GUI_CANCEL, left, height - 26, contentWidth, b -> onClose());
    }

    private void addChoice(Choice choice, int y) {
        var preview = ItemReplacement.preview(list, source, choice.id(), displayMultiplier);
        var outcome = preview.outcome();
        boolean current = preview.result() == ItemReplacement.Result.UNCHANGED;
        boolean overflow = preview.result() == ItemReplacement.Result.OVERFLOW;
        boolean missing = preview.result() == ItemReplacement.Result.MISSING;
        Component count = outcome == null
                ? Component.translatable("gui.resourcetracker.item_picker.quantity", (long) source.targetCount * displayMultiplier)
                : outcome.quantity();
        Component detail = overflow ? ReplacementOutcome.overLimit()
                : missing ? Component.translatable("gui.resourcetracker.edit.replace_missing") : count;
        var description = Component.literal(choice.name()).append("\n").append(choice.id()).append("\n").append(count);
        if (overflow || missing) description.append("\n").append(detail);
        if (preview.result() == ItemReplacement.Result.REPLACED && (outcome.clearsManualMark() || outcome.keepsPin())) {
            Component effects = outcome.effects();
            description.append("\n").append(effects);
            label(effects, left + 6, y + 28, contentWidth - 12).setTextColorUneditable(UiTheme.MUTED);
        }
        var option = TrackerButton.builder(Component.literal(choice.name()).append("\n").append(detail), b -> select(choice))
                .bounds(left, y, contentWidth, 28)
                .leadingIcon(current ? PngIcons.Icon.CHECK : null)
                .createNarration(ignored -> description.copy())
                .tooltip(Tooltip.create(description))
                .build();
        option.active = !overflow && !missing;
        addRenderableWidget(option);
    }

    private void select(Choice choice) {
        if (!ensureSession()) return;
        ItemReplacement.Result result = ItemReplacement.replace(list, source, choice.id(), displayMultiplier);
        if (result == ItemReplacement.Result.OVERFLOW) {
            error = Component.translatable("gui.resourcetracker.edit.replace_overflow", TrackerConfig.MAX_TARGET_COUNT);
            init();
        } else if (result == ItemReplacement.Result.MISSING) {
            error = Component.translatable("gui.resourcetracker.edit.replace_missing");
            init();
        } else {
            afterReplace.run();
            onClose();
        }
    }

    private boolean ensureSession() {
        if (minecraft != null && level != null && minecraft.level == level
                && minecraft.player != null && minecraft.player.isAlive()
                && Objects.equals(contextKey, TrackerConfig.getActiveContextKey())) return true;
        if (minecraft != null) VersionCompat.setScreen(minecraft, null);
        return false;
    }

    @Override
    public void tick() {
        if (ensureSession()) super.tick();
    }

    @Override
    public void onClose() {
        if (ensureSession()) super.onClose();
    }
}
