package net.fabricmc.resourcetracker.client.gui;

import net.fabricmc.resourcetracker.compat.VersionCompat;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/** Shared editor behavior after the profile's keyboard and pointer events have been normalized. */
abstract class EditorScreenBase extends Screen {
    private int openingKey = -1;
    private int selectionKey = -1;

    protected EditorScreenBase(Component title) { super(title); }

    protected final boolean dispatchEditorKey(int key, boolean shift, boolean control, BooleanSupplier nativeAction) {
        return dispatchEditorKey(key, key, shift, control, nativeAction);
    }

    protected final boolean dispatchEditorKey(int key, int physicalKey, boolean shift, boolean control,
                                              BooleanSupplier nativeAction) {
        if (key < 0) return nativeAction.getAsBoolean();
        if (key == openingKey) return true;
        if (key == 257 || key == 335 || key == 32) selectionKey = physicalKey;
        boolean handled;
        try {
            handled = editorKeyPressed(key, shift, control) || nativeAction.getAsBoolean();
        } finally {
            selectionKey = -1;
        }
        // Holding Enter to choose a list must not also confirm the newly focused form.
        if (handled && (key == 257 || key == 335 || key == 256) && minecraft != null
                && VersionCompat.currentScreen(minecraft) instanceof EditorScreenBase next && next != this) {
            next.openingKey = key;
        }
        return handled;
    }

    protected final int selectionKey() { return selectionKey; }

    protected final void releaseEditorKey(int key) {
        if (key == openingKey) openingKey = -1;
        editorKeyReleased(key);
    }

    @Override public void removed() {
        openingKey = -1;
        super.removed();
    }

    protected boolean editorKeyPressed(int keyCode) { return false; }
    protected boolean editorKeyPressed(int keyCode, boolean shift, boolean control) { return editorKeyPressed(keyCode); }
    protected void editorKeyReleased(int keyCode) {}
    protected boolean editorLeftClicked(double x, double y) { return false; }
    protected boolean editorLeftReleased(double x, double y) { return false; }
    protected boolean editorRightClicked(double x, double y) { return false; }

    @FunctionalInterface
    protected interface BackgroundFill {
        void draw(int left, int top, int right, int bottom, int color);
    }

    protected boolean drawEditorBackground(BackgroundFill fill) { return false; }
}
