package com.queenbee.kingdomguild.trial;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keep inventory for trial deaths: whatever a challenger would drop when their Shadow kills them
 * (inventory, armour, curios, EXP) is saved on the player and handed back when they respawn.
 * Saved in the player's persisted data, so it survives logging out and server restarts.
 */
public final class TrialKeep {
    private static final Map<UUID, Long> DYING = new ConcurrentHashMap<>();
    private static final String ITEMS = "kingdom_guild_trial_items", XP = "kingdom_guild_trial_xp";

    /** Called when a challenger dies during a trial (just before the drops happen). */
    public static void mark(UUID player) { DYING.put(player, System.currentTimeMillis()); }

    private static boolean dying(UUID u) {
        Long t = DYING.get(u);
        if (t == null) return false;
        if (System.currentTimeMillis() - t > 5000) { DYING.remove(u); return false; }  // death was cancelled (e.g. a revive skill)
        return true;
    }

    private static CompoundTag persisted(Player p) { return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG); }
    private static void save(Player p, CompoundTag t) { p.getPersistentData().put(Player.PERSISTED_NBT_TAG, t); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !dying(p.getUUID())) return;
        CompoundTag t = persisted(p);
        ListTag items = t.getList(ITEMS, Tag.TAG_COMPOUND);
        for (ItemEntity ie : e.getDrops()) {
            ItemStack s = ie.getItem();
            if (!s.isEmpty()) items.add(s.save(p.registryAccess()));
        }
        t.put(ITEMS, items);
        save(p, t);
        e.getDrops().clear();
        e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onXp(LivingExperienceDropEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !dying(p.getUUID())) return;
        CompoundTag t = persisted(p);
        if (!t.contains(XP)) {
            CompoundTag x = new CompoundTag();
            x.putInt("level", p.experienceLevel);
            x.putFloat("progress", p.experienceProgress);
            x.putInt("total", p.totalExperience);
            t.put(XP, x);
            save(p, t);
        }
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.isEndConquered() || !(e.getEntity() instanceof ServerPlayer p)) return;
        DYING.remove(p.getUUID());
        CompoundTag t = persisted(p);
        if (!t.contains(ITEMS) && !t.contains(XP)) return;
        ListTag items = t.getList(ITEMS, Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = ItemStack.parseOptional(p.registryAccess(), items.getCompound(i));
            if (s.isEmpty()) continue;
            EquipmentSlot slot = p.getEquipmentSlotForItem(s);
            if (slot.isArmor() && p.getItemBySlot(slot).isEmpty()) { p.setItemSlot(slot, s); continue; }
            if (slot == EquipmentSlot.OFFHAND && p.getOffhandItem().isEmpty()) { p.setItemSlot(slot, s); continue; }
            if (!p.getInventory().add(s)) p.drop(s, false);
        }
        if (t.contains(XP)) {
            CompoundTag x = t.getCompound(XP);
            p.experienceLevel = x.getInt("level");
            p.experienceProgress = x.getFloat("progress");
            p.totalExperience = x.getInt("total");
            p.giveExperiencePoints(0);   // resyncs the EXP bar
        }
        t.remove(ITEMS);
        t.remove(XP);
        save(p, t);
        if (!items.isEmpty()) p.sendSystemMessage(Component.literal("The guild kept your belongings safe during the trial.").withStyle(ChatFormatting.GRAY));
    }

    private TrialKeep() {}
}
