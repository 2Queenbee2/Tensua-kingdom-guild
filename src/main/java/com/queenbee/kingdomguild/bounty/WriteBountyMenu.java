package com.queenbee.kingdomguild.bounty;

import com.queenbee.kingdomguild.ModMenus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Writing a bounty: 3 reward slots (held in escrow on the paper once signed) above the player's inventory. */
public class WriteBountyMenu extends AbstractContainerMenu {
    public static final int REWARD_SLOTS = 3;
    public final Container rewards = new SimpleContainer(REWARD_SLOTS);

    public WriteBountyMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) { this(id, inv); }

    public WriteBountyMenu(int id, Inventory inv) {
        super(ModMenus.WRITE_BOUNTY.get(), id);
        for (int i = 0; i < REWARD_SLOTS; i++) addSlot(new Slot(rewards, i, 62 + i * 18, 92));
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 124 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 8 + c * 18, 182));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < REWARD_SLOTS) {
            if (!moveItemStackTo(stack, REWARD_SLOTS, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, REWARD_SLOTS, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) { return player.isAlive(); }

    @Override
    public void removed(Player player) {
        super.removed(player);
        clearContainer(player, rewards); // unsigned: give everything back
    }
}
