package com.queenbee.kingdomguild.bounty;

import com.queenbee.kingdomguild.GuildConfig;
import com.queenbee.kingdomguild.GuildData;
import com.queenbee.kingdomguild.GuildService;
import com.queenbee.kingdomguild.KingdomGuild;
import com.queenbee.kingdomguild.KingdomsBridge;
import com.queenbee.kingdomguild.item.BountyPaperItem;
import com.queenbee.kingdomguild.network.OpenBoardPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class BountyService {
    /** Testing switch (/guildadmin selftake): lets posters take their own bounties. Off again after a restart. */
    public static boolean SELF_TAKE = false;

    public static final List<String> POST_RANKS = List.of("F", "E", "D", "C", "B", "A", "S");

    private static Component red(String s) { return Component.literal(s).withStyle(ChatFormatting.RED); }
    private static Component green(String s) { return Component.literal(s).withStyle(ChatFormatting.GREEN); }

    // ---------- target lookup ----------

    private static Optional<ResourceLocation> lookup(String raw, java.util.function.Predicate<ResourceLocation> exists, Iterable<ResourceLocation> all) {
        String in = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (in.isEmpty()) return Optional.empty();
        if (in.contains(":")) {
            ResourceLocation id = ResourceLocation.tryParse(in);
            return id != null && exists.test(id) ? Optional.of(id) : Optional.empty();
        }
        for (String ns : List.of("minecraft", "tensura")) {
            ResourceLocation id = ResourceLocation.tryParse(ns + ":" + in);
            if (id != null && exists.test(id)) return Optional.of(id);
        }
        for (ResourceLocation id : all) if (id.getPath().equals(in)) return Optional.of(id);
        return Optional.empty();
    }

    /** Real creatures only: living entity types (they have attributes), not spells, projectiles or effects. */
    public static boolean isCreature(EntityType<?> t) {
        if (t == EntityType.PLAYER) return false;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
        for (String b : GuildConfig.bounties.huntBlacklist) {
            if (b.endsWith("*") ? id.startsWith(b.substring(0, b.length() - 1)) : id.equals(b)) return false;
        }
        try {
            @SuppressWarnings("unchecked")
            EntityType<? extends net.minecraft.world.entity.LivingEntity> lt = (EntityType<? extends net.minecraft.world.entity.LivingEntity>) t;
            return net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(lt);
        } catch (ClassCastException e) {
            return false;
        }
    }

    public static Optional<EntityType<?>> resolveEntity(String raw) {
        String in = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (!in.contains(":")) {
            // prefer a creature with that name in any namespace (minecraft, tensura, then addons)
            for (String ns : List.of("minecraft", "tensura")) {
                ResourceLocation id = ResourceLocation.tryParse(ns + ":" + in);
                if (id != null && BuiltInRegistries.ENTITY_TYPE.containsKey(id) && isCreature(BuiltInRegistries.ENTITY_TYPE.get(id)))
                    return Optional.of(BuiltInRegistries.ENTITY_TYPE.get(id));
            }
            for (ResourceLocation id : BuiltInRegistries.ENTITY_TYPE.keySet()) {
                EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.get(id);
                if (id.getPath().equals(in) && isCreature(t)) return Optional.of(t);
            }
            return Optional.empty();
        }
        return lookup(raw, BuiltInRegistries.ENTITY_TYPE::containsKey, BuiltInRegistries.ENTITY_TYPE.keySet())
                .map(BuiltInRegistries.ENTITY_TYPE::get)
                .filter(BountyService::isCreature);
    }

    /** "tensura:black_spider" -> "Black Spider" (used where the server can't translate mod names). */
    public static String pretty(ResourceLocation id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.getPath().split("_")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    public static Optional<Item> resolveItem(String raw) {
        return lookup(raw, BuiltInRegistries.ITEM::containsKey, BuiltInRegistries.ITEM.keySet())
                .map(BuiltInRegistries.ITEM::get)
                .filter(i -> i != Items.AIR);
    }

    public static boolean blacklisted(ItemStack s) {
        String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
        for (String b : GuildConfig.bounties.rewardBlacklist) {
            if (b.endsWith("*") ? id.startsWith(b.substring(0, b.length() - 1)) : id.equals(b)) return true;
        }
        return false;
    }

    public static int rankIndex(String rank) {
        return POST_RANKS.indexOf(rank.toUpperCase(Locale.ROOT));
    }

    // ---------- writing ----------

    /** Time left before this player may post another bounty for the same item or creature (0 = allowed). */
    public static long sameTargetWait(ServerPlayer p, String target) {
        int hours = ESCORT_ID.equals(target) ? GuildConfig.bounties.escortCooldownHours : GuildConfig.bounties.sameTargetCooldownHours;
        if (com.queenbee.kingdomguild.GuildService.bypass(p) || hours <= 0) return 0;
        Long until = BountyData.get(p.server).sameTarget.get(p.getUUID() + "|" + target);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    private static String sameTargetMessage(String name, long wait) {
        return "You posted a bounty for " + name + " recently. You can post another one for it in " + BountyData.Bounty.left(wait) + ".";
    }

    /** Everything the writing screen shows, and the first problem stopping the bounty (null = ready). */
    public record Quote(List<String> lines, String problem, BountyData.Type type, String targetId, String targetName, String targetKey,
                        ListTag rewards, List<String> parts) {}

    public static final String ESCORT_ID = "kingdom_guild:escort";
    public static final List<String> PLACES = List.of("overworld", "nether", "end");

    public static String placeLabel(String place) {
        return switch (place) { case "nether" -> "Nether"; case "end" -> "End"; default -> "Overworld"; };
    }

    /** Price of an escort: the length's set cost plus the boss extra. -1 if the length isn't offered. */
    public static long escortPrice(int minutes, boolean boss) {
        Integer base = GuildConfig.bounties.escortPrices.get(String.valueOf(minutes));
        if (base == null) return -1;
        return base + (boss ? GuildConfig.bounties.escortBossExtra : 0);
    }

    /** Escort target text from the writing screen: "place|boss(0/1)|what to guard against". */
    public record EscortSpec(String place, boolean boss, String note) {
        static EscortSpec parse(String s) {
            String[] parts = (s == null ? "" : s).split("\\|", 3);
            String place = parts.length > 0 && PLACES.contains(parts[0]) ? parts[0] : "overworld";
            boolean boss = parts.length > 1 && "1".equals(parts[1]);
            String note = parts.length > 2 ? parts[2].trim() : "";
            return new EscortSpec(place, boss, note);
        }
        String display() { return placeLabel(place) + (boss ? ", boss fight" : "") + " - " + note; }
    }

    private static Quote escortQuote(ServerPlayer p, WriteBountyMenu menu, String target, int amount, String rank) {
        List<String> lines = new ArrayList<>();
        EscortSpec spec = EscortSpec.parse(target);
        String problem = null;
        long price = escortPrice(amount, spec.boss());
        lines.add("Protection duty: guard you for " + amount + " minutes");
        lines.add("Place: " + placeLabel(spec.place()) + (spec.boss() ? ", boss fight" : ""));
        int maxNote = Math.max(10, GuildConfig.bounties.escortNoteMaxLength);
        if (spec.note().length() < 3) problem = "Describe what the guard is protecting you from (e.g. a raid on my base).";
        else if (spec.note().length() > maxNote) problem = "Keep the description under " + maxNote + " characters.";
        if (problem == null && price < 0) problem = "Protection jobs last " + String.join(", ", GuildConfig.bounties.escortPrices.keySet()) + " minutes.";
        if (problem == null && rankIndex(rank) < 0) problem = "Pick a rank from F to S.";
        if (problem == null) { long wait = sameTargetWait(p, ESCORT_ID); if (wait > 0) problem = "You can post another protection bounty in " + BountyData.Bounty.left(wait) + "."; }
        ListTag rewards = new ListTag();
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < menu.rewards.getContainerSize(); i++) {
            ItemStack r = menu.rewards.getItem(i);
            if (r.isEmpty()) continue;
            if (problem == null && blacklisted(r)) problem = r.getHoverName().getString() + " can't be used as a bounty reward.";
            if (problem == null && (r.getItem() instanceof BountyPaperItem || r.getItem() instanceof com.queenbee.kingdomguild.item.GuildCardItem))
                problem = "That can't be used as a bounty reward.";
            rewards.add(r.save(p.registryAccess()));
            parts.add(r.getCount() + "x " + r.getHoverName().getString());
        }
        long value = coinValue(p, rewards);
        if (price >= 0) {
            lines.add("Price: " + coinText(price) + (spec.boss() ? " (incl. +" + GuildConfig.bounties.escortBossExtra + " boss)" : ""));
            lines.add("Your reward: " + (rewards.isEmpty() ? "none yet" : value == 0 ? "can't be priced" : "about " + coinText(value)));
            if (value > 0) lines.add("Guild bonus: +" + coinText(bonusValue(Math.min(value, price))));
            if (problem == null && rewards.isEmpty()) problem = "Put at least one reward in the reward slots.";
            if (problem == null && value < price) problem = "A protection job of " + amount + " minutes" + (spec.boss() ? " with a boss fight" : "") + " costs " + coinText(price) + ". Add more to the reward.";
        }
        return new Quote(lines, problem, BountyData.Type.ESCORT, ESCORT_ID, spec.display(), "", rewards, parts);
    }

    public static Quote quote(ServerPlayer p, WriteBountyMenu menu, int type, String target, int amount, String rank) {
        if (type == 2) return escortQuote(p, menu, target, amount, rank);
        List<String> lines = new ArrayList<>();
        BountyData.Type t = type == 1 ? BountyData.Type.GATHER : BountyData.Type.HUNT;
        String targetId = null, targetName = null, targetKey = null;
        String problem = null;
        if (target == null || target.isBlank()) problem = t == BountyData.Type.HUNT ? "Pick a creature to hunt." : "Pick an item to gather.";
        else if (t == BountyData.Type.HUNT) {
            Optional<EntityType<?>> e = resolveEntity(target);
            if (e.isEmpty()) problem = "Unknown creature \"" + target + "\". Pick one from the suggestions, e.g. goblin or direwolf.";
            else {
                ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(e.get());
                targetId = key.toString(); targetName = pretty(key); targetKey = e.get().getDescriptionId();
            }
        } else {
            Optional<Item> i = resolveItem(target);
            if (i.isEmpty()) problem = "Unknown item \"" + target + "\". Pick one from the suggestions, e.g. iron_ingot.";
            else {
                ResourceLocation key = BuiltInRegistries.ITEM.getKey(i.get());
                targetId = key.toString(); targetName = pretty(key); targetKey = i.get().getDescriptionId();
            }
        }
        int max = GuildConfig.bounties.maxAmount, min = Math.max(1, GuildConfig.bounties.minAmount);
        boolean amountOk = amount >= min && amount <= max;
        boolean rankOk = rankIndex(rank) >= 0;
        if (targetId != null && t == BountyData.Type.HUNT) {
            GuildConfig.Bounties.HuntTier tier = tierFor(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(targetId)));
            int tol = Math.max(0, GuildConfig.bounties.rankTolerance);
            lines.add(targetName + ": rank " + tier.rank + " creature");
            lines.add("Allowed bounty rank: " + rankSpan(tier.rank, tol));
            if (problem == null && rankOk && Math.abs(rankIndex(rank) - rankIndex(tier.rank)) > tol)
                problem = targetName + " is a rank " + tier.rank + " creature, so its bounty must be rank " + rankSpan(tier.rank, tol) + ".";
        }
        if (problem == null && targetId != null) {
            long wait = sameTargetWait(p, targetId);
            if (wait > 0) problem = sameTargetMessage(targetName, wait);
        }
        if (problem == null && !amountOk) problem = "Amount must be " + min + "-" + max + ".";
        if (problem == null && !rankOk) problem = "Pick a rank from F to S.";

        ListTag rewards = new ListTag();
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < menu.rewards.getContainerSize(); i++) {
            ItemStack r = menu.rewards.getItem(i);
            if (r.isEmpty()) continue;
            if (problem == null && blacklisted(r)) problem = r.getHoverName().getString() + " can't be used as a bounty reward.";
            if (problem == null && (r.getItem() instanceof BountyPaperItem || r.getItem() instanceof com.queenbee.kingdomguild.item.GuildCardItem))
                problem = "That can't be used as a bounty reward.";
            rewards.add(r.save(p.registryAccess()));
            parts.add(r.getCount() + "x " + r.getHoverName().getString());
        }
        long value = coinValue(p, rewards);
        if (targetId != null && amountOk) {
            long market = jobMarket(t, targetId, amount);
            long minimum = Math.max(GuildConfig.bounties.minRewardValue, jobMinimum(t, targetId, amount));
            if (market >= 0) lines.add("Market price: " + coinText(market));
            lines.add("Minimum reward: " + coinText(minimum));
            lines.add("Your reward: " + (rewards.isEmpty() ? "none yet" : value == 0 ? "can't be priced" : "about " + coinText(value)));
            if (value > 0) lines.add("Guild bonus: +" + coinText(bonusValue(Math.min(value, market >= 0 ? market : value))));
            if (problem == null && rewards.isEmpty()) problem = "Put at least one reward in the reward slots.";
            if (problem == null && value < minimum)
                problem = "Too low: " + amount + "x " + targetName + " needs a reward worth at least " + coinText(minimum)
                        + " (yours is worth " + (value == 0 ? "nothing the guild can price" : "about " + coinText(value)) + "). Add coins or more valuable items.";
        } else if (problem == null && rewards.isEmpty()) problem = "Put at least one reward in the reward slots.";
        return new Quote(lines, problem, t, targetId, targetName, targetKey, rewards, parts);
    }

    /** Live quote for the writing screen. */
    public static void sendQuote(ServerPlayer p, int type, String target, int amount, String rank) {
        if (!(p.containerMenu instanceof WriteBountyMenu menu)) return;
        Quote q = quote(p, menu, type, target, amount, rank);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p,
                new com.queenbee.kingdomguild.network.BountyQuotePayload(q.lines(), q.problem() == null ? "" : q.problem()));
    }

    public static void sign(ServerPlayer p, int type, String target, int amount, String rank) {
        if (!(p.containerMenu instanceof WriteBountyMenu menu)) return;
        ItemStack paper = p.getMainHandItem();
        if (!BountyPaperItem.isPaper(paper) || !BountyPaperItem.BLANK.equals(BountyPaperItem.state(paper)) || paper.getCount() != 1) {
            p.sendSystemMessage(red("Hold a single blank Bounty Paper in your main hand."));
            return;
        }
        Quote q = quote(p, menu, type, target, amount, rank);
        if (q.problem() != null) { p.sendSystemMessage(red(q.problem())); sendQuote(p, type, target, amount, rank); return; }
        BountyData.Type t = q.type();
        String targetId = q.targetId(), targetName = q.targetName(), targetKey = q.targetKey();
        ListTag rewards = q.rewards();
        List<String> parts = q.parts();

        CompoundTag d = new CompoundTag();
        d.putString("state", BountyPaperItem.SIGNED);
        d.putString("type", t.name());
        d.putString("target", targetId);
        d.putString("targetName", targetName);
        d.putString("targetKey", targetKey);
        d.putInt("amount", amount);
        d.putString("rank", rank.toUpperCase(Locale.ROOT));
        d.put("rewards", rewards);
        d.putString("rewardText", String.join(", ", parts));
        d.putString("posterName", p.getGameProfile().getName());
        if (t == BountyData.Type.ESCORT) {
            EscortSpec spec = EscortSpec.parse(target);
            d.putString("place", spec.place()); d.putBoolean("boss", spec.boss()); d.putString("note", spec.note());
        }
        BountyPaperItem.setData(paper, d);
        for (int i = 0; i < menu.rewards.getContainerSize(); i++) menu.rewards.setItem(i, ItemStack.EMPTY);
        p.closeContainer();
        long value = coinValue(p, rewards);
        long bonus = bonusValue(Math.min(value, marketCap(t, targetId, amount, value)));
        p.sendSystemMessage(green("Bounty written. Pin it on a guild's bounty board."
                + (bonus > 0 ? " The guild adds a bonus of " + coinText(bonus) + " for whoever completes it." : "")));
    }

    // ---------- boards ----------

    /** Turns the wall the player is looking at into a bounty board for the guild. */
    public static void createBoard(ServerPlayer p, GuildData.Guild g, BlockPos start, Direction face) {
        ServerLevel level = p.serverLevel();
        BountyData data = BountyData.get(p.server);
        if (data.boardAt(level.dimension().location(), start) != null) { p.sendSystemMessage(red("That block is already part of a bounty board.")); return; }
        BlockState wall = level.getBlockState(start);
        if (wall.isAir()) { p.sendSystemMessage(red("Look at the back wall of the board.")); return; }
        Block block = wall.getBlock();

        // flood fill blocks of the same type, in the wall's plane only
        Direction.Axis normal = face.getAxis();
        Set<BlockPos> found = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        found.add(start);
        int limit = 64;
        while (!queue.isEmpty() && found.size() <= limit) {
            BlockPos cur = queue.poll();
            for (Direction d : Direction.values()) {
                if (d.getAxis() == normal) continue;
                BlockPos n = cur.relative(d);
                if (found.contains(n) || !level.getBlockState(n).is(block)) continue;
                found.add(n);
                queue.add(n);
            }
        }
        if (found.size() > limit) { p.sendSystemMessage(red("That wall is too big. Make the back wall a different block from its surroundings.")); return; }

        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, minA = Integer.MAX_VALUE, maxA = Integer.MIN_VALUE;
        for (BlockPos b : found) {
            int a = normal == Direction.Axis.X ? b.getZ() : b.getX();
            minY = Math.min(minY, b.getY()); maxY = Math.max(maxY, b.getY());
            minA = Math.min(minA, a); maxA = Math.max(maxA, a);
        }
        int height = maxY - minY + 1, width = maxA - minA + 1;
        int needH = GuildConfig.bounties.boardHeight, secW = GuildConfig.bounties.boardSectionWidth;
        if (normal == Direction.Axis.Y || found.size() != width * height || height != needH || width % secW != 0) {
            p.sendSystemMessage(red("A bounty board's back wall must be a solid rectangle " + needH + " blocks tall and " + secW + ", " + (secW * 2) + ", " + (secW * 3) + "... blocks wide. This one is " + width + "x" + height + "."));
            return;
        }
        int sections = width / secW;
        int used = 0;
        for (BountyData.Board b : data.boardsOf(g.id)) used += b.sections(secW);
        int allowed = GuildService.level(g).boardSections;
        if (used + sections > allowed) {
            p.sendSystemMessage(red(g.name + " can own " + allowed + " board section(s) (one section = " + secW + "x" + needH + ") and already uses " + used + ". This board needs " + sections + ". Level the guild up first."));
            return;
        }
        BountyData.Board b = new BountyData.Board();
        b.id = UUID.randomUUID();
        b.guild = g.id;
        b.dimension = level.dimension().location();
        b.width = width;
        b.height = height;
        for (BlockPos pos : found) b.blocks.add(pos.asLong());
        b.face = face.getName();
        data.boards.put(b.id, b);
        data.setDirty();
        BoardVisuals.markDirty(b.id);
        p.sendSystemMessage(green("Bounty board created for " + g.name + ": " + width + "x" + height + ", holds " + b.capacity() + " bounties (" + (used + sections) + "/" + allowed + " sections used)."));
    }

    public static void removeBoard(ServerPlayer p, BountyData.Board b) {
        BountyData data = BountyData.get(p.server);
        // pinned bounties go back to their posters
        for (BountyData.Bounty bo : data.onBoard(b.id)) refundToPoster(p.server, bo, "the board it was pinned to was removed");
        BoardVisuals.clear(p.serverLevel(), b);
        data.boards.remove(b.id);
        data.setDirty();
        p.sendSystemMessage(Component.literal("Bounty board removed. Pinned bounties were returned to their posters.").withStyle(ChatFormatting.YELLOW));
    }

    // ---------- board actions ----------

    public static void pin(ServerPlayer p, BountyData.Board board, ItemStack paper) {
        GuildData gd = GuildData.get(p.server);
        GuildData.Guild g = gd.guild(board.guild);
        if (g == null) { p.sendSystemMessage(red("This board's guild no longer exists.")); return; }
        if (com.queenbee.kingdomguild.KingdomWatch.suspended(p.server, g)) { p.sendSystemMessage(red(g.name + " is suspended until its kingdom pays its tax debt.")); return; }
        if (com.queenbee.kingdomguild.Dues.overdue(p)) { p.sendSystemMessage(red(com.queenbee.kingdomguild.Dues.overdueMessage(p))); return; }
        if (GuildConfig.bounties.postRequiresSameKingdom && g.kingdom != null) {
            Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
            boolean ownKingdom = k.isPresent() && k.get().id().equals(g.kingdom);
            if (!ownKingdom && !g.members.contains(p.getUUID()) && !com.queenbee.kingdomguild.GuildService.bypass(p)) {
                p.sendSystemMessage(red("Only members of " + g.name + " or its kingdom can post bounties here. Anyone with a guild license can take them."));
                return;
            }
        }
        BountyData data = BountyData.get(p.server);
        if (data.onBoard(board.id).size() >= board.capacity()) { p.sendSystemMessage(red("This board is full.")); return; }
        // posting cycle: after postsPerCycle bounties, wait postCooldownHours (real time)
        long until = com.queenbee.kingdomguild.GuildService.bypass(p) || GuildConfig.bounties.postsPerCycle <= 0 ? 0 : data.postCooldown.getOrDefault(p.getUUID(), 0L);
        if (until > System.currentTimeMillis()) {
            p.sendSystemMessage(red("You've posted your " + GuildConfig.bounties.postsPerCycle + " bounties. You can post again in " + BountyData.Bounty.left(until - System.currentTimeMillis()) + "."));
            return;
        } else if (until > 0) { data.postCooldown.remove(p.getUUID()); data.postCount.remove(p.getUUID()); }
        if (GuildConfig.bounties.maxPostedPerPlayer > 0 && data.countPostedBy(p.getUUID()) >= GuildConfig.bounties.maxPostedPerPlayer) {
            p.sendSystemMessage(red("You already have " + GuildConfig.bounties.maxPostedPerPlayer + " bounties posted."));
            return;
        }
        CompoundTag d = BountyPaperItem.data(paper);
        long sameWait = sameTargetWait(p, d.getString("target"));
        if (sameWait > 0) {
            p.sendSystemMessage(red(ESCORT_ID.equals(d.getString("target")) ? "You can post another protection bounty in " + BountyData.Bounty.left(sameWait) + "."
                    : sameTargetMessage(d.getString("targetName"), sameWait)));
            return;
        }
        BountyData.Bounty b = new BountyData.Bounty();
        b.id = UUID.randomUUID();
        b.guild = g.id;
        b.board = board.id;
        b.type = BountyData.Type.valueOf(d.getString("type"));
        b.target = d.getString("target");
        b.targetName = d.getString("targetName");
        b.targetKey = d.getString("targetKey");
        b.amount = d.getInt("amount");
        b.rank = d.getString("rank");
        b.rewards = d.getList("rewards", Tag.TAG_COMPOUND);
        b.rewardText = d.getString("rewardText");
        b.note = d.getString("note"); b.place = d.getString("place"); b.boss = d.getBoolean("boss");
        b.poster = p.getUUID();
        b.posterName = p.getGameProfile().getName();
        b.created = System.currentTimeMillis();
        long life = GuildConfig.bounties.boardMs(b.rank);
        b.expiresAt = life > 0 ? b.created + life : 0;
        data.bounties.put(b.id, b);
        int coolHours = b.type == BountyData.Type.ESCORT ? GuildConfig.bounties.escortCooldownHours : GuildConfig.bounties.sameTargetCooldownHours;
        if (coolHours > 0) data.sameTarget.put(p.getUUID() + "|" + b.target, b.created + coolHours * 3_600_000L);
        int[] cnt = data.postCount.computeIfAbsent(p.getUUID(), k -> new int[]{0});
        cnt[0]++;
        String cycleNote = "";
        int perCycle = Math.max(1, GuildConfig.bounties.postsPerCycle);
        if (GuildConfig.bounties.postsPerCycle > 0 && GuildConfig.bounties.postCooldownHours > 0) {
            if (cnt[0] >= perCycle) {
                data.postCooldown.put(p.getUUID(), System.currentTimeMillis() + GuildConfig.bounties.postCooldownHours * 3_600_000L);
                data.postCount.remove(p.getUUID());
                cycleNote = " That was your last bounty for now: you can post again in " + GuildConfig.bounties.postCooldownHours + " hours.";
            } else cycleNote = " (" + (perCycle - cnt[0]) + " more before a " + GuildConfig.bounties.postCooldownHours + "-hour wait)";
        }
        data.setDirty();
        BoardVisuals.markDirty(board.id);
        paper.shrink(1);
        p.sendSystemMessage(green("Bounty pinned to " + g.name + "'s board: " + b.title() + "."
                + (b.expiresAt > 0 ? " It stays up for " + BountyData.Bounty.left(b.expiresAt - b.created) + "." : "") + cycleNote));
        KingdomGuild.LOG.info("{} posted bounty \"{}\" ({}) to {}", b.posterName, b.title(), b.rank, g.name);
    }

    public static void openBoard(ServerPlayer p, BountyData.Board board) {
        GuildData.Guild g = GuildData.get(p.server).guild(board.guild);
        if (com.queenbee.kingdomguild.KingdomWatch.suspended(p.server, g)) { p.sendSystemMessage(red(g.name + " is suspended until its kingdom pays its tax debt.")); return; }
        if (com.queenbee.kingdomguild.Dues.overdue(p)) { p.sendSystemMessage(red(com.queenbee.kingdomguild.Dues.overdueMessage(p))); return; }
        BountyData data = BountyData.get(p.server);
        List<OpenBoardPayload.Entry> entries = new ArrayList<>();
        for (BountyData.Bounty b : data.onBoard(board.id)) {
            entries.add(new OpenBoardPayload.Entry(b.id.toString(), b.type.name(), b.targetKey.isEmpty() ? b.targetName : b.targetKey + "|" + b.targetName,
                    b.amount, b.rank, rewardWithBonus(p, b), b.posterName, p.getUUID().equals(b.poster) && !SELF_TAKE,
                    b.expiresAt > 0 ? Math.max(1, b.expiresAt - System.currentTimeMillis()) : 0));
        }
        GuildData.Party party = GuildData.get(p.server).partyOf(p.getUUID());
        PacketDistributor.sendToPlayer(p, new OpenBoardPayload(board.id.toString(), g == null ? "Bounty Board" : g.name, board.capacity(),
                party != null && party.registered, entries));
    }

    /** Party bounties need a registered party with every member online. Returns a problem, or null if fine. */
    public static String partyProblem(ServerPlayer p, GuildData.Party party) {
        if (party == null) return "You're not in a party.";
        if (!party.registered) return "Register your party at a guild receptionist first.";
        List<String> offline = new ArrayList<>();
        for (UUID u : party.members) {
            if (p.server.getPlayerList().getPlayer(u) == null) offline.add(u.toString().substring(0, 8));
        }
        if (!offline.isEmpty()) return "Your whole party must be online to take a party bounty (" + offline.size() + " offline).";
        return null;
    }

    public static void take(ServerPlayer p, UUID boardId, UUID bountyId, boolean asParty) {
        BountyData data = BountyData.get(p.server);
        BountyData.Bounty b = data.bounties.get(bountyId);
        if (b == null || b.state != BountyData.State.OPEN || !boardId.equals(b.board)) { p.sendSystemMessage(red("That bounty is no longer on the board.")); return; }
        if (!GuildService.isMember(p.getUUID(), p.server)) { p.sendSystemMessage(red("You need a guild license to take bounties.")); return; }
        if (com.queenbee.kingdomguild.Dues.overdue(p)) { p.sendSystemMessage(red(com.queenbee.kingdomguild.Dues.overdueMessage(p))); return; }
        if (p.getUUID().equals(b.poster) && !SELF_TAKE) { p.sendSystemMessage(red("You can't take your own bounty. Withdraw it instead.")); return; }
        if (b.type == BountyData.Type.ESCORT) {
            if (asParty) { p.sendSystemMessage(red("Protection duty is solo only.")); return; }
            if (b.poster == null || p.server.getPlayerList().getPlayer(b.poster) == null) { p.sendSystemMessage(red(b.posterName + " is offline. Protection bounties can only be taken while the poster is online.")); return; }
        }
        GuildData.Guild g = GuildData.get(p.server).guild(b.guild);
        GuildData.Party party = null;
        if (asParty) {
            party = GuildData.get(p.server).partyOf(p.getUUID());
            String problem = partyProblem(p, party);
            if (problem != null) { p.sendSystemMessage(red(problem)); return; }
        }
        b.party = party == null ? null : party.id;
        b.state = BountyData.State.TAKEN;
        BoardVisuals.markDirty(b.board);
        b.board = null;
        b.slot = -1;
        b.holder = p.getUUID();
        b.holderName = p.getGameProfile().getName();
        long hunt = GuildConfig.bounties.huntMs(b.rank);
        b.dueAt = hunt > 0 ? System.currentTimeMillis() + hunt : 0;
        data.setDirty();
        ItemStack paper = BountyPaperItem.paperFor(b, g == null ? "" : g.name);
        if (!p.getInventory().add(paper)) p.drop(paper, false);
        p.sendSystemMessage(green("You took the bounty" + (party != null ? " for party " + party.name : " solo") + ". Hand the paper to a receptionist of " + (g == null ? "the guild" : g.name) + " to accept it." + (b.dueAt > 0 ? " You have " + BountyData.Bounty.left(b.dueAt - System.currentTimeMillis()) + " to finish it." : "")));
    }

    public static void withdraw(ServerPlayer p, UUID boardId, UUID bountyId) {
        BountyData data = BountyData.get(p.server);
        BountyData.Bounty b = data.bounties.get(bountyId);
        if (b == null || b.state != BountyData.State.OPEN || !boardId.equals(b.board)) return;
        if (!p.getUUID().equals(b.poster)) { p.sendSystemMessage(red("Only the poster can withdraw this bounty.")); return; }
        BoardVisuals.markDirty(b.board);
        data.bounties.remove(b.id);
        data.setDirty();
        giveStacks(p, b.rewards);
        p.sendSystemMessage(Component.literal("Bounty withdrawn. Your rewards were returned.").withStyle(ChatFormatting.YELLOW));
    }

    // ---------- reception ----------

    /** First paper in the inventory with the given state that belongs to the guild. */
    public static ItemStack findPaper(ServerPlayer p, UUID guild, String state) {
        BountyData data = BountyData.get(p.server);
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!BountyPaperItem.isPaper(s) || !state.equals(BountyPaperItem.state(s))) continue;
            UUID id = BountyPaperItem.bountyId(s);
            BountyData.Bounty b = id == null ? null : data.bounties.get(id);
            if (b != null && b.guild.equals(guild) && b.state != BountyData.State.OPEN && p.getUUID().equals(b.holder)) return s;
        }
        return ItemStack.EMPTY;
    }

    public static void accept(ServerPlayer p, GuildData.Guild g) {
        ItemStack paper = findPaper(p, g.id, BountyPaperItem.TAKEN);
        if (paper.isEmpty()) { p.sendSystemMessage(red("You don't have a bounty paper from " + g.name + " to accept.")); return; }
        BountyData data = BountyData.get(p.server);
        BountyData.Bounty b = data.bounties.get(BountyPaperItem.bountyId(paper));
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        int playerRank = m == null ? 0 : GuildService.rankIndex(m);
        if (playerRank < rankIndex(b.rank)) { p.sendSystemMessage(red("This is a rank " + b.rank + " bounty. You need to be rank " + b.rank + " or higher.")); return; }
        if (data.heldBy(p.getUUID()).size() >= GuildConfig.bounties.maxActivePerPlayer) {
            p.sendSystemMessage(red("You already have " + GuildConfig.bounties.maxActivePerPlayer + " active bounties."));
            return;
        }
        ServerPlayer escortPoster = null;
        if (b.type == BountyData.Type.ESCORT) {
            escortPoster = b.poster == null ? null : p.server.getPlayerList().getPlayer(b.poster);
            if (escortPoster == null) { p.sendSystemMessage(red(b.posterName + " is offline. Protection jobs can only be accepted while the poster is online.")); return; }
        }
        b.state = BountyData.State.ACTIVE;
        b.holder = p.getUUID();
        b.holderName = p.getGameProfile().getName();
        if (b.type == BountyData.Type.ESCORT) {
            b.party = null;
            b.running = false;
            b.escortLeft = 0;
            b.startBy = System.currentTimeMillis() + Math.max(1, GuildConfig.bounties.escortStartMinutes) * 60_000L;
            escortPoster.sendSystemMessage(Component.literal("⚔ " + b.holderName + " accepted your protection bounty (" + b.amount + " minutes). Run /protect start within "
                    + GuildConfig.bounties.escortStartMinutes + " minutes, or it goes back on the board.").withStyle(ChatFormatting.GOLD));
        }
        // solo or party was decided when the bounty was taken from the board
        GuildData.Party party = b.party == null ? null : GuildData.get(p.server).parties.get(b.party);
        if (b.party != null) {
            if (party == null || !party.members.contains(p.getUUID())) { b.party = null; party = null; }
            else {
                String problem = partyProblem(p, party);
                if (problem != null) { p.sendSystemMessage(red(problem)); return; }
            }
        }
        b.progress = 0;
        data.setDirty();
        BountyPaperItem.writeFrom(paper, b, g.name);
        if (party != null) {
            for (UUID u : party.members) {
                ServerPlayer mate = p.server.getPlayerList().getPlayer(u);
                if (mate != null && mate != p) mate.sendSystemMessage(Component.literal(p.getGameProfile().getName() + " accepted a party bounty: " + b.title() + ".").withStyle(ChatFormatting.AQUA));
            }
        }
        updateGather(p);
        if (b.type == BountyData.Type.ESCORT) {
            p.sendSystemMessage(green("Protection job accepted. " + b.posterName + " has " + GuildConfig.bounties.escortStartMinutes
                    + " minutes to start it. You'll be teleported to them when they do. Guard against: " + b.note));
            return;
        }
        p.sendSystemMessage(green("Bounty accepted: " + b.title() + ". Your paper will track your progress."));
    }

    public static void submit(ServerPlayer p, GuildData.Guild g) {
        ItemStack paper = findPaper(p, g.id, BountyPaperItem.COMPLETE);
        if (paper.isEmpty()) paper = findPaper(p, g.id, BountyPaperItem.ACTIVE);
        if (paper.isEmpty()) { p.sendSystemMessage(red("You don't have a bounty paper from " + g.name + " to hand in.")); return; }
        BountyData data = BountyData.get(p.server);
        BountyData.Bounty b = data.bounties.get(BountyPaperItem.bountyId(paper));
        if (b.type == BountyData.Type.ESCORT && b.state != BountyData.State.COMPLETE) {
            p.sendSystemMessage(red(b.running ? "The protection job isn't over yet: " + BountyData.Bounty.left(b.escortLeft) + " of guarding left." : "The protection job hasn't been done yet."));
            return;
        }
        if (b.type == BountyData.Type.HUNT && b.progress < b.amount) { p.sendSystemMessage(red("Not done yet: " + b.progress + " / " + b.amount + " " + b.targetName + ".")); return; }
        if (b.type == BountyData.Type.GATHER) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(b.target));
            int have = count(p, item);
            if (have < b.amount) { p.sendSystemMessage(red("You need " + b.amount + " " + b.targetName + " in your inventory (you have " + have + ").")); return; }
            removeItems(p, item, b.amount);
            // the gathered goods go to the poster
            int left = b.amount;
            while (left > 0) {
                int n = Math.min(left, new ItemStack(item).getMaxStackSize());
                deliver(p.server, b.poster, new ItemStack(item, n).save(p.registryAccess()), "your bounty \"" + b.title() + "\" was completed by " + p.getGameProfile().getName());
                left -= n;
            }
        }
        paper.shrink(1);
        data.bounties.remove(b.id);
        data.setDirty();
        int exp = GuildConfig.bounties.rankExp.getOrDefault(b.rank, 0);
        // the guild's bonus: a share of the reward's coin value, paid in coins on top
        long bonus = bonusFor(p, b);
        ListTag paid = b.rewards.copy();
        for (ItemStack c : coinStacks(bonus)) paid.add(c.save(p.registryAccess()));
        b.rewards = paid;
        GuildData.Party party = b.party == null ? null : GuildData.get(p.server).parties.get(b.party);
        if (party != null && party.registered) {
            payParty(p, party, b, exp);
        } else {
            giveStacks(p, b.rewards);
            if (exp > 0) GuildService.addExp(p, exp);
            com.queenbee.kingdomguild.Quota.credit(p.server, p.getUUID());
        }
        String bonusPart = bonus > 0 ? " The guild added a bonus of " + coinText(bonus) + "." : "";
        int guildExp = (int) Math.round(exp * GuildConfig.bounties.guildExpShare);
        if (guildExp > 0) { GuildService.addGuildExp(p.server, g, guildExp); com.queenbee.kingdomguild.Leadership.credit(g, p.getUUID(), guildExp); }
        p.sendSystemMessage(green("Bounty complete!" + (party != null && party.registered ? "" : " You received " + b.rewardText + (exp > 0 ? " and " + exp + " EXP" : "") + ".")
                + bonusPart + (guildExp > 0 ? " " + g.name + " gained " + guildExp + " guild EXP." : "")));
        ServerPlayer poster = b.poster == null ? null : p.server.getPlayerList().getPlayer(b.poster);
        if (poster != null && b.type != BountyData.Type.GATHER) poster.sendSystemMessage(Component.literal(p.getGameProfile().getName() + " completed your bounty \"" + b.title() + "\".").withStyle(ChatFormatting.GOLD));
    }

    /** Gives up an accepted bounty: it goes back on one of the guild's boards, or back to its poster. */
    public static void abandon(ServerPlayer p, GuildData.Guild g) {
        ItemStack paper = findPaper(p, g.id, BountyPaperItem.ACTIVE);
        if (paper.isEmpty()) paper = findPaper(p, g.id, BountyPaperItem.COMPLETE);
        if (paper.isEmpty()) { p.sendSystemMessage(red("You don't have an active bounty from " + g.name + ".")); return; }
        BountyData data = BountyData.get(p.server);
        BountyData.Bounty b = data.bounties.get(BountyPaperItem.bountyId(paper));
        paper.shrink(1);
        if (requeue(p.server, b)) {
            p.sendSystemMessage(Component.literal("You gave up the bounty. It's back on " + g.name + "'s board.").withStyle(ChatFormatting.YELLOW));
            return;
        }
        refundToPoster(p.server, b, "it was abandoned and the guild's boards are full");
        p.sendSystemMessage(Component.literal("You gave up the bounty. The boards were full, so it went back to its poster.").withStyle(ChatFormatting.YELLOW));
    }

    /** Puts a taken bounty back on one of its guild's boards. False if every board is full. */
    public static boolean requeue(MinecraftServer server, BountyData.Bounty b) {
        BountyData data = BountyData.get(server);
        for (BountyData.Board board : data.boardsOf(b.guild)) {
            if (data.onBoard(board.id).size() < board.capacity()) {
                b.state = BountyData.State.OPEN;
                b.running = false; b.startBy = 0; b.escortLeft = 0;
                b.board = board.id;
                b.slot = -1;
                b.holder = null;
                b.holderName = "";
                b.party = null;
                b.progress = 0;
                b.dueAt = 0;
                long life = GuildConfig.bounties.boardMs(b.rank);
                b.expiresAt = life > 0 ? System.currentTimeMillis() + life : 0;
                data.setDirty();
                BoardVisuals.markDirty(board.id);
                return true;
            }
        }
        return false;
    }

    /** Party reward: every member gets the full EXP; the item reward is paid once (party chest by default). */
    private static void payParty(ServerPlayer submitter, GuildData.Party party, BountyData.Bounty b, int exp) {
        List<UUID> mates = new ArrayList<>(party.members);
        int n = mates.size();
        String mode = GuildConfig.general.partyRewardMode == null ? "chest" : GuildConfig.general.partyRewardMode.toLowerCase(Locale.ROOT);
        for (int i = 0; i < b.rewards.size(); i++) {
            ItemStack stack = ItemStack.parseOptional(submitter.registryAccess(), b.rewards.getCompound(i));
            if (stack.isEmpty()) continue;
            switch (mode) {
                case "submitter" -> give(submitter, stack);
                case "split" -> {
                    int share = stack.getCount() / n;
                    int rest = stack.getCount() - share * n;
                    for (UUID u : mates) {
                        int amount = share + (u.equals(submitter.getUUID()) ? rest : 0);
                        if (amount <= 0) continue;
                        ItemStack part = stack.copyWithCount(amount);
                        ServerPlayer mate = submitter.server.getPlayerList().getPlayer(u);
                        if (mate != null) give(mate, part);
                        else deliver(submitter.server, u, part.save(submitter.registryAccess()), "your share of the party bounty \"" + b.title() + "\"");
                    }
                }
                default -> {
                    ItemStack left = com.queenbee.kingdomguild.PartyChest.insert(submitter.server, party, stack);
                    if (!left.isEmpty()) deliver(submitter.server, party.leader, left.save(submitter.registryAccess()), "the party chest was full");
                }
            }
        }
        String where = "chest".equals(mode) || !("split".equals(mode) || "submitter".equals(mode)) ? " Rewards are in the party chest (/party chest)." : "";
        for (UUID u : mates) {
            com.queenbee.kingdomguild.Quota.credit(submitter.server, u);
            ServerPlayer mate = submitter.server.getPlayerList().getPlayer(u);
            if (mate != null) {
                if (exp > 0) GuildService.addExp(mate, exp);
                mate.sendSystemMessage(Component.literal("Party bounty complete: " + b.title() + "! +" + exp + " EXP." + where).withStyle(ChatFormatting.GREEN));
            } else if (exp > 0) {
                GuildData gd = GuildData.get(submitter.server);
                gd.member(u).exp += exp;
                gd.setDirty();
            }
        }
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    public static int deliveryCount(ServerPlayer p) { return BountyChest.count(p.server, p.getUUID()); }

    public static void collect(ServerPlayer p) { BountyChest.open(p); }

    // ---------- tracking ----------

    /** A hunt kill by the bounty holder. */
    public static void onKill(ServerPlayer p, EntityType<?> type) {
        BountyData data = BountyData.get(p.server);
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        boolean changed = false;
        GuildData.Party party = GuildData.get(p.server).partyOf(p.getUUID());
        for (BountyData.Bounty b : data.activeFor(p.getUUID(), party == null ? null : party.id)) {
            if (b.type != BountyData.Type.HUNT || b.state != BountyData.State.ACTIVE || !b.target.equals(id)) continue;
            b.progress++;
            if (b.progress >= b.amount) {
                b.state = BountyData.State.COMPLETE;
                ServerPlayer holder = p.server.getPlayerList().getPlayer(b.holder);
                Component msg = Component.literal("Bounty complete: " + b.title() + "! " + b.holderName + " can return the paper to a receptionist.").withStyle(ChatFormatting.GREEN);
                p.sendSystemMessage(msg);
                if (holder != null && holder != p) holder.sendSystemMessage(msg);
            }
            changed = true;
            ServerPlayer holder = p.server.getPlayerList().getPlayer(b.holder);
            if (holder != null && holder != p) syncPapers(holder);
        }
        if (changed) { data.setDirty(); syncPapers(p); }
    }

    /** Gather bounties track how many of the item the holder carries. */
    public static void updateGather(ServerPlayer p) {
        BountyData data = BountyData.get(p.server);
        boolean changed = false;
        for (BountyData.Bounty b : data.heldBy(p.getUUID())) {
            if (b.type != BountyData.Type.GATHER) continue;
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(b.target));
            int have = Math.min(count(p, item), b.amount);
            BountyData.State st = have >= b.amount ? BountyData.State.COMPLETE : BountyData.State.ACTIVE;
            if (have != b.progress || st != b.state) {
                if (st == BountyData.State.COMPLETE && b.state != st)
                    p.sendSystemMessage(Component.literal("You have everything for: " + b.title() + ". Return the paper to a receptionist.").withStyle(ChatFormatting.GREEN));
                b.progress = have;
                b.state = st;
                changed = true;
            }
        }
        if (changed) data.setDirty();
        syncPapers(p);
    }

    /** Rewrites every bounty paper in the player's inventory from the saved bounty. */
    public static void syncPapers(ServerPlayer p) {
        BountyData data = BountyData.get(p.server);
        GuildData gd = GuildData.get(p.server);
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!BountyPaperItem.isPaper(s)) continue;
            UUID id = BountyPaperItem.bountyId(s);
            if (id == null) continue;
            BountyData.Bounty b = data.bounties.get(id);
            String st = BountyPaperItem.state(s);
            boolean issued = BountyPaperItem.TAKEN.equals(st) || BountyPaperItem.ACTIVE.equals(st) || BountyPaperItem.COMPLETE.equals(st);
            if (issued && (b == null || b.state == BountyData.State.OPEN || !p.getUUID().equals(b.holder))) {
                // the bounty ran out of time (or was otherwise taken back): its paper crumbles
                p.sendSystemMessage(Component.literal("Your bounty paper \"" + BountyPaperItem.titleOf(s) + "\" ran out of time and crumbled.").withStyle(ChatFormatting.RED));
                s.setCount(0);
                continue;
            }
            if (b == null) continue;
            CompoundTag d = BountyPaperItem.data(s);
            if (d.getInt("progress") != b.progress || !d.getString("state").equals(b.state.name()) || d.getLong("dueAt") != b.dueAt) {
                GuildData.Guild g = gd.guild(b.guild);
                BountyPaperItem.writeFrom(s, b, g == null ? "" : g.name);
            }
        }
    }

    /** First active bounty for the card's "Currently on quest" panel, or null. */
    public static BountyData.Bounty currentQuest(ServerPlayer p) {
        GuildData.Party party = GuildData.get(p.server).partyOf(p.getUUID());
        List<BountyData.Bounty> l = BountyData.get(p.server).activeFor(p.getUUID(), party == null ? null : party.id);
        return l.isEmpty() ? null : l.get(0);
    }

    // ---------- items ----------

    private static int count(ServerPlayer p, Item item) {
        int n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item) && !BountyPaperItem.isPaper(s)) n += s.getCount();
        }
        return n;
    }

    private static void removeItems(ServerPlayer p, Item item, int amount) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && amount > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(item)) continue;
            int take = Math.min(amount, s.getCount());
            s.shrink(take);
            amount -= take;
        }
        inv.setChanged();
    }

    private static void giveStacks(ServerPlayer p, ListTag stacks) {
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack s = ItemStack.parseOptional(p.registryAccess(), stacks.getCompound(i));
            if (s.isEmpty()) continue;
            if (!p.getInventory().add(s)) p.drop(s, false);
        }
    }

    private static void deliver(MinecraftServer server, UUID player, Tag stack, String why) {
        if (player == null) return;
        BountyChest.deliver(server, player, stack);
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) online.sendSystemMessage(Component.literal("New items in your bounty chest (/bounty chest): " + why + ".").withStyle(ChatFormatting.GOLD));
    }

    public static void refundToPoster(MinecraftServer server, BountyData.Bounty b, String why) {
        BountyData data = BountyData.get(server);
        for (int i = 0; i < b.rewards.size(); i++) deliver(server, b.poster, b.rewards.getCompound(i), "a refund, because " + why);
        data.bounties.remove(b.id);
        data.setDirty();
    }

    // ---------- coins ----------

    /** Total value (in bronze) of a list of saved stacks: coins at face value, other items at their market price. */
    public static long coinValue(ServerPlayer p, ListTag stacks) {
        double v = 0;
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack s = ItemStack.parseOptional(p.registryAccess(), stacks.getCompound(i));
            if (!s.isEmpty()) v += itemValue(s) * s.getCount();
        }
        return (long) Math.floor(v + 1e-6);
    }

    /** Value of ONE of this item in bronze: coin value, or market price from item_prices.json, or 0 if unlisted. */
    public static double itemValue(ItemStack s) {
        String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
        Long coin = GuildConfig.bounties.coinValues.get(id);
        if (coin != null) return coin;
        if (s.is(net.minecraft.world.item.Items.ENCHANTED_BOOK)) {
            var ench = s.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
            if (ench == null || ench.isEmpty()) return 0;
            boolean max = false;
            for (var e : ench.entrySet()) {
                if (e.getKey().is(net.minecraft.world.item.enchantment.Enchantments.MENDING)) return 1500;
                if (e.getIntValue() >= e.getKey().value().getMaxLevel()) max = true;
            }
            return max ? 350 : 125;
        }
        for (GuildConfig.Prices.Price pr : GuildConfig.prices.prices) {
            if (pr.price <= 0) continue;
            for (String m : pr.match) if (priceMatches(s, id, m)) return pr.price;
        }
        return 0;
    }

    private static boolean priceMatches(ItemStack s, String id, String m) {
        if (m == null || m.isEmpty()) return false;
        if (m.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(m.substring(1));
            return tag != null && s.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tag));
        }
        if (m.startsWith("meal:")) {
            var food = s.get(net.minecraft.core.component.DataComponents.FOOD);
            return food != null && food.nutrition() >= 6 && id.startsWith(m.substring(5) + ":");
        }
        if (m.contains("*")) return id.matches(java.util.regex.Pattern.quote(m).replace("*", "\\E.*\\Q"));
        return id.equals(m);
    }

    public static long bonusValue(long rewardValue) {
        if (GuildConfig.bounties.guildBonusPercent <= 0) return 0;
        return Math.max(1, (long) Math.floor(Math.max(0, rewardValue) * GuildConfig.bounties.guildBonusPercent));   // never less than 1 bronze
    }

    /** Value in bronze as the fewest coins, biggest first. */
    public static List<ItemStack> coinStacks(long value) {
        List<ItemStack> out = new ArrayList<>();
        List<java.util.Map.Entry<String, Long>> coins = new ArrayList<>(GuildConfig.bounties.coinValues.entrySet());
        coins.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        for (var c : coins) {
            if (value <= 0 || c.getValue() <= 0) continue;
            long n = value / c.getValue();
            if (n <= 0) continue;
            value -= n * c.getValue();
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(c.getKey()));
            if (item == net.minecraft.world.item.Items.AIR) continue;
            while (n > 0) { int k = (int) Math.min(n, item.getDefaultMaxStackSize()); out.add(new ItemStack(item, k)); n -= k; }
        }
        return out;
    }

    public static String coinText(long value) {
        List<String> parts = new ArrayList<>();
        java.util.Map<String, Integer> merged = new java.util.LinkedHashMap<>();
        for (ItemStack s : coinStacks(value)) merged.merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
        merged.forEach((n, c) -> parts.add(c + "x " + n));
        return parts.isEmpty() ? value + " bronze" : String.join(", ", parts);
    }

    /** The guild's bonus for a bounty: a share of the reward, but never of more than the job's market price. */
    public static long bonusFor(ServerPlayer p, BountyData.Bounty b) {
        long value = coinValue(p, b.rewards);
        return bonusValue(Math.min(value, marketCap(b.type, b.target, b.amount, value)));
    }

    /** Market price of the job, or the reward itself if the guild can't price it. */
    private static long marketCap(BountyData.Type t, String target, int amount, long fallback) {
        long m = jobMarket(t, target, amount);
        return m < 0 ? fallback : m;
    }

    /** Strength tier of a mob: max health + 2x attack damage against the hunt tiers. */
    /** The rank staff set for this mob in mobRanks, or null. Exact ids win over prefix* entries. */
    public static String mobRankOverride(EntityType<?> type) {
        java.util.Map<String, String> m = GuildConfig.bounties.mobRanks;
        if (m == null || m.isEmpty()) return null;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        String exact = m.get(id);
        if (exact != null) return exact.toUpperCase(Locale.ROOT);
        String best = null; int bestLen = -1;
        for (java.util.Map.Entry<String, String> e : m.entrySet()) {
            String k = e.getKey();
            if (k.endsWith("*") && id.startsWith(k.substring(0, k.length() - 1)) && k.length() > bestLen) { best = e.getValue(); bestLen = k.length(); }
        }
        return best == null ? null : best.toUpperCase(Locale.ROOT);
    }

    public static GuildConfig.Bounties.HuntTier tierFor(EntityType<?> type) {
        String forced = mobRankOverride(type);
        if (forced != null) for (GuildConfig.Bounties.HuntTier tier : GuildConfig.bounties.huntTiers) if (tier.rank.equalsIgnoreCase(forced)) return tier;
        double strength = 20;
        try {
            @SuppressWarnings("unchecked")
            var sup = net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier((EntityType<? extends net.minecraft.world.entity.LivingEntity>) type);
            strength = sup.getValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if (sup.hasAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE))
                strength += 2 * sup.getValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        } catch (Throwable ignored) {}
        List<GuildConfig.Bounties.HuntTier> tiers = GuildConfig.bounties.huntTiers;
        for (GuildConfig.Bounties.HuntTier tier : tiers) if (strength <= tier.maxStrength) return tier;
        return tiers.get(tiers.size() - 1);
    }

    private static String rankSpan(String rank, int tol) {
        int i = rankIndex(rank);
        int lo = Math.max(0, i - tol), hi = Math.min(POST_RANKS.size() - 1, i + tol);
        return lo == hi ? POST_RANKS.get(lo) : POST_RANKS.get(lo) + " to " + POST_RANKS.get(hi);
    }

    /** Lowest acceptable reward for the job, in bronze (0 = only the general minimum applies). */
    public static long jobMinimum(BountyData.Type t, String target, int amount) {
        if (t == BountyData.Type.HUNT) {
            GuildConfig.Bounties.HuntTier tier = tierFor(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(target)));
            return (long) Math.ceil(tier.minPerKill * amount);
        }
        double each = itemValue(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(target))));
        return each <= 0 ? 0 : (long) Math.ceil(each * amount * GuildConfig.bounties.gatherMinShare);
    }

    /** Market price of the job in bronze, or -1 if the guild can't price it. */
    public static long jobMarket(BountyData.Type t, String target, int amount) {
        try {
            if (t == BountyData.Type.HUNT) {
                GuildConfig.Bounties.HuntTier tier = tierFor(BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(target)));
                return (long) Math.floor(tier.fairPerKill * amount);
            }
            double each = itemValue(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(target))));
            return each <= 0 ? -1 : (long) Math.floor(each * amount);
        } catch (Throwable e) { return -1; }
    }

    private static String rewardWithBonus(ServerPlayer p, BountyData.Bounty b) {
        long bonus = bonusFor(p, b);
        return bonus > 0 ? b.rewardText + " (+" + coinText(bonus) + " guild bonus)" : b.rewardText;
    }

    // ---------- time limits ----------

    /** Runs every few seconds: expires old board bounties and returns overdue ones to the board. */
    public static void expire(MinecraftServer server) {
        BountyData data = BountyData.get(server);
        long now = System.currentTimeMillis();
        for (BountyData.Bounty b : List.copyOf(data.bounties.values())) {
            if (b.state == BountyData.State.OPEN) {
                if (b.expiresAt == 0 && b.board != null) {   // posted before time limits existed: start its clock now
                    long life = GuildConfig.bounties.boardMs(b.rank);
                    if (life > 0) { b.expiresAt = now + life; data.setDirty(); }
                } else if (b.expiresAt > 0 && now > b.expiresAt) {
                    if (b.board != null) BoardVisuals.markDirty(b.board);
                    refundToPoster(server, b, "your bounty \"" + b.title() + "\" expired without being taken");
                    KingdomGuild.LOG.info("Bounty \"{}\" by {} expired on the board", b.title(), b.posterName);
                }
                continue;
            }
            if (b.dueAt == 0) {   // taken before time limits existed
                long hunt = GuildConfig.bounties.huntMs(b.rank);
                if (hunt > 0) { b.dueAt = now + hunt; data.setDirty(); }
                continue;
            }
            if (now <= b.dueAt) continue;
            UUID holder = b.holder;
            String who = b.holderName;
            // back on a board of its guild with a fresh board timer, or back to the poster if there's no room
            BountyData.Board free = null;
            for (BountyData.Board board : data.boardsOf(b.guild)) if (data.onBoard(board.id).size() < board.capacity()) { free = board; break; }
            if (free != null) {
                b.state = BountyData.State.OPEN;
                b.board = free.id;
                b.slot = -1;
                b.holder = null;
                b.holderName = "";
                b.party = null;
                b.progress = 0;
                b.dueAt = 0;
                long life = GuildConfig.bounties.boardMs(b.rank);
                b.expiresAt = life > 0 ? now + life : 0;
                data.setDirty();
                BoardVisuals.markDirty(free.id);
            } else {
                refundToPoster(server, b, "\"" + b.title() + "\" wasn't finished in time and the guild's boards are full");
            }
            KingdomGuild.LOG.info("Bounty \"{}\" held by {} ran out of time", b.title(), who);
            ServerPlayer hp = holder == null ? null : server.getPlayerList().getPlayer(holder);
            if (hp != null) syncPapers(hp);   // removes the paper right away
        }
    }

    private BountyService() {}
}
