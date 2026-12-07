package com.queenbee.kingdomguild;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps kingdoms from being one-person shows: a kingdom down to just its King has soloKingdomMinutes to gain
 * another member, or it disbands. Also counts active players for the guild founding rule.
 */
public final class KingdomWatch {
    private static final Map<UUID, Set<String>> WARNED = new HashMap<>();

    private static long limitMs() { return GuildConfig.general.soloKingdomMinutes * 60_000L; }

    /** Every minute. */
    public static void tick(MinecraftServer server) {
        if (GuildConfig.general.soloKingdomMinutes <= 0 || !KingdomsBridge.available()) return;
        GuildData data = GuildData.get(server);
        long now = System.currentTimeMillis();
        Set<UUID> alive = new HashSet<>();
        for (KingdomsBridge.Summary k : KingdomsBridge.all()) {
            alive.add(k.id());
            boolean exempt = GuildConfig.general.soloKingdomExempt.stream().anyMatch(n -> n.equalsIgnoreCase(k.name()));
            if (k.members() > 1 || exempt) {
                if (data.soloKingdoms.remove(k.id()) != null) { data.setDirty(); WARNED.remove(k.id()); }
                continue;
            }
            Long since = data.soloKingdoms.get(k.id());
            if (since == null) {
                data.soloKingdoms.put(k.id(), now);
                data.setDirty();
                warn(server, k, limitMs(), "start");
                continue;
            }
            long left = since + limitMs() - now;
            if (left <= 0) {
                if (KingdomsBridge.disband(k.id())) {
                    data.soloKingdoms.remove(k.id());
                    data.setDirty();
                    WARNED.remove(k.id());
                    KingdomGuild.LOG.info("Kingdom {} disbanded: no second member within {} minutes", k.name(), GuildConfig.general.soloKingdomMinutes);
                    server.getPlayerList().broadcastSystemMessage(Component.literal("The kingdom of " + k.name()
                            + " has fallen: its King stood alone for " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(limitMs()) + ".").withStyle(ChatFormatting.GRAY), false);
                }
            } else if (left <= 3_600_000L) warn(server, k, left, "1h");
            else if (left <= limitMs() / 2) warn(server, k, left, "half");
        }
        if (data.soloKingdoms.keySet().removeIf(id -> !alive.contains(id))) data.setDirty();
    }

    private static void warn(MinecraftServer server, KingdomsBridge.Summary k, long left, String stage) {
        if (!WARNED.computeIfAbsent(k.id(), x -> new HashSet<>()).add(stage)) return;
        ServerPlayer king = k.leader() == null ? null : server.getPlayerList().getPlayer(k.leader());
        if (king != null) king.sendSystemMessage(message(k.name(), left));
    }

    static Component message(String kingdom, long left) {
        return Component.literal("Your kingdom " + kingdom + " has only its King. Recruit a second member within "
                + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(left) + " or it will disband.").withStyle(ChatFormatting.GOLD);
    }

    /** Reminds a King on login if their kingdom is on the clock. */
    public static void onLogin(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        data.lastSeen.put(p.getUUID(), System.currentTimeMillis());
        data.setDirty();
        KingdomsBridge.of(p.getUUID()).ifPresent(k -> {
            Long since = data.soloKingdoms.get(k.id());
            if (since != null && k.isKing(p.getUUID()) && GuildConfig.general.soloKingdomMinutes > 0)
                p.sendSystemMessage(message(k.name(), Math.max(0, since + limitMs() - System.currentTimeMillis())));
        });
    }

    /** Players seen within activeDays. */
    public static int activePlayers(MinecraftServer server) {
        long cutoff = System.currentTimeMillis() - GuildConfig.general.activeDays * 86_400_000L;
        int n = 0;
        for (long t : GuildData.get(server).lastSeen.values()) if (t >= cutoff) n++;
        return Math.max(n, server.getPlayerList().getPlayerCount());
    }

    /** Kingdom members needed to found a guild right now. */
    public static int membersToFound(MinecraftServer server) {
        int active = activePlayers(server), need = 1;
        int bestStep = -1;
        for (var e : GuildConfig.general.foundMembersSteps.entrySet()) {
            int step;
            try { step = Integer.parseInt(e.getKey().trim()); } catch (NumberFormatException ex) { continue; }
            if (active >= step && step >= bestStep) { bestStep = step; need = e.getValue(); }
        }
        return need;
    }

    private KingdomWatch() {}
}
