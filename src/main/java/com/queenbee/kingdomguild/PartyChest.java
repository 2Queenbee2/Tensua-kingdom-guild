package com.queenbee.kingdomguild;

import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One shared 27-slot chest per party. Every member who opens it sees the same live container,
 * so two people can't take the same item. Contents are saved into the party's data on every change.
 */
public final class PartyChest {
    public static final int SIZE = 27;
    private static final Map<UUID, SimpleContainer> OPEN = new HashMap<>();

    public static SimpleContainer container(MinecraftServer server, GuildData.Party party) {
        return OPEN.computeIfAbsent(party.id, id -> {
            SimpleContainer c = new SimpleContainer(SIZE);
            HolderLookup.Provider reg = server.registryAccess();
            for (int i = 0; i < party.chest.size(); i++) {
                CompoundTag t = party.chest.getCompound(i);
                int slot = t.getByte("Slot") & 255;
                if (slot < SIZE) c.setItem(slot, ItemStack.parseOptional(reg, t.getCompound("item")));
            }
            c.addListener(changed -> save(server, party, c));
            return c;
        });
    }

    private static void save(MinecraftServer server, GuildData.Party party, SimpleContainer c) {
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
        party.chest = l;
        GuildData.get(server).setDirty();
    }

    /** Adds a stack to the party chest; returns whatever didn't fit. */
    public static ItemStack insert(MinecraftServer server, GuildData.Party party, ItemStack stack) {
        SimpleContainer c = container(server, party);
        ItemStack left = c.addItem(stack);
        save(server, party, c);
        return left;
    }

    public static void open(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = data.partyOf(p.getUUID());
        if (party == null) { p.sendSystemMessage(Component.literal("You're not in a party.").withStyle(ChatFormatting.RED)); return; }
        if (!party.registered) { p.sendSystemMessage(Component.literal("Register your party at a guild receptionist first.").withStyle(ChatFormatting.RED)); return; }
        if (party.chestLocked && !party.leader.equals(p.getUUID())) {
            p.sendSystemMessage(Component.literal("Your party leader has locked the party chest.").withStyle(ChatFormatting.RED));
            return;
        }
        SimpleContainer c = container(p.server, party);
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> ChestMenu.threeRows(id, inv, c),
                Component.literal(party.name + " - Party Chest")));
    }

    /** Empties the chest into the leader's deliveries (used when the party disbands). */
    public static void emptyToLeader(MinecraftServer server, GuildData.Party party) {
        SimpleContainer c = container(server, party);
        com.queenbee.kingdomguild.bounty.BountyData bd = com.queenbee.kingdomguild.bounty.BountyData.get(server);
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty()) bd.addDelivery(party.leader, s.save(server.registryAccess()));
            c.setItem(i, ItemStack.EMPTY);
        }
        OPEN.remove(party.id);
        party.chest = new ListTag();
    }

    public static void clear() { OPEN.clear(); }

    private PartyChest() {}
}
