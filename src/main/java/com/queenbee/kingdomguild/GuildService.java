package com.queenbee.kingdomguild;

import com.queenbee.kingdomguild.item.GuildCardItem;
import com.queenbee.kingdomguild.network.OpenCardPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Shared guild logic: player ranks, guilds and their levels, joining, founding, sponsoring, cards, fees and the name tag. */
public final class GuildService {

    // ---------- player ranks (follow the player) ----------

    /** True when OWASkillLock is installed: only then do the trial ranks (SS, SSS) exist. */
    public static boolean skillLockPresent() {
        return net.neoforged.fml.ModList.get() != null && net.neoforged.fml.ModList.get().isLoaded("owaskilllock");
    }

    /** Ranks in play: everything from ranks.json, minus the trial ranks when SkillLock isn't installed (then S is the top). */
    public static List<GuildConfig.RankDef> ranks() {
        if (skillLockPresent()) return GuildConfig.ranks.ranks;
        List<GuildConfig.RankDef> l = new java.util.ArrayList<>();
        for (GuildConfig.RankDef r : GuildConfig.ranks.ranks) if (!r.trial) l.add(r);
        return l.isEmpty() ? GuildConfig.ranks.ranks : l;
    }

    public static int rankIndex(GuildData.Member m) {
        List<GuildConfig.RankDef> r = ranks();
        if (m != null && m.trialRank != null && !m.trialRank.isEmpty()) {
            for (int i = 0; i < r.size(); i++) if (r.get(i).trial && r.get(i).id.equalsIgnoreCase(m.trialRank)) return i;
        }
        int best = 0;
        int exp = m == null ? 0 : m.exp;
        for (int i = 0; i < r.size(); i++) {
            GuildConfig.RankDef d = r.get(i);
            if (!d.trial && exp >= d.exp) best = i;
        }
        return best;
    }

    public static GuildConfig.RankDef rank(GuildData.Member m) { return ranks().get(rankIndex(m)); }

    public static String nextRankId(GuildData.Member m) {
        List<GuildConfig.RankDef> r = ranks();
        int idx = rankIndex(m);
        if (r.get(idx).trial) return "";
        for (int i = idx + 1; i < r.size(); i++) if (!r.get(i).trial) return r.get(i).id;
        return "";
    }

    public static int nextExp(GuildData.Member m) {
        List<GuildConfig.RankDef> r = ranks();
        int idx = rankIndex(m);
        if (r.get(idx).trial) return -1;
        for (int i = idx + 1; i < r.size(); i++) if (!r.get(i).trial) return r.get(i).exp;
        return -1;
    }

    public static ChatFormatting color(String name, ChatFormatting fallback) {
        ChatFormatting f = name == null ? null : ChatFormatting.getByName(name);
        return f != null && f.isColor() ? f : fallback;
    }

