package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.model.ResourceState;

/** Calculates the effect of increasing a target without changing the existing row. */
record QuickAddPreview(int addition, long target, boolean clearsManualMark, boolean enoughInInventory) {
    static final int MAX_AMOUNT_LENGTH = 10;

    static QuickAddPreview calculate(String quantity, ResourceState existing, int inventoryCount) {
        int addition = parseQuantity(quantity);
        long target = (long) addition + (existing == null ? 0 : existing.targetCount);
        boolean valid = addition > 0 && target <= Integer.MAX_VALUE;
        return new QuickAddPreview(addition, target, valid && existing != null && existing.isManuallyCollected(),
                valid && inventoryCount >= target);
    }

    private static int parseQuantity(String quantity) {
        if (quantity.length() > MAX_AMOUNT_LENGTH) return 0;
        try {
            return Integer.parseInt(quantity);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
