package com.queenbee.kingdomguild.bounty;

import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Bounty boards, bounties and items waiting to be collected. Stored in data/kingdom_guild_bounties.dat. */
public class BountyData extends SavedData {

    public enum Type { HUNT, GATHER, ESCORT }

    /** OPEN = pinned on a board, TAKEN = a player holds the paper, ACTIVE = accepted at reception, COMPLETE = target reached. */
    public enum State { OPEN, TAKEN, ACTIVE, COMPLETE }

    public static class Board {
        public UUID id;
        public UUID guild;
        public ResourceLocation dimension;
        public int width, height;
        public String face = "";          // side of the wall the papers hang on (empty = work it out)
        public final Set<Long> blocks = new HashSet<>();

        public int sections(int sectionWidth) { return Math.max(1, width / Math.max(1, sectionWidth)); }
        public int capacity() { return blocks.size(); }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putUUID("guild", guild);
            t.putString("dim", dimension.toString());
            t.putInt("w", width);
            t.putInt("h", height);
            t.putString("face", face == null ? "" : face);
            ListTag l = new ListTag();
            for (long b : blocks) l.add(LongTag.valueOf(b));
            t.put("blocks", l);
            return t;
        }

        static Board load(CompoundTag t) {
            Board b = new Board();
            b.id = t.getUUID("id");
            b.guild = t.getUUID("guild");
            b.dimension = ResourceLocation.parse(t.getString("dim"));
            b.width = t.getInt("w");
            b.height = t.getInt("h");
            b.face = t.getString("face");
            ListTag l = t.getList("blocks", Tag.TAG_LONG);
            for (int i = 0; i < l.size(); i++) b.blocks.add(((LongTag) l.get(i)).getAsLong());
            return b;
        }
    }

    public static class Bounty {
        public UUID id;
        public UUID guild;
        public UUID board;
        public Type type;
        public String target;       // entity id (hunt) or item id (gather)
        public String targetName;
        public String targetKey = "";   // translation key, so each player's client shows the proper name
        public int amount;
        public String rank;
        public ListTag rewards = new ListTag();   // saved ItemStacks
        public String rewardText = "";
        public UUID poster;
        public String posterName = "";
        public State state = State.OPEN;
        public UUID holder;
        public String holderName = "";
        public UUID party;            // party the bounty was accepted for (shared kills and rewards)
        public int progress;
        public int slot = -1;           // which wall block of the board its paper hangs on
        public long created;
        public long expiresAt;          // board deadline (epoch ms), 0 = none
        public long dueAt;              // deadline to finish once taken (epoch ms), 0 = none
        // escort duty
        public String note = "";        // what to guard against (escort)
        public String place = "";       // overworld / nether / end (escort)
        public boolean boss;            // escort includes a boss fight
        public long startBy;            // poster must run /escort start before this (epoch ms), 0 = not waiting
        public boolean running;         // escort timer running
        public long escortLeft;         // ms of guarding still owed
        public String retDim = "";      // where the guard was before being teleported
        public double retX, retY, retZ;

        /** "2d 4h", "3h 12m", "45m" */
        public static String left(long ms) {
            if (ms <= 0) return "moments";
            long m = ms / 60_000, h = m / 60, d = h / 24;
            if (d > 0) return d + "d " + (h % 24) + "h";
            if (h > 0) return h + "h " + (m % 60) + "m";
            return Math.max(1, m) + "m";
        }

        public String title() {
            if (type == Type.ESCORT) return "Protect " + posterName + " for " + amount + "m (" + targetName + ")";
            return (type == Type.HUNT ? "Hunt " : "Gather ") + amount + "x " + targetName;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putUUID("guild", guild);
            if (board != null) t.putUUID("board", board);
            t.putString("type", type.name());
            t.putString("target", target);
            t.putString("targetName", targetName);
            t.putString("targetKey", targetKey);
            t.putInt("amount", amount);
            t.putString("rank", rank);
            t.put("rewards", rewards);
            t.putString("rewardText", rewardText);
            if (poster != null) t.putUUID("poster", poster);
            t.putString("posterName", posterName);
            t.putString("state", state.name());
            if (holder != null) t.putUUID("holder", holder);
            if (party != null) t.putUUID("party", party);
            t.putString("holderName", holderName);
            t.putInt("progress", progress);
            t.putInt("slot", slot);
            t.putLong("created", created);
            t.putLong("expiresAt", expiresAt);
            t.putLong("dueAt", dueAt);
            if (type == Type.ESCORT) {
                t.putString("note", note); t.putString("place", place); t.putBoolean("boss", boss);
                t.putLong("startBy", startBy); t.putBoolean("running", running); t.putLong("escortLeft", escortLeft);
                t.putString("retDim", retDim); t.putDouble("retX", retX); t.putDouble("retY", retY); t.putDouble("retZ", retZ);
            }
            return t;
        }

        static Bounty load(CompoundTag t) {
            Bounty b = new Bounty();
            b.id = t.getUUID("id");
            b.guild = t.getUUID("guild");
            if (t.hasUUID("board")) b.board = t.getUUID("board");
            b.type = Type.valueOf(t.getString("type"));
            b.target = t.getString("target");
            b.targetName = t.getString("targetName");
            b.targetKey = t.getString("targetKey");
            b.amount = t.getInt("amount");
            b.rank = t.getString("rank");
            b.rewards = t.getList("rewards", Tag.TAG_COMPOUND);
            b.rewardText = t.getString("rewardText");
            if (t.hasUUID("poster")) b.poster = t.getUUID("poster");
            b.posterName = t.getString("posterName");
            b.state = State.valueOf(t.getString("state"));
            if (t.hasUUID("holder")) b.holder = t.getUUID("holder");
            if (t.hasUUID("party")) b.party = t.getUUID("party");
            b.holderName = t.getString("holderName");
            b.progress = t.getInt("progress");
            b.expiresAt = t.getLong("expiresAt");
            b.dueAt = t.getLong("dueAt");
            b.slot = t.contains("slot") ? t.getInt("slot") : -1;
            b.created = t.getLong("created");
            b.note = t.getString("note"); b.place = t.getString("place"); b.boss = t.getBoolean("boss");
            b.startBy = t.getLong("startBy"); b.running = t.getBoolean("running"); b.escortLeft = t.getLong("escortLeft");
            b.retDim = t.getString("retDim"); b.retX = t.getDouble("retX"); b.retY = t.getDouble("retY"); b.retZ = t.getDouble("retZ");
            return b;
        }
    }

    public final Map<UUID, Board> boards = new HashMap<>();
    public final Map<UUID, Bounty> bounties = new LinkedHashMap<>();
    /** Overflow queue for full bounty chests; moves into the chest as space frees up. */
    public final Map<UUID, ListTag> deliveries = new HashMap<>();
    /** Each player's bounty chest contents (/bounty chest). */
    public final Map<UUID, ListTag> chests = new HashMap<>();
    /** Posting cycle per player: how many posted this cycle, and when they may post again after using them up. */
    public final Map<UUID, int[]> postCount = new HashMap<>();
    public final Map<UUID, Long> postCooldown = new HashMap<>();
    /** "poster|target" -> when that poster may post a bounty for that item/creature again. */
    public final Map<String, Long> sameTarget = new HashMap<>();
    /** Guild-posted daily bounties: the day they were planned for, and when each guild's remaining ones go up. */
    public String autoDay = "";
    public final Map<UUID, List<Long>> autoTimes = new HashMap<>();

    public static BountyData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(BountyData::new, BountyData::load, null), KingdomGuild.MODID + "_bounties");
    }

    public Board boardAt(ResourceLocation dim, BlockPos pos) {
        long key = pos.asLong();
        for (Board b : boards.values()) if (b.dimension.equals(dim) && b.blocks.contains(key)) return b;
        return null;
    }

    public List<Board> boardsOf(UUID guild) {
        List<Board> l = new ArrayList<>();
        for (Board b : boards.values()) if (b.guild.equals(guild)) l.add(b);
        return l;
    }

    public List<Bounty> onBoard(UUID board) {
        List<Bounty> l = new ArrayList<>();
        for (Bounty b : bounties.values()) if (b.state == State.OPEN && board.equals(b.board)) l.add(b);
        return l;
    }

    public int countForGuild(UUID guild) {
        int n = 0;
        for (Bounty b : bounties.values()) if (b.guild.equals(guild)) n++;
        return n;
    }

    public int countPostedBy(UUID player) {
        int n = 0;
        for (Bounty b : bounties.values()) if (player.equals(b.poster)) n++;
        return n;
    }

    public List<Bounty> heldBy(UUID player) {
        List<Bounty> l = new ArrayList<>();
        for (Bounty b : bounties.values()) if (player.equals(b.holder) && (b.state == State.ACTIVE || b.state == State.COMPLETE)) l.add(b);
        return l;
    }

    /** Accepted bounties this player works on: their own, plus their party's. */
    public List<Bounty> activeFor(UUID player, UUID party) {
        List<Bounty> l = new ArrayList<>();
        for (Bounty b : bounties.values()) {
            if (b.state != State.ACTIVE && b.state != State.COMPLETE) continue;
            if (player.equals(b.holder) || (party != null && party.equals(b.party))) l.add(b);
        }
        return l;
    }


    public static BountyData load(CompoundTag tag, HolderLookup.Provider provider) {
        BountyData d = new BountyData();
        ListTag bl = tag.getList("boards", Tag.TAG_COMPOUND);
        for (int i = 0; i < bl.size(); i++) {
            try { Board b = Board.load(bl.getCompound(i)); d.boards.put(b.id, b); } catch (Exception ignored) {}
        }
        ListTag bo = tag.getList("bounties", Tag.TAG_COMPOUND);
        for (int i = 0; i < bo.size(); i++) {
            try { Bounty b = Bounty.load(bo.getCompound(i)); d.bounties.put(b.id, b); } catch (Exception ignored) {}
        }
        CompoundTag dl = tag.getCompound("deliveries");
        for (String k : dl.getAllKeys()) {
            try { d.deliveries.put(UUID.fromString(k), dl.getList(k, Tag.TAG_COMPOUND)); } catch (Exception ignored) {}
        }
        CompoundTag ch = tag.getCompound("chests");
        for (String k : ch.getAllKeys()) {
            try { d.chests.put(UUID.fromString(k), ch.getList(k, Tag.TAG_COMPOUND)); } catch (Exception ignored) {}
        }
        CompoundTag pc = tag.getCompound("postCycle");
        for (String k : pc.getAllKeys()) {
            try {
                CompoundTag x = pc.getCompound(k);
                UUID u = UUID.fromString(k);
                d.postCount.put(u, new int[]{x.getInt("n")});
                if (x.getLong("until") > 0) d.postCooldown.put(u, x.getLong("until"));
            } catch (Exception ignored) {}
        }
        CompoundTag st = tag.getCompound("sameTarget");
        for (String k : st.getAllKeys()) d.sameTarget.put(k, st.getLong(k));
        d.autoDay = tag.getString("autoDay");
        CompoundTag at = tag.getCompound("autoTimes");
        for (String k : at.getAllKeys()) try {
            List<Long> l = new ArrayList<>(); for (long v : at.getLongArray(k)) l.add(v);
            d.autoTimes.put(UUID.fromString(k), l);
        } catch (Exception ignored) {}
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag bl = new ListTag();
        for (Board b : boards.values()) bl.add(b.save());
        tag.put("boards", bl);
        ListTag bo = new ListTag();
        for (Bounty b : bounties.values()) bo.add(b.save());
        tag.put("bounties", bo);
        CompoundTag dl = new CompoundTag();
        deliveries.forEach((k, v) -> { if (!v.isEmpty()) dl.put(k.toString(), v); });
        tag.put("deliveries", dl);
        CompoundTag ch = new CompoundTag();
        chests.forEach((k, v) -> { if (!v.isEmpty()) ch.put(k.toString(), v); });
        tag.put("chests", ch);
        CompoundTag pc = new CompoundTag();
        java.util.Set<UUID> who = new java.util.HashSet<>(postCount.keySet());
        who.addAll(postCooldown.keySet());
        for (UUID u : who) {
            CompoundTag x = new CompoundTag();
            x.putInt("n", postCount.getOrDefault(u, new int[]{0})[0]);
            x.putLong("until", postCooldown.getOrDefault(u, 0L));
            pc.put(u.toString(), x);
        }
        tag.put("postCycle", pc);
        long now = System.currentTimeMillis();
        sameTarget.values().removeIf(t -> t <= now);
        CompoundTag st = new CompoundTag();
        sameTarget.forEach(st::putLong);
        tag.put("sameTarget", st);
        tag.putString("autoDay", autoDay);
        CompoundTag at = new CompoundTag();
        autoTimes.forEach((g, l) -> at.putLongArray(g.toString(), l.stream().mapToLong(Long::longValue).toArray()));
        tag.put("autoTimes", at);
        return tag;
    }
}
