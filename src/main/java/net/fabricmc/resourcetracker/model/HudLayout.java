package net.fabricmc.resourcetracker.model;

/** Dimensions of the visible rows and header, independent of the card's position. */
public record HudLayout(int rowCount, int columnWidth, int headerWidth, int rowHeight) {
    public static final int PADDING = 4;
    public static final int HEADER_HEIGHT = 16;
    public static final int BOTTOM_PADDING = 2;
    public static final int ROW_TOP = HEADER_HEIGHT - PADDING;
    public static final int ICON_SIZE = 16;
    public static final int COLUMN_GAP = 8;
    private static final int REFERENCE_HEIGHT = 360;

    /**
     * Minecraft's large GUI steps can leave as few as 240 logical pixels of height.
     * Keep Auto proportional to viewport height, independent of changes to the
     * number of digits or visible rows. Rounding first makes window resizing jump.
     */
    public static float autoScale(int height) {
        return Math.clamp((float) height / REFERENCE_HEIGHT, 2f / 3, 1f);
    }

    public Resolved resolve(int fixedColumns, double x, double y, float scale,
                            int viewportWidth, int viewportHeight) {
        if (fixedColumns > 0 || rowCount == 0 || viewportWidth <= 0 || viewportHeight <= 0) {
            Grid grid = grid(rowCount == 0 ? 1 : Math.max(1, fixedColumns));
            return new Resolved(grid, grid.placement(x, y, scale, viewportWidth, viewportHeight));
        }

        double desiredX = Double.isFinite(x) ? x : 0;
        double desiredY = Double.isFinite(y) ? y : 0;
        Grid bestGrid = null;
        HudPlacement bestPlacement = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        int columns = 1;
        while (true) {
            Grid grid = grid(columns);
            HudPlacement placement = grid.placement(desiredX, desiredY, scale, viewportWidth, viewportHeight);
            double shiftX = placement.x() - desiredX;
            double shiftY = placement.y() - desiredY;
            double distance = shiftX * shiftX + shiftY * shiftY;
            if (bestPlacement == null || placement.scale() > bestPlacement.scale()
                    || (placement.scale() == bestPlacement.scale() && distance < bestDistance)) {
                bestGrid = grid;
                bestPlacement = placement;
                bestDistance = distance;
                // A single column that fits stays a list, even when dragged against the bottom edge.
                if (placement.scale() == scale && (columns == 1 || distance == 0)) break;
            }

            // More columns at the same height only increase width. At equal scale,
            // their valid origins are a subset of the narrower card's origins.
            int quotient = grid.itemsPerColumn() - 1;
            if (quotient == 0) break;
            columns = (rowCount - 1) / quotient + 1;
        }
        return new Resolved(bestGrid, bestPlacement);
    }

    private Grid grid(int columns) {
        int rows = rowCount == 0 ? 0 : 1 + (rowCount - 1) / columns;
        int width = Math.max(headerWidth, columns * columnWidth + (columns - 1) * COLUMN_GAP);
        return new Grid(columns, rows, columns == 1 ? width : columnWidth,
                width - PADDING, ROW_TOP + rows * rowHeight + BOTTOM_PADDING);
    }

    public record Grid(int columns, int itemsPerColumn, int columnWidth, int right, int bottom) {
        /** Include the positioning screen's outline in the viewport fit. */
        public HudPlacement placement(double x, double y, float scale, int viewportWidth, int viewportHeight) {
            return HudPlacement.resolve(x, y, scale, -PADDING - 1, -PADDING - 1,
                    right + 1, bottom + 1, viewportWidth, viewportHeight);
        }
    }

    public record Resolved(Grid grid, HudPlacement placement) { }
}