    /** God Mode from OWASkillLock: its permission node, or the "owa_godmode" tag the God Forge script mirrors it to. */
    @SuppressWarnings("unchecked")
    public static boolean isGod(ServerPlayer p) {
        GuildConfig.General g = GuildConfig.general;
        if (g.godModeTag != null && !g.godModeTag.isBlank() && p.getTags().contains(g.godModeTag)) return true;
        if (g.godModePermission == null || g.godModePermission.isBlank()) return false;
        try {
            for (net.neoforged.neoforge.server.permission.nodes.PermissionNode<?> node : net.neoforged.neoforge.server.permission.PermissionAPI.getRegisteredNodes()) {
                if (node.getNodeName().equals(g.godModePermission) && node.getType() == net.neoforged.neoforge.server.permission.nodes.PermissionTypes.BOOLEAN) {
                    return Boolean.TRUE.equals(net.neoforged.neoforge.server.permission.PermissionAPI.getPermission(p,
                            (net.neoforged.neoforge.server.permission.nodes.PermissionNode<Boolean>) node));
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    // ---------- guild levels ----------

    public static GuildConfig.LevelDef level(GuildData.Guild g) {
        List<GuildConfig.LevelDef> l = GuildConfig.levels.levels;
        GuildConfig.LevelDef best = l.get(0);
        for (GuildConfig.LevelDef d : l) if (g.exp >= d.exp && d.level >= best.level) best = d;
        return best;
    }

    /** Guild EXP needed for the next level, or -1 at max level. */
    public static int nextLevelExp(GuildData.Guild g) {
        int cur = level(g).level;
        int next = -1;
        for (GuildConfig.LevelDef d : GuildConfig.levels.levels) {
            if (d.level > cur && (next < 0 || d.exp < next)) next = d.exp;
        }
        return next;
    }

    public static void addGuildExp(MinecraftServer server, GuildData.Guild g, int amount) {
        GuildData data = GuildData.get(server);
        int before = level(g).level;
        g.exp = Math.max(0, g.exp + amount);
        data.setDirty();
        GuildConfig.LevelDef after = level(g);
        if (after.level > before) {
            Component msg = Component.literal(g.name + " reached guild level " + after.level + "! ")
                    .withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("Members: " + after.maxMembers + ", board sections: " + after.boardSections + ".").withStyle(ChatFormatting.YELLOW));
            for (UUID u : g.members) {
                ServerPlayer p = server.getPlayerList().getPlayer(u);
                if (p != null) p.sendSystemMessage(msg);
            }
        }
    }

    // ---------- names ----------

    /** Name of the player's main guild, or null if they are in no guild. */
    public static String mainGuildName(ServerPlayer p) {
        GuildData.Guild g = mainGuild(p);
        return g == null ? null : g.name;
    }

    public static GuildData.Guild mainGuild(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.peek(p.getUUID());
        if (m == null) return null;
        GuildData.Guild g = data.guild(m.mainGuild);
        if (g != null && g.members.contains(p.getUUID())) return g;
        List<GuildData.Guild> mine = data.guildsOf(p.getUUID());
        if (mine.isEmpty()) return null;
        m.mainGuild = mine.get(0).id;
        data.setDirty();
        return mine.get(0);
    }

    /** Problem with a proposed guild name, or null if it's fine. */
    public static String checkName(GuildData data, String name, GuildData.Guild renaming) {
        GuildConfig.General g = GuildConfig.general;
        if (name.length() < g.guildNameMinLength || name.length() > g.guildNameMaxLength)
            return "Guild names must be " + g.guildNameMinLength + "-" + g.guildNameMaxLength + " characters.";
        if (!name.matches("[A-Za-z0-9 '\\-]+")) return "Use letters, numbers, spaces, apostrophes and dashes only.";
        String lower = name.toLowerCase(Locale.ROOT);
        for (String w : g.blockedNameWords) if (!w.isBlank() && lower.contains(w.toLowerCase(Locale.ROOT))) return "That name is not allowed.";
        GuildData.Guild other = data.byName(name);
        if (other != null && other != renaming) return "A guild called \"" + other.name + "\" already exists.";
        return null;
    }

    public static String cleanName(String raw) { return raw.replaceAll("\\s+", " ").trim(); }

    /** The prefix shown before the player's name, or null when they have no guild. */
    public static MutableComponent tag(ServerPlayer p) {
        if (!GuildConfig.general.showGuildTag) return null;
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) return null;
        String name = mainGuildName(p);
        if (name == null) return null;
        MutableComponent c = Component.literal("[").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(name).withStyle(color(GuildConfig.general.guildTagColor, ChatFormatting.GOLD)));
        if (GuildConfig.general.showRankInTag) {
            GuildConfig.RankDef r = rank(m);
            c.append(Component.literal(" " + r.id).withStyle(color(r.color, ChatFormatting.WHITE)));
        }
        return c.append(Component.literal("] ").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static String tagKey(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered || !GuildConfig.general.showGuildTag) return "";
        return mainGuildName(p) + "|" + rankIndex(m) + "|" + GuildConfig.general.showRankInTag + "|" + GuildConfig.general.guildTagColor;
    }

    public static void refreshName(ServerPlayer p) {
        p.refreshDisplayName();
        p.refreshTabListName();
    }

    public static void refreshMembers(MinecraftServer server, GuildData.Guild g) {
        for (UUID u : g.members) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p != null) refreshName(p);
        }
    }

