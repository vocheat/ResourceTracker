package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.model.ResourceState;

public final class QuickAddRegression {
    public static void main(String[] args) {
        ResourceState workshop = new ResourceState("minecraft:oak_planks", 64);
        workshop.toggleCollected();
        var increased = QuickAddPreview.calculate("24", workshop, 88);
        check(increased.addition() == 24 && increased.target() == 88, "64 + 24 gives 88");
        check(increased.clearsManualMark() && increased.enoughInInventory(), "stock can cover the new target when the mark is cleared");
        check(!QuickAddPreview.calculate("25", workshop, 88).enoughInInventory(), "inventory is compared to the full target");
        check(workshop.targetCount == 64 && workshop.isManuallyCollected(), "the preview never changes a list");

        ResourceState garden = new ResourceState("minecraft:oak_planks", 16);
        var switched = QuickAddPreview.calculate("24", garden, 40);
        check(switched.target() == 40 && !switched.clearsManualMark() && switched.enoughInInventory(), "preview follows the destination");
        var newRow = QuickAddPreview.calculate("24", null, 24);
        check(newRow.target() == 24 && !newRow.clearsManualMark() && newRow.enoughInInventory(), "new row has no previous target");

        for (String invalid : new String[]{"", "0", "-1", "abc", "2147483648", "10000000000"}) {
            var preview = QuickAddPreview.calculate(invalid, workshop, Integer.MAX_VALUE);
            check(preview.addition() <= 0 && !preview.clearsManualMark() && !preview.enoughInInventory(), "invalid addition: " + invalid);
        }
        var limit = QuickAddPreview.calculate("2147483583", workshop, Integer.MAX_VALUE);
        check(limit.target() == Integer.MAX_VALUE && limit.enoughInInventory(), "maximum count still fits");
        var overflow = QuickAddPreview.calculate("2147483584", workshop, Integer.MAX_VALUE);
        check(overflow.target() == (long) Integer.MAX_VALUE + 1 && !overflow.clearsManualMark()
                && !overflow.enoughInInventory(), "total overflow is detected before casting");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
