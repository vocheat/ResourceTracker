package net.fabricmc.resourcetracker.mixin;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Minecraft 26.4 derives the hovered slot from slot widgets instead of a cached field. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
    @Invoker("getHoveredSlot")
    SlotWidget resourcetracker$getHoveredSlotWidget();
}
