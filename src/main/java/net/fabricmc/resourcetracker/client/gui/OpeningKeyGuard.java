package net.fabricmc.resourcetracker.client.gui;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

/** Blocks the physical key that opened a confirmation until that key is released. */
public interface OpeningKeyGuard {
    int openingKey();

    void releaseOpeningKey();

    default boolean blocksOpeningKey(int key) {
        return key >= 0 && key == openingKey();
    }

    default void releaseOpeningKey(int key) {
        if (blocksOpeningKey(key)) releaseOpeningKey();
    }

    final class Confirmation extends ConfirmScreen implements OpeningKeyGuard {
        private int openingKey;

        Confirmation(BooleanConsumer callback, Component title, Component message, int openingKey) {
            super(callback, title, message);
            this.openingKey = openingKey;
        }

        @Override public int openingKey() { return openingKey; }
        @Override public void releaseOpeningKey() { openingKey = -1; }
    }
}
