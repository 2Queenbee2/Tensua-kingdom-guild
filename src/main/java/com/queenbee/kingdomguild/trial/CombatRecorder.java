package com.queenbee.kingdomguild.trial;

import com.queenbee.kingdomguild.GuildData;
import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Learns how each guild member fights, from the day they get their license until they've passed every trial.
 * Stored as running totals per player (small), later read by the trial Shadow's brain.
 */
public final class CombatRecorder {
    private static final long COMBAT_WINDOW_MS = 6000;   // "in a fight" for 6 s after dealing or taking a hit

    private record Fight(long until, UUID target) {}
    private static final Map<UUID, Fight> IN_COMBAT = new HashMap<>();
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();

    private static boolean recording(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        return m != null && m.registered && !"SSS".equalsIgnoreCase(m.trialRank);
    }

    private static boolean inCombat(UUID id) {
        Fight f = IN_COMBAT.get(id);
        return f != null && f.until() > System.currentTimeMillis();
    }

    private static LivingEntity target(ServerPlayer p) {
        Fight f = IN_COMBAT.get(p.getUUID());
        if (f == null || f.target() == null) return null;
        Entity e = p.serverLevel().getEntity(f.target());
        return e instanceof LivingEntity le && le.isAlive() ? le : null;
    }

    private static CombatProfile profile(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(p.getUUID());
        data.setDirty();
        return lateStage(m) ? m.fightLate : m.fight;
    }

    /** Rank A and up: the fights the Shadow pays the most attention to. */
    static boolean lateStage(GuildData.Member m) {
        java.util.List<com.queenbee.kingdomguild.GuildConfig.RankDef> ranks = com.queenbee.kingdomguild.GuildService.ranks();
        int a = -1;
        for (int i = 0; i < ranks.size(); i++) if (ranks.get(i).id.equalsIgnoreCase(LATE_FROM_RANK)) a = i;
        return a >= 0 && com.queenbee.kingdomguild.GuildService.rankIndex(m) >= a;
    }

    public static final String LATE_FROM_RANK = "A";
    /** How much more a fight at rank A-S counts than one at F-B. */
    public static final int LATE_WEIGHT = 3;

    /** What the Shadow learns from: everything since rank F, with rank A-S fights counting 3x. */
    public static CombatProfile forShadow(GuildData.Member m) {
        return CombatProfile.blend(m.fight, m.fightLate, LATE_WEIGHT);
    }

