package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.config.TrackerConfig.TrackedItem;
import net.fabricmc.resourcetracker.config.TrackerConfig.TrackingList;
import net.fabricmc.resourcetracker.config.TrackerHistory;
import net.fabricmc.resourcetracker.crafting.CraftingPlan;
import net.fabricmc.resourcetracker.crafting.CraftingRuntime;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** One destination for every way to open a material row. */
final class MaterialDetailsScreen extends PagedDataScreen {
    private final TrackingList list;
    private final String originalId;
    private final Set<String> originalSlots;
    private CraftingPlan.Result displayedPlan;

    private record Row(Component label, Runnable action, Component tooltip) { }

    MaterialDetailsScreen(Screen parent, TrackingList list, TrackedItem material) {
        super(parent, Component.literal(material.getDisplayName()));
        this.list = list;
        originalId = material.itemId;
        originalSlots = CraftingRuntime.plan(list).uses().getOrDefault(originalId, List.of()).stream()
                .map(use -> use.ingredient().key()).collect(Collectors.toUnmodifiableSet());
    }

    @Override protected TrackingList undoList() { return list; }

    @Override protected void init() {
        displayedPlan = CraftingRuntime.plan(list);
        TrackedItem material = currentMaterial();
        layout(32, material == null ? title : Component.literal(material.getDisplayName()));
        showPanel();
        List<Row> rows = new ArrayList<>();
        if (material == null) {
            addText(rows, Component.translatable("gui.resourcetracker.raw.absent"));
        } else {
            addText(rows, GatheringUi.quantityDetails(material));
            if (material.isManuallyCollected()) addText(rows, Component.translatable("gui.resourcetracker.raw.marked"));
            List<Component> uses = GatheringUi.usageDetails(list, material);
            if (!uses.isEmpty()) addText(rows, uses.getFirst());
            for (GatheringUi.Action action : GatheringUi.actions(this, list, material)) {
                rows.add(new Row(action.label(), action.apply(), action.tooltip()));
            }
            uses.stream().skip(1).forEach(use -> addText(rows, use));
            GatheringUi.materialNotes(list, material).forEach(note -> addText(rows, note));
        }
        pagination(rows.size());
        for (int i = page * pageSize; i < Math.min(rows.size(), (page + 1) * pageSize); i++) {
            Row row = rows.get(i);
            int y = rowTop + (i % pageSize) * 24;
            if (row.action() == null) label(row.label(), left, y + 4, contentWidth);
            else button(row.label().copy().append(" ›"), left, y, contentWidth, b -> row.action().run())
                    .setTooltip(Tooltip.create(row.tooltip()));
        }
        int half = (contentWidth - 6) / 2;
        button(Component.translatable("gui.resourcetracker.undo"), left, height - 26, half,
                b -> { if (TrackerHistory.undo(list)) init(); }).active = TrackerHistory.canUndo(list);
        button(Component.translatable("gui.back"), left + half + 6, height - 26, half, b -> onClose());
    }

    private void addText(List<Row> rows, Component text) {
        for (String line : RawTextScreen.wrap(font, text.getString(), contentWidth)) {
            rows.add(new Row(Component.literal(line), null, null));
        }
    }

    private TrackedItem currentMaterial() {
        List<TrackedItem> materials = list.getRawItems();
        for (TrackedItem item : materials) if (item.itemId.equals(originalId)) return item;
        if (originalSlots.isEmpty()) return null;
        // An exact ingredient selection changes the key of a flexible material row.
        List<TrackedItem> replacements = materials.stream().filter(item -> displayedPlan.uses()
                .getOrDefault(item.itemId, List.of()).stream().anyMatch(use -> originalSlots.contains(use.ingredient().key())))
                .limit(2).toList();
        return replacements.size() == 1 ? replacements.getFirst() : null;
    }

    @Override public void tick() {
        super.tick();
        if (displayedPlan != CraftingRuntime.plan(list)) init();
    }
}
