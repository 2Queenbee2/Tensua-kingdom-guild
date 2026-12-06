package com.queenbee.kingdomguild;

import com.queenbee.kingdomguild.item.GuildCardItem;
import com.queenbee.kingdomguild.item.GuildSealItem;
import com.queenbee.kingdomguild.network.OpenReceptionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

public final class GuildEvents {
    /** Scoreboard tag that marks an entity as a guild receptionist (also settable with /tag). */
    public static final String RECEPTIONIST_TAG = "kingdom_guild.receptionist";

    private static final Map<UUID, Long> lastReception = new HashMap<>();
    private static final Map<UUID, String> tagCache = new HashMap<>();

    public static boolean isReceptionist(Entity e) { return e.getTags().contains(RECEPTIONIST_TAG); }

    public static boolean recentlyAtReception(ServerPlayer p) {
        Long t = lastReception.get(p.getUUID());
        return t != null && System.currentTimeMillis() - t < 120_000L;
    }

    // ---------- receptionists ----------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInteract(PlayerInteractEvent.EntityInteract e) {
        if (e.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = e.getEntity();
        Entity target = e.getTarget();
        ItemStack held = player.getMainHandItem();

        if (held.getItem() instanceof GuildSealItem) {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (!(player instanceof ServerPlayer sp)) return;
            if (!sp.hasPermissions(2)) { sp.sendSystemMessage(Component.literal("Only admins can use the Guild Seal.").withStyle(ChatFormatting.RED)); return; }
            if (isReceptionist(target)) {
                target.removeTag(RECEPTIONIST_TAG);
                sp.sendSystemMessage(Component.literal(target.getName().getString() + " is no longer a guild receptionist.").withStyle(ChatFormatting.YELLOW));
            } else {
                target.addTag(RECEPTIONIST_TAG);
                sp.sendSystemMessage(Component.literal(target.getName().getString() + " is now a guild receptionist.").withStyle(ChatFormatting.GREEN));
            }
            return;
        }

        if (!isReceptionist(target)) return;
        // Let staff edit the NPC: sneak-click in creative skips the guild menu.
        if (player.isCreative() && player.isShiftKeyDown()) return;

        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (!(player instanceof ServerPlayer sp)) return;
        openReception(sp, target);
    }

    public static void openReception(ServerPlayer sp, Entity npc) {
        lastReception.put(sp.getUUID(), System.currentTimeMillis());
        GuildData.Member m = GuildData.get(sp.server).peek(sp.getUUID());
        boolean registered = m != null && m.registered;
        PacketDistributor.sendToPlayer(sp, new OpenReceptionPayload(
                npc.getName().getString(), GuildService.guildName(sp), registered, GuildService.hasOwnCard(sp),
                GuildService.feeText(GuildConfig.general.registrationFee),
                GuildService.feeText(GuildConfig.general.replacementCardFee)));
    }

    // ---------- soulbound card ----------

    @SubscribeEvent
    public static void onToss(ItemTossEvent e) {
        ItemEntity ie = e.getEntity();
        ItemStack s = ie.getItem();
        if (!(s.getItem() instanceof GuildCardItem)) return;
        Player p = e.getPlayer();
        if (p.isCreative()) return;
        if (p.getInventory().getFreeSlot() >= 0) {
            e.setCanceled(true);
            p.getInventory().add(s.copy());
            if (p instanceof ServerPlayer sp) sp.sendSystemMessage(Component.literal("Your Guild Card is soulbound and can't be dropped.").withStyle(ChatFormatting.GRAY));
        } else {
            // no room to give it back: let it drop, but only its owner can pick it up and it never despawns
            UUID owner = GuildCardItem.owner(s);
            ie.setTarget(owner != null ? owner : p.getUUID());
            ie.setUnlimitedLifetime();
        }
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        boolean removed = false;
        Iterator<ItemEntity> it = e.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack s = it.next().getItem();
            if (s.getItem() instanceof GuildCardItem && sp.getUUID().equals(GuildCardItem.owner(s))) { it.remove(); removed = true; }
        }
        if (removed) {
            GuildData d = GuildData.get(sp.server);
            d.member(sp.getUUID()).cardPending = true;
            d.setDirty();
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        GuildData d = GuildData.get(sp.server);
        GuildData.Member m = d.peek(sp.getUUID());
        if (m != null && m.cardPending) {
            m.cardPending = false;
            d.setDirty();
            if (!GuildService.hasOwnCard(sp)) GuildService.giveCard(sp);
        }
    }

    // ---------- guild tag ----------

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onNameFormat(PlayerEvent.NameFormat e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        MutableComponent tag = GuildService.tag(sp);
        if (tag != null) e.setDisplayname(tag.append(e.getDisplayname()));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTabName(PlayerEvent.TabListNameFormat e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        MutableComponent tag = GuildService.tag(sp);
        if (tag == null) return;
        Component base = e.getDisplayName() != null ? e.getDisplayName() : Component.literal(sp.getGameProfile().getName());
        e.setDisplayName(tag.append(base));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            tagCache.remove(sp.getUUID());
            GuildService.updateCards(sp);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        tagCache.remove(e.getEntity().getUUID());
        lastReception.remove(e.getEntity().getUUID());
    }

    private static int tick;

    /** Every 5 seconds: pick up kingdom joins/leaves and rank changes, and refresh name tags and cards. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (++tick % 100 != 0) return;
        for (ServerPlayer sp : e.getServer().getPlayerList().getPlayers()) {
            String key = GuildService.tagKey(sp);
            String old = tagCache.put(sp.getUUID(), key);
            if (old == null || !old.equals(key)) {
                GuildService.refreshName(sp);
                GuildService.updateCards(sp);
            }
        }
    }

    private GuildEvents() {}
}
