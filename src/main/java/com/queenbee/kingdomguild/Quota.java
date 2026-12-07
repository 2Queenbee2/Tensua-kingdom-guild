package com.queenbee.kingdomguild;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Weekly bounty quota per rank: miss it, get a strike and a short grace period; miss that too and you're back to F with 0 EXP. */
public final class Quota {
    private static final long WEEK = 7 * 86_400_000L;

    public static int required(GuildData.Member m) {
        String rank = m.trialRank != null && !m.trialRank.isEmpty() ? m.trialRank : GuildService.rank(m).id;
        return GuildConfig.general.quotaByRank.getOrDefault(rank.toUpperCase(java.util.Locale.ROOT), 1);
    }

    private static boolean applies(MinecraftServer server, UUID id, GuildData.Member m) {
        return GuildConfig.general.quotaEnabled && m != null && m.registered && !GuildData.get(server).guildsOf(id).isEmpty();
    }

    /** Credits a completed bounty to a player (solo or party). */
    public static void credit(MinecraftServer server, UUID id) {
        GuildData data = GuildData.get(server);
        GuildData.Member m = data.peek(id);
        if (!applies(server, id, m)) return;
        if (m.quotaWeekStart == 0) m.quotaWeekStart = System.currentTimeMillis();
        m.quotaDone++;
        data.setDirty();
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        int need = required(m);
        if (m.quotaStrikeUntil > 0 && m.quotaDone >= need) {
            m.quotaStrikeUntil = 0;
            m.quotaDone = 0;
            m.quotaWeekStart = System.currentTimeMillis();
            if (p != null) p.sendSystemMessage(Component.literal("Strike cleared: you met your weekly bounty quota. A new week starts now.").withStyle(ChatFormatting.GREEN));
        } else if (p != null && m.quotaDone == need) {
            p.sendSystemMessage(Component.literal("Weekly bounty quota met (" + need + "/" + need + ").").withStyle(ChatFormatting.GREEN));
        }
    }

    /** "Weekly bounties: 2/5 (3d 4h left)" */
    public static String status(MinecraftServer server, UUID id) {
        GuildData.Member m = GuildData.get(server).peek(id);
        if (!applies(server, id, m)) return "";
        long now = System.currentTimeMillis();
        if (m.quotaPausedUntil > now) return "Weekly bounties: paused for " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(m.quotaPausedUntil - now);
        int need = required(m);
        if (m.quotaStrikeUntil > 0)
            return "STRIKE: " + Math.min(m.quotaDone, need) + "/" + need + " bounties, " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(m.quotaStrikeUntil - now) + " to catch up";
        long end = (m.quotaWeekStart == 0 ? now : m.quotaWeekStart) + WEEK;
        return "Weekly bounties: " + Math.min(m.quotaDone, need) + "/" + need + " (" + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(end - now) + " left)";
    }

    /** Every minute for online players, and on login. */
    public static void check(ServerPlayer p) {
        if (GuildService.bypass(p)) return;
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.peek(p.getUUID());
        if (!applies(p.server, p.getUUID(), m)) return;
        long now = System.currentTimeMillis();
        if (m.quotaWeekStart == 0) { m.quotaWeekStart = now; data.setDirty(); return; }
        if (m.quotaPausedUntil > now) { m.quotaWeekStart = now; m.quotaDone = 0; m.quotaStrikeUntil = 0; data.setDirty(); return; }
        int need = required(m);
        long grace = Math.max(1, GuildConfig.general.quotaGraceHours) * 3_600_000L;
        if (m.quotaStrikeUntil > 0) {
            if (now <= m.quotaStrikeUntil) return;
            // grace ran out: back to F with 0 EXP
            String was = m.trialRank != null && !m.trialRank.isEmpty() ? m.trialRank : GuildService.rank(m).id;
            m.exp = 0;
            m.trialRank = null;
            m.quotaStrikeUntil = 0;
            m.quotaDone = 0;
            m.quotaWeekStart = now;
            data.setDirty();
            GuildService.updateCards(p);
            GuildService.refreshName(p);
            p.sendSystemMessage(Component.literal("You missed your weekly bounty quota twice. You've lost rank " + was + " and start again at rank F with 0 EXP.").withStyle(ChatFormatting.RED));
            KingdomGuild.LOG.info("{} reset to F for missing the bounty quota (was {})", p.getGameProfile().getName(), was);
            return;
        }
        if (now < m.quotaWeekStart + WEEK) return;
        if (m.quotaDone >= need) { m.quotaWeekStart = now; m.quotaDone = 0; data.setDirty(); return; }
        m.quotaStrikeUntil = now + grace;
        data.setDirty();
        p.sendSystemMessage(Component.literal("Strike! You only did " + m.quotaDone + " of your " + need + " weekly bounties. Finish "
                + (need - m.quotaDone) + " more within " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(grace) + " or you'll drop back to rank F with 0 EXP.").withStyle(ChatFormatting.RED));
    }

    public static void onLogin(ServerPlayer p) {
        check(p);
        String s = status(p.server, p.getUUID());
        if (!s.isEmpty()) p.sendSystemMessage(Component.literal(s).withStyle(s.startsWith("STRIKE") ? ChatFormatting.RED : ChatFormatting.GRAY));
    }

    private Quota() {}
}
