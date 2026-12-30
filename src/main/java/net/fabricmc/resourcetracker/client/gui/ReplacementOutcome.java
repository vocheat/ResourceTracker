package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.config.TrackerConfig;
import net.minecraft.network.chat.Component;

/** Result of replacing one or more goals, with quantities stored per copy. */
public record ReplacementOutcome(long existingCount, long incomingCount, int displayMultiplier,
                                 boolean clearsManualMark, boolean keepsPin) {
    public long baseTarget() {
        return existingCount + incomingCount;
    }

    public long shownExisting() {
        return existingCount * displayMultiplier;
    }

    public long shownIncoming() {
        return incomingCount * displayMultiplier;
    }

    public long shownTarget() {
        return baseTarget() * displayMultiplier;
    }

    public boolean overflow() {
        return displayMultiplier < 1 || baseTarget() < 1 || baseTarget() > TrackerConfig.MAX_TARGET_COUNT / displayMultiplier;
    }

    Component quantity() {
        return existingCount > 0
                ? Component.translatable("gui.resourcetracker.replacement.sum", shownExisting(), shownIncoming(), shownTarget())
                : Component.translatable("gui.resourcetracker.item_picker.quantity", shownIncoming());
    }

    Component effects() {
        var text = Component.empty();
        if (clearsManualMark) text.append(Component.translatable("gui.resourcetracker.replacement.mark_clears"));
        if (clearsManualMark && keepsPin) text.append(" · ");
        if (keepsPin) text.append(Component.translatable("gui.resourcetracker.replacement.pin_kept"));
        return text;
    }

    static Component overLimit() {
        return Component.translatable("gui.resourcetracker.replacement.over_limit", TrackerConfig.MAX_TARGET_COUNT);
    }
}
