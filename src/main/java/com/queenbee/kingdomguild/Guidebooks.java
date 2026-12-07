package com.queenbee.kingdomguild;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The two Patchouli guide books shipped in the jar: the player Handbook and the Staff Manual. */
public final class Guidebooks {
    public static final String HANDBOOK = "handbook", STAFF = "staff_manual";
    private static final String GIVEN_TAG = "kingdom_guild_handbook_given";

    /** A Patchouli guide_book set to one of our books, or EMPTY if Patchouli isn't installed. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static ItemStack stack(String book) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("patchouli", "guide_book"));
        if (item == null || item == Items.AIR) return ItemStack.EMPTY;
        DataComponentType type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.fromNamespaceAndPath("patchouli", "book"));
        if (type == null || type.codec() == null) return ItemStack.EMPTY;
        Object value = type.codec().parse(NbtOps.INSTANCE, StringTag.valueOf(KingdomGuild.MODID + ":" + book)).result().orElse(null);
        if (value == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(item);
        s.set(type, value);
        return s;
    }

    /** Gives the book; returns false (and tells the player) when Patchouli is missing. */
    public static boolean give(ServerPlayer p, String book) {
        ItemStack s = stack(book);
        if (s.isEmpty()) {
            p.sendSystemMessage(Component.literal("The guide books need the Patchouli mod.").withStyle(ChatFormatting.RED));
            return false;
        }
        String name = HANDBOOK.equals(book) ? "Adventurer's Handbook" : "Guild Staff Manual";
        if (!p.getInventory().add(s)) p.drop(s, false);
        p.sendSystemMessage(Component.literal("You received the " + name + ".").withStyle(ChatFormatting.GOLD));
        return true;
    }

    /** Every player gets the Handbook once, the first time they log in with this version. */
    public static void onLogin(ServerPlayer p) {
        CompoundTag data = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (data.getBoolean(GIVEN_TAG)) return;
        if (stack(HANDBOOK).isEmpty()) return;
        give(p, HANDBOOK);
        data.putBoolean(GIVEN_TAG, true);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
    }

    private Guidebooks() {}
}
