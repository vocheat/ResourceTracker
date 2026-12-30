package net.fabricmc.resourcetracker.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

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
        return dispatchEditorKey(event.key(), event.hasShiftDown(), event.hasControlDown(), () -> super.keyPressed(event));
    }

    @Override public boolean keyReleased(KeyEvent event) {
        releaseEditorKey(event.key());
        return super.keyReleased(event);
    }
}
