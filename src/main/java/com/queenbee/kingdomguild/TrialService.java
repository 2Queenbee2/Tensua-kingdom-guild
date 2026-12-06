package com.queenbee.kingdomguild;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * SS / SSS trials: a God Mode player at rank S fights a CustomNPCs clone, solo, in an arena.
 * Win = rank granted. Death, leaving the arena, logging out or running out of time = fail + cooldown.
 */
public final class TrialService {
    public static final String BOSS_TAG = "kingdom_guild.trial_boss";

    private record Active(UUID player, String rank, UUID boss, long endsAt, ResourceKey<Level> returnDim, Vec3 returnPos, UUID guild) {}
    private static final Map<String, Active> ACTIVE = new HashMap<>();   // rank -> current challenger

    private static Component red(String s) { return Component.literal(s).withStyle(ChatFormatting.RED); }

    // ---------- eligibility ----------

    /** Next trial this player could take ("SS" or "SSS"), or null. */
    public static String nextTrial(GuildData.Member m) {
        if (m == null || !GuildService.skillLockPresent()) return null;
        String cur = m.trialRank == null ? "" : m.trialRank;
        if (cur.isEmpty()) return "SS";
        if (cur.equalsIgnoreCase("SS")) return "SSS";
        return null;
    }

    /** Why the player can't take their next trial right now, or null if they can. */
    public static String problem(ServerPlayer p) {
        if (!GuildService.skillLockPresent()) return "Trials need OWASkillLock.";
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) return "You need a guild license.";
        String rank = nextTrial(m);
        if (rank == null) return "You have already passed every trial.";
        GuildConfig.Trial t = GuildConfig.trials.trials.get(rank);
        if (t == null || !t.ready()) return "The " + rank + " trial hasn't been set up yet.";
        if (GuildConfig.general.trialRanksRequireGodMode && !GuildService.isGod(p)) return "Only those in God Mode may take the " + rank + " trial.";
        if (rank.equals("SS")) {
            List<GuildConfig.RankDef> all = GuildConfig.ranks.ranks;
            GuildConfig.RankDef r = GuildService.rank(m);
            if (r.trial || !r.id.equalsIgnoreCase(topExpRank())) return "You must be rank " + topExpRank() + " first.";
        }
        if (m.exp < t.requiredExp) return "You need " + t.requiredExp + " EXP for the " + rank + " trial (you have " + m.exp + ").";
        long until = m.trialCooldowns.getOrDefault(rank, 0L);
        if (until > System.currentTimeMillis()) {
            long h = (long) Math.ceil((until - System.currentTimeMillis()) / 3_600_000.0);
            return "You can retry the " + rank + " trial in " + h + " hour(s).";
        }
        if (ACTIVE.containsKey(rank)) return "Someone is taking the " + rank + " trial right now. Try again soon.";
        return null;
    }

    private static String topExpRank() {
        String top = "S";
        for (GuildConfig.RankDef r : GuildConfig.ranks.ranks) if (!r.trial) top = r.id;
        return top;
    }

    /** The trial screen's checklist: each condition with whether it's met. */
    public static List<com.queenbee.kingdomguild.network.OpenTrialPayload.Req> requirements(ServerPlayer p, String rank) {
        List<com.queenbee.kingdomguild.network.OpenTrialPayload.Req> l = new java.util.ArrayList<>();
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        GuildConfig.Trial t = GuildConfig.trials.trials.get(rank);
        int exp = m == null ? 0 : m.exp;
        int need = t == null ? 0 : t.requiredExp;
        if (GuildConfig.general.trialRanksRequireGodMode) l.add(new com.queenbee.kingdomguild.network.OpenTrialPayload.Req("God Mode", GuildService.isGod(p)));
        if (rank.equals("SS")) {
            GuildConfig.RankDef r = m == null ? null : GuildService.rank(m);
            l.add(new com.queenbee.kingdomguild.network.OpenTrialPayload.Req("Guild rank " + topExpRank(), r != null && !r.trial && r.id.equalsIgnoreCase(topExpRank())));
        } else {
            l.add(new com.queenbee.kingdomguild.network.OpenTrialPayload.Req("Passed the SS trial", m != null && "SS".equalsIgnoreCase(m.trialRank)));
        }
        l.add(new com.queenbee.kingdomguild.network.OpenTrialPayload.Req(String.format(Locale.ROOT, "Your EXP %,d / %,d", Math.min(exp, need), need), exp >= need));
        long until = m == null ? 0 : m.trialCooldowns.getOrDefault(rank, 0L);
        long now = System.currentTimeMillis();
        l.add(new com.queenbee.kingdomguild.network.OpenTrialPayload.Req(until > now
                ? "Cooldown: " + (long) Math.ceil((until - now) / 3_600_000.0) + " hour(s) left" : "No cooldown", until <= now));
        l.add(new com.queenbee.kingdomguild.network.OpenTrialPayload.Req(t != null && t.ready() ? "Arena ready" : "Arena not set up yet", t != null && t.ready()));
        if (ACTIVE.containsKey(rank)) l.add(new com.queenbee.kingdomguild.network.OpenTrialPayload.Req("Arena is busy", false));
        return l;
    }

    /** Opens the trial screen for the player's next trial (sent from the receptionist). */
    public static void openScreen(ServerPlayer p, String npcName) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        String rank = nextTrial(m);
        if (rank == null) { p.sendSystemMessage(Component.literal("You have already passed every trial.").withStyle(ChatFormatting.GOLD)); return; }
        GuildConfig.Trial t = GuildConfig.trials.trials.get(rank);
        String fee = t == null ? "Free" : GuildService.feeText(t.fee);
        GuildData.Guild here = GuildData.get(p.server).guild(GuildEvents.recentGuild(p));
        String msg = t == null ? "" : t.npcMessage
                .replace("{founder}", here == null ? "the guild's founder" : founderName(here))
                .replace("{guild}", here == null ? "this guild" : here.name)
                .replace("{fee}", fee)
                .replace("{time}", String.valueOf(Math.max(1, t.timeLimitSeconds / 60)))
                .replace("{exp}", String.valueOf(t.requiredExp));
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new com.queenbee.kingdomguild.network.OpenTrialPayload(
                rank, npcName, msg, requirements(p, rank), fee,
                t == null ? 0 : t.cooldownHours, t == null ? 0 : t.timeLimitSeconds / 60, problem(p) == null));
    }

    public static boolean inTrial(UUID player) {
        for (Active a : ACTIVE.values()) if (a.player().equals(player)) return true;
        return false;
    }

    // ---------- start ----------

    public static void start(ServerPlayer p) {
        String why = problem(p);
        if (why != null) { p.sendSystemMessage(red(why)); return; }
        GuildData.Member m = GuildData.get(p.server).member(p.getUUID());
        String rank = nextTrial(m);
        GuildConfig.Trial t = GuildConfig.trials.trials.get(rank);
        ServerLevel arena = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.dimension)));
        if (arena == null) { p.sendSystemMessage(red("The trial arena's dimension is missing.")); return; }
        if (!GuildService.takeFee(p, t.fee)) { p.sendSystemMessage(red("The " + rank + " trial costs " + GuildService.feeText(t.fee) + ".")); return; }

        ResourceKey<Level> backDim = p.level().dimension();
        Vec3 backPos = p.position();
        p.teleportTo(arena, t.playerSpawn[0], t.playerSpawn[1], t.playerSpawn[2], p.getYRot(), p.getXRot());

        GuildData.Guild guild = GuildData.get(p.server).guild(GuildEvents.recentGuild(p));
        if (guild == null) { p.sendSystemMessage(red("Take the trial at a guild receptionist.")); refund(p, t); return; }
        Entity boss = spawnBoss(arena, t);
        if (boss != null) dressAsFounder(boss, guild);
        if (boss == null) {
            p.teleportTo(p.server.getLevel(backDim), backPos.x, backPos.y, backPos.z, p.getYRot(), p.getXRot());
            p.sendSystemMessage(red("The trial opponent couldn't be summoned (check the clone name and tab). Your fee was returned."));
            refund(p, t);
            return;
        }
        ACTIVE.put(rank, new Active(p.getUUID(), rank, boss.getUUID(), System.currentTimeMillis() + t.timeLimitSeconds * 1000L, backDim, backPos,
                guild.id));
        title(p, Component.literal(rank + " Trial").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                Component.literal("Defeat " + founderName(guild) + ", Guildmaster of " + guild.name + ", within " + (t.timeLimitSeconds / 60) + " minutes").withStyle(ChatFormatting.YELLOW));
        KingdomGuild.LOG.info("{} started the {} trial", p.getGameProfile().getName(), rank);
    }

    private static void refund(ServerPlayer p, GuildConfig.Trial t) {
        if (t.fee == null || t.fee.isFree() || p.isCreative()) return;
        ResourceLocation id = ResourceLocation.tryParse(t.fee.item);
        if (id == null) return;
        net.minecraft.world.item.ItemStack s = new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.get(id), t.fee.count);
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    /** Spawns a fresh copy of the CNPC clone with CustomNPCs' own command, then finds and tags it. */
    private static Entity spawnBoss(ServerLevel level, GuildConfig.Trial t) {
        BlockPos pos = BlockPos.containing(t.bossSpawn[0], t.bossSpawn[1], t.bossSpawn[2]);
        AABB around = new AABB(pos).inflate(3);
        java.util.Set<UUID> before = new java.util.HashSet<>();
        for (Entity e : level.getEntities((Entity) null, around, e -> e instanceof LivingEntity)) before.add(e.getUUID());
        String name = t.cloneName.contains(" ") ? "\"" + t.cloneName.replace("\"", "") + "\"" : t.cloneName;
        String cmd = "noppes clone spawn " + name + " " + t.cloneTab + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
        level.getServer().getCommands().performPrefixedCommand(
                level.getServer().createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(pos)).withPermission(4).withSuppressedOutput(), cmd);
        for (Entity e : level.getEntities((Entity) null, around, e -> e instanceof LivingEntity && !(e instanceof ServerPlayer))) {
            if (!before.contains(e.getUUID())) {
                e.addTag(BOSS_TAG);
                return e;
            }
        }
        return null;
    }

    /** Name of the player the guild's trial opponent is modelled on: its founder (older guilds: the guildmaster). */
    public static String founderName(GuildData.Guild g) {
        return g.founderName != null && !g.founderName.isBlank() ? g.founderName : g.masterName;
    }

    /** Gives the spawned CNPC the founder's skin and name through CustomNPCs' API (by reflection, so CNPC stays optional). */
    private static void dressAsFounder(Entity boss, GuildData.Guild g) {
        String name = founderName(g);
        if (name == null || name.isBlank()) return;
        try {
            Class<?> apiClass = Class.forName("noppes.npcs.api.NpcAPI");
            Object api = apiClass.getMethod("Instance").invoke(null);
            Object npc = apiClass.getMethod("getIEntity", Entity.class).invoke(api, boss);
            Object display = npc.getClass().getMethod("getDisplay").invoke(npc);
            display.getClass().getMethod("setName", String.class).invoke(display, name);
            display.getClass().getMethod("setTitle", String.class).invoke(display, "Guildmaster of " + g.name);
            display.getClass().getMethod("setSkinPlayer", String.class).invoke(display, name);
            try { npc.getClass().getMethod("updateClient").invoke(npc); } catch (NoSuchMethodException ignored) {}
        } catch (Throwable e) {
            KingdomGuild.LOG.warn("Couldn't give the trial opponent {}'s look: {}", name, e.toString());
            boss.setCustomName(Component.literal(name));
        }
    }

    // ---------- end ----------

    private static void title(ServerPlayer p, Component title, Component sub) {
        p.connection.send(new ClientboundSetTitleTextPacket(title));
        p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
    }

    private static void finish(MinecraftServer server, Active a, boolean won, String why) {
        ACTIVE.remove(a.rank());
        ServerPlayer p = server.getPlayerList().getPlayer(a.player());
        // remove the boss
        for (ServerLevel level : server.getAllLevels()) {
            Entity boss = level.getEntity(a.boss());
            if (boss != null && boss.isAlive()) boss.discard();
        }
        GuildData data = GuildData.get(server);
        GuildData.Member m = data.member(a.player());
        if (won) {
            m.trialRank = a.rank();
            data.setDirty();
            String name = p != null ? p.getGameProfile().getName() : "Someone";
            // the guild the trial was taken at earns guild EXP
            GuildConfig.Trial tr = GuildConfig.trials.trials.get(a.rank());
            GuildData.Guild g = data.guild(a.guild());
            String guildPart = "";
            if (g != null && tr != null && tr.guildExpReward > 0) {
                GuildService.addGuildExp(server, g, tr.guildExpReward);
                guildPart = " " + g.name + " gains " + tr.guildExpReward + " guild EXP!";
            }
            server.getPlayerList().broadcastSystemMessage(Component.literal(name + " passed the " + a.rank() + " trial and is now an " + a.rank() + "-rank adventurer!" + guildPart)
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
            KingdomGuild.LOG.info("{} passed the {} trial", name, a.rank());
        } else {
            GuildConfig.Trial t = GuildConfig.trials.trials.get(a.rank());
            int hours = t == null ? 72 : t.cooldownHours;
            m.trialCooldowns.put(a.rank(), System.currentTimeMillis() + hours * 3_600_000L);
            data.setDirty();
            KingdomGuild.LOG.info("{} failed the {} trial: {}", a.player(), a.rank(), why);
        }
        if (p != null) {
            if (won) {
                title(p, Component.literal("Trial passed!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                        Component.literal("You are now rank " + a.rank()).withStyle(ChatFormatting.YELLOW));
                GuildService.updateCards(p);
                GuildService.refreshName(p);
            } else {
                GuildConfig.Trial t = GuildConfig.trials.trials.get(a.rank());
                title(p, Component.literal("Trial failed").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), Component.literal(why).withStyle(ChatFormatting.GRAY));
                p.sendSystemMessage(red("Trial failed: " + why + ". You can retry in " + (t == null ? 72 : t.cooldownHours) + " hours."));
            }
            if (p.isAlive()) {
                ServerLevel back = server.getLevel(a.returnDim());
                if (back != null) p.teleportTo(back, a.returnPos().x, a.returnPos().y, a.returnPos().z, p.getYRot(), p.getXRot());
            }
        }
    }

    /** Called every second. */
    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Active a : List.copyOf(ACTIVE.values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(a.player());
            if (p == null) { finish(server, a, false, "you left the server"); continue; }
            GuildConfig.Trial t = GuildConfig.trials.trials.get(a.rank());
            if (now > a.endsAt()) { finish(server, a, false, "time ran out"); continue; }
            if (t != null && t.bossSpawn != null) {
                boolean wrongDim = !p.level().dimension().location().toString().equals(t.dimension);
                double dist = p.position().distanceTo(new Vec3(t.bossSpawn[0], t.bossSpawn[1], t.bossSpawn[2]));
                if (wrongDim || dist > t.arenaRadius) { finish(server, a, false, "you left the arena"); continue; }
            }
            long left = (a.endsAt() - now) / 1000;
            if (left == 60 || left == 30 || left == 10) p.sendSystemMessage(Component.literal(left + " seconds left!").withStyle(ChatFormatting.YELLOW));
        }
    }

    public static void onDeath(LivingEntity dead, MinecraftServer server) {
        for (Active a : List.copyOf(ACTIVE.values())) {
            if (dead.getUUID().equals(a.boss())) { finish(server, a, true, ""); return; }
            if (dead.getUUID().equals(a.player())) { finish(server, a, false, "you were defeated"); return; }
        }
    }

    /** Solo: only the challenger may hurt the trial boss. */
    public static boolean blockDamage(LivingEntity target, Entity attacker) {
        if (!target.getTags().contains(BOSS_TAG)) return false;
        for (Active a : ACTIVE.values()) {
            if (target.getUUID().equals(a.boss())) return attacker == null || !attacker.getUUID().equals(a.player());
        }
        return false;
    }

    /** A leftover trial boss (e.g. after a restart) with no challenger is removed. */
    public static boolean isOrphanBoss(Entity e) {
        if (!e.getTags().contains(BOSS_TAG)) return false;
        for (Active a : ACTIVE.values()) if (e.getUUID().equals(a.boss())) return false;
        return true;
    }

    public static void clear() { ACTIVE.clear(); }

    // ---------- setup ----------

    public static String setPoint(ServerPlayer p, String rank, boolean boss) {
        GuildConfig.Trial t = GuildConfig.trials.trials.computeIfAbsent(rank.toUpperCase(Locale.ROOT), k -> new GuildConfig.Trial());
        double[] pt = {p.getX(), p.getY(), p.getZ()};
        if (boss) t.bossSpawn = pt; else t.playerSpawn = pt;
        t.dimension = p.level().dimension().location().toString();
        GuildConfig.saveTrials();
        return (boss ? "Boss" : "Player") + " spawn for the " + rank.toUpperCase(Locale.ROOT) + " trial set here.";
    }

    public static String setClone(String rank, int tab, String name) {
        GuildConfig.Trial t = GuildConfig.trials.trials.computeIfAbsent(rank.toUpperCase(Locale.ROOT), k -> new GuildConfig.Trial());
        t.cloneTab = tab;
        t.cloneName = name;
        GuildConfig.saveTrials();
        return "The " + rank.toUpperCase(Locale.ROOT) + " trial opponent is clone \"" + name + "\" (tab " + tab + ").";
    }

    private TrialService() {}
}
