package net.fabricmc.resourcetracker.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

/** Thin input adapter; native navigation and narration stay with Screen. */
abstract class EditorInputScreen extends EditorScreenBase {
    protected EditorInputScreen(Component title) { super(title); }

    @Override public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (!drawEditorBackground(context::fill)) super.extractBackground(context, mouseX, mouseY, delta);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && editorRightClicked(event.x(), event.y()))
                || super.mouseClicked(event, doubleClick)
                || (event.button() == InputConstants.MOUSE_BUTTON_LEFT && editorLeftClicked(event.x(), event.y()));
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        return (event.button() == InputConstants.MOUSE_BUTTON_LEFT && editorLeftReleased(event.x(), event.y()))
                || super.mouseReleased(event);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        int command = editorCommand(event.key());
        return dispatchEditorKey(command, event.key(), event.hasShiftDown(), event.hasControlDown(), () -> super.keyPressed(event));
    }

    @Override public boolean keyReleased(KeyEvent event) {
        releaseEditorKey(editorCommand(event.key()));
        return super.keyReleased(event);
    }

    private static int editorCommand(int key) {
        // SDL supplies physical scancodes; the shared editor uses legacy command codes.
        return switch (key) {
            case InputConstants.KEY_SPACE -> 32;
            case InputConstants.KEY_Z -> 90;
            case InputConstants.KEY_ESCAPE -> 256;
            case InputConstants.KEY_RETURN -> 257;
            case InputConstants.KEY_DOWN -> 264;
            case InputConstants.KEY_UP -> 265;
            case InputConstants.KEY_PAGEUP -> 266;
            case InputConstants.KEY_PAGEDOWN -> 267;
            case InputConstants.KEY_NUMPADENTER -> 335;
            default -> -1;
        };
    }
}
