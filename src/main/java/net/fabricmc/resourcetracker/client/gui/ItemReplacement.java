package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.client.ResourceTrackerClient;
import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.fabricmc.resourcetracker.config.TrackerHistory;

/** Changes resource intent without saving, including lists still being drafted. */
public final class ItemReplacement {
    public enum Result { REPLACED, UNCHANGED, OVERFLOW, MISSING }
    record Preview(Result result, TrackerConfig.TrackedItem existing, ReplacementOutcome outcome) { }

    private ItemReplacement() { }

    public static Result replace(TrackerConfig.TrackingList list, TrackerConfig.TrackedItem source, String itemId) {
        return replace(list, source, itemId, 1);
    }

    /** Draft counts stay at one copy; validate the visible combined target before mutating. */
    public static Result replace(TrackerConfig.TrackingList list, TrackerConfig.TrackedItem source, String itemId,
                                 int displayMultiplier) {
        Preview preview = preview(list, source, itemId, displayMultiplier);
        if (preview.result() != Result.REPLACED) return preview.result();
        var existing = preview.existing();
        var outcome = preview.outcome();

        TrackerHistory.record(list);
        if (existing == null) {
            // A different item needs fresh runtime caches and collected acknowledgement.
            TrackerConfig.TrackedItem replacement = new TrackerConfig.TrackedItem(itemId, (int) outcome.baseTarget());
            replacement.pinned = outcome.keepsPin();
            list.items.set(list.items.indexOf(source), replacement);
        } else {
            existing.setTargetCount((int) outcome.baseTarget());
            existing.manuallyCollectedTarget = 0;
            existing.pinned = outcome.keepsPin();
            list.items.remove(source);
        }
        ResourceTrackerClient.invalidateTargetItemCache();
        return Result.REPLACED;
    }

    static Preview preview(TrackerConfig.TrackingList list, TrackerConfig.TrackedItem source, String itemId,
                           int displayMultiplier) {
        if (!list.items.contains(source)) return new Preview(Result.MISSING, null, null);
        if (itemId.equals(source.itemId)) return new Preview(Result.UNCHANGED, null, null);
        TrackerConfig.TrackedItem existing = list.items.stream()
                .filter(item -> itemId.equals(item.itemId)).findFirst().orElse(null);
        var outcome = new ReplacementOutcome(existing == null ? 0 : existing.targetCount,
                source.targetCount, displayMultiplier,
                source.isManuallyCollected() || existing != null && existing.isManuallyCollected(),
                source.pinned || existing != null && existing.pinned);
        return new Preview(outcome.overflow() ? Result.OVERFLOW : Result.REPLACED, existing, outcome);
    }
}
