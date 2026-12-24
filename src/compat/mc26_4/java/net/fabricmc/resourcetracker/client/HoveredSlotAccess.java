package net.fabricmc.resourcetracker.client;

import net.fabricmc.resourcetracker.mixin.ContainerScreenAccessor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.Slot;

/** Minecraft 26.4 exposes the hovered slot as a widget wrapping the menu's slot. */
final class HoveredSlotAccess {
    private HoveredSlotAccess() { }

    static Slot get(Screen screen) {
        if (!(screen instanceof ContainerScreenAccessor accessor)) return null;
        SlotWidget widget = accessor.resourcetracker$getHoveredSlotWidget();
        return widget == null ? null : widget.slot();
    }
}
