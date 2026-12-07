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
 * SS / SSS trials: a God Mode player at rank S fights their own Shadow, solo, in an arena.
 * Win = rank granted. Death, leaving the arena, logging out or running out of time = fail + cooldown.
 */
public final class TrialService {
    public static final String BOSS_TAG = "kingdom_guild.trial_boss";

    private record Active(UUID player, String rank, UUID boss, long endsAt, ResourceKey<Level> returnDim, Vec3 returnPos, UUID guild, boolean test) {}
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
        if (p.isCreative() || p.isSpectator()) return "Trials must be fought in survival.";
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

    /** The trial rank ("SS"/"SSS") the player is taking right now, or null. */
    public static String trialRankOf(UUID player) {
        for (Active a : ACTIVE.values()) if (a.player().equals(player)) return a.rank();
        return null;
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
        begin(p, nextTrial(m), false);
    }

    /** Admin test: skips every requirement and the fee; a win grants nothing and a loss sets no cooldown. Returns a problem or null. */
    public static String startTest(ServerPlayer p, String rank) {
        rank = rank.toUpperCase(Locale.ROOT);
        GuildConfig.Trial t = GuildConfig.trials.trials.get(rank);
        if (t == null || !t.ready()) return "The " + rank + " trial arena isn't set up (/guildadmin trial setup " + rank + " player|boss).";
        if (ACTIVE.containsKey(rank)) return "Someone is taking the " + rank + " trial right now.";
        if (inTrial(p.getUUID())) return p.getGameProfile().getName() + " is already in a trial.";
        begin(p, rank, true);
        return null;
    }