    // ---------- fees ----------

    /** What joining costs this player: the join fee, plus the license fee if it's their first guild. */
    public static String joinCostText(GuildData.Member m) {
        boolean first = m == null || !m.registered;
        GuildConfig.Fee j = GuildConfig.general.joinFee, r = GuildConfig.general.registrationFee;
        boolean jf = j == null || j.isFree(), rf = !first || r == null || r.isFree();
        if (jf && rf) return "Free";
        if (rf) return feeText(j);
        if (jf) return feeText(r);
        return feeText(j) + " + " + feeText(r);
    }

    private static boolean canPay(ServerPlayer p, GuildConfig.Fee a, GuildConfig.Fee b) {
        if (p.isCreative()) return true;
        java.util.Map<Item, Integer> need = new java.util.HashMap<>();
        for (GuildConfig.Fee f : new GuildConfig.Fee[]{a, b}) {
            if (f == null || f.isFree()) continue;
            Item it = feeItem(f);
            if (it != Items.AIR) need.merge(it, f.count, Integer::sum);
        }
        for (var en : need.entrySet()) {
            int have = 0;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) { ItemStack s = p.getInventory().getItem(i); if (s.is(en.getKey())) have += s.getCount(); }
            if (have < en.getValue()) return false;
        }
        return true;
    }

    public static String feeText(GuildConfig.Fee fee) {
        if (fee == null || fee.isFree()) return "Free";
        Item item = feeItem(fee);
        return fee.count + "x " + (item == Items.AIR ? fee.item : item.getDescription().getString());
    }

    private static Item feeItem(GuildConfig.Fee fee) {
        ResourceLocation id = ResourceLocation.tryParse(fee.item);
        return id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
    }

    public static boolean takeFee(ServerPlayer p, GuildConfig.Fee fee) {
        if (fee == null || fee.isFree() || p.isCreative()) return true;
        Item item = feeItem(fee);
        if (item == Items.AIR) return true;
        Inventory inv = p.getInventory();
        int have = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) have += s.getCount();
        }
        if (have < fee.count) return false;
        int left = fee.count;
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
            }
        }
        inv.setChanged();
        return true;
    }

    // ---------- cards ----------

    public static boolean hasOwnCard(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof GuildCardItem && p.getUUID().equals(GuildCardItem.owner(s))) return true;
        }
        return false;
    }

    public static void giveCard(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).member(p.getUUID());
        ItemStack card = GuildCardItem.create(p.getUUID(), p.getGameProfile().getName(), rankIndex(m));
        if (!p.getInventory().add(card)) p.drop(card, false);
    }

    /** The player's party name for the card, or "" when not in one. */
    static String partyText(ServerPlayer p) {
        GuildData.Party party = GuildData.get(p.server).partyOf(p.getUUID());
        return party == null ? "" : party.name;
    }

    public static void updateCards(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null) return;
        int idx = rankIndex(m);
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof GuildCardItem && p.getUUID().equals(GuildCardItem.owner(s)) && GuildCardItem.rankIndex(s) != idx) {
                GuildCardItem.setRankIndex(s, idx);
            }
        }
    }

    public static void openCard(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) {
            p.sendSystemMessage(Component.literal("You don't have a guild license yet. Join a guild at one of its receptionists.").withStyle(ChatFormatting.RED));
            return;
        }
        GuildConfig.RankDef r = rank(m);
        String kingdom = KingdomsBridge.of(p.getUUID()).map(KingdomsBridge.KingdomInfo::name).orElse("No kingdom");
        String guild = mainGuildName(p);
        Integer color = color(r.color, ChatFormatting.WHITE).getColor();
        com.queenbee.kingdomguild.bounty.BountyData.Bounty q = com.queenbee.kingdomguild.bounty.BountyService.currentQuest(p);
        String quota = Quota.status(p.server, p.getUUID());
        String quest = q == null ? quota : q.title() + "  (rank " + q.rank + ")";
        String progress = q == null ? "" : (quota.isEmpty() ? "" : quota + "   ") + (q.state == com.queenbee.kingdomguild.bounty.BountyData.State.COMPLETE
                ? "Completed - return the paper to a receptionist"
                : "Progress: " + Math.min(q.progress, q.amount) + " / " + q.amount + "   Reward: " + q.rewardText)
                + (q.dueAt > 0 ? "   Time left: " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(q.dueAt - System.currentTimeMillis()) : "");
        PacketDistributor.sendToPlayer(p, new OpenCardPayload(p.getGameProfile().getName(), kingdom, guild == null ? "No guild" : guild,
                r.id, color == null ? 0xFFFFFF : color, m.exp, nextExp(m), nextRankId(m), quest, progress, partyText(p)));
    }

    // ---------- membership ----------

    /** Joins a guild at its receptionist. Issues the license (card) on first join. */
    /** Guilds the player would have to give up to join g (empty = a plain join). */
    public static java.util.List<GuildData.Guild> transferFrom(ServerPlayer p, GuildData.Guild g) {
        java.util.List<GuildData.Guild> cur = new java.util.ArrayList<>(GuildData.get(p.server).guildsOf(p.getUUID()));
        cur.removeIf(x -> x.id.equals(g.id));
        return GuildConfig.general.maxGuildsPerPlayer <= 1 || cur.size() >= GuildConfig.general.maxGuildsPerPlayer ? cur : java.util.List.of();
    }

    /** Why the player can't join/transfer into g right now (null = they can), and how long is left. */
    /** Admins with /guildadmin bypass on skip join/transfer/leave timers, the posting wait and the guild-count limits. Resets on restart. */
    public static final java.util.Set<UUID> BYPASS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static boolean bypass(ServerPlayer p) { return BYPASS.contains(p.getUUID()); }

    public static String joinBlock(ServerPlayer p, GuildData.Guild g, long[] waitOut) {
        if (bypass(p)) {
            for (GuildData.Guild o : transferFrom(p, g))
                if (p.getUUID().equals(o.master) && o.vice == null) return "You lead " + o.name + " and it has no vice master. Name one with /guild vice, or hand it over with /guild transfer, before moving to another guild.";
            return null;
        }
        GuildData.Member m = GuildData.get(p.server).member(p.getUUID());
        long now = System.currentTimeMillis();
        java.util.List<GuildData.Guild> from = transferFrom(p, g);
        if (!from.isEmpty()) {
            for (GuildData.Guild o : from)
                if (p.getUUID().equals(o.master) && o.vice == null) return "You lead " + o.name + " and it has no vice master. Name one with /guild vice, or hand it over with /guild transfer, before moving to another guild.";
            long until = m.lastJoin + GuildConfig.general.transferLockHours * 3_600_000L;
            if (m.lastJoin > 0 && until > now) { waitOut[0] = until - now; return "You only just joined " + from.get(0).name + ". You can transfer in " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(until - now) + "."; }
        } else {
            long until = m.lastLeave + GuildConfig.general.rejoinWaitHours * 3_600_000L;
            if (m.lastLeave > 0 && until > now) { waitOut[0] = until - now; return "You left a guild recently. You can join again in " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(until - now) + "."; }
        }
        return null;
    }

    public static String transferCostText() {
        GuildConfig.Fee j = GuildConfig.general.joinFee, t = GuildConfig.general.transferFee;
        boolean jf = j == null || j.isFree(), tf = t == null || t.isFree();
        if (jf && tf) return "Free";
        if (jf) return feeText(t);
        if (tf) return feeText(j);
        return feeText(j) + " + " + feeText(t);
    }

    public static void join(ServerPlayer p, GuildData.Guild g) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(p.getUUID());
        if (g.members.contains(p.getUUID())) { p.sendSystemMessage(Component.literal("You're already a member of " + g.name + ".").withStyle(ChatFormatting.YELLOW)); return; }
        long[] wait = {0};
        String block = joinBlock(p, g, wait);
        if (block != null) { p.sendSystemMessage(Component.literal(block).withStyle(ChatFormatting.RED)); return; }
        java.util.List<GuildData.Guild> from = transferFrom(p, g);
        boolean transfer = !from.isEmpty();
        if (!transfer && data.guildsOf(p.getUUID()).size() >= GuildConfig.general.maxGuildsPerPlayer) {
            p.sendSystemMessage(Component.literal("You can be in at most " + GuildConfig.general.maxGuildsPerPlayer + " guilds. Leave one first.").withStyle(ChatFormatting.RED));
            return;
        }
        GuildConfig.LevelDef lvl = level(g);
        if (g.members.size() >= lvl.maxMembers) {
            p.sendSystemMessage(Component.literal(g.name + " is full (" + lvl.maxMembers + " members at level " + lvl.level + ").").withStyle(ChatFormatting.RED));
            return;
        }
        if (GuildConfig.general.requireKingdomToJoin && KingdomsBridge.of(p.getUUID()).isEmpty()) {
            p.sendSystemMessage(Component.literal("You must belong to a kingdom to join a guild.").withStyle(ChatFormatting.RED));
            return;
        }
        boolean first = !m.registered;
        GuildConfig.Fee second = transfer ? GuildConfig.general.transferFee : first ? GuildConfig.general.registrationFee : null;
        if (!canPay(p, GuildConfig.general.joinFee, second)) {
            p.sendSystemMessage(Component.literal((transfer ? "Transferring costs " + transferCostText() : "Joining costs " + joinCostText(m)) + ".").withStyle(ChatFormatting.RED));
            return;
        }
        takeFee(p, GuildConfig.general.joinFee);
        if (second != null) takeFee(p, second);
        // the waiver: membership of the old guild ends
        for (GuildData.Guild o : from) {
            if (p.getUUID().equals(o.master)) Leadership.handOver(p.server, o, "moved to another guild");
            o.members.remove(p.getUUID());
            p.sendSystemMessage(Component.literal("You relinquished your membership of " + o.name + ".").withStyle(ChatFormatting.GRAY));
        }
        g.members.add(p.getUUID());
        if (transfer || m.mainGuild == null || data.guild(m.mainGuild) == null) m.mainGuild = g.id;
        m.lastJoin = System.currentTimeMillis();
        m.registered = true;
        data.setDirty();
        if (first) giveCard(p);
        else updateCards(p);
        refreshName(p);
        p.sendSystemMessage(Component.literal("Welcome to " + g.name + "!" + (first ? " Here is your Guild Card. You start at rank " + rank(m).id + "."
                : transfer ? " Your Guild Card and records have been transferred. You can't transfer again for " + GuildConfig.general.transferLockHours + " hours." : "")).withStyle(ChatFormatting.GREEN));
        if (first) openCard(p);   // show the new card straight away
    }

    public static void leave(ServerPlayer p, GuildData.Guild g) {
        GuildData data = GuildData.get(p.server);
        if (!g.members.contains(p.getUUID())) { p.sendSystemMessage(Component.literal("You're not in " + g.name + ".").withStyle(ChatFormatting.RED)); return; }
        if (p.getUUID().equals(g.master) && !Leadership.handOver(p.server, g, "left the guild")) {
            p.sendSystemMessage(Component.literal("You lead " + g.name + " and it has no vice master. Name one with /guild vice <member>, hand it over with /guild transfer, or disband it with /guild disband.").withStyle(ChatFormatting.RED));
            return;
        }
        g.members.remove(p.getUUID());
        GuildData.Member m = data.member(p.getUUID());
        if (g.id.equals(m.mainGuild)) m.mainGuild = null;
        m.lastLeave = System.currentTimeMillis();
        data.setDirty();
        refreshName(p);
        p.sendSystemMessage(Component.literal("You left " + g.name + "." + (GuildConfig.general.rejoinWaitHours > 0
                ? " You can join a guild again in " + GuildConfig.general.rejoinWaitHours + " hours." : "")).withStyle(ChatFormatting.YELLOW));
    }

    public static void replaceCard(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) { p.sendSystemMessage(Component.literal("You don't have a guild license yet.").withStyle(ChatFormatting.RED)); return; }
        if (hasOwnCard(p)) { p.sendSystemMessage(Component.literal("You already carry your Guild Card.").withStyle(ChatFormatting.YELLOW)); return; }
        if (!takeFee(p, GuildConfig.general.replacementCardFee)) {
            p.sendSystemMessage(Component.literal("A replacement card costs " + feeText(GuildConfig.general.replacementCardFee) + ".").withStyle(ChatFormatting.RED));
            return;
        }
        giveCard(p);
        p.sendSystemMessage(Component.literal("Here is your new Guild Card.").withStyle(ChatFormatting.GREEN));
    }

    // ---------- founding and sponsoring ----------

    public static boolean isSponsorRank(KingdomsBridge.KingdomInfo k, UUID player) {
        if (k.isKing(player)) return GuildConfig.general.sponsorKingdomRanks.stream().anyMatch(r -> r.equalsIgnoreCase("KING"));
        return GuildConfig.general.sponsorKingdomRanks.stream().anyMatch(r -> r.equalsIgnoreCase(k.rank()));
    }

    /** Founds a guild. Allowed for kings, sponsored members and players with kingdom_guild.create. No NPC needed. */
    public static GuildData.Guild create(ServerPlayer p, String rawName) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(p.getUUID());
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        boolean perm = GuildPermissions.has(p, GuildPermissions.CREATE);
        // founding counts as joining: same 24-hour locks, and the kingdom needs enough members
        if (!bypass(p)) {
            GuildData.Member fm = data.member(p.getUUID());
            long now = System.currentTimeMillis();
            long lockUntil = fm.lastJoin + GuildConfig.general.transferLockHours * 3_600_000L;
            if (fm.lastJoin > 0 && lockUntil > now) {
                p.sendSystemMessage(Component.literal("You joined a guild recently. You can found one in " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(lockUntil - now) + ".").withStyle(ChatFormatting.RED));
                return null;
            }
            long leaveUntil = fm.lastLeave + GuildConfig.general.rejoinWaitHours * 3_600_000L;
            if (fm.lastLeave > 0 && leaveUntil > now) {
                p.sendSystemMessage(Component.literal("You left a guild recently. You can found one in " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(leaveUntil - now) + ".").withStyle(ChatFormatting.RED));
                return null;
            }
            if (k.isPresent() && !perm) {
                int need = KingdomWatch.membersToFound(p.server), have = KingdomsBridge.membersOf(k.get().id());
                if (have < need) {
                    p.sendSystemMessage(Component.literal(k.get().name() + " needs at least " + need + " members to found a guild (it has " + have + "). Recruit more first.").withStyle(ChatFormatting.RED));
                    return null;
                }
            }
        }
        if (KingdomsBridge.available()) {
            // guilds belong to kingdoms: the founder must be in one, whatever their permissions
            if (k.isEmpty()) {
                p.sendSystemMessage(Component.literal("You must be in a kingdom to found a guild.").withStyle(ChatFormatting.RED));
                return null;
            }
        } else if (!perm) {
            p.sendSystemMessage(Component.literal("You don't have permission to found a guild.").withStyle(ChatFormatting.RED));
            return null;
        }
        boolean king = k.isPresent() && k.get().isKing(p.getUUID());
        // a sponsorship only counts in the kingdom it was given for (admin sponsorships: the player's current kingdom)
        boolean sponsored = m.sponsoredBy != null && k.isPresent() && (m.sponsorKingdom == null || k.get().id().equals(m.sponsorKingdom));
        if (!king && !perm && !sponsored) {
            p.sendSystemMessage(Component.literal("Only your kingdom's King can found a guild, or a member sponsored by their King or a Lord (/sponsor).").withStyle(ChatFormatting.RED));
            return null;
        }
        if (!perm && data.ledBy(p.getUUID()).size() >= GuildConfig.general.maxGuildsLedPerPlayer) {
            p.sendSystemMessage(Component.literal("You already lead " + GuildConfig.general.maxGuildsLedPerPlayer + " guild(s).").withStyle(ChatFormatting.RED));
            return null;
        }
        // one guild at a time: founding a guild means leaving the one you're in (unless you lead it)
        java.util.List<GuildData.Guild> current = new java.util.ArrayList<>(data.guildsOf(p.getUUID()));
        boolean oneGuild = GuildConfig.general.maxGuildsPerPlayer <= 1;
        if (!perm && !bypass(p) && !oneGuild && current.size() >= GuildConfig.general.maxGuildsPerPlayer) {
            p.sendSystemMessage(Component.literal("You're in too many guilds to found another. Leave one first.").withStyle(ChatFormatting.RED));
            return null;
        }
        if (oneGuild) for (GuildData.Guild o : current) if (p.getUUID().equals(o.master) && o.vice == null) {
            p.sendSystemMessage(Component.literal("You already lead " + o.name + " and it has no vice master. Name one with /guild vice, or hand it over with /guild transfer, first.").withStyle(ChatFormatting.RED));
            return null;
        }
        String name = cleanName(rawName);
        String problem = checkName(data, name, null);
        if (problem != null) { p.sendSystemMessage(Component.literal(problem).withStyle(ChatFormatting.RED)); return null; }
        if (!takeFee(p, GuildConfig.general.guildCreateFee)) {
            p.sendSystemMessage(Component.literal("Founding a guild costs " + feeText(GuildConfig.general.guildCreateFee) + ".").withStyle(ChatFormatting.RED));
            return null;
        }
        GuildData.Guild g = new GuildData.Guild();
        g.id = UUID.randomUUID();
        g.name = name;
        g.master = p.getUUID();
        g.masterName = p.getGameProfile().getName();
        g.founder = p.getUUID();
        g.founderName = p.getGameProfile().getName();
        g.kingdom = k.map(KingdomsBridge.KingdomInfo::id).orElse(null);
        g.created = System.currentTimeMillis();
        if (oneGuild) for (GuildData.Guild o : current) {
            if (p.getUUID().equals(o.master)) Leadership.handOver(p.server, o, "left to found a new guild");
            o.members.remove(p.getUUID());
            p.sendSystemMessage(Component.literal("You relinquished your membership of " + o.name + " to found your own guild.").withStyle(ChatFormatting.GRAY));
        }
        g.members.add(p.getUUID());
        data.member(p.getUUID()).mainGuild = g.id;
        data.member(p.getUUID()).lastJoin = System.currentTimeMillis();
        data.guilds.put(g.id, g);

        boolean first = !m.registered;
        m.registered = true;
        if (m.mainGuild == null || data.guild(m.mainGuild) == null) m.mainGuild = g.id;
        if (!king && !perm) { m.sponsoredBy = null; m.sponsorKingdom = null; } // sponsorship used up
        data.setDirty();
        if (first) giveCard(p);
        refreshName(p);
        p.sendSystemMessage(Component.literal("You founded " + name + "! ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal("Open a ticket so staff can set up its receptionist (/guild add " + name + ").").withStyle(ChatFormatting.GRAY)));
        KingdomGuild.LOG.info("{} founded guild \"{}\"", p.getGameProfile().getName(), name);
        return g;
    }

    public static boolean isMember(UUID id, MinecraftServer server) {
        GuildData.Member m = GuildData.get(server).peek(id);
        return m != null && m.registered;
    }

    public static void addExp(ServerPlayer p, int amount) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(p.getUUID());
        int before = rankIndex(m);
        m.exp = Math.max(0, m.exp + amount);
        data.setDirty();
        int after = rankIndex(m);
        if (after > before && m.registered) {
            GuildConfig.RankDef r = rank(m);
            p.sendSystemMessage(Component.literal("Guild rank up! You are now rank ")
                    .withStyle(ChatFormatting.GREEN)
                    .append(Component.literal(r.id).withStyle(color(r.color, ChatFormatting.WHITE), ChatFormatting.BOLD)));
        }
        updateCards(p);
        refreshName(p);
    }

    private GuildService() {}
}
