package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Preview and explicitly apply shape-preserving wood replacement in editors and area drafts. */
public final class FamilyReplacementScreen extends PagedDataScreen {
    private final TrackerConfig.TrackingList list;
    private final int displayMultiplier;
    private final ClientLevel level;
    private final String contextKey;
    private FamilyReplacement.Family source;
    private FamilyReplacement.Family target;
    private Component error;

    public FamilyReplacementScreen(Screen parent, TrackerConfig.TrackingList list) {
        this(parent, list, 1);
    }

    public FamilyReplacementScreen(Screen parent, TrackerConfig.TrackingList list, int displayMultiplier) {
        super(parent, Component.translatable("gui.resourcetracker.family.title"));
        this.list = list;
        this.displayMultiplier = displayMultiplier;
        this.level = Minecraft.getInstance().level;
        this.contextKey = TrackerConfig.getActiveContextKey();
        List<FamilyReplacement.Family> sources = FamilyReplacement.sourceFamilies(list);
        if (!sources.isEmpty()) source = sources.getFirst();
        if (source != null) target = targetFamilies().stream().findFirst().orElse(null);
    }

    @Override
    protected void init() {
        layout(0);
        showPanel();
        int half = (contentWidth - 6) / 2;
        Component from = Component.translatable("gui.resourcetracker.family.from", familyName(source));
        Component to = Component.translatable("gui.resourcetracker.family.to", familyName(target));
        boolean narrow = Math.max(font.width(from), font.width(to)) > half - 8;
        button(from, left, 32, narrow ? contentWidth : half, b -> choose(true)).active = source != null;
        button(to,
                narrow ? left : left + half + 6, narrow ? 58 : 32,
                narrow ? contentWidth : half, b -> choose(false)).active = source != null;
        FamilyReplacement.Preview preview = FamilyReplacement.preview(list, source, target, displayMultiplier);
        long quantity = preview.rows().stream().filter(FamilyReplacement.Row::matched)
                .mapToLong(row -> (long) row.count() * displayMultiplier).sum();
        int y = narrow ? 84 : 58;
        label(Component.translatable("gui.resourcetracker.family.compact_summary", preview.matched(), quantity),
                left, y, contentWidth).setTooltip(Tooltip.create(Component.translatable("gui.resourcetracker.family.hint")));
        y += 14;
        if (preview.unmatched() > 0) {
            y = wrappedLabel(Component.translatable("gui.resourcetracker.family.unchanged_summary", preview.unmatched()),
                    left, y, contentWidth, 0xFFFFBB77);
        }
        if (error != null || preview.overflow()) {
            Component message = error != null ? error : ReplacementOutcome.overLimit();
            y = wrappedLabel(message, left, y + 2, contentWidth, UiTheme.DANGER);
        }
        rowTop = y + 4;
        boolean hasEffects = preview.outcomes().values().stream()
                .anyMatch(outcome -> outcome.clearsManualMark() || outcome.keepsPin() || outcome.overflow());
        int rowHeight = hasEffects ? 40 : 28;
        pageSize = Math.max(1, (height - rowTop - 54) / rowHeight);
        List<FamilyReplacement.Row> rows = new ArrayList<>(preview.rows());
        rows.sort(Comparator.comparing(FamilyReplacement.Row::matched).reversed());
        pagination(rows.size());
        for (int i = page * pageSize; i < Math.min(rows.size(), (page + 1) * pageSize); i++) {
            addRow(rows.get(i), preview, rowTop + (i % pageSize) * rowHeight);
        }
        if (rows.isEmpty()) label(Component.translatable("gui.resourcetracker.family.empty"),
                left, rowTop + 4, contentWidth);
        button(CommonComponents.GUI_CANCEL, left, height - 26, half, b -> onClose());
        var apply = button(Component.translatable("gui.resourcetracker.family.apply"), left + half + 6,
                height - 26, half, b -> apply());
        apply.active = preview.matched() > 0 && !preview.overflow();
        apply.setTooltip(Tooltip.create(preview.overflow() ? ReplacementOutcome.overLimit()
                : Component.translatable("gui.resourcetracker.family.apply_hint")));
    }

