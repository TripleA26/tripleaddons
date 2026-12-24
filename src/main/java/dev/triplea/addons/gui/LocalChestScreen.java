package dev.triplea.addons.gui;

import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/** A chest the server knows nothing about: its clicks stay here. In Java because the game gives a null slot when you click outside. */
public abstract class LocalChestScreen extends ContainerScreen {

    protected LocalChestScreen(ChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void slotClicked(Slot slot, int index, int button, ContainerInput input) {
        if (slot != null) chestClicked(index, button, input);
    }

    protected abstract void chestClicked(int index, int button, ContainerInput input);
}
