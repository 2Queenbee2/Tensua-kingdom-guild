package com.queenbee.kingdomguild;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Guildmaster succession. Every guild with at least one member besides its master must have a vice master.
 * The master names one with /guild vice; without one for viceDeadlineHours, the top contributor is picked.
 * The vice becomes master when the master leaves or has been away masterInactiveDays, and then has to name a new vice.
 */
public final class Leadership {
    private static long viceMs() { return Math.max(1, GuildConfig.general.viceDeadlineHours) * 3_600_000L; }
    private static long inactiveMs() { return GuildConfig.general.masterInactiveDays * 86_400_000L; }

    public static String name(MinecraftServer server, UUID u) {
        if (u == null) return "";
        ServerPlayer p = server.getPlayerList().getPlayer(u);
        if (p != null) return p.getGameProfile().getName();
        try {
            var cache = server.getProfileCache();
            if (cache != null) { var gp = cache.get(u); if (gp.isPresent()) return gp.get().getName(); }
        } catch (Exception ignored) {}
        return u.toString().substring(0, 8);
    }

    /** Guild EXP a member brought in (bounties they handed in, trials they won). */
    public static void credit(GuildData.Guild g, UUID who, long amount) {
        if (g != null && who != null && amount > 0 && g.members.contains(who)) g.contrib.merge(who, amount, Long::sum);   // visitors don't count toward vice picks
    }

    private static void tell(MinecraftServer server, GuildData.Guild g, Component msg) {
        for (UUID u : g.members) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p != null) p.sendSystemMessage(msg);
        }
    }

    private static boolean active(MinecraftServer server, GuildData data, UUID u) {
        if (server.getPlayerList().getPlayer(u) != null) return true;
        Long seen = data.lastSeen.get(u);
        return seen == null || System.currentTimeMillis() - seen < inactiveMs();
    }

    public static void setVice(MinecraftServer server, GuildData.Guild g, UUID who) {
        g.vice = who;
        g.viceName = name(server, who);
        g.viceDeadline = 0;
        GuildData.get(server).setDirty();
        tell(server, g, Component.literal(g.viceName + " is now the vice master of " + g.name + ".").withStyle(ChatFormatting.GOLD));
    }

    private static void clearVice(GuildData.Guild g) { g.vice = null; g.viceName = ""; }

    /** The vice becomes master. Returns false if there is no vice. The old master stays a member unless the caller removes them. */
    public static boolean handOver(MinecraftServer server, GuildData.Guild g, String why) {
        if (g.vice == null || !g.members.contains(g.vice)) return false;
        String old = g.masterName;
        g.master = g.vice;
        g.masterName = name(server, g.vice);
        clearVice(g);
        g.viceDeadline = System.currentTimeMillis() + viceMs();
        GuildData.get(server).setDirty();
        tell(server, g, Component.literal(g.masterName + " is now the guildmaster of " + g.name + " (" + old + " " + why + ").").withStyle(ChatFormatting.GOLD));
        ServerPlayer np = server.getPlayerList().getPlayer(g.master);
        if (np != null) np.sendSystemMessage(Component.literal("You lead " + g.name + " now. Name a new vice master with /guild vice <member> within "
                + GuildConfig.general.viceDeadlineHours + " hours, or the guild's top contributor will be chosen.").withStyle(ChatFormatting.YELLOW));
        GuildService.refreshMembers(server, g);
        return true;
    }

    /** Best automatic vice: active members first, then most guild EXP contributed, then highest personal EXP. */
    public static UUID pick(MinecraftServer server, GuildData.Guild g) {
        GuildData data = GuildData.get(server);
        List<UUID> c = new ArrayList<>();
        for (UUID u : g.members) if (!u.equals(g.master)) c.add(u);
        if (c.isEmpty()) return null;
        c.sort(Comparator.<UUID>comparingInt(u -> active(server, data, u) ? 0 : 1)
                .thenComparing(u -> -g.contrib.getOrDefault(u, 0L))
                .thenComparing(u -> { GuildData.Member m = data.peek(u); return m == null ? 0 : -m.exp; }));
        return c.get(0);
    }

    /** Every minute. */
    public static void tick(MinecraftServer server) {
        GuildData data = GuildData.get(server);
        long now = System.currentTimeMillis();
        for (GuildData.Guild g : new ArrayList<>(data.guilds.values())) {
            if (g.master == null) continue;    // staff guilds
            boolean dirty = false;
            if (g.vice != null && (!g.members.contains(g.vice) || g.vice.equals(g.master))) {
                String gone = g.viceName;
                clearVice(g);
                g.viceDeadline = 0;
                dirty = true;
                tell(server, g, Component.literal(gone + " is no longer the vice master of " + g.name + ".").withStyle(ChatFormatting.YELLOW));
            }
            if (!g.members.contains(g.master)) {
                if (!handOver(server, g, "left the guild")) {
                    UUID next = pick(server, g);
                    if (next != null) { g.vice = next; handOver(server, g, "left the guild"); }
                }
                dirty = true;
            }
            // inactive master
            if (!data.lastSeen.containsKey(g.master)) { data.lastSeen.put(g.master, now); dirty = true; }
            if (GuildConfig.general.masterInactiveDays > 0 && !active(server, data, g.master) && g.vice != null && active(server, data, g.vice)) {
                handOver(server, g, "hasn't been seen for " + GuildConfig.general.masterInactiveDays + " days");
                dirty = true;
            }
            // a vice is required once the guild has another member
            boolean others = g.members.stream().anyMatch(u -> !u.equals(g.master));
            if (!others) {
                if (g.vice != null || g.viceDeadline != 0) { clearVice(g); g.viceDeadline = 0; dirty = true; }
            } else if (g.vice == null) {
                if (g.viceDeadline == 0) {
                    g.viceDeadline = now + viceMs();
                    dirty = true;
                    remind(server, g);
                } else if (now >= g.viceDeadline) {
                    UUID pick = pick(server, g);
                    if (pick != null) {
                        setVice(server, g, pick);
                        tell(server, g, Component.literal("No vice master was named in time, so the guild chose its top contributor.").withStyle(ChatFormatting.GRAY));
                    }
                    dirty = true;
                }
            }
            if (dirty) data.setDirty();
        }
    }

    private static void remind(MinecraftServer server, GuildData.Guild g) {
        ServerPlayer m = server.getPlayerList().getPlayer(g.master);
        if (m == null || g.vice != null || g.viceDeadline == 0) return;
        long left = Math.max(0, g.viceDeadline - System.currentTimeMillis());
        m.sendSystemMessage(Component.literal(g.name + " needs a vice master. Name one with /guild vice <member> within "
                + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(left) + ", or the top contributor will be chosen.").withStyle(ChatFormatting.YELLOW));
    }

    public static void onLogin(ServerPlayer p) {
        for (GuildData.Guild g : GuildData.get(p.server).ledBy(p.getUUID())) remind(p.server, g);
    }

    public static void onLogout(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        data.lastSeen.put(p.getUUID(), System.currentTimeMillis());
        data.setDirty();
    }

    private Leadership() {}
}