    // ---------- hits ----------

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post e) {
        LivingEntity victim = e.getEntity();
        if (victim.level().isClientSide()) return;
        Entity src = e.getSource().getEntity();
        boolean ranged = e.getSource().getDirectEntity() instanceof Projectile;
        // the player hits something
        if (src instanceof ServerPlayer p && victim != p) {
            IN_COMBAT.put(p.getUUID(), new Fight(System.currentTimeMillis() + COMBAT_WINDOW_MS, victim.getUUID()));
            if (!recording(p)) return;
            CombatProfile f = profile(p);
            f.hits++;
            if (ranged) f.rangedHits++; else f.meleeHits++;
            f.sumHitDistance += p.distanceTo(victim);
            if (!ranged && p.fallDistance > 0.0f && !p.onGround()) f.critHits++;
            if (!ranged && p.isSprinting()) f.sprintHits++;
        }
        // the player is hit
        if (victim instanceof ServerPlayer p) {
            UUID attacker = src instanceof LivingEntity le ? le.getUUID() : null;
            Fight old = IN_COMBAT.get(p.getUUID());
            IN_COMBAT.put(p.getUUID(), new Fight(System.currentTimeMillis() + COMBAT_WINDOW_MS, attacker != null ? attacker : (old == null ? null : old.target())));
            if (recording(p)) profile(p).timesHit++;
        }
    }

    @SubscribeEvent
    public static void onBlock(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !e.getBlocked() || !recording(p)) return;
        profile(p).blocks++;
    }

    // ---------- movement during fights ----------

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        Vec3 now = p.position();
        Vec3 before = LAST_POS.put(p.getUUID(), now);
        if (before == null || !inCombat(p.getUUID()) || !recording(p)) return;
        LivingEntity t = target(p);
        if (t == null) return;
        CombatProfile f = profile(p);
        f.combatSamples++;
        Vec3 move = now.subtract(before).multiply(1, 0, 1);
        Vec3 toTarget = t.position().subtract(now).multiply(1, 0, 1);
        double dist = toTarget.length();
        f.sumCombatDistance += dist;
        if (move.lengthSqr() < 0.01 || dist < 0.01) { f.standSamples++; return; }
        Vec3 dir = toTarget.normalize();
        double forward = move.dot(dir);
        double sideways = Math.abs(move.x * -dir.z + move.z * dir.x);
        if (sideways > Math.abs(forward)) f.strafeSamples++;
        else if (forward < 0) {
            f.retreatSamples++;
            f.sumRetreatHealth += p.getHealth() / p.getMaxHealth();
        } else f.advanceSamples++;
        if (!p.onGround() && p.getDeltaMovement().y > 0.1) f.jumpSamples++;
    }

    // ---------- healing ----------

    @SubscribeEvent
    public static void onUseFinish(LivingEntityUseItemEvent.Finish e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !inCombat(p.getUUID()) || !recording(p)) return;
        CombatProfile f = profile(p);
        f.heals++;
        f.sumHealHealth += p.getHealth() / p.getMaxHealth();
    }

    // ---------- skills (ManasCore / Tensura) ----------

    /** Hooks ManasCore's skill-activation event by reflection, so the guild mod still runs without it. */
    public static void hookSkills() {
        try {
            Class<?> events = Class.forName("io.github.manasmods.manascore.skill.api.SkillEvents");
            Class<?> listenerType = Class.forName("io.github.manasmods.manascore.skill.api.SkillEvents$SkillActivationEvent");
            Object event = events.getField("ACTIVATE_SKILL").get(null);
            Class<?> eventResult = Class.forName("dev.architectury.event.EventResult");
            Object pass = eventResult.getMethod("pass").invoke(null);
            Object listener = Proxy.newProxyInstance(CombatRecorder.class.getClassLoader(), new Class<?>[]{listenerType}, (proxy, method, args) -> {
                if (method.getName().equals("activateSkill") && args != null && args.length >= 4) {
                    try { onSkill(args[0], args[1], (Integer) args[3]); } catch (Throwable ignored) {}
                    return pass;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                if (method.getName().equals("toString")) return "KingdomGuild skill recorder";
                return pass;
            });
            Method register = Class.forName("dev.architectury.event.Event").getMethod("register", Object.class);
            register.invoke(event, listener);
            KingdomGuild.LOG.info("Recording skill use for trial Shadows");
            hookRaces(eventResult, pass);
        } catch (ClassNotFoundException e) {
            // ManasCore not installed: nothing to record
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't hook ManasCore skill events: {}", t.toString());
        }
    }

    /** Watches race changes: evolving keeps the race line, any other race change (prestige, reset) starts a new one. */
    private static void hookRaces(Class<?> eventResult, Object pass) {
        try {
            Class<?> events = Class.forName("io.github.manasmods.manascore.race.api.RaceEvents");
            Class<?> listenerType = Class.forName("io.github.manasmods.manascore.race.api.RaceEvents$SetRaceEvent");
            Object event = events.getField("SET_RACE").get(null);
            Object listener = Proxy.newProxyInstance(CombatRecorder.class.getClassLoader(), new Class<?>[]{listenerType}, (proxy, method, args) -> {
                if (method.getName().equals("set") && args != null && args.length >= 3) {
                    try {
                        if (args[1] instanceof ServerPlayer p && args[2] != null) {
                            String newRace = String.valueOf(args[2].getClass().getMethod("getRaceId").invoke(args[2]));
                            boolean evolving = false;
                            for (StackTraceElement el : Thread.currentThread().getStackTrace())
                                if (el.getMethodName().toLowerCase(java.util.Locale.ROOT).contains("evolve")) { evolving = true; break; }
                            onRaceChange(p, newRace, evolving);
                        }
                    } catch (Throwable ignored) {}
                    return pass;
                }
                if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                if (method.getName().equals("equals")) return proxy == args[0];
                if (method.getName().equals("toString")) return "KingdomGuild race watcher";
                return pass;
            });
            Class.forName("dev.architectury.event.Event").getMethod("register", Object.class).invoke(event, listener);
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't hook ManasCore race events: {}", t.toString());
        }
    }

    private static void onRaceChange(ServerPlayer p, String newRace, boolean evolving) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) return;
        if (!evolving) m.fight.raceLine.clear();
        if (!m.fight.raceLine.contains(newRace)) m.fight.raceLine.add(newRace);
        GuildData.get(p.server).setDirty();
    }

    private static void onSkill(Object changeable, Object entity, int mode) throws Exception {
        if (!(entity instanceof ServerPlayer p) || !recording(p)) return;
        Object instance = changeable.getClass().getMethod("get").invoke(changeable);
        if (instance == null) return;
        Object id = instance.getClass().getMethod("getSkillId").invoke(instance);
        boolean fighting = inCombat(p.getUUID());
        LivingEntity t = target(p);
        CombatProfile f = profile(p);
        String race = ShadowSkills.currentRace(p);
        CombatProfile main = GuildData.get(p.server).member(p.getUUID()).fight;   // the race line lives here
        if (race != null && main.raceLine.isEmpty()) main.raceLine.add(race);
        f.recordSkill(String.valueOf(id), race, mode, fighting, t == null ? -1 : p.distanceTo(t), p.getHealth() / p.getMaxHealth());
    }

    public static void forget(UUID player) {
        IN_COMBAT.remove(player);
        LAST_POS.remove(player);
    }

    private CombatRecorder() {}

    /** Running totals of how a player fights. */
    public static class CombatProfile {
        public int hits, meleeHits, rangedHits, critHits, sprintHits, timesHit;
        public double sumHitDistance;
        public int combatSamples, standSamples, strafeSamples, retreatSamples, advanceSamples, jumpSamples;
        public double sumCombatDistance, sumRetreatHealth;
        public int heals, blocks;
        public double sumHealHealth;
        public final Map<String, SkillUse> skills = new HashMap<>();
        /** Races since the player's last prestige/reset (evolutions stay in the same line). */
        public final java.util.List<String> raceLine = new java.util.ArrayList<>();

        /** True if this skill was used during the player's current race line (or races aren't tracked at all). */
        public boolean inRaceLine(SkillUse s) {
            if (raceLine.isEmpty() || s.races.isEmpty()) return raceLine.isEmpty();
            for (String r : s.races) if (raceLine.contains(r)) return true;
            return false;
        }

        /** The skill mode the player used most. */
        public int modeFor(String id) {
            SkillUse s = skills.get(id);
            if (s == null || s.modes.isEmpty()) return 0;
            return s.modes.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
        }

        public static class SkillUse {
            public int uses, combatUses;
            public double sumDistance, sumHealth;
            public int distanceSamples;
            public long lastUse;
            public final java.util.Set<String> races = new java.util.HashSet<>();
            public final Map<Integer, Integer> modes = new HashMap<>();
            public double sumGapSeconds;
            public int gaps;

            public double avgDistance() { return distanceSamples == 0 ? -1 : sumDistance / distanceSamples; }
            public double avgHealth() { return combatUses == 0 ? 1 : sumHealth / combatUses; }
            public double avgGapSeconds() { return gaps == 0 ? 8 : sumGapSeconds / gaps; }
        }

        void recordSkill(String id, String race, int mode, boolean inCombat, double distance, double health) {
            SkillUse s = skills.computeIfAbsent(id, k -> new SkillUse());
            s.uses++;
            if (race != null) s.races.add(race);
            s.modes.merge(mode, 1, Integer::sum);
            if (!inCombat) return;
            long now = System.currentTimeMillis();
            if (s.lastUse > 0 && now - s.lastUse < 120_000) { s.sumGapSeconds += (now - s.lastUse) / 1000.0; s.gaps++; }
            s.lastUse = now;
            s.combatUses++;
            s.sumHealth += health;
            if (distance >= 0) { s.sumDistance += distance; s.distanceSamples++; }
        }

        // ----- what the Shadow reads -----
        public double preferredDistance() { return combatSamples == 0 ? 3 : sumCombatDistance / combatSamples; }
        public double rangedShare() { return hits == 0 ? 0 : rangedHits / (double) hits; }
        public double critShare() { return meleeHits == 0 ? 0.2 : critHits / (double) meleeHits; }
        public double strafeShare() { return combatSamples == 0 ? 0.2 : strafeSamples / (double) combatSamples; }
        public double retreatShare() { return combatSamples == 0 ? 0.1 : retreatSamples / (double) combatSamples; }
        public double retreatHealth() { return retreatSamples == 0 ? 0.25 : sumRetreatHealth / retreatSamples; }
        public double jumpShare() { return combatSamples == 0 ? 0.1 : jumpSamples / (double) combatSamples; }
        public double blockShare() { return blocks + timesHit == 0 ? 0.1 : blocks / (double) (blocks + timesHit); }
        public double healHealth() { return heals == 0 ? 0.3 : sumHealHealth / heals; }

        /** early + weight x late, so ratios lean toward the late fights. */
        public static CombatProfile blend(CombatProfile e, CombatProfile l, int w) {
            CombatProfile b = new CombatProfile();
            b.hits = e.hits + w * l.hits; b.meleeHits = e.meleeHits + w * l.meleeHits; b.rangedHits = e.rangedHits + w * l.rangedHits;
            b.critHits = e.critHits + w * l.critHits; b.sprintHits = e.sprintHits + w * l.sprintHits; b.timesHit = e.timesHit + w * l.timesHit;
            b.sumHitDistance = e.sumHitDistance + w * l.sumHitDistance;
            b.combatSamples = e.combatSamples + w * l.combatSamples; b.standSamples = e.standSamples + w * l.standSamples;
            b.strafeSamples = e.strafeSamples + w * l.strafeSamples; b.retreatSamples = e.retreatSamples + w * l.retreatSamples;
            b.advanceSamples = e.advanceSamples + w * l.advanceSamples; b.jumpSamples = e.jumpSamples + w * l.jumpSamples;
            b.sumCombatDistance = e.sumCombatDistance + w * l.sumCombatDistance; b.sumRetreatHealth = e.sumRetreatHealth + w * l.sumRetreatHealth;
            b.heals = e.heals + w * l.heals; b.sumHealHealth = e.sumHealHealth + w * l.sumHealHealth; b.blocks = e.blocks + w * l.blocks;
            for (CombatProfile src : java.util.List.of(e, l)) {
                int k = src == l ? w : 1;
                src.skills.forEach((id, s) -> {
                    SkillUse t = b.skills.computeIfAbsent(id, x -> new SkillUse());
                    t.uses += k * s.uses; t.combatUses += k * s.combatUses; t.distanceSamples += k * s.distanceSamples; t.gaps += k * s.gaps;
                    t.sumDistance += k * s.sumDistance; t.sumHealth += k * s.sumHealth; t.sumGapSeconds += k * s.sumGapSeconds;
                    t.races.addAll(s.races);
                    s.modes.forEach((mode, n) -> t.modes.merge(mode, k * n, Integer::sum));
                });
            }
            b.raceLine.addAll(e.raceLine);
            return b;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            int[] ints = {hits, meleeHits, rangedHits, critHits, sprintHits, timesHit, combatSamples, standSamples, strafeSamples, retreatSamples, advanceSamples, jumpSamples, heals};
            t.putIntArray("i", ints);
            t.putDouble("hd", sumHitDistance);
            t.putDouble("cd", sumCombatDistance);
            t.putDouble("rh", sumRetreatHealth);
            t.putDouble("hh", sumHealHealth);
            t.putInt("blk", blocks);
            CompoundTag sk = new CompoundTag();
            skills.forEach((id, s) -> {
                CompoundTag x = new CompoundTag();
                x.putIntArray("i", new int[]{s.uses, s.combatUses, s.distanceSamples, s.gaps});
                x.putDouble("d", s.sumDistance);
                x.putDouble("h", s.sumHealth);
                x.putDouble("g", s.sumGapSeconds);
                net.minecraft.nbt.ListTag rl = new net.minecraft.nbt.ListTag();
                s.races.forEach(r -> rl.add(net.minecraft.nbt.StringTag.valueOf(r)));
                x.put("races", rl);
                CompoundTag md = new CompoundTag();
                s.modes.forEach((k, v) -> md.putInt(String.valueOf(k), v));
                x.put("modes", md);
                sk.put(id, x);
            });
            t.put("skills", sk);
            net.minecraft.nbt.ListTag line = new net.minecraft.nbt.ListTag();
            raceLine.forEach(r -> line.add(net.minecraft.nbt.StringTag.valueOf(r)));
            t.put("raceLine", line);
            return t;
        }

        public static CombatProfile load(CompoundTag t) {
            CombatProfile f = new CombatProfile();
            int[] i = t.getIntArray("i");
            if (i.length >= 13) {
                f.hits = i[0]; f.meleeHits = i[1]; f.rangedHits = i[2]; f.critHits = i[3]; f.sprintHits = i[4]; f.timesHit = i[5];
                f.combatSamples = i[6]; f.standSamples = i[7]; f.strafeSamples = i[8]; f.retreatSamples = i[9]; f.advanceSamples = i[10]; f.jumpSamples = i[11]; f.heals = i[12];
            }
            f.sumHitDistance = t.getDouble("hd");
            f.sumCombatDistance = t.getDouble("cd");
            f.sumRetreatHealth = t.getDouble("rh");
            f.sumHealHealth = t.getDouble("hh");
            f.blocks = t.getInt("blk");
            CompoundTag sk = t.getCompound("skills");
            for (String id : sk.getAllKeys()) {
                CompoundTag x = sk.getCompound(id);
                SkillUse s = new SkillUse();
                int[] a = x.getIntArray("i");
                if (a.length >= 4) { s.uses = a[0]; s.combatUses = a[1]; s.distanceSamples = a[2]; s.gaps = a[3]; }
                s.sumDistance = x.getDouble("d");
                s.sumHealth = x.getDouble("h");
                s.sumGapSeconds = x.getDouble("g");
                net.minecraft.nbt.ListTag rl = x.getList("races", net.minecraft.nbt.Tag.TAG_STRING);
                for (int k = 0; k < rl.size(); k++) s.races.add(rl.getString(k));
                CompoundTag md = x.getCompound("modes");
                for (String k : md.getAllKeys()) try { s.modes.put(Integer.parseInt(k), md.getInt(k)); } catch (NumberFormatException ignored) {}
                f.skills.put(id, s);
            }
            net.minecraft.nbt.ListTag line = t.getList("raceLine", net.minecraft.nbt.Tag.TAG_STRING);
            for (int k = 0; k < line.size(); k++) f.raceLine.add(line.getString(k));
            return f;
        }
    }
}