    private static void begin(ServerPlayer p, String rank, boolean test) {
        GuildConfig.Trial t = GuildConfig.trials.trials.get(rank);
        ServerLevel arena = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.dimension)));
        if (arena == null) { p.sendSystemMessage(red("The trial arena's dimension is missing.")); return; }
        if (!test && !GuildService.takeFee(p, t.fee)) { p.sendSystemMessage(red("The " + rank + " trial costs " + GuildService.feeText(t.fee) + ".")); return; }

        ResourceKey<Level> backDim = p.level().dimension();
        Vec3 backPos = p.position();
        p.teleportTo(arena, t.playerSpawn[0], t.playerSpawn[1], t.playerSpawn[2], p.getYRot(), p.getXRot());

        GuildData.Guild guild = GuildData.get(p.server).guild(GuildEvents.recentGuild(p));
        if (guild == null && !test) { p.sendSystemMessage(red("Take the trial at a guild receptionist.")); refund(p, t); return; }
        // the Shadow copies the challenger exactly as they are right now
        com.queenbee.kingdomguild.trial.ShadowEntity boss = com.queenbee.kingdomguild.trial.ShadowEntity.copy(arena, p,
                new Vec3(t.bossSpawn[0], t.bossSpawn[1], t.bossSpawn[2]), t.shadowPower);
        if (boss != null) {
            boss.addTag(BOSS_TAG);
            if (!arena.addFreshEntity(boss)) boss = null;
        }
        if (boss == null) {
            p.teleportTo(p.server.getLevel(backDim), backPos.x, backPos.y, backPos.z, p.getYRot(), p.getXRot());
            p.sendSystemMessage(red("Your Shadow couldn't be summoned." + (test ? "" : " Your fee was returned.")));
            if (!test) refund(p, t);
            return;
        }
        com.queenbee.kingdomguild.trial.TrialRules.begin(p.getUUID());
        ACTIVE.put(rank, new Active(p.getUUID(), rank, boss.getUUID(), System.currentTimeMillis() + t.timeLimitSeconds * 1000L, backDim, backPos,
                guild == null ? null : guild.id, test));
        title(p, Component.literal(rank + " Trial" + (test ? " (test)" : "")).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                Component.literal("Defeat your Shadow within " + (t.timeLimitSeconds / 60) + " minutes").withStyle(ChatFormatting.YELLOW));
        KingdomGuild.LOG.info("{} started the {} trial", p.getGameProfile().getName(), rank);
    }

    private static void refund(ServerPlayer p, GuildConfig.Trial t) {
        if (t.fee == null || t.fee.isFree() || p.isCreative()) return;
        ResourceLocation id = ResourceLocation.tryParse(t.fee.item);
        if (id == null) return;
        net.minecraft.world.item.ItemStack s = new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.get(id), t.fee.count);
        if (!p.getInventory().add(s)) p.drop(s, false);
    }

    /** Name of the player the guild's trial opponent is modelled on: its founder (older guilds: the guildmaster). */
    public static String founderName(GuildData.Guild g) {
        return g.founderName != null && !g.founderName.isBlank() ? g.founderName : g.masterName;
    }

    // ---------- end ----------

    private static void title(ServerPlayer p, Component title, Component sub) {
        p.connection.send(new ClientboundSetTitleTextPacket(title));
        p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
    }

    private static void finish(MinecraftServer server, Active a, boolean won, String why) {
        ACTIVE.remove(a.rank());
        com.queenbee.kingdomguild.trial.TrialRules.end(a.player());
        ServerPlayer p = server.getPlayerList().getPlayer(a.player());
        // remove the boss
        for (ServerLevel level : server.getAllLevels()) {
            Entity boss = level.getEntity(a.boss());
            if (boss != null && boss.isAlive()) boss.discard();
        }
        GuildData data = GuildData.get(server);
        GuildData.Member m = data.member(a.player());
        if (a.test()) {
            ServerPlayer tp = server.getPlayerList().getPlayer(a.player());
            KingdomGuild.LOG.info("Test {} trial for {} ended: {}", a.rank(), a.player(), won ? "won" : why);
            if (tp != null) {
                title(tp, Component.literal(won ? "Test trial won" : "Test trial lost").withStyle(won ? ChatFormatting.GOLD : ChatFormatting.RED, ChatFormatting.BOLD),
                        Component.literal(won ? "Nothing was granted (test)" : why + " (no cooldown, test)").withStyle(ChatFormatting.GRAY));
                if (tp.isAlive()) {
                    ServerLevel back = server.getLevel(a.returnDim());
                    if (back != null) tp.teleportTo(back, a.returnPos().x, a.returnPos().y, a.returnPos().z, tp.getYRot(), tp.getXRot());
                }
            }
            return;
        }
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
                Leadership.credit(g, a.player(), tr.guildExpReward);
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
            if (!a.test() && (p.isCreative() || p.isSpectator())) { finish(server, a, false, "you left survival mode"); continue; }
            long left = (a.endsAt() - now) / 1000;
            if (left == 60 || left == 30 || left == 10) p.sendSystemMessage(Component.literal(left + " seconds left!").withStyle(ChatFormatting.YELLOW));
        }
    }

    public static void onDeath(LivingEntity dead, MinecraftServer server) {
        for (Active a : List.copyOf(ACTIVE.values())) {
            if (dead.getUUID().equals(a.boss())) { finish(server, a, true, ""); return; }
            if (dead.getUUID().equals(a.player())) { com.queenbee.kingdomguild.trial.TrialKeep.mark(a.player()); finish(server, a, false, "you were defeated"); return; }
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

    /** Ends every running trial as a fail (tests: no cooldown). */
    public static int stopAll(MinecraftServer server) {
        int n = 0;
        for (Active a : List.copyOf(ACTIVE.values())) { finish(server, a, false, "stopped by an admin"); n++; }
        return n;
    }

    // ---------- setup ----------

    public static String setPoint(ServerPlayer p, String rank, boolean boss) {
        GuildConfig.Trial t = GuildConfig.trials.trials.computeIfAbsent(rank.toUpperCase(Locale.ROOT), k -> new GuildConfig.Trial());
        double[] pt = {p.getX(), p.getY(), p.getZ()};
        if (boss) t.bossSpawn = pt; else t.playerSpawn = pt;
        t.dimension = p.level().dimension().location().toString();
        GuildConfig.saveTrials();
        return (boss ? "Boss" : "Player") + " spawn for the " + rank.toUpperCase(Locale.ROOT) + " trial set here.";
    }

    private TrialService() {}
}