    private void addRow(FamilyReplacement.Row row, FamilyReplacement.Preview preview, int y) {
        Component name = itemName(row.sourceId());
        if (!row.matched()) {
            Component count = Component.translatable("gui.resourcetracker.item_picker.quantity", (long) row.count() * displayMultiplier);
            Component status = Component.translatable("gui.resourcetracker.family.no_counterpart");
            label(name.copy().append(" · ").append(count), left, y, contentWidth);
            label(status, left + 6, y + 12, contentWidth - 6).setTextColorUneditable(0xFFFFBB77);
            return;
        }
        ReplacementOutcome outcome = preview.outcomes().get(row.targetId());
        Component change = name.copy().append(" → ").append(itemName(row.targetId()));
        Component count = outcome.quantity();
        Component effects = outcome.overflow() ? ReplacementOutcome.overLimit() : outcome.effects();
        var full = change.copy().append("\n").append(count);
        if (!effects.getString().isEmpty()) {
            full.append("\n").append(effects);
            label(effects, left + 6, y + 24, contentWidth - 6)
                    .setTextColorUneditable(outcome.overflow() ? UiTheme.DANGER : UiTheme.MUTED);
        }
        label(change, left, y, contentWidth).setTooltip(Tooltip.create(full));
        var quantity = label(count, left + 6, y + 12, contentWidth - 6);
        quantity.setTextColorUneditable(UiTheme.MUTED);
        quantity.setTooltip(Tooltip.create(full));
    }

    private List<FamilyReplacement.Family> targetFamilies() {
        return Arrays.stream(FamilyReplacement.Family.values()).filter(family -> family != source
                && FamilyReplacement.exists(family.planksId())).toList();
    }

    private void choose(boolean choosingSource) {
        if (!ensureSession()) return;
        List<FamilyReplacement.Family> choices = choosingSource ? FamilyReplacement.sourceFamilies(list)
                : targetFamilies();
        Consumer<FamilyReplacement.Family> select = family -> {
            if (!ensureSession()) return;
            if (choosingSource) {
                var previous = source;
                source = family;
                if (source == target || target == null) {
                    var destinations = targetFamilies();
                    target = previous != null && destinations.contains(previous)
                            ? previous : destinations.stream().findFirst().orElse(null);
                }
            } else target = family;
            page = 0;
            error = null;
        };
        VersionCompat.setScreen(minecraft, new ChoiceScreen<>(this,
                Component.translatable("gui.resourcetracker.family.choose"), choices, choosingSource ? source : target,
                FamilyReplacementScreen::familyName, select) {
            @Override public void tick() { if (ensureSession()) super.tick(); }
            @Override public void onClose() { if (ensureSession()) super.onClose(); }
        });
    }

    private void apply() {
        if (!ensureSession()) return;
        FamilyReplacement.Result result = FamilyReplacement.replace(list, source, target, displayMultiplier);
        if (result == FamilyReplacement.Result.OVERFLOW) {
            error = ReplacementOutcome.overLimit();
            init();
        } else onClose();
    }

    private static Component familyName(FamilyReplacement.Family family) {
        return family == null ? Component.translatable("gui.resourcetracker.family.none")
                : Component.translatable("gui.resourcetracker.wood.species." + family.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static Component itemName(String id) {
        var item = VersionCompat.getItem(id);
        return item == null || item == Items.AIR
                ? Component.literal(id) : Component.literal(VersionCompat.getItemName(item));
    }

    private boolean ensureSession() {
        if (minecraft != null && level != null && minecraft.level == level
                && minecraft.player != null && minecraft.player.isAlive()
                && Objects.equals(contextKey, TrackerConfig.getActiveContextKey())) return true;
        if (minecraft != null) VersionCompat.setScreen(minecraft, null);
        return false;
    }

    @Override public void tick() { if (ensureSession()) super.tick(); }
    @Override public void onClose() { if (ensureSession()) super.onClose(); }

}
