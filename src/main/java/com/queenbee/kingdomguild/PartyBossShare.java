package com.queenbee.kingdomguild;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.*;

/**
 * When a member of a registered guild party kills a boss, every other party member who was nearby
 * also gets the kill counted for their FTB Quests kill tasks (each FTB team once).
 */
public final class PartyBossShare {
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse("c:bosses"));
    private static Boolean quests, ste;

    public static boolean isBoss(LivingEntity e) {
        if (e instanceof Player) return false;
        if (e.getType().is(BOSSES)) return true;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        if (GuildConfig.general.partyBossMobs.contains(id)) return true;
        if (steBosses().contains(id)) return true;
        return GuildConfig.general.partyBossMinHealth > 0 && e.getMaxHealth() >= GuildConfig.general.partyBossMinHealth;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent e) {
        if (e.isCanceled() || !GuildConfig.general.partyBossShare) return;
        if (quests == null) { quests = ModList.get().isLoaded("ftbquests"); ste = ModList.get().isLoaded("stextras"); }
        if (!(e.getSource().getEntity() instanceof ServerPlayer killer)) return;
        LivingEntity boss = e.getEntity();
        if (boss.level().isClientSide() || !isBoss(boss)) return;
        GuildData.Party party = GuildData.get(killer.server).partyOf(killer.getUUID());
        if (party == null || !party.registered) return;
        List<ServerPlayer> others = new ArrayList<>();
        double range = GuildConfig.general.partyBossRange;
        for (UUID u : party.members) {
            if (u.equals(killer.getUUID())) continue;
            ServerPlayer m = killer.server.getPlayerList().getPlayer(u);
            if (m == null || m.isSpectator()) continue;
            if (range > 0 && (m.level() != boss.level() || m.distanceTo(boss) > range)) continue;
            others.add(m);
        }
        if (others.isEmpty()) return;
        // the kill goes into each member's own kill statistics (SlimeThroneExtras prestige counts boss kills from these)
        for (ServerPlayer m : others) {
            m.awardStat(net.minecraft.stats.Stats.ENTITY_KILLED.get(boss.getType()));
            if (ste) steSync(m);
        }
        if (quests) {
            try { FtbQuestsShare.credit(killer, others, boss); }
            catch (Throwable t) { KingdomGuild.LOG.warn("Couldn't share a party boss kill with FTB Quests: {}", t.toString()); }
        }
        String what = boss.getType().getDescription().getString();
        for (ServerPlayer m : others)
            m.displayClientMessage(net.minecraft.network.chat.Component.literal("Party boss kill: " + what + " counts for you too.").withStyle(net.minecraft.ChatFormatting.GOLD), true);
    }

    private static java.lang.reflect.Method steCount, steSend;

    /** SlimeThroneExtras' own prestige boss list (validBosses), so all of those count as bosses too. */
    @SuppressWarnings("unchecked")
    private static java.util.List<String> steBosses() {
        if (ste == null) { quests = ModList.get().isLoaded("ftbquests"); ste = ModList.get().isLoaded("stextras"); }
        if (!ste) return java.util.List.of();
        try {
            Object cfg = Class.forName("org.crypticdev.stextras.utils.PrestigeUtils").getField("CONFIG_PRESTIGE").get(null);
            Object l = cfg.getClass().getField("validBosses").get(cfg);
            return l instanceof java.util.List<?> list ? (java.util.List<String>) list : java.util.List.of();
        } catch (Throwable t) { return java.util.List.of(); }
    }

    /** Refreshes the boss-kill number on the SlimeThroneExtras prestige screen. */
    private static void steSync(ServerPlayer m) {
        try {
            if (steCount == null) {
                steCount = Class.forName("org.crypticdev.stextras.utils.PrestigeUtils").getMethod("getBossKillCount", ServerPlayer.class);
                steSend = Class.forName("org.crypticdev.stextras.net.S2C.STExtrasBossKillsSync").getMethod("sendTo", ServerPlayer.class, int.class);
            }
            steSend.invoke(null, m, (int) steCount.invoke(null, m));
        } catch (Throwable t) { ste = false; }
    }

    private PartyBossShare() {}
}
