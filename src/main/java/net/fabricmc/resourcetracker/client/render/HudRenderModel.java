package net.fabricmc.resourcetracker.client.render;

import net.fabricmc.resourcetracker.model.HudLayout;
import net.fabricmc.resourcetracker.model.HudPlacement;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Immutable, precomputed draw data for one HUD tracking list.
 */
public final class HudRenderModel {
    private final HudLayout.Grid grid;
    public final String title;
    public final Component titleComponent;
    public final int titleColor;
    public final int backgroundColor;
    public final int backgroundMinX;
    public final int backgroundMinY;
    public final int backgroundMaxX;
    public final int backgroundMaxY;
    public final boolean showIcons;
    public final int columns;
    public final int itemsPerColumn;
    public final List<Row> rows;
    public final List<Fill> fills;
    public final String summary;
    public final int summaryX;
    public final int summaryColor;

    HudRenderModel(
            String title,
            int titleColor,
            int backgroundColor,
            HudLayout.Grid grid,
            boolean showIcons,
            List<Row> rows,
            List<Fill> fills,
            String summary,
            int summaryX,
            int summaryColor
    ) {
        this.grid = grid;
        this.title = title;
        this.titleComponent = Component.literal(title).withStyle(ChatFormatting.BOLD);
        this.titleColor = titleColor;
        this.backgroundColor = backgroundColor;
        this.backgroundMinX = -HudLayout.PADDING;
        this.backgroundMinY = -HudLayout.PADDING;
        this.backgroundMaxX = grid.right();
        this.backgroundMaxY = grid.bottom();
        this.showIcons = showIcons;
        this.columns = grid.columns();
        this.itemsPerColumn = grid.itemsPerColumn();
        this.rows = List.copyOf(rows);
        this.fills = List.copyOf(fills);
        this.summary = summary;
        this.summaryX = summaryX;
        this.summaryColor = summaryColor;
    }

    /** Include the positioning outline so rendering and dragging always use the same edges. */
    public HudPlacement placement(double x, double y, float scale, int viewportWidth, int viewportHeight) {
        return grid.placement(x, y, scale, viewportWidth, viewportHeight);
    }

    /** Precomputed panels, borders and progress strips; no inventory work during rendering. */
    public record Fill(int left, int top, int right, int bottom, int color) {}

    public static final class Row {
        public final ItemStack stack;
        public final int itemX;
        public final int itemY;
        public final String nameText;
        public final int nameX;
        public final int nameY;
        public final int nameColor;
        public final String countText;
        public final int countX;
        public final int countY;
        public final int countColor;
        public final boolean completed;

        Row(
                ItemStack stack,
                int itemX,
                int itemY,
                String nameText,
                int nameX,
                int nameY,
                int nameColor,
                String countText,
                int countX,
                int countY,
                int countColor,
                boolean completed
        ) {
            this.stack = stack;
            this.itemX = itemX;
            this.itemY = itemY;
            this.nameText = nameText;
            this.nameX = nameX;
            this.nameY = nameY;
            this.nameColor = nameColor;
            this.countText = countText;
            this.countX = countX;
            this.countY = countY;
            this.countColor = countColor;
            this.completed = completed;
        }
    }
}
