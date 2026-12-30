package net.fabricmc.resourcetracker.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class HudLayoutRegression {
    public static void main(String[] args) {
        singleColumnAtEveryEdge();
        compactAtLargeGuiScales();
        overflowStillUsesColumns();
        visibleRowsCanDisappearAndReturn();
        fixedColumnsKeepTheirShape();
        measuredTextAndViewportAffectFit();
        groupedSearchMatchesExhaustiveSearch();
        System.out.println("HUD layout regression checks passed");
    }

    private static void singleColumnAtEveryEdge() {
        HudLayout garden = new HudLayout(12, 159, 84, HudLayout.ICON_SIZE);
        HudLayout.Resolved start = garden.resolve(0, 10, 10, 1, 640, 360);
        layout(start, 1, 12, 1, 10, 10);
        for (int x : new int[]{0, 10, 500, 639}) {
            for (int y : new int[]{0, 10, 240, 359}) {
                var placed = garden.resolve(0, x, y, 1, 640, 360);
                check(placed.grid().equals(start.grid()) && placed.placement().scale() == 1,
                        "dragging cannot turn a fitting list into a strip");
                inside(placed.placement(), 640, 360);
                if (y == 359) check(placed.placement().bottom() == 360, "flush with bottom edge");
                if (x == 639) check(placed.placement().right() == 640, "flush with right edge");
            }
        }
    }

    private static void compactAtLargeGuiScales() {
        HudLayout garden = new HudLayout(12, 159, 84, HudLayout.ICON_SIZE);
        check(HudLayout.autoScale(360) == 1, "full-sized font at 1080p, GUI 3");
        check(HudLayout.autoScale(270) == 0.75f, "whole pixels at 1080p, GUI 4");
        check(HudLayout.autoScale(240) == 2f / 3, "whole pixels at 1440p, GUI 6");
        HudLayout eighteen = shortRows(18);
        for (int h = 200; h < 450; h++) {
            float delta = HudLayout.autoScale(h + 1) - HudLayout.autoScale(h);
            check(delta >= 0 && delta < 0.003f, "one-pixel resize must not jump at height " + h);
            if (h >= 240) check(eighteen.resolve(0, 10, 10, HudLayout.autoScale(h), 640, h)
                    .grid().columns() == 1, "growing the window must not split 18 rows at height " + h);
        }
        for (int[] viewport : new int[][]{{640,360},{480,270},{427,240},{320,240},{512,285}}) {
            int width = viewport[0], height = viewport[1];
            float scale = HudLayout.autoScale(height);
            var result = garden.resolve(0, 10, 10, scale, width, height);
            layout(result, 1, 12, scale, 10, 10);
            HudPlacement card = result.placement();
            check((card.right() - card.left()) * (card.bottom() - card.top()) < width * height * 0.20,
                    "twelve ordinary goals occupy less than a fifth of the viewport");
            check(card.right() < width / 2.0 - 8, "default position leaves the crosshair free");
        }
    }

    private static void overflowStillUsesColumns() {
        HudLayout longList = shortRows(30);
        var top = longList.resolve(0, 10, 10, 1, 480, 300);
        layout(top, 2, 15, 1, 10, 10);
        var lowerLeft = longList.resolve(0, 10, 260, 1, 480, 300);
        var lowerRight = longList.resolve(0, 430, 260, 1, 480, 300);
        check(lowerLeft.grid().columns() > lowerRight.grid().columns(),
                "when one column cannot fit, use the space alongside the requested position");
        check(lowerRight.placement().scale() == 1, "preserve readability when multiple columns fit");
        inside(lowerLeft.placement(), 480, 300);
        inside(lowerRight.placement(), 480, 300);
    }

    private static void visibleRowsCanDisappearAndReturn() {
        List<ResourceState> goals = new ArrayList<>();
        for (int i = 0; i < 12; i++) goals.add(new ResourceState("item" + i, 1));
        int savedX = 10, savedY = 260;
        HudLayout.Resolved start = visibleGoals(goals).resolve(0, savedX, savedY, 1, 480, 300);
        for (int i = 0; i < 7; i++) goals.get(i).cachedCount = 1;
        layout(visibleGoals(goals).resolve(0, savedX, savedY, 1, 480, 300),
                1, 5, 1, 10, 285 - 5 * HudLayout.ICON_SIZE);
        for (ResourceState goal : goals) goal.cachedCount = 1;
        layout(visibleGoals(goals).resolve(0, savedX, savedY, 1, 480, 300), 1, 0, 1, 10, 260);
        for (ResourceState goal : goals) goal.cachedCount = 0;
        check(visibleGoals(goals).resolve(0, savedX, savedY, 1, 480, 300).equals(start),
                "the original requested origin and shape return when the rows are visible again");
    }

    private static void fixedColumnsKeepTheirShape() {
        HudLayout twelve = shortRows(12);
        for (int columns = 1; columns <= 5; columns++) {
            HudLayout.Resolved fixed = twelve.resolve(columns, 430, 260, 1.25f, 480, 300);
            check(fixed.grid().columns() == columns && fixed.grid().itemsPerColumn() == (12 + columns - 1) / columns,
                    "manual columns maintain their configured grid " + columns);
            check(fixed.placement().equals(fixed.grid().placement(430, 260, 1.25f, 480, 300)),
                    "the fixed model and its final placement use identical bounds");
            inside(fixed.placement(), 480, 300);
        }
    }

    private static void measuredTextAndViewportAffectFit() {
        HudLayout shortRows = shortRows(30);
        HudLayout wideHeader = new HudLayout(30, 84, 590, HudLayout.ICON_SIZE);
        HudLayout wideRows = new HudLayout(30, 236, 84, 12);
        HudLayout.Resolved baseline = shortRows.resolve(0, 10, 260, 1, 480, 300);
        HudLayout.Resolved wide = wideHeader.resolve(0, 10, 260, 1, 480, 300);
        check(wide.placement().scale() < baseline.placement().scale(), "title and summary contribute to fit");
        check(wideRows.resolve(0, 10, 260, 1, 480, 300).grid().columns() != baseline.grid().columns(),
                "row text width and icon setting change the viable layouts");
        check(shortRows.resolve(0, 10, 260, 1, 640, 300).grid().columns() != baseline.grid().columns(),
                "wider viewport admits a wider layout");
        inside(wide.placement(), 480, 300);
        check(shortRows.resolve(0, 10, 260, 1, 0, 300).placement().scale() == 0, "empty viewport has no card");
    }

    private static void groupedSearchMatchesExhaustiveSearch() {
        Random random = new Random(68262);
        float[] scales = {0.2f, 0.5f, 0.875f, 1, 1.25f, 3};
        for (int i = 0; i < 1500; i++) {
            int width = random.nextInt(1, 801), height = random.nextInt(1, 651);
            double x = random.nextInt(-20, width + 20) + random.nextDouble();
            double y = random.nextInt(-20, height + 20) + random.nextDouble();
            float scale = scales[random.nextInt(scales.length)];
            HudLayout layout = new HudLayout(random.nextInt(1, 135), random.nextInt(84, 324),
                    random.nextInt(50, 800), random.nextBoolean() ? HudLayout.ICON_SIZE : 12);
            HudLayout.Resolved result = layout.resolve(0, x, y, scale, width, height);
            HudLayout.Resolved expected = exhaustive(layout, x, y, scale, width, height);
            check(result.equals(expected), "grouped solver matches exhaustive fit for " + layout + ": " + result + " vs " + expected);
            inside(result.placement(), width, height);
        }
    }

    private static HudLayout.Resolved exhaustive(HudLayout layout, double x, double y, float scale, int width, int height) {
        HudLayout.Resolved best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int columns = 1; columns <= layout.rowCount(); columns++) {
            int rows = (int) Math.ceil((double) layout.rowCount() / columns);
            int cardWidth = Math.max(layout.headerWidth(), columns * layout.columnWidth() + (columns - 1) * 8);
            int columnWidth = columns == 1 ? cardWidth : layout.columnWidth();
            HudLayout.Grid grid = new HudLayout.Grid(columns, rows, columnWidth, cardWidth - 4, 14 + rows * layout.rowHeight());
            HudPlacement point = grid.placement(x, y, scale, width, height);
            if (columns == 1 && point.scale() == scale) return new HudLayout.Resolved(grid, point);
            double distance = Math.pow(point.x() - x, 2) + Math.pow(point.y() - y, 2);
            if (best == null || point.scale() > best.placement().scale()
                    || (point.scale() == best.placement().scale() && distance < bestDistance)) {
                best = new HudLayout.Resolved(grid, point);
                bestDistance = distance;
            }
        }
        return best;
    }

    private static HudLayout visibleGoals(List<ResourceState> goals) {
        return shortRows(HudSelection.select(goals, true, true, 0).rows().size());
    }

    private static HudLayout shortRows(int rows) {
        return new HudLayout(rows, 84, 84, HudLayout.ICON_SIZE);
    }

    private static void layout(HudLayout.Resolved result, int columns, int rows, float scale, float x, float y) {
        HudPlacement placement = result.placement();
        check(result.grid().columns() == columns && result.grid().itemsPerColumn() == rows
                && placement.scale() == scale && placement.x() == x && placement.y() == y,
                "unexpected HUD layout: " + result);
    }

    private static void inside(HudPlacement placement, int width, int height) {
        check(placement.left() >= 0 && placement.top() >= 0 && placement.right() <= width && placement.bottom() <= height,
                "card must stay in the viewport: " + placement);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
