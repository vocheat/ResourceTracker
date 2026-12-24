package net.fabricmc.resourcetracker.client;

import net.fabricmc.resourcetracker.mixin.ContainerScreenAccessor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.Slot;

/** The inventory slot under the cursor; a profile whose game stores it differently overrides this class. */
final class HoveredSlotAccess {
    private HoveredSlotAccess() { }

    static Slot get(Screen screen) {
        return screen instanceof ContainerScreenAccessor accessor ? accessor.resourcetracker$getHoveredSlot() : null;
    }
}
