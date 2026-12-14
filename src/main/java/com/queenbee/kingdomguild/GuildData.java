package com.queenbee.kingdomguild;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** World save data: players' guild licenses and the guilds themselves. Stored in data/kingdom_guild.dat. */
public class GuildData extends SavedData {

    /** A player's adventurer license: rank and EXP follow the player across guilds. */
    public static class Member {
        public boolean registered;
        public int exp;
        public String trialRank = "";   // "", "SS" or "SSS"
        public boolean cardPending;     // card was lost on death, give it back on respawn
        public final Map<String, Long> trialCooldowns = new HashMap<>(); // trial rank -> time a retry is allowed
        public com.queenbee.kingdomguild.trial.CombatRecorder.CombatProfile fight = new com.queenbee.kingdomguild.trial.CombatRecorder.CombatProfile();      // F-B (and the race line)
        public com.queenbee.kingdomguild.trial.CombatRecorder.CombatProfile fightLate = new com.queenbee.kingdomguild.trial.CombatRecorder.CombatProfile();  // A-S, counts most
        public UUID mainGuild;          // guild shown in their name tag and on the card
        public UUID sponsoredBy;        // a King/Lord sponsored them to found one guild
        public UUID sponsorKingdom;
        public long lastJoin;           // when they last joined/transferred into a guild
        public long duesPaidUntil;      // weekly guild dues are covered until this time
        public long quotaWeekStart;     // start of this player's current quota week
        public int quotaDone;           // bounties completed this quota week
        public long quotaStrikeUntil;   // >0: missed the quota, must catch up by then
        public long quotaPausedUntil;   // staff pause
        public boolean duesWarned;
        public long lastLeave;          // when they last left a guild

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putBoolean("registered", registered);
            t.putInt("exp", exp);
            t.putString("trial", trialRank);
            t.putBoolean("cardPending", cardPending);
            CompoundTag cd = new CompoundTag();
            trialCooldowns.forEach(cd::putLong);
            t.put("trialCooldowns", cd);
            t.put("fight", fight.save());
            t.put("fightLate", fightLate.save());
            if (mainGuild != null) t.putUUID("mainGuild", mainGuild);
            if (sponsoredBy != null) t.putUUID("sponsoredBy", sponsoredBy);
            if (sponsorKingdom != null) t.putUUID("sponsorKingdom", sponsorKingdom);
            t.putLong("lastJoin", lastJoin);
            t.putLong("duesPaidUntil", duesPaidUntil);
            t.putLong("quotaWeekStart", quotaWeekStart);
            t.putInt("quotaDone", quotaDone);
            t.putLong("quotaStrikeUntil", quotaStrikeUntil);
            t.putLong("quotaPausedUntil", quotaPausedUntil);
            t.putLong("lastLeave", lastLeave);
            return t;
        }

