package net.fabricmc.resourcetracker.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Thin input adapter; native navigation and narration stay with Screen. */
abstract class EditorInputScreen extends Screen {
    protected EditorInputScreen(Component title) { super(title); }
    protected boolean editorKeyPressed(int keyCode) { return false; }
    protected boolean editorRightClicked(double x, double y) { return false; }

    @FunctionalInterface
    protected interface BackgroundFill {
        void draw(int left, int top, int right, int bottom, int color);
    }

    protected boolean drawEditorBackground(BackgroundFill fill) { return false; }

    @Override public void renderBackground(GuiGraphics context, int mouseX, int mouseY, float delta) {
        if (!drawEditorBackground(context::fill)) super.renderBackground(context, mouseX, mouseY, delta);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        return (button == InputConstants.MOUSE_BUTTON_RIGHT && editorRightClicked(x, y))
                || super.mouseClicked(x, y, button);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return editorKeyPressed(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
    }
}
