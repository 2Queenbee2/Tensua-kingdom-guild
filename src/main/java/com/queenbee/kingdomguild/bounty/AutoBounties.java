package com.queenbee.kingdomguild.bounty;

import com.queenbee.kingdomguild.GuildConfig;
import com.queenbee.kingdomguild.GuildData;
import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Guilds staff switch on post their own bounties: autoPerDay a day at random times, paid by the guild. */
public final class AutoBounties {
    private static final Random RNG = new Random();

    private static GuildConfig.Bounties cfg() { return GuildConfig.bounties; }

    /** Plans today's random times for one guild, from now until midnight. */
    public static void plan(BountyData data, GuildData.Guild g) {
        long now = System.currentTimeMillis();
        long midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        List<Long> times = new ArrayList<>();
        for (int i = 0; i < Math.max(0, cfg().autoPerDay); i++) times.add(now + (long) (RNG.nextDouble() * Math.max(60_000L, midnight - now)));
        Collections.sort(times);
        data.autoTimes.put(g.id, times);
        data.setDirty();
    }

    /** Every few seconds: new day = new plan; post any guild bounty whose time has come. */
    public static void tick(MinecraftServer server) {
        BountyData data = BountyData.get(server);
        GuildData gd = GuildData.get(server);
        String today = LocalDate.now().toString();
        if (!today.equals(data.autoDay)) {
            data.autoDay = today;
            data.autoTimes.clear();
            for (GuildData.Guild g : gd.guilds.values()) if (g.autoBounties) plan(data, g);
            data.setDirty();
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, List<Long>> e : data.autoTimes.entrySet()) {
            GuildData.Guild g = gd.guild(e.getKey());
            if (g == null || !g.autoBounties) continue;
            List<Long> times = e.getValue();
            while (!times.isEmpty() && times.get(0) <= now) {
                if (post(server, g) == null) { times.remove(0); data.setDirty(); }
                else break;   // boards full: try again later today
            }
        }
    }

    /** Posts one guild bounty now. Null on success, else why not. */
    public static String post(MinecraftServer server, GuildData.Guild g) {
        BountyData data = BountyData.get(server);
        BountyData.Board free = null;
        for (BountyData.Board b : data.boardsOf(g.id)) if (data.onBoard(b.id).size() < b.capacity()) { free = b; break; }
        if (free == null) return data.boardsOf(g.id).isEmpty() ? g.name + " has no bounty board." : g.name + "'s boards are full.";

        Set<String> already = new HashSet<>();
        for (BountyData.Bounty b : data.bounties.values()) if (g.id.equals(b.guild)) already.add(b.target);
        List<Object[]> options = new ArrayList<>();   // {type, entry}
        for (GuildConfig.Bounties.AutoEntry en : cfg().autoHunts) options.add(new Object[]{BountyData.Type.HUNT, en});
        for (GuildConfig.Bounties.AutoEntry en : cfg().autoGathers) options.add(new Object[]{BountyData.Type.GATHER, en});
        Collections.shuffle(options, RNG);

        for (Object[] o : options) {
            BountyData.Type type = (BountyData.Type) o[0];
            GuildConfig.Bounties.AutoEntry en = (GuildConfig.Bounties.AutoEntry) o[1];
            if (en.target == null || en.target.isBlank() || already.contains(en.target)) continue;
            int lo = Math.max(10, Math.min(en.min, en.max)), hi = Math.min(256, Math.max(en.min, en.max));
            if (hi < lo) hi = lo;
            int amount = lo + RNG.nextInt(hi - lo + 1);
            String name, key, rank = en.rank == null ? "" : en.rank.trim().toUpperCase(Locale.ROOT);
            if (type == BountyData.Type.HUNT) {
                Optional<EntityType<?>> t = BountyService.resolveEntity(en.target);
                if (t.isEmpty() || !BountyService.isCreature(t.get())) continue;
                name = t.get().getDescription().getString(); key = t.get().getDescriptionId();
                if (rank.isEmpty()) rank = BountyService.tierFor(t.get()).rank;
            } else {
                Optional<Item> it = BountyService.resolveItem(en.target);
                if (it.isEmpty() || BountyService.blacklisted(new ItemStack(it.get()))) continue;
                name = it.get().getDescription().getString(); key = it.get().getDescriptionId();
            }
            long market = BountyService.jobMarket(type, en.target, amount);
            long value = market > 0 ? market : BountyService.jobMinimum(type, en.target, amount);
            value = Math.max(cfg().minRewardValue, Math.round(value * cfg().autoRewardMultiplier));
            if (rank.isEmpty()) rank = value < 100 ? "F" : value < 400 ? "E" : value < 1500 ? "D" : value < 5000 ? "C" : "B";
            if (BountyService.rankIndex(rank) < 0) rank = "F";

            ListTag rewards = new ListTag();
            for (ItemStack c : BountyService.coinStacks(value)) rewards.add(c.save(server.registryAccess()));
            BountyData.Bounty b = new BountyData.Bounty();
            b.id = UUID.randomUUID();
            b.guild = g.id;
            b.board = free.id;
            b.type = type;
            b.target = en.target;
            b.targetName = name;
            b.targetKey = key;
            b.amount = amount;
            b.rank = rank;
            b.rewards = rewards;
            b.rewardText = BountyService.coinText(value);
            b.poster = null;                 // posted by the guild itself: nothing to refund, gathered items aren't kept
            b.posterName = g.name;
            b.created = System.currentTimeMillis();
            b.expiresAt = cfg().autoBoardHours > 0 ? b.created + cfg().autoBoardHours * 3_600_000L : 0;
            data.bounties.put(b.id, b);
            data.setDirty();
            BoardVisuals.markDirty(free.id);
            KingdomGuild.LOG.info("{} posted its own bounty \"{}\" ({}, {})", g.name, b.title(), rank, b.rewardText);
            return null;
        }
        return "Nothing in autoHunts / autoGathers can be posted right now (all already up, unknown ids or blacklisted).";
    }

    private AutoBounties() {}
}
