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
        if (!KingdomsBridge.available()) return;
        java.util.List<KingdomsBridge.Summary> kingdoms = KingdomsBridge.all();
        growth(server, kingdoms);
        collectDebt(server, kingdoms);
        if (GuildConfig.general.soloKingdomMinutes <= 0) return;
        GuildData data = GuildData.get(server);
        long now = System.currentTimeMillis();
        Set<UUID> alive = new HashSet<>();
        for (KingdomsBridge.Summary k : kingdoms) {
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
                // the vault isn't lost: its coins go to the King's /bounty chest first
                java.util.List<net.minecraft.world.item.ItemStack> coins = k.leader() == null ? java.util.List.of() : KingdomsBridge.vaultEmpty(server, k.id());
                for (net.minecraft.world.item.ItemStack st : coins)
                    com.queenbee.kingdomguild.bounty.BountyChest.deliver(server, k.leader(), st.save(server.registryAccess()));
                if (!coins.isEmpty()) {
                    ServerPlayer king = server.getPlayerList().getPlayer(k.leader());
                    if (king != null) king.sendSystemMessage(Component.literal("The coins in " + k.name() + "'s vault were moved to your /bounty chest.").withStyle(ChatFormatting.YELLOW));
                    KingdomGuild.LOG.info("Moved {} vault coin stacks of {} to its King's bounty chest", coins.size(), k.name());
                }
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

    // ---------- kingdom growth & tax (off until /guildadmin kingdomgrowth on) ----------

    /** Members the kingdom should have at its age (0 = none required yet). */
    public static int requiredMembers(GuildData data, UUID kingdom) {
        Long born = data.kingdomBorn.get(kingdom);
        if (born == null) return 0;
        long ageDays = (System.currentTimeMillis() - born) / 86_400_000L;
        int need = 0;
        for (GuildConfig.General.Milestone ms : GuildConfig.general.growthMilestones) if (ageDays >= ms.days) need = Math.max(need, ms.members);
        return need;
    }

    public static boolean inDebt(MinecraftServer server, UUID kingdom) {
        return kingdom != null && GuildConfig.general.growthEnabled && GuildData.get(server).kingdomDebt.getOrDefault(kingdom, 0L) > 0;
    }

    /** True if this guild is suspended because its kingdom owes tax. */
    public static boolean suspended(MinecraftServer server, GuildData.Guild g) {
        return g != null && inDebt(server, g.kingdom);
    }

    static void growth(MinecraftServer server, java.util.List<KingdomsBridge.Summary> kingdoms) {
        GuildData data = GuildData.get(server);
        long now = System.currentTimeMillis();
        for (KingdomsBridge.Summary k : kingdoms) {
            if (data.kingdomBorn.putIfAbsent(k.id(), now) == null) data.setDirty();
            if (!GuildConfig.general.growthEnabled) continue;
            if (GuildConfig.general.soloKingdomExempt.stream().anyMatch(n -> n.equalsIgnoreCase(k.name()))) continue;
            int need = requiredMembers(data, k.id());
            int missing = Math.max(0, need - k.members());
            long debt = data.kingdomDebt.getOrDefault(k.id(), 0L);
            if (missing == 0 && debt == 0) { if (data.kingdomNextTax.remove(k.id()) != null) data.setDirty(); continue; }
            Long next = data.kingdomNextTax.get(k.id());
            long interval = Math.max(1, GuildConfig.general.taxIntervalDays) * 86_400_000L;
            if (next == null) {   // first notice: a day to recruit before the first tax
                data.kingdomNextTax.put(k.id(), now + 86_400_000L);
                data.setDirty();
                tell(server, k, "Your kingdom " + k.name() + " should have " + need + " members by now (it has " + k.members() + "). "
                        + "Recruit within 1 day or the vault pays " + coins(missing * GuildConfig.general.taxPerMissingMember) + " in kingdom tax every " + GuildConfig.general.taxIntervalDays + " days.", ChatFormatting.GOLD);
                continue;
            }
            if (now < next) continue;
            long due = missing * GuildConfig.general.taxPerMissingMember + debt;
            long have = Math.max(0, KingdomsBridge.vaultBronze(k.id()));
            long paid = Math.min(have, due);
            if (paid > 0 && !KingdomsBridge.vaultTake(server, k.id(), paid)) paid = 0;
            long left = due - paid;
            if (left > 0) data.kingdomDebt.put(k.id(), left); else data.kingdomDebt.remove(k.id());
            data.kingdomNextTax.put(k.id(), now + interval);
            data.setDirty();
            KingdomGuild.LOG.info("Kingdom tax {}: due {}, paid {}, debt {}", k.name(), due, paid, left);
            if (left > 0) tell(server, k, "Kingdom tax: " + k.name() + "'s vault paid " + coins(paid) + " of " + coins(due) + ". It now owes " + coins(left)
                    + ": its guilds are suspended and it can't claim territory or buy land until the debt is paid. Put coins in the vault.", ChatFormatting.RED);
            else tell(server, k, "Kingdom tax: " + coins(paid) + " was taken from " + k.name() + "'s vault (" + missing + " member(s) short of " + need + ").", ChatFormatting.GOLD);
        }
    }

    private static String coins(long bronze) { return com.queenbee.kingdomguild.bounty.BountyService.coinText(bronze); }

    private static void tell(MinecraftServer server, KingdomsBridge.Summary k, String msg, ChatFormatting color) {
        ServerPlayer king = k.leader() == null ? null : server.getPlayerList().getPlayer(k.leader());
        if (king != null) king.sendSystemMessage(Component.literal(msg).withStyle(color));
    }

    /** Debt can be paid off early: checked whenever the tick runs, takes what the vault holds. */
    static void collectDebt(MinecraftServer server, java.util.List<KingdomsBridge.Summary> kingdoms) {
        if (!GuildConfig.general.growthEnabled) return;
        GuildData data = GuildData.get(server);
        for (KingdomsBridge.Summary k : kingdoms) {
            long debt = data.kingdomDebt.getOrDefault(k.id(), 0L);
            if (debt <= 0) continue;
            long have = Math.max(0, KingdomsBridge.vaultBronze(k.id()));
            if (have <= 0) continue;
            long pay = Math.min(have, debt);
            if (!KingdomsBridge.vaultTake(server, k.id(), pay)) continue;
            if (debt - pay > 0) data.kingdomDebt.put(k.id(), debt - pay);
            else {
                data.kingdomDebt.remove(k.id());
                tell(server, k, k.name() + "'s tax debt is paid. Its guilds are open again.", ChatFormatting.GREEN);
            }
            data.setDirty();
        }
    }

    /** In-debt kingdoms can't claim territory or buy land. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void onCommand(net.neoforged.neoforge.event.CommandEvent e) {
        if (!GuildConfig.general.growthEnabled) return;
        if (!(e.getParseResults().getContext().getSource().getEntity() instanceof ServerPlayer p)) return;
        String input = e.getParseResults().getReader().getString().trim().toLowerCase(java.util.Locale.ROOT);
        if (input.startsWith("/")) input = input.substring(1);
        String in = input;
        if (GuildConfig.general.debtBlockedCommands.stream().noneMatch(c -> in.startsWith(c.toLowerCase(java.util.Locale.ROOT)))) return;
        KingdomsBridge.of(p.getUUID()).ifPresent(k -> {
            if (inDebt(p.server, k.id())) {
                e.setCanceled(true);
                p.sendSystemMessage(Component.literal(k.name() + " owes " + coins(GuildData.get(p.server).kingdomDebt.getOrDefault(k.id(), 0L))
                        + " in kingdom tax. Pay it into the vault before claiming territory or buying land.").withStyle(ChatFormatting.RED));
            }
        });
    }

    private KingdomWatch() {}
}
