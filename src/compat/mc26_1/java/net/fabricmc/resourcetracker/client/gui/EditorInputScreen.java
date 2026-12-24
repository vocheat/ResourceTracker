package net.fabricmc.resourcetracker.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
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

    @Override public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (!drawEditorBackground(context::fill)) super.extractBackground(context, mouseX, mouseY, delta);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && editorRightClicked(event.x(), event.y()))
                || super.mouseClicked(event, doubleClick);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        return editorKeyPressed(event.key()) || super.keyPressed(event);
    }
}