        static Member load(CompoundTag t) {
            Member m = new Member();
            m.registered = t.getBoolean("registered");
            m.exp = t.getInt("exp");
            m.trialRank = t.getString("trial");
            m.cardPending = t.getBoolean("cardPending");
            CompoundTag cd = t.getCompound("trialCooldowns");
            for (String k : cd.getAllKeys()) m.trialCooldowns.put(k, cd.getLong(k));
            if (t.contains("fight")) m.fight = com.queenbee.kingdomguild.trial.CombatRecorder.CombatProfile.load(t.getCompound("fight"));
            if (t.contains("fightLate")) m.fightLate = com.queenbee.kingdomguild.trial.CombatRecorder.CombatProfile.load(t.getCompound("fightLate"));
            if (t.hasUUID("mainGuild")) m.mainGuild = t.getUUID("mainGuild");
            if (t.hasUUID("sponsoredBy")) m.sponsoredBy = t.getUUID("sponsoredBy");
            if (t.hasUUID("sponsorKingdom")) m.sponsorKingdom = t.getUUID("sponsorKingdom");
            m.lastJoin = t.getLong("lastJoin");
            m.duesPaidUntil = t.getLong("duesPaidUntil");
            m.quotaWeekStart = t.getLong("quotaWeekStart");
            m.quotaDone = t.getInt("quotaDone");
            m.quotaStrikeUntil = t.getLong("quotaStrikeUntil");
            m.quotaPausedUntil = t.getLong("quotaPausedUntil");
            m.lastLeave = t.getLong("lastLeave");
            return m;
        }
    }

    /** A guild: founded by a king or a sponsored member, given a front desk by staff with /guild add. */
    public static class Guild {
        public UUID id;
        public String name;
        public UUID master;
        public String masterName = "";
        public UUID founder;              // the player who founded it (the trial opponent wears their skin)
        public String founderName = "";
        public UUID kingdom;            // kingdom the founder belonged to (may be null)
        public int exp;
        public long created;
        public long renamed;
        public boolean autoBounties;            // staff guild: the guild posts its own daily bounties
        public final Set<UUID> members = new LinkedHashSet<>();
        public UUID vice;                       // vice master: takes over if the master leaves or goes inactive
        public String viceName = "";
        public long viceDeadline;               // master must name a vice by then, or one is picked (0 = no deadline running)
        public final Map<UUID, Long> contrib = new HashMap<>();   // guild EXP each member brought in

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putString("name", name);
            if (master != null) t.putUUID("master", master);
            t.putString("masterName", masterName);
            if (founder != null) t.putUUID("founder", founder);
            t.putString("founderName", founderName);
            if (kingdom != null) t.putUUID("kingdom", kingdom);
            t.putInt("exp", exp);
            t.putLong("created", created);
            t.putLong("renamed", renamed);
            t.putBoolean("autoBounties", autoBounties);
            ListTag l = new ListTag();
            for (UUID u : members) l.add(StringTag.valueOf(u.toString()));
            t.put("members", l);
            if (vice != null) t.putUUID("vice", vice);
            t.putString("viceName", viceName);
            t.putLong("viceDeadline", viceDeadline);
            CompoundTag ct = new CompoundTag();
            contrib.forEach((k, v) -> ct.putLong(k.toString(), v));
            t.put("contrib", ct);
            return t;
        }

        static Guild load(CompoundTag t) {
            Guild g = new Guild();
            g.id = t.getUUID("id");
            g.name = t.getString("name");
            if (t.hasUUID("master")) g.master = t.getUUID("master");
            g.masterName = t.getString("masterName");
            if (t.hasUUID("founder")) g.founder = t.getUUID("founder");
            g.founderName = t.getString("founderName");
            if (t.hasUUID("kingdom")) g.kingdom = t.getUUID("kingdom");
            g.exp = t.getInt("exp");
            g.created = t.getLong("created");
            g.renamed = t.getLong("renamed");
            g.autoBounties = t.getBoolean("autoBounties");
            ListTag l = t.getList("members", Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) {
                try { g.members.add(UUID.fromString(l.getString(i))); } catch (IllegalArgumentException ignored) {}
            }
            if (t.hasUUID("vice")) g.vice = t.getUUID("vice");
            g.viceName = t.getString("viceName");
            g.viceDeadline = t.getLong("viceDeadline");
            CompoundTag ct = t.getCompound("contrib");
            for (String k : ct.getAllKeys()) try { g.contrib.put(UUID.fromString(k), ct.getLong(k)); } catch (IllegalArgumentException ignored) {}
            return g;
        }
    }

    /** A guild party: up to maxPartySize players who share bounties. */
    public static class Party {
        public UUID id;
        public String name = "";
        public UUID leader;
        public boolean registered;       // registered at a receptionist: shares bounties, rewards go to the party chest
        public UUID guild;               // guild it was registered with
        public boolean chestLocked;      // only the leader may take items out
        public ListTag chest = new ListTag();
        public final Set<UUID> members = new LinkedHashSet<>();

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putString("name", name);
            t.putBoolean("registered", registered);
            if (guild != null) t.putUUID("guild", guild);
            t.putBoolean("chestLocked", chestLocked);
            t.put("chest", chest);
            t.putUUID("leader", leader);
            ListTag l = new ListTag();
            for (UUID u : members) l.add(StringTag.valueOf(u.toString()));
            t.put("members", l);
            return t;
        }

        static Party load(CompoundTag t) {
            Party p = new Party();
            p.id = t.getUUID("id");
            p.name = t.getString("name");
            p.registered = t.getBoolean("registered");
            if (t.hasUUID("guild")) p.guild = t.getUUID("guild");
            p.chestLocked = t.getBoolean("chestLocked");
            p.chest = t.getList("chest", Tag.TAG_COMPOUND);
            p.leader = t.getUUID("leader");
            ListTag l = t.getList("members", Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) {
                try { p.members.add(UUID.fromString(l.getString(i))); } catch (IllegalArgumentException ignored) {}
            }
            return p;
        }
    }

    public final Map<UUID, Member> members = new HashMap<>();
    public final Map<UUID, Guild> guilds = new HashMap<>();
    public final Map<UUID, Party> parties = new HashMap<>();
    /** Kingdoms down to one member (just the King): kingdom id -> when that started. */
    public final Map<UUID, Long> soloKingdoms = new HashMap<>();
    /** Last login per player, to count active players. */
    public final Map<UUID, Long> lastSeen = new HashMap<>();
    /** Kingdom growth: first seen, tax debt (bronze) and next tax time per kingdom. */
    public final Map<UUID, Long> kingdomBorn = new HashMap<>();
    public final Map<UUID, Long> kingdomDebt = new HashMap<>();
    public final Map<UUID, Long> kingdomNextTax = new HashMap<>();

    public Party partyByName(String name) {
        for (Party p : parties.values()) if (p.name.equalsIgnoreCase(name.trim())) return p;
        return null;
    }

    public Party partyOf(UUID player) {
        for (Party p : parties.values()) if (p.members.contains(player)) return p;
        return null;
    }

    public static GuildData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(GuildData::new, GuildData::load, null), KingdomGuild.MODID);
    }

    public Member member(UUID id) { return members.computeIfAbsent(id, k -> new Member()); }

    public Member peek(UUID id) { return members.get(id); }

    public Guild guild(UUID id) { return id == null ? null : guilds.get(id); }

    public Guild byName(String name) {
        String n = name.trim().toLowerCase(Locale.ROOT);
        for (Guild g : guilds.values()) if (g.name.toLowerCase(Locale.ROOT).equals(n)) return g;
        return null;
    }

    public List<Guild> guildsOf(UUID player) {
        List<Guild> l = new ArrayList<>();
        for (Guild g : guilds.values()) if (g.members.contains(player)) l.add(g);
        l.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return l;
    }

    public List<Guild> ledBy(UUID player) {
        List<Guild> l = new ArrayList<>();
        for (Guild g : guilds.values()) if (player.equals(g.master)) l.add(g);
        return l;
    }

    public static GuildData load(CompoundTag tag, HolderLookup.Provider provider) {
        GuildData d = new GuildData();
        CompoundTag m = tag.getCompound("members");
        for (String k : m.getAllKeys()) {
            try { d.members.put(UUID.fromString(k), Member.load(m.getCompound(k))); } catch (IllegalArgumentException ignored) {}
        }
        ListTag gl = tag.getList("guilds", Tag.TAG_COMPOUND);
        for (int i = 0; i < gl.size(); i++) {
            try {
                Guild g = Guild.load(gl.getCompound(i));
                d.guilds.put(g.id, g);
            } catch (Exception ignored) {}
        }
        ListTag pl = tag.getList("parties", Tag.TAG_COMPOUND);
        for (int i = 0; i < pl.size(); i++) {
            try { Party p = Party.load(pl.getCompound(i)); d.parties.put(p.id, p); } catch (Exception ignored) {}
        }
        CompoundTag sk = tag.getCompound("soloKingdoms");
        for (String k : sk.getAllKeys()) try { d.soloKingdoms.put(UUID.fromString(k), sk.getLong(k)); } catch (Exception ignored) {}
        for (String key : new String[]{"kingdomBorn", "kingdomDebt", "kingdomNextTax"}) {
            CompoundTag c = tag.getCompound(key);
            Map<UUID, Long> target = key.equals("kingdomBorn") ? d.kingdomBorn : key.equals("kingdomDebt") ? d.kingdomDebt : d.kingdomNextTax;
            for (String k : c.getAllKeys()) try { target.put(UUID.fromString(k), c.getLong(k)); } catch (Exception ignored) {}
        }
        CompoundTag ls = tag.getCompound("lastSeen");
        for (String k : ls.getAllKeys()) try { d.lastSeen.put(UUID.fromString(k), ls.getLong(k)); } catch (Exception ignored) {}
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        CompoundTag m = new CompoundTag();
        members.forEach((id, mem) -> m.put(id.toString(), mem.save()));
        tag.put("members", m);
        ListTag gl = new ListTag();
        for (Guild g : guilds.values()) gl.add(g.save());
        tag.put("guilds", gl);
        ListTag pl = new ListTag();
        for (Party p : parties.values()) pl.add(p.save());
        tag.put("parties", pl);
        CompoundTag sk = new CompoundTag();
        soloKingdoms.forEach((k, v) -> sk.putLong(k.toString(), v));
        tag.put("soloKingdoms", sk);
        CompoundTag ls = new CompoundTag();
        lastSeen.forEach((k, v) -> ls.putLong(k.toString(), v));
        tag.put("lastSeen", ls);
        CompoundTag kb = new CompoundTag(); kingdomBorn.forEach((k, v) -> kb.putLong(k.toString(), v)); tag.put("kingdomBorn", kb);
        CompoundTag kd = new CompoundTag(); kingdomDebt.forEach((k, v) -> kd.putLong(k.toString(), v)); tag.put("kingdomDebt", kd);
        CompoundTag kn = new CompoundTag(); kingdomNextTax.forEach((k, v) -> kn.putLong(k.toString(), v)); tag.put("kingdomNextTax", kn);
        return tag;
    }
}
