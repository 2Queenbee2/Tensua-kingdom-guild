package com.queenbee.kingdomguild.job;

import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Kingdom job progress per player. */
public class JobData extends SavedData {
    public static class Worker {
        public String job = "";
        public long start;
        public final Map<String, Long> xp = new HashMap<>();
        public final Map<String, Long> locks = new HashMap<>();   // job -> may retake after
        public long pending;          // coin owed, in hundredths of xpPerBronze units
        public String day = "";
        public long dayUsed;
        public boolean warned;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("job", job);
            t.putLong("start", start);
            CompoundTag x = new CompoundTag(); xp.forEach(x::putLong); t.put("xp", x);
            CompoundTag l = new CompoundTag(); locks.forEach(l::putLong); t.put("locks", l);
            t.putLong("pending", pending);
            t.putString("day", day);
            t.putLong("dayUsed", dayUsed);
            t.putBoolean("warned", warned);
            return t;
        }

        static Worker load(CompoundTag t) {
            Worker w = new Worker();
            w.job = t.getString("job");
            w.start = t.getLong("start");
            CompoundTag x = t.getCompound("xp"); for (String k : x.getAllKeys()) w.xp.put(k, x.getLong(k));
            CompoundTag l = t.getCompound("locks"); for (String k : l.getAllKeys()) w.locks.put(k, l.getLong(k));
            w.pending = t.getLong("pending");
            w.day = t.getString("day");
            w.dayUsed = t.getLong("dayUsed");
            w.warned = t.getBoolean("warned");
            return w;
        }
    }

    public final Map<UUID, Worker> workers = new HashMap<>();
    public boolean migrated;

    public Worker worker(UUID id) { return workers.computeIfAbsent(id, k -> new Worker()); }

    public static JobData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(JobData::new, JobData::load, null), KingdomGuild.MODID + "_jobs");
    }

    static JobData load(CompoundTag tag, HolderLookup.Provider reg) {
        JobData d = new JobData();
        CompoundTag w = tag.getCompound("workers");
        for (String k : w.getAllKeys()) try { d.workers.put(UUID.fromString(k), Worker.load(w.getCompound(k))); } catch (Exception ignored) {}
        d.migrated = tag.getBoolean("migrated");
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        CompoundTag w = new CompoundTag();
        workers.forEach((k, v) -> w.put(k.toString(), v.save()));
        tag.put("workers", w);
        tag.putBoolean("migrated", migrated);
        return tag;
    }
}
