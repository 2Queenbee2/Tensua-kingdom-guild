package com.queenbee.kingdomguild.trial;

import com.queenbee.kingdomguild.GuildConfig;
import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/** Reflection bridge to ManasCore skills / races and Tensura's energy storage, so none of them are hard dependencies. */
public final class ShadowSkills {
    private static Boolean present;

    public static boolean present() {
        if (present == null) {
            try { Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI"); present = true; }
            catch (Throwable t) { present = false; }
        }
        return present;
    }

    static Object storage(LivingEntity e) throws Exception {
        return Class.forName("io.github.manasmods.manascore.skill.api.SkillAPI").getMethod("getSkillsFrom", LivingEntity.class).invoke(null, e);
    }

    static String id(Object instance) {
        try { return String.valueOf(instance.getClass().getMethod("getSkillId").invoke(instance)); } catch (Throwable t) { return "?"; }
    }

    /** The race the entity is right now, e.g. "tensura:ogre", or null. */
    public static String currentRace(LivingEntity e) {
        try {
            Object races = Class.forName("io.github.manasmods.manascore.race.api.RaceAPI").getMethod("getRaceFrom", LivingEntity.class).invoke(null, e);
            Optional<?> inst = (Optional<?>) races.getClass().getMethod("getRace").invoke(races);
            if (inst.isEmpty()) return null;
            Object r = inst.get();
            return String.valueOf(r.getClass().getMethod("getRaceId").invoke(r));
        } catch (Throwable t) { return null; }
    }

    private static boolean blocked(String id) {
        String low = id.toLowerCase(Locale.ROOT);
        if (low.contains("resist") || low.contains("nullification")) return true;   // passives, never "used"
        return matches(id, GuildConfig.trials.shadowSkillBlocklist) || matches(id, GuildConfig.trials.trialBannedSkills);
    }

    public static boolean bannedInTrial(String id) { return matches(id, GuildConfig.trials.trialBannedSkills); }

    /** Simple wildcard match: "tensura:healer", "tensura:*", "*regeneration*". */
    static boolean matches(String id, List<String> patterns) {
        String low = id.toLowerCase(Locale.ROOT);
        for (String pattern : patterns) {
            String regex = java.util.regex.Pattern.quote(pattern.toLowerCase(Locale.ROOT)).replace("*", "\\E.*\\Q");
            if (low.matches(regex)) return true;
        }
        return false;
    }

    /**
     * Picks the Shadow's 3 skills from what the player has RIGHT NOW. A skill counts only if the player still has it,
     * can use it as they are now (so skills from a race they prestiged out of are out), and, for the "combat" picks,
     * was used in fights during their current race line. Short of 3, the rest are filled at random from their other
     * usable skills (never passives/resistances).
     */
    public static List<Object> pick(LivingEntity player, CombatRecorder.CombatProfile profile, int count, Random rng) {
        List<Object> out = new ArrayList<>();
        if (!present()) return out;
        try {
            Collection<?> learned = (Collection<?>) storage(player).getClass().getMethod("getLearnedSkills").invoke(storage(player));
            List<Object> combat = new ArrayList<>(), usedThisLine = new ArrayList<>(), other = new ArrayList<>();
            for (Object inst : learned) {
                String id = id(inst);
                if (blocked(id) || isHealing(id)) continue;   // healing skills are copied separately, not one of the 3
                if (matches(id, GuildConfig.trials.shadowNonCombatSkills) || !pressable(inst) || !attacks(inst)) continue;   // attack skills only
                try { if ((boolean) inst.getClass().getMethod("isTemporarySkill").invoke(inst)) continue; } catch (Throwable ignored) {}
                int modes = 1;
                try { modes = (int) inst.getClass().getMethod("getModes").invoke(inst); } catch (Throwable ignored) {}
                if (modes <= 0) continue;
                boolean usable = false;
                try { usable = (boolean) inst.getClass().getMethod("canActivateSkill", LivingEntity.class, int.class).invoke(inst, player, profile.modeFor(id)); }
                catch (Throwable ignored) {}
                if (!usable) continue;
                CombatRecorder.CombatProfile.SkillUse use = profile.skills.get(id);
                boolean thisLine = use != null && profile.inRaceLine(use);
                if (thisLine && use.combatUses > 0) combat.add(inst);
                else if (thisLine && use.uses > 0) usedThisLine.add(inst);
                else other.add(inst);
            }
            Collections.shuffle(combat, rng);
            Collections.shuffle(usedThisLine, rng);
            Collections.shuffle(other, rng);
            for (List<Object> pool : List.of(combat, usedThisLine, other))
                for (Object o : pool) if (out.size() < count) out.add(o);
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't read skills for the Shadow: {}", t.toString());
        }
        return out;
    }

    /** True if the skill does something when pressed/held/released (an attack or active ability), not only a toggle or passive. */
    static boolean pressable(Object inst) {
        try {
            Object skill = inst.getClass().getMethod("getSkill").invoke(inst);
            for (Class<?> c = skill.getClass(); c != null; c = c.getSuperclass()) {
                String n = c.getName();
                if (n.startsWith("io.github.manasmods.manascore") || n.equals("java.lang.Object")) break;
                String simple = c.getSimpleName();
                if (simple.equals("Skill") || simple.equals("TensuraSkill") || simple.equals("Magic") || simple.equals("TensuraMagic")) break;
                for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                    String mn = m.getName();
                    if (mn.equals("onPressed") || mn.equals("onHeld") || mn.equals("onRelease")) return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static final byte[][] ATTACK_MARKERS = {
            utf8("hurt"), utf8("createSource"), utf8("addFreshEntity"), utf8("explode"),
            "Projectile".getBytes(), "tensura/entity/magic/".getBytes(), "DamageHelper".getBytes()};

    private static byte[] utf8(String s) {
        byte[] b = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] out = new byte[b.length + 3];
        out[0] = 1; out[1] = (byte) (b.length >> 8); out[2] = (byte) b.length;
        System.arraycopy(b, 0, out, 3, b.length);
        return out;
    }

    private static boolean contains(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
            return true;
        }
        return false;
    }

    private static final java.util.Map<Class<?>, Boolean> ATTACK_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /** True if the skill's code deals damage (hurts, makes damage sources, fires magic/projectile entities, explodes). */
    static boolean attacks(Object inst) {
        try {
            Object skill = inst.getClass().getMethod("getSkill").invoke(inst);
            return ATTACK_CACHE.computeIfAbsent(skill.getClass(), cls -> {
                for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
                    String n = c.getName();
                    if (n.startsWith("io.github.manasmods.manascore") || n.equals("java.lang.Object")) break;
                    String simple = c.getSimpleName();
                    if (simple.equals("Skill") || simple.equals("TensuraSkill") || simple.equals("Magic") || simple.equals("TensuraMagic")) break;
                    java.util.List<Class<?>> parts = new java.util.ArrayList<>(java.util.List.of(c));
                    parts.addAll(java.util.List.of(c.getDeclaredClasses()));
                    for (Class<?> part : parts) {
                        try (java.io.InputStream in = part.getClassLoader().getResourceAsStream(part.getName().replace('.', '/') + ".class")) {
                            if (in == null) continue;
                            byte[] bytes = in.readAllBytes();
                            for (byte[] m : ATTACK_MARKERS) if (contains(bytes, m)) return true;
                        } catch (Throwable ignored) {}
                    }
                }
                return false;
            });
        } catch (Throwable t) { return false; }
    }

    static boolean isHealing(String id) { return matches(id, GuildConfig.trials.shadowBaseHealingSkills); }

    /** The healing skills (regeneration etc.) the player has right now and can use as they are now. */
    public static List<Object> healing(LivingEntity player) {
        List<Object> out = new ArrayList<>();
        if (!present()) return out;
        try {
            Collection<?> learned = (Collection<?>) storage(player).getClass().getMethod("getLearnedSkills").invoke(storage(player));
            for (Object inst : learned) {
                String id = id(inst);
                if (!isHealing(id) || matches(id, GuildConfig.trials.shadowSkillBlocklist)) continue;
                try { if ((boolean) inst.getClass().getMethod("isTemporarySkill").invoke(inst)) continue; } catch (Throwable ignored) {}
                boolean usable = false;
                try { usable = (boolean) inst.getClass().getMethod("canBeToggled", LivingEntity.class).invoke(inst, player); } catch (Throwable ignored) {}
                if (!usable) try { usable = (boolean) inst.getClass().getMethod("canActivateSkill", LivingEntity.class, int.class).invoke(inst, player, 0); } catch (Throwable ignored) {}
                if (usable) out.add(inst);
            }
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't read healing skills for the Shadow: {}", t.toString());
        }
        return out;
    }

    /** Switches on a toggle skill (like Self-Regeneration) the Shadow has learned. */
    public static void toggleOn(LivingEntity e, String id) {
        try {
            Object inst = instanceOn(e, id);
            if (inst == null) return;
            if (!(boolean) inst.getClass().getMethod("canBeToggled", LivingEntity.class).invoke(inst, e)) return;
            if (!(boolean) inst.getClass().getMethod("isToggled").invoke(inst)) {
                inst.getClass().getMethod("setToggled", boolean.class).invoke(inst, true);
                inst.getClass().getMethod("onToggleOn", LivingEntity.class).invoke(inst, e);
            }
            Object st = storage(e);
            Class<?> instClass = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkillInstance");
            try { st.getClass().getMethod("updateSkill", instClass, boolean.class).invoke(st, inst, true); } catch (Throwable ignored) {}
        } catch (Throwable t) {
            KingdomGuild.LOG.debug("Couldn't switch on {} for the Shadow: {}", id, t.toString());
        }
    }

    /** Gives the Shadow its own copy of each picked skill. Returns the ids it really learned. */
    public static List<String> teach(LivingEntity shadow, List<Object> picked) {
        List<String> ids = new ArrayList<>();
        if (picked.isEmpty()) return ids;
        try {
            Object st = storage(shadow);
            Class<?> instClass = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkillInstance");
            Method learn = st.getClass().getMethod("learnSkill", instClass);
            for (Object inst : picked) {
                Object copy = inst.getClass().getMethod("copy").invoke(inst);
                try { copy.getClass().getMethod("setCoolDowns", int.class).invoke(copy, 0); } catch (Throwable ignored) {}
                // healing skills stay at base (unmastered) on the Shadow, so the challenger always has an edge
                if (matches(id(inst), GuildConfig.trials.shadowBaseHealingSkills)) {
                    try { copy.getClass().getMethod("setMastery", double.class).invoke(copy, 0.0); }
                    catch (Throwable t) { KingdomGuild.LOG.warn("Couldn't reset mastery of {} on the Shadow: {}", id(inst), t.toString()); }
                }
                try { learn.invoke(st, copy); ids.add(id(inst)); }
                catch (Throwable t) { KingdomGuild.LOG.warn("Shadow couldn't learn {}: {}", id(inst), t.toString()); }
            }
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't give the Shadow its skills: {}", t.toString());
        }
        return ids;
    }

    private static Object instanceOn(LivingEntity e, String id) throws Exception {
        Object st = storage(e);
        Object rl = net.minecraft.resources.ResourceLocation.parse(id);
        Optional<?> o = (Optional<?>) st.getClass().getMethod("getSkill", net.minecraft.resources.ResourceLocation.class).invoke(st, rl);
        return o.orElse(null);
    }

    public static boolean ready(LivingEntity e, String id, int mode) {
        try {
            Object inst = instanceOn(e, id);
            if (inst == null) return false;
            if ((boolean) inst.getClass().getMethod("onCoolDown", int.class).invoke(inst, mode)) return false;
            return (boolean) inst.getClass().getMethod("canActivateSkill", LivingEntity.class, int.class).invoke(inst, e, mode);
        } catch (Throwable t) { return false; }
    }

    /** Presses the skill the same way a player's key press does on the server (ManasCore's startHoldSkill). */
    public static boolean press(LivingEntity e, String id, int mode) {
        try {
            Object st = storage(e);
            return (boolean) st.getClass().getMethod("startHoldSkill", net.minecraft.resources.ResourceLocation.class, int.class, int.class)
                    .invoke(st, net.minecraft.resources.ResourceLocation.parse(id), 0, mode);
        } catch (Throwable t) {
            KingdomGuild.LOG.debug("Shadow failed to use {}: {}", id, t.toString());
            return false;
        }
    }

    /** Lets go of a held skill (ManasCore's release handling). */
    public static void release(LivingEntity e, String id, int mode) {
        try {
            Object inst = instanceOn(e, id);
            if (inst == null) return;
            Object st = storage(e);
            Class<?> instClass = Class.forName("io.github.manasmods.manascore.skill.api.ManasSkillInstance");
            st.getClass().getMethod("handleSkillRelease", instClass, int.class, int.class, boolean.class).invoke(st, inst, 0, mode, false);
        } catch (Throwable ignored) {}
    }

    public static int maxHeld(LivingEntity e, String id) {
        try {
            Object inst = instanceOn(e, id);
            return inst == null ? 0 : (int) inst.getClass().getMethod("getMaxHeldTime", LivingEntity.class).invoke(inst, e);
        } catch (Throwable t) { return 0; }
    }

    /**
     * Copies a ManasCore storage (Tensura's EP/magicule pool, the current race) from the player to the Shadow by NBT,
     * so its skills have energy to spend and it has the race the player is right now.
     */
    public static void copyStorage(String storageClass, LivingEntity from, LivingEntity to) {
        try {
            Class<?> sc = Class.forName(storageClass);
            Object key;
            try { key = sc.getMethod("getKey").invoke(null); }
            catch (NoSuchMethodException e) { Field f = sc.getDeclaredField("key"); f.setAccessible(true); key = f.get(null); }
            Class<?> mgr = Class.forName("io.github.manasmods.manascore.storage.impl.StorageManager");
            Class<?> holder = Class.forName("io.github.manasmods.manascore.storage.api.StorageHolder");
            Class<?> keyClass = Class.forName("io.github.manasmods.manascore.storage.api.StorageKey");
            Method get = mgr.getMethod("getStorage", holder, keyClass);
            Object a = get.invoke(null, from, key), b = get.invoke(null, to, key);
            if (a == null || b == null) return;
            CompoundTag tag = new CompoundTag();
            a.getClass().getMethod("save", CompoundTag.class).invoke(a, tag);
            b.getClass().getMethod("load", CompoundTag.class).invoke(b, tag);
            try { b.getClass().getMethod("markDirty").invoke(b); } catch (Throwable ignored) {}
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't copy {} to the Shadow: {}", storageClass, t.toString());
        }
    }

    private ShadowSkills() {}
}
