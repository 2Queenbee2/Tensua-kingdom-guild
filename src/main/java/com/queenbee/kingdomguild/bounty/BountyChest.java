package com.queenbee.kingdomguild.bounty;

import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Each player's bounty chest (/bounty chest): a take-only double chest where bounty deliveries land
 * (gathered goods for posters, refunds, offline party shares). If it's full, items wait in a queue
 * and move in as space frees up.
 */
public final class BountyChest {
    public static final int SIZE = 54;
    private static final Map<UUID, SimpleContainer> OPEN = new HashMap<>();

    public static SimpleContainer container(MinecraftServer server, UUID player) {
        return OPEN.computeIfAbsent(player, id -> {
            SimpleContainer c = new SimpleContainer(SIZE);
            ListTag saved = BountyData.get(server).chests.get(player);
            HolderLookup.Provider reg = server.registryAccess();
            if (saved != null) {
                for (int i = 0; i < saved.size(); i++) {
                    CompoundTag t = saved.getCompound(i);
                    int slot = t.getByte("Slot") & 255;
                    if (slot < SIZE) c.setItem(slot, ItemStack.parseOptional(reg, t.getCompound("item")));
                }
            }
            c.addListener(changed -> save(server, player, c));
            return c;
        });
    }

    private static void save(MinecraftServer server, UUID player, SimpleContainer c) {
        ListTag l = new ListTag();
        HolderLookup.Provider reg = server.registryAccess();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty()) continue;
            CompoundTag t = new CompoundTag();
            t.putByte("Slot", (byte) i);
            t.put("item", s.save(reg));
            l.add(t);
        }
        BountyData d = BountyData.get(server);
        d.chests.put(player, l);
        d.setDirty();
    }

    /** Puts a saved stack into the player's bounty chest, or queues it if the chest is full. */
    public static void deliver(MinecraftServer server, UUID player, Tag stackTag) {
        SimpleContainer c = container(server, player);
        ItemStack s = ItemStack.parseOptional(server.registryAccess(), (CompoundTag) stackTag);
        if (s.isEmpty()) return;
        ItemStack left = c.addItem(s);
        save(server, player, c);
        if (!left.isEmpty()) {
            BountyData d = BountyData.get(server);
            d.deliveries.computeIfAbsent(player, k -> new ListTag()).add(left.save(server.registryAccess()));
            d.setDirty();
        }
    }

    /** Moves queued items into the chest while there is room. */
    public static void pullQueue(MinecraftServer server, UUID player) {
        BountyData d = BountyData.get(server);
        ListTag q = d.deliveries.get(player);
        if (q == null || q.isEmpty()) return;
        SimpleContainer c = container(server, player);
        ListTag rest = new ListTag();
        for (int i = 0; i < q.size(); i++) {
            ItemStack s = ItemStack.parseOptional(server.registryAccess(), q.getCompound(i));
            if (s.isEmpty()) continue;
            ItemStack left = c.addItem(s);
            if (!left.isEmpty()) rest.add(left.save(server.registryAccess()));
        }
        if (rest.isEmpty()) d.deliveries.remove(player); else d.deliveries.put(player, rest);
        d.setDirty();
        save(server, player, c);
    }

    /** Stacks waiting for the player (in the chest plus the queue). */
    public static int count(MinecraftServer server, UUID player) {
        SimpleContainer c = container(server, player);
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) n++;
        ListTag q = BountyData.get(server).deliveries.get(player);
        return n + (q == null ? 0 : q.size());
    }

    public static void open(ServerPlayer p) {
        pullQueue(p.server, p.getUUID());
        SimpleContainer c = container(p.server, p.getUUID());
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new TakeOnlyMenu(id, inv, c, p.server, p.getUUID()),
                Component.literal("Bounty Chest")));
        ListTag q = BountyData.get(p.server).deliveries.get(p.getUUID());
        if (q != null && !q.isEmpty())
            p.sendSystemMessage(Component.literal(q.size() + " more stack(s) are waiting and will move in when you make room.").withStyle(ChatFormatting.GOLD));
    }

    public static void clear() { OPEN.clear(); }

    /** Double-chest layout (vanilla 9x6 screen) where the chest slots can only be emptied. */
    public static class TakeOnlyMenu extends AbstractContainerMenu {
        private final Container chest;
        private final MinecraftServer server;
        private final UUID owner;

        public TakeOnlyMenu(int id, Inventory inv, Container chest, MinecraftServer server, UUID owner) {
            super(MenuType.GENERIC_9x6, id);
            this.chest = chest;
            this.server = server;
            this.owner = owner;
            for (int r = 0; r < 6; r++)
                for (int c = 0; c < 9; c++)
                    addSlot(new Slot(chest, c + r * 9, 8 + c * 18, 18 + r * 18) {
                        @Override public boolean mayPlace(ItemStack stack) { return false; }
                    });
            int off = 36;
            for (int r = 0; r < 3; r++)
                for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 103 + r * 18 + off));
            for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 8 + c * 18, 161 + off));
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            if (index >= SIZE) return ItemStack.EMPTY; // nothing goes into the bounty chest
            Slot slot = slots.get(index);
            if (!slot.hasItem()) return ItemStack.EMPTY;
            ItemStack stack = slot.getItem();
            ItemStack copy = stack.copy();
            if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
            if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
            return copy;
        }

        @Override
        public boolean stillValid(Player player) { return player.isAlive(); }

        @Override
        public void removed(Player player) {
            super.removed(player);
            if (!player.level().isClientSide()) pullQueue(server, owner);
        }
    }

    private BountyChest() {}
}
