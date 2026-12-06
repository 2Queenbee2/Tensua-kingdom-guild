package com.queenbee.kingdomguild;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** World save data: guild members and kingdom guild names. Stored in data/kingdom_guild.dat. */
public class GuildData extends SavedData {
    public static class Member {
        public boolean registered;
        public int exp;
        public String trialRank = "";   // "", "SS" or "SSS"
        public boolean cardPending;     // card was lost on death, give it back on respawn

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putBoolean("registered", registered);
            t.putInt("exp", exp);
            t.putString("trial", trialRank);
            t.putBoolean("cardPending", cardPending);
            return t;
        }

        static Member load(CompoundTag t) {
            Member m = new Member();
            m.registered = t.getBoolean("registered");
            m.exp = t.getInt("exp");
            m.trialRank = t.getString("trial");
            m.cardPending = t.getBoolean("cardPending");
            return m;
        }
    }

    public final Map<UUID, Member> members = new HashMap<>();
    public final Map<UUID, String> kingdomGuildNames = new HashMap<>();
    public final Map<UUID, Long> kingdomNameChanged = new HashMap<>();

    public static GuildData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(GuildData::new, GuildData::load, null), KingdomGuild.MODID);
    }

    public Member member(UUID id) { return members.computeIfAbsent(id, k -> new Member()); }

    public Member peek(UUID id) { return members.get(id); }

    public static GuildData load(CompoundTag tag, HolderLookup.Provider provider) {
        GuildData d = new GuildData();
        CompoundTag m = tag.getCompound("members");
        for (String k : m.getAllKeys()) {
            try { d.members.put(UUID.fromString(k), Member.load(m.getCompound(k))); } catch (IllegalArgumentException ignored) {}
        }
        ListTag names = tag.getList("kingdomNames", Tag.TAG_COMPOUND);
        for (int i = 0; i < names.size(); i++) {
            CompoundTag n = names.getCompound(i);
            try {
                UUID id = n.getUUID("id");
                d.kingdomGuildNames.put(id, n.getString("name"));
                d.kingdomNameChanged.put(id, n.getLong("changed"));
            } catch (Exception ignored) {}
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        CompoundTag m = new CompoundTag();
        members.forEach((id, mem) -> m.put(id.toString(), mem.save()));
        tag.put("members", m);
        ListTag names = new ListTag();
        kingdomGuildNames.forEach((id, name) -> {
            CompoundTag n = new CompoundTag();
            n.putUUID("id", id);
            n.putString("name", name);
            n.putLong("changed", kingdomNameChanged.getOrDefault(id, 0L));
            names.add(n);
        });
        tag.put("kingdomNames", names);
        return tag;
    }
}
