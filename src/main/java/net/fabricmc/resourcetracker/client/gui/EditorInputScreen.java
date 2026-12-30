package net.fabricmc.resourcetracker.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Thin input adapter; native navigation and narration stay with Screen. */
abstract class EditorInputScreen extends EditorScreenBase {
    protected EditorInputScreen(Component title) { super(title); }

    @Override public void renderBackground(GuiGraphics context, int mouseX, int mouseY, float delta) {
        if (!drawEditorBackground(context::fill)) super.renderBackground(context, mouseX, mouseY, delta);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        return (button == InputConstants.MOUSE_BUTTON_RIGHT && editorRightClicked(x, y))
                || super.mouseClicked(x, y, button)
                || (button == InputConstants.MOUSE_BUTTON_LEFT && editorLeftClicked(x, y));
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        return (button == InputConstants.MOUSE_BUTTON_LEFT && editorLeftReleased(x, y))
                || super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return dispatchEditorKey(keyCode, (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0,
                (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0,
                () -> super.keyPressed(keyCode, scanCode, modifiers));
    }

    @Override public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        releaseEditorKey(keyCode);
        return super.keyReleased(keyCode, scanCode, modifiers);
    }
}
