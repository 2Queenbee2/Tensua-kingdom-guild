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
    /** Scoreboard tag on every receptionist (handy with /tag and selectors); the guild id lives in the entity's data. */
    public static final String RECEPTIONIST_TAG = "kingdom_guild.receptionist";
    private static final String GUILD_KEY = "kingdom_guild_guild";

    private record Visit(UUID guild, long time, String npc) {}
    private static final Map<UUID, Visit> lastReception = new HashMap<>();
    private static final Map<UUID, String> tagCache = new HashMap<>();

    public static UUID linkedGuild(Entity e) {
        return e.getPersistentData().hasUUID(GUILD_KEY) ? e.getPersistentData().getUUID(GUILD_KEY) : null;
    }

    public static void link(Entity e, UUID guild) {
        e.getPersistentData().putUUID(GUILD_KEY, guild);
        e.addTag(RECEPTIONIST_TAG);
    }

    public static void unlink(Entity e) {
        e.getPersistentData().remove(GUILD_KEY);
        e.removeTag(RECEPTIONIST_TAG);
    }

    public static String lastNpcName(ServerPlayer p) {
        Visit v = lastReception.get(p.getUUID());
        return v == null ? "Receptionist" : v.npc();
    }

    /** The guild this player was last shown at a receptionist, if within 2 minutes. */
    public static UUID recentGuild(ServerPlayer p) {
        Visit v = lastReception.get(p.getUUID());
        return v != null && System.currentTimeMillis() - v.time() < 120_000L ? v.guild() : null;
    }

    // ---------- receptionists ----------

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)   // still works where claim mods (FTB Chunks, Flan) block clicks
    public static void onInteract(PlayerInteractEvent.EntityInteract e) {
        if (e.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = e.getEntity();
        Entity target = e.getTarget();
        ItemStack held = player.getMainHandItem();
        UUID gid = linkedGuild(target);

        if (held.getItem() instanceof GuildSealItem) {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (!(player instanceof ServerPlayer sp)) return;
            if (!GuildPermissions.has(sp, GuildPermissions.ADD)) { sp.sendSystemMessage(Component.literal("Only staff can use the Guild Seal.").withStyle(ChatFormatting.RED)); return; }
            GuildData.Guild g = GuildData.get(sp.server).guild(gid);
            if (sp.isShiftKeyDown() && gid != null) {
                unlink(target);
                sp.sendSystemMessage(Component.literal(target.getName().getString() + " is no longer a receptionist.").withStyle(ChatFormatting.YELLOW));
            } else if (g != null) {
                sp.sendSystemMessage(Component.literal(target.getName().getString() + " is a receptionist for " + g.name + ". Sneak-click to unlink.").withStyle(ChatFormatting.GOLD));
            } else {
                sp.sendSystemMessage(Component.literal("Not linked to a guild. Look at it and run /guild add <guild name>.").withStyle(ChatFormatting.GRAY));
            }
            return;
        }

        if (gid == null) return;
        if (player.isCreative() && player.isShiftKeyDown()) return; // let staff edit the NPC
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (!(player instanceof ServerPlayer sp)) return;
        GuildData.Guild g = GuildData.get(sp.server).guild(gid);
        if (g == null) {
            // its guild was deleted: unlink it once so it goes back to being a normal NPC instead of repeating this forever
            unlink(target);
            sp.sendSystemMessage(Component.literal(target.getName().getString() + "'s guild no longer exists, so they've stopped working as a receptionist.").withStyle(ChatFormatting.GRAY));
            return;
        }
        openReception(sp, target, g);
    }

    /** "SS Trial" / "SSS Trial" for licensed players who still have a trial ahead (SkillLock installed), else "". */
    private static String trialLabel(ServerPlayer sp) {
        GuildData.Member m = GuildData.get(sp.server).peek(sp.getUUID());
        if (m == null || !m.registered) return "";
        String rank = TrialService.nextTrial(m);
        return rank == null ? "" : rank + " Trial";
    }

    public static void openReception(ServerPlayer sp, Entity npc, GuildData.Guild g) {
        if (KingdomWatch.suspended(sp.server, g)) {
            sp.sendSystemMessage(Component.literal(npc.getName().getString() + ": I'm sorry, " + g.name + " is suspended until its kingdom pays its tax debt.").withStyle(ChatFormatting.RED));
            return;
        }
        lastReception.put(sp.getUUID(), new Visit(g.id, System.currentTimeMillis(), npc.getName().getString()));
        GuildData data = GuildData.get(sp.server);
        GuildData.Member m = data.peek(sp.getUUID());
        boolean licensed = m != null && m.registered;
        GuildConfig.LevelDef lvl = GuildService.level(g);
        GuildData.Guild main = GuildService.mainGuild(sp);
        PacketDistributor.sendToPlayer(sp, new OpenReceptionPayload(
                g.id.toString(), npc.getName().getString(), g.name, lvl.level, g.members.size(), lvl.maxMembers,
                g.members.contains(sp.getUUID()), main != null && main.id.equals(g.id), sp.getUUID().equals(g.master),
                licensed, GuildService.hasOwnCard(sp),
                GuildService.joinCostText(m),
                GuildService.feeText(GuildConfig.general.replacementCardFee),
                !com.queenbee.kingdomguild.bounty.BountyService.findPaper(sp, g.id, com.queenbee.kingdomguild.item.BountyPaperItem.TAKEN).isEmpty(),
                !com.queenbee.kingdomguild.bounty.BountyService.findPaper(sp, g.id, com.queenbee.kingdomguild.item.BountyPaperItem.COMPLETE).isEmpty(),
                !com.queenbee.kingdomguild.bounty.BountyService.findPaper(sp, g.id, com.queenbee.kingdomguild.item.BountyPaperItem.ACTIVE).isEmpty(),
                com.queenbee.kingdomguild.bounty.BountyService.deliveryCount(sp),
                data.partyOf(sp.getUUID()) != null,
                data.partyOf(sp.getUUID()) != null && sp.getUUID().equals(data.partyOf(sp.getUUID()).leader),
                data.partyOf(sp.getUUID()) != null && data.partyOf(sp.getUUID()).registered && g.id.equals(data.partyOf(sp.getUUID()).guild),
                trialLabel(sp),
                g.members.contains(sp.getUUID()) ? "" : GuildService.transferFrom(sp, g).stream().map(x -> x.name).findFirst().orElse(""),
                GuildService.transferCostText(),
                g.members.contains(sp.getUUID()) ? "" : java.util.Objects.requireNonNullElse(GuildService.joinBlock(sp, g, new long[1]), ""),
                g.members.contains(sp.getUUID()) ? Dues.buttonText(sp) : ""));
    }

    // ---------- soulbound card ----------

    private static boolean isCard(ItemStack s) { return s.getItem() instanceof GuildCardItem; }

    private static void markPending(net.minecraft.server.MinecraftServer server, UUID owner) {
        if (owner == null) return;
        GuildData d = GuildData.get(server);
        GuildData.Member m = d.peek(owner);
        if (m != null && m.registered) { m.cardPending = true; d.setDirty(); }
    }

    /** Gives the card back if it was lost and the player has room. */
    private static void returnPendingCard(ServerPlayer sp) {
        GuildData d = GuildData.get(sp.server);
        GuildData.Member m = d.peek(sp.getUUID());
        if (m == null || !m.cardPending) return;
        if (GuildService.hasOwnCard(sp)) { m.cardPending = false; d.setDirty(); return; }
        if (sp.getInventory().getFreeSlot() < 0 || !sp.isAlive()) return;
        m.cardPending = false;
        d.setDirty();
        GuildService.giveCard(sp);
        sp.sendSystemMessage(Component.literal("Your soulbound Guild Card returned to you.").withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    @SubscribeEvent
    public static void onToss(ItemTossEvent e) {
        ItemStack s = e.getEntity().getItem();
        if (!isCard(s)) return;
        Player p = e.getPlayer();
        if (p.isCreative()) return;
        e.setCanceled(true);
        if (!p.getInventory().add(s.copy()) && p instanceof ServerPlayer sp) markPending(sp.server, GuildCardItem.owner(s));
        if (p instanceof ServerPlayer sp) sp.sendSystemMessage(Component.literal("Your Guild Card is soulbound and can't be dropped.").withStyle(ChatFormatting.GRAY));
    }

    /** Runs before other mods (graves, Flan death protection) so the card never leaves the player. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        Iterator<ItemEntity> it = e.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack s = it.next().getItem();
            if (isCard(s)) { it.remove(); markPending(sp.server, GuildCardItem.owner(s)); }
        }
    }

    /** Safety net: a Guild Card can never exist on the ground. Its owner gets it back instead. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onItemSpawn(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntity() instanceof ItemEntity ie) || !isCard(ie.getItem())) return;
        if (e.loadedFromDisk() && GuildCardItem.owner(ie.getItem()) == null) return;
        e.setCanceled(true);
        if (e.getLevel().getServer() != null) markPending(e.getLevel().getServer(), GuildCardItem.owner(ie.getItem()));
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) returnPendingCard(sp);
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
            returnPendingCard(sp);
            KingdomWatch.onLogin(sp);
            Dues.onLogin(sp);
            Quota.onLogin(sp);
            Guidebooks.onLogin(sp);
            Leadership.onLogin(sp);
            WarPvp.onLogin(sp);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        tagCache.remove(e.getEntity().getUUID());
        if (e.getEntity() instanceof ServerPlayer lp) Leadership.onLogout(lp);
        lastReception.remove(e.getEntity().getUUID());
        com.queenbee.kingdomguild.trial.CombatRecorder.forget(e.getEntity().getUUID());
    }

    private static int tick;

    /** Every 5 seconds: pick up kingdom joins/leaves and rank changes, and refresh name tags and cards. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (++tick % 400 == 0) KingdomWatch.tick(e.getServer());
        if (tick % 20 == 0) { com.queenbee.kingdomguild.bounty.EscortService.tick(e.getServer()); WarPvp.tick(e.getServer()); }
        if (tick % 1200 == 0) {
            Dues.tick(e.getServer());
            Leadership.tick(e.getServer());
            for (ServerPlayer qp : e.getServer().getPlayerList().getPlayers()) Quota.check(qp);
        }
        if (tick % 100 != 0) return;
        for (ServerPlayer sp : e.getServer().getPlayerList().getPlayers()) {
            returnPendingCard(sp);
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
