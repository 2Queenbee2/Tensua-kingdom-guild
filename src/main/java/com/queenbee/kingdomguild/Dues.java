package com.queenbee.kingdomguild;

import com.queenbee.kingdomguild.bounty.BountyService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/** Weekly guild dues: paid at a receptionist, they go into the guild's kingdom vault. Unpaid = no bounty board. */
public final class Dues {
    private static long week() { return Math.max(1, GuildConfig.general.duesIntervalDays) * 86_400_000L; }

    /** The adventurer's dues for one week, in bronze. */
    public static long cost(GuildData.Member m) {
        String rank = GuildService.rank(m).id;
        return GuildConfig.general.duesByRank.getOrDefault(rank, GuildConfig.general.duesByRank.getOrDefault("F", 10L));
    }

    private static boolean applies(ServerPlayer p) {
        if (!GuildConfig.general.duesEnabled || GuildService.bypass(p)) return false;
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m != null && m.quotaPausedUntil > System.currentTimeMillis()) return false;   // staff pause covers dues too
        return m != null && m.registered && !GuildData.get(p.server).guildsOf(p.getUUID()).isEmpty();
    }

    /** Starts the clock for members who have never been billed (a free first week). */
    private static GuildData.Member member(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(p.getUUID());
        if (m.duesPaidUntil == 0) { m.duesPaidUntil = System.currentTimeMillis() + week(); data.setDirty(); }
        return m;
    }

    public static boolean overdue(ServerPlayer p) {
        return applies(p) && member(p).duesPaidUntil <= System.currentTimeMillis();
    }

    /** Label for the reception button when dues are due (or nearly due), else "". */
    public static String buttonText(ServerPlayer p) {
        if (!applies(p)) return "";
        GuildData.Member m = member(p);
        long left = m.duesPaidUntil - System.currentTimeMillis();
        if (left > 2 * 86_400_000L) return "";
        return "Pay weekly dues (" + BountyService.coinText(cost(m)) + ")";
    }

    public static String overdueMessage(ServerPlayer p) {
        return "Your weekly guild dues (" + BountyService.coinText(cost(member(p))) + ") are unpaid. Pay them at a guild receptionist to use the bounty boards again.";
    }

    /** Pays one week at the receptionist of guild g. */
    public static void pay(ServerPlayer p, GuildData.Guild g) {
        if (!applies(p)) { p.sendSystemMessage(Component.literal("You have no guild dues to pay.").withStyle(ChatFormatting.YELLOW)); return; }
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = member(p);
        long cost = cost(m);
        if (!takeCoins(p, cost)) {
            p.sendSystemMessage(Component.literal("Your weekly dues are " + BountyService.coinText(cost) + ". You don't have enough coins on you.").withStyle(ChatFormatting.RED));
            return;
        }
        GuildData.Guild main = GuildService.mainGuild(p);
        GuildData.Guild to = main != null ? main : g;
        if (to.kingdom != null) KingdomsBridge.vaultAdd(p.server, to.kingdom, cost);
        m.duesPaidUntil = Math.max(System.currentTimeMillis(), m.duesPaidUntil) + week();
        m.duesWarned = false;
        data.setDirty();
        p.sendSystemMessage(Component.literal("Paid " + BountyService.coinText(cost) + " in weekly dues to " + to.name + ". You're covered for the next "
                + GuildConfig.general.duesIntervalDays + " days.").withStyle(ChatFormatting.GREEN));
    }

    /** Takes coins worth this much bronze from the inventory, giving change. */
    static boolean takeCoins(ServerPlayer p, long bronze) {
        if (p.isCreative()) return true;
        Map<String, Long> values = GuildConfig.bounties.coinValues;
        long have = 0;
        for (ItemStack s : p.getInventory().items) {
            Long v = values.get(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
            if (v != null) have += v * s.getCount();
        }
        if (have < bronze) return false;
        // spend smallest coins first
        java.util.List<Map.Entry<String, Long>> order = new java.util.ArrayList<>(values.entrySet());
        order.sort(Map.Entry.comparingByValue());
        long paid = 0;
        for (Map.Entry<String, Long> c : order) {
            for (ItemStack s : p.getInventory().items) {
                if (paid >= bronze) break;
                if (!BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(c.getKey())) continue;
                while (!s.isEmpty() && paid < bronze) { s.shrink(1); paid += c.getValue(); }
            }
        }
        for (ItemStack change : BountyService.coinStacks(paid - bronze)) if (!p.getInventory().add(change)) p.drop(change, false);
        return true;
    }

    /** Every minute: tells people their dues just came due, and removes long-unpaid members. */
    public static void tick(MinecraftServer server) {
        if (!GuildConfig.general.duesEnabled) return;
        GuildData data = GuildData.get(server);
        long now = System.currentTimeMillis();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!applies(p)) continue;
            GuildData.Member m = member(p);
            if (m.duesPaidUntil > now) continue;
            long weeksLate = (now - m.duesPaidUntil) / week() + 1;
            if (GuildConfig.general.duesKickWeeks > 0 && weeksLate > GuildConfig.general.duesKickWeeks) {
                for (GuildData.Guild g : data.guildsOf(p.getUUID())) {
                    if (p.getUUID().equals(g.master)) continue;
                    g.members.remove(p.getUUID());
                    p.sendSystemMessage(Component.literal("You were removed from " + g.name + " after " + GuildConfig.general.duesKickWeeks + " weeks of unpaid dues.").withStyle(ChatFormatting.RED));
                }
                m.duesPaidUntil = 0;
                data.setDirty();
                GuildService.refreshName(p);
                continue;
            }
            if (!m.duesWarned) { m.duesWarned = true; data.setDirty(); p.sendSystemMessage(Component.literal(overdueMessage(p)).withStyle(ChatFormatting.GOLD)); }
        }
    }

    public static void onLogin(ServerPlayer p) {
        if (overdue(p)) p.sendSystemMessage(Component.literal(overdueMessage(p)).withStyle(ChatFormatting.GOLD));
    }

    private Dues() {}
}
