package com.queenbee.kingdomguild;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

public final class GuildCommands {

    private static final SuggestionProvider<CommandSourceStack> ALL_GUILDS = (c, b) ->
            SharedSuggestionProvider.suggest(GuildData.get(c.getSource().getServer()).guilds.values().stream().map(g -> g.name), b);
    private static final SuggestionProvider<CommandSourceStack> MY_GUILDS = (c, b) -> {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) return b.buildFuture();
        return SharedSuggestionProvider.suggest(GuildData.get(p.server).guildsOf(p.getUUID()).stream().map(g -> g.name), b);
    };

    private static Predicate<CommandSourceStack> perm(PermissionNode<Boolean> node) {
        return s -> s.getPlayer() == null ? s.hasPermission(2) : GuildPermissions.has(s.getPlayer(), node);
    }

    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();

        d.register(Commands.literal("guild")
                .executes(GuildCommands::info)
                .then(Commands.literal("card").executes(c -> { GuildService.openCard(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("quota").executes(c -> {
                    ServerPlayer qp = c.getSource().getPlayerOrException();
                    String st = Quota.status(qp.server, qp.getUUID());
                    c.getSource().sendSuccess(() -> Component.literal(st.isEmpty() ? "You have no bounty quota." : st), false);
                    return 1;
                }))
                .then(Commands.literal("guide").executes(c -> { Guidebooks.give(c.getSource().getPlayerOrException(), Guidebooks.HANDBOOK); return 1; }))
                .then(Commands.literal("list").executes(GuildCommands::list))
                .then(Commands.literal("info").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(GuildCommands::guildInfo)))
                .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> {
                    GuildService.create(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name"));
                    return 1;
                })))
                .then(Commands.literal("main").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(MY_GUILDS).executes(GuildCommands::setMain)))
                .then(Commands.literal("leave").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(MY_GUILDS).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    GuildData.Guild g = find(c, "guild");
                    if (g != null) GuildService.leave(p, g);
                    return 1;
                })))
                .then(Commands.literal("rename").then(Commands.argument("name", StringArgumentType.greedyString()).executes(GuildCommands::rename)))
                .then(Commands.literal("transfer").then(Commands.argument("player", EntityArgument.player()).executes(GuildCommands::transfer)))
                .then(Commands.literal("kick").then(Commands.argument("player", EntityArgument.player()).executes(GuildCommands::kick)))
                .then(Commands.literal("vice").executes(GuildCommands::showVice)
                        .then(Commands.argument("member", StringArgumentType.word()).suggests(GuildCommands::memberNames).executes(GuildCommands::setVice)))
                .then(Commands.literal("disband").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(MY_GUILDS).executes(GuildCommands::disband)))
                .then(Commands.literal("sponsor").then(Commands.argument("player", EntityArgument.player()).executes(GuildCommands::sponsor)))
                .then(Commands.literal("add").requires(perm(GuildPermissions.ADD))
                        .then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(GuildCommands::addNpc)))
                .then(Commands.literal("unlink").requires(perm(GuildPermissions.ADD)).executes(GuildCommands::unlinkNpc)));

        d.register(Commands.literal("sponsor").requires(perm(GuildPermissions.SPONSOR))
                .then(Commands.argument("player", EntityArgument.player()).executes(GuildCommands::sponsor)));

        LiteralArgumentBuilder<CommandSourceStack> admin = Commands.literal("guildadmin").requires(perm(GuildPermissions.ADMIN));
        admin.then(Commands.literal("guide").executes(c -> { Guidebooks.give(c.getSource().getPlayerOrException(), Guidebooks.STAFF); return 1; })
                .then(Commands.argument("player", EntityArgument.player()).executes(c -> { Guidebooks.give(EntityArgument.getPlayer(c, "player"), Guidebooks.HANDBOOK); return 1; })));
        admin.then(Commands.literal("kingdomrepair").executes(c -> {
            int n = KingdomRepair.run(c.getSource().getServer());
            c.getSource().sendSuccess(() -> Component.literal(n < 0 ? "Tensura Kingdoms isn't loaded or couldn't be read (see log)." : "Kingdom repair: removed " + n + " broken entries."), true);
            return Math.max(n, 0);
        }));
        admin.then(Commands.literal("autobounties")
                .then(Commands.literal("on").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> autoBounties(c, "on"))))
                .then(Commands.literal("off").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> autoBounties(c, "off"))))
                .then(Commands.literal("post").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> autoBounties(c, "post"))))
                .then(Commands.literal("status").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> autoBounties(c, "status")))));
        admin.then(Commands.literal("reload").executes(c -> {
            GuildConfig.load();
            c.getSource().sendSuccess(() -> Component.literal("Kingdom Guild config reloaded."), true);
            return 1;
        }));
        admin.then(Commands.literal("exp")
                .then(Commands.literal("add").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("amount", IntegerArgumentType.integer()).executes(c -> exp(c, false)))))
                .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("amount", IntegerArgumentType.integer(0)).executes(c -> exp(c, true))))));
        admin.then(Commands.literal("guildexp")
                .then(Commands.literal("add").then(Commands.argument("amount", IntegerArgumentType.integer())
                        .then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> guildExp(c, false)))))
                .then(Commands.literal("set").then(Commands.argument("amount", IntegerArgumentType.integer(0))
                        .then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> guildExp(c, true))))));
        admin.then(Commands.literal("trial")
                .then(Commands.literal("grant").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("rank", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(trialIds(), b))
                                .executes(GuildCommands::trial))))
                .then(Commands.literal("setup").then(Commands.argument("trial", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("SS", "SSS"), b))
                        .then(Commands.literal("player").executes(c -> {
                            String msg = TrialService.setPoint(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "trial"), false);
                            c.getSource().sendSuccess(() -> Component.literal(msg), true);
                            return 1;
                        }))
                        .then(Commands.literal("boss").executes(c -> {
                            String msg = TrialService.setPoint(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "trial"), true);
                            c.getSource().sendSuccess(() -> Component.literal(msg), true);
                            return 1;
                        }))))
                .then(Commands.literal("test").then(Commands.argument("trial", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("SS", "SSS"), b))
                        .executes(c -> trialTest(c.getSource(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "trial")))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> trialTest(c.getSource(), EntityArgument.getPlayer(c, "player"), StringArgumentType.getString(c, "trial"))))))
                .then(Commands.literal("reset").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer rp = EntityArgument.getPlayer(c, "player");
                    GuildData rd = GuildData.get(rp.server);
                    rd.member(rp.getUUID()).trialCooldowns.clear();
                    rd.setDirty();
                    c.getSource().sendSuccess(() -> Component.literal("Cleared " + rp.getGameProfile().getName() + "'s trial cooldowns."), true);
                    return 1;
                })))
                .then(Commands.literal("stop").executes(c -> {
                    int n = TrialService.stopAll(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("Ended " + n + " trial(s)."), true);
                    return n;
                }))
                .then(Commands.literal("info").executes(c -> {
                    MutableComponent out = Component.literal("== Trials ==").withStyle(ChatFormatting.GOLD);
                    GuildConfig.trials.trials.forEach((rank, t) -> out.append(Component.literal("\n" + rank + ": " + (t.ready() ? "ready" : "NOT SET UP")
                            + "  shadow power=" + t.shadowPower + "x  totems=" + t.maxTotems
                            + "  exp=" + t.requiredExp + "  fee=" + GuildService.feeText(t.fee) + "  cooldown=" + t.cooldownHours + "h  time=" + t.timeLimitSeconds + "s").withStyle(t.ready() ? ChatFormatting.GREEN : ChatFormatting.RED)));
                    c.getSource().sendSuccess(() -> out, false);
                    return 1;
                })));
        admin.then(Commands.literal("kingdomgrowth")
                .then(Commands.literal("on").executes(c -> { GuildConfig.general.growthEnabled = true; GuildConfig.saveGeneral();
                    c.getSource().sendSuccess(() -> Component.literal("Kingdom growth milestones and tax are ON. Kingdom ages count from when each kingdom was first seen."), true); return 1; }))
                .then(Commands.literal("off").executes(c -> { GuildConfig.general.growthEnabled = false; GuildConfig.saveGeneral();
                    c.getSource().sendSuccess(() -> Component.literal("Kingdom growth milestones and tax are OFF (debts are kept but not enforced)."), true); return 1; }))
                .then(Commands.literal("status").executes(c -> {
                    GuildData gd = GuildData.get(c.getSource().getServer());
                    MutableComponent out = Component.literal("== Kingdom growth: " + (GuildConfig.general.growthEnabled ? "ON" : "OFF") + " ==").withStyle(ChatFormatting.GOLD);
                    for (KingdomsBridge.Summary k : KingdomsBridge.all()) {
                        Long born = gd.kingdomBorn.get(k.id());
                        long age = born == null ? 0 : (System.currentTimeMillis() - born) / 86_400_000L;
                        long debt = gd.kingdomDebt.getOrDefault(k.id(), 0L);
                        out.append(Component.literal("\n" + k.name() + ": " + k.members() + " members, " + age + " days old, needs " + KingdomWatch.requiredMembers(gd, k.id())
                                + (debt > 0 ? ", owes " + com.queenbee.kingdomguild.bounty.BountyService.coinText(debt) : "")).withStyle(debt > 0 ? ChatFormatting.RED : ChatFormatting.GRAY));
                    }
                    c.getSource().sendSuccess(() -> out, false);
                    return 1;
                }))
                .then(Commands.literal("cleardebt").then(Commands.argument("kingdom", StringArgumentType.greedyString()).executes(c -> {
                    String name = StringArgumentType.getString(c, "kingdom");
                    GuildData gd = GuildData.get(c.getSource().getServer());
                    for (KingdomsBridge.Summary k : KingdomsBridge.all()) if (k.name().equalsIgnoreCase(name)) {
                        gd.kingdomDebt.remove(k.id()); gd.kingdomNextTax.remove(k.id()); gd.setDirty();
                        c.getSource().sendSuccess(() -> Component.literal("Cleared " + k.name() + "'s tax debt."), true);
                        return 1;
                    }
                    c.getSource().sendFailure(Component.literal("No kingdom called " + name + "."));
                    return 0;
                }))));
        admin.then(Commands.literal("dues").then(Commands.argument("player", EntityArgument.player())
                .then(Commands.literal("due").executes(c -> {
                    ServerPlayer dp = EntityArgument.getPlayer(c, "player");
                    GuildData gd = GuildData.get(dp.server);
                    GuildData.Member dm = gd.member(dp.getUUID());
                    dm.duesPaidUntil = System.currentTimeMillis() - 1000; dm.duesWarned = false; gd.setDirty();
                    c.getSource().sendSuccess(() -> Component.literal(dp.getGameProfile().getName() + "'s weekly dues are now due."), true);
                    return 1;
                }))
                .then(Commands.literal("paid").executes(c -> {
                    ServerPlayer dp = EntityArgument.getPlayer(c, "player");
                    GuildData gd = GuildData.get(dp.server);
                    GuildData.Member dm = gd.member(dp.getUUID());
                    dm.duesPaidUntil = System.currentTimeMillis() + Math.max(1, GuildConfig.general.duesIntervalDays) * 86_400_000L; dm.duesWarned = false; gd.setDirty();
                    c.getSource().sendSuccess(() -> Component.literal(dp.getGameProfile().getName() + "'s dues are covered for a week."), true);
                    return 1;
                }))));
        admin.then(Commands.literal("quota").then(Commands.literal("pause").then(Commands.argument("player", EntityArgument.player())
                .then(Commands.argument("weeks", IntegerArgumentType.integer(0, 52)).executes(c -> {
                    ServerPlayer qp = EntityArgument.getPlayer(c, "player");
                    int weeks = IntegerArgumentType.getInteger(c, "weeks");
                    GuildData gd = GuildData.get(qp.server);
                    GuildData.Member qm = gd.member(qp.getUUID());
                    qm.quotaPausedUntil = weeks == 0 ? 0 : System.currentTimeMillis() + weeks * 7L * 86_400_000L;
                    qm.quotaStrikeUntil = 0; qm.quotaDone = 0; qm.quotaWeekStart = System.currentTimeMillis();
                    if (weeks > 0) { qm.duesPaidUntil = Math.max(qm.duesPaidUntil, qm.quotaPausedUntil); qm.duesWarned = false; }
                    gd.setDirty();
                    c.getSource().sendSuccess(() -> Component.literal(weeks == 0 ? "Unpaused " + qp.getGameProfile().getName() + "'s bounty quota and dues."
                            : "Paused " + qp.getGameProfile().getName() + "'s bounty quota and dues for " + weeks + " week(s). Dues are covered until the pause ends."), true);
                    return 1;
                }))))
                .then(Commands.literal("strike").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer qp = EntityArgument.getPlayer(c, "player");
                    GuildData gd = GuildData.get(qp.server);
                    GuildData.Member qm = gd.member(qp.getUUID());
                    qm.quotaWeekStart = System.currentTimeMillis() - 8L * 86_400_000L; gd.setDirty();
                    Quota.check(qp);
                    c.getSource().sendSuccess(() -> Component.literal("Ended " + qp.getGameProfile().getName() + "'s quota week now (testing)."), true);
                    return 1;
                })))
                .then(Commands.literal("status").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer qp = EntityArgument.getPlayer(c, "player");
                    String st = Quota.status(qp.server, qp.getUUID());
                    c.getSource().sendSuccess(() -> Component.literal(qp.getGameProfile().getName() + ": " + (st.isEmpty() ? "no quota" : st)), false);
                    return 1;
                }))));
        admin.then(Commands.literal("bypass").executes(c -> {
            ServerPlayer bp = c.getSource().getPlayerOrException();
            boolean on = GuildService.BYPASS.add(bp.getUUID());
            if (!on) GuildService.BYPASS.remove(bp.getUUID());
            c.getSource().sendSuccess(() -> Component.literal(on
                    ? "Admin bypass ON: you skip the join/transfer/leave timers, the bounty posting wait and the guild-count limit. Fees still apply. Resets on restart."
                    : "Admin bypass OFF."), true);
            return 1;
        }));
        admin.then(Commands.literal("resettimers").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer rp = EntityArgument.getPlayer(c, "player");
            GuildData gd = GuildData.get(rp.server);
            GuildData.Member mm = gd.member(rp.getUUID());
            mm.lastJoin = 0; mm.lastLeave = 0;
            gd.setDirty();
            com.queenbee.kingdomguild.bounty.BountyData bd = com.queenbee.kingdomguild.bounty.BountyData.get(rp.server);
            bd.postCooldown.remove(rp.getUUID()); bd.postCount.remove(rp.getUUID()); bd.sameTarget.keySet().removeIf(k -> k.startsWith(rp.getUUID() + "|")); bd.setDirty();
            c.getSource().sendSuccess(() -> Component.literal("Cleared " + rp.getGameProfile().getName() + "'s join, transfer, leave and posting timers."), true);
            return 1;
        })));
        admin.then(Commands.literal("postreset").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer rp = EntityArgument.getPlayer(c, "player");
            com.queenbee.kingdomguild.bounty.BountyData bd = com.queenbee.kingdomguild.bounty.BountyData.get(rp.server);
            bd.postCooldown.remove(rp.getUUID());
            bd.postCount.remove(rp.getUUID());
            bd.sameTarget.keySet().removeIf(k -> k.startsWith(rp.getUUID() + "|"));
            bd.setDirty();
            c.getSource().sendSuccess(() -> Component.literal("Reset " + rp.getGameProfile().getName() + "'s bounty posting wait."), true);
            return 1;
        })));
        admin.then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.greedyString()).executes(c -> {
            GuildData data = GuildData.get(c.getSource().getServer());
            String name = StringArgumentType.getString(c, "name").trim();
            String problem = GuildService.checkName(data, name, null);
            if (problem != null) { c.getSource().sendFailure(Component.literal(problem)); return 0; }
            GuildData.Guild g = new GuildData.Guild();
            g.id = UUID.randomUUID();
            g.name = name;
            g.masterName = "Staff";
            g.founderName = "Staff";
            g.created = System.currentTimeMillis();
            data.guilds.put(g.id, g);
            data.setDirty();
            c.getSource().sendSuccess(() -> Component.literal("Created guild \"" + name + "\" with no members (staff guild). Link a receptionist with /guild add " + name + "."), true);
            return 1;
        })));
        admin.then(Commands.literal("unlicense").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer p = EntityArgument.getPlayer(c, "player");
            GuildData data = GuildData.get(p.server);
            data.member(p.getUUID()).registered = false;
            data.setDirty();
            c.getSource().sendSuccess(() -> Component.literal("Testing: " + p.getGameProfile().getName() + " is treated as never licensed, so their next guild join charges the license fee and hands out a new Guild Card. Their guilds and EXP are kept."), true);
            return 1;
        })));
        admin.then(Commands.literal("mobrank").then(Commands.argument("entity", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.keySet().stream()
                        .filter(id -> com.queenbee.kingdomguild.bounty.BountyService.isCreature(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(id))), b))
                .executes(c -> {
                    var id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "entity");
                    if (!net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(id)) { c.getSource().sendFailure(Component.literal("No creature called " + id + ".")); return 0; }
                    var t = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(id);
                    String forced = com.queenbee.kingdomguild.bounty.BountyService.mobRankOverride(t);
                    String rank = com.queenbee.kingdomguild.bounty.BountyService.tierFor(t).rank;
                    c.getSource().sendSuccess(() -> Component.literal(id + " is rank " + rank + (forced != null ? " (set by staff)" : " (from its strength)") + "."), false);
                    return 1;
                })
                .then(Commands.argument("rank", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("F", "E", "D", "C", "B", "A", "S", "clear"), b))
                        .executes(c -> {
                            var id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "entity");
                            String rank = StringArgumentType.getString(c, "rank").toUpperCase(Locale.ROOT);
                            if (rank.equals("CLEAR")) {
                                GuildConfig.bounties.mobRanks.remove(id.toString());
                                GuildConfig.saveBounties();
                                c.getSource().sendSuccess(() -> Component.literal(id + " uses its strength-based rank again."), true);
                                return 1;
                            }
                            if (com.queenbee.kingdomguild.bounty.BountyService.rankIndex(rank) < 0) { c.getSource().sendFailure(Component.literal("Rank must be F, E, D, C, B, A or S.")); return 0; }
                            GuildConfig.bounties.mobRanks.put(id.toString(), rank);
                            GuildConfig.saveBounties();
                            c.getSource().sendSuccess(() -> Component.literal(id + " is now a rank " + rank + " creature for hunts (pricing and allowed bounty ranks follow)."), true);
                            return 1;
                        }))));
        admin.then(Commands.literal("selftake").then(Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
            com.queenbee.kingdomguild.bounty.BountyService.SELF_TAKE = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "on");
            boolean on = com.queenbee.kingdomguild.bounty.BountyService.SELF_TAKE;
            c.getSource().sendSuccess(() -> Component.literal(on
                    ? "Testing: posters can now take their own bounties (Withdraw is hidden on your own until you turn this off). Resets on restart."
                    : "Posters can no longer take their own bounties."), true);
            return 1;
        })));
        admin.then(Commands.literal("fightprofile").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer p = EntityArgument.getPlayer(c, "player");
            GuildData.Member fm = GuildData.get(p.server).member(p.getUUID());
            com.queenbee.kingdomguild.trial.CombatRecorder.CombatProfile f = com.queenbee.kingdomguild.trial.CombatRecorder.forShadow(fm);
            MutableComponent out = Component.literal("== Fight profile: " + p.getGameProfile().getName() + " ==").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(String.format(Locale.ROOT,
                            "\nHits %d (melee %d, ranged %d), crits %.0f%%, avg fighting distance %.1f blocks"
                            + "\nStrafe %.0f%%, back off %.0f%% (around %.0f%% HP), jumps %.0f%%, blocks %.0f%% of hits",
                            f.hits, f.meleeHits, f.rangedHits, f.critShare() * 100, f.preferredDistance(),
                            f.strafeShare() * 100, f.retreatShare() * 100, f.retreatHealth() * 100, f.jumpShare() * 100, f.blockShare() * 100)).withStyle(ChatFormatting.GRAY));
            out.append(Component.literal(String.format(Locale.ROOT, "\nFights recorded: %d at F-B, %d at A-S (A-S counts %dx)",
                    fm.fight.hits, fm.fightLate.hits, com.queenbee.kingdomguild.trial.CombatRecorder.LATE_WEIGHT)).withStyle(ChatFormatting.GRAY));
            out.append(Component.literal("\nRace line: " + (f.raceLine.isEmpty() ? "-" : String.join(" > ", f.raceLine))).withStyle(ChatFormatting.GRAY));
            f.skills.entrySet().stream().filter(en -> f.inRaceLine(en.getValue())).sorted((a, b) -> b.getValue().combatUses - a.getValue().combatUses).limit(8).forEach(en ->
                    out.append(Component.literal(String.format(Locale.ROOT, "\n  %s: %d in fights, ~%.1f blocks, ~%.0f%% HP, every ~%.0fs",
                            en.getKey(), en.getValue().combatUses, en.getValue().avgDistance(), en.getValue().avgHealth() * 100, en.getValue().avgGapSeconds())).withStyle(ChatFormatting.WHITE)));
            c.getSource().sendSuccess(() -> out, false);
            return 1;
        })));
        admin.then(Commands.literal("card").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer p = EntityArgument.getPlayer(c, "player");
            if (!GuildService.isMember(p.getUUID(), p.server)) { c.getSource().sendFailure(Component.literal(p.getGameProfile().getName() + " has no guild license.")); return 0; }
            GuildService.giveCard(p);
            c.getSource().sendSuccess(() -> Component.literal("Gave " + p.getGameProfile().getName() + " a new Guild Card."), true);
            return 1;
        })));
        admin.then(Commands.literal("player").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer p = EntityArgument.getPlayer(c, "player");
            c.getSource().sendSuccess(() -> describe(p), false);
            return 1;
        })));
        admin.then(Commands.literal("sponsor").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
            ServerPlayer p = EntityArgument.getPlayer(c, "player");
            GuildData data = GuildData.get(p.server);
            GuildData.Member m = data.member(p.getUUID());
            m.sponsoredBy = c.getSource().getPlayer() != null ? c.getSource().getPlayer().getUUID() : new UUID(0, 0);
            m.sponsorKingdom = null;
            data.setDirty();
            c.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " may now found one guild (/guild create)."), true);
            return 1;
        })));
        admin.then(Commands.literal("delete").then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> {
            GuildData.Guild g = find(c, "guild");
            if (g == null) return 0;
            deleteGuild(c.getSource(), g);
            return 1;
        })));
        admin.then(Commands.literal("setvice").then(Commands.argument("player", EntityArgument.player())
                .then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> {
                    ServerPlayer vp = EntityArgument.getPlayer(c, "player");
                    GuildData.Guild g = find(c, "guild");
                    if (g == null) return 0;
                    if (!g.members.contains(vp.getUUID()) || vp.getUUID().equals(g.master)) {
                        c.getSource().sendFailure(Component.literal(vp.getGameProfile().getName() + " must be a member of " + g.name + " other than its master."));
                        return 0;
                    }
                    Leadership.setVice(vp.server, g, vp.getUUID());
                    c.getSource().sendSuccess(() -> Component.literal(vp.getGameProfile().getName() + " is now vice master of " + g.name + "."), true);
                    return 1;
                }))));
        admin.then(Commands.literal("setmaster").then(Commands.argument("player", EntityArgument.player())
                .then(Commands.argument("guild", StringArgumentType.greedyString()).suggests(ALL_GUILDS).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    GuildData.Guild g = find(c, "guild");
                    if (g == null) return 0;
                    GuildData data = GuildData.get(p.server);
                    g.master = p.getUUID();
                    g.masterName = p.getGameProfile().getName();
                    g.members.add(p.getUUID());
                    data.member(p.getUUID()).registered = true;
                    data.setDirty();
                    GuildService.refreshName(p);
                    c.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " now leads " + g.name + "."), true);
                    return 1;
                }))));
        d.register(admin);
    }

    // ---------- helpers ----------

    private static GuildData.Guild find(CommandContext<CommandSourceStack> c, String arg) {
        String name = StringArgumentType.getString(c, arg);
        GuildData.Guild g = GuildData.get(c.getSource().getServer()).byName(GuildService.cleanName(name));
        if (g == null) c.getSource().sendFailure(Component.literal("No guild called \"" + name + "\". See /guild list."));
        return g;
    }

    /** The guild the player leads: their main guild if they lead it, else the first one they lead. */
    private static GuildData.Guild ledGuild(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Guild main = GuildService.mainGuild(p);
        if (main != null && p.getUUID().equals(main.master)) return main;
        List<GuildData.Guild> led = data.ledBy(p.getUUID());
        return led.isEmpty() ? null : led.get(0);
    }

    private static List<String> trialIds() {
        List<String> l = new ArrayList<>();
        for (GuildConfig.RankDef r : GuildService.ranks()) if (r.trial) l.add(r.id);
        l.add("none");
        return l;
    }

    private static Component describe(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.peek(p.getUUID());
        MutableComponent out = Component.literal("== " + p.getGameProfile().getName() + " ==").withStyle(ChatFormatting.GOLD);
        if (m == null || !m.registered) {
            out.append(Component.literal("\nNo guild license yet.").withStyle(ChatFormatting.GRAY));
        } else {
            GuildConfig.RankDef r = GuildService.rank(m);
            int next = GuildService.nextExp(m);
            out.append(Component.literal("\nRank: ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(r.id).withStyle(GuildService.color(r.color, ChatFormatting.WHITE), ChatFormatting.BOLD))
                    .append(Component.literal("   EXP: " + (next < 0 ? m.exp + " (max)" : m.exp + " / " + next)).withStyle(ChatFormatting.GRAY));
        }
        List<GuildData.Guild> mine = data.guildsOf(p.getUUID());
        GuildData.Guild main = GuildService.mainGuild(p);
        out.append(Component.literal("\nGuilds: ").withStyle(ChatFormatting.GRAY));
        if (mine.isEmpty()) out.append(Component.literal("none").withStyle(ChatFormatting.WHITE));
        for (int i = 0; i < mine.size(); i++) {
            GuildData.Guild g = mine.get(i);
            String extra = (main != null && main.id.equals(g.id) ? " (main)" : "") + (p.getUUID().equals(g.master) ? " (master)" : "");
            out.append(Component.literal((i > 0 ? ", " : "") + g.name + " Lv" + GuildService.level(g).level + extra).withStyle(ChatFormatting.WHITE));
        }
        if (m != null && m.sponsoredBy != null) out.append(Component.literal("\nSponsored: you may found one guild with /guild create <name>.").withStyle(ChatFormatting.AQUA));
        return out;
    }

    // ---------- player commands ----------

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        p.sendSystemMessage(describe(p));
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        GuildData data = GuildData.get(c.getSource().getServer());
        if (data.guilds.isEmpty()) { c.getSource().sendSuccess(() -> Component.literal("There are no guilds yet.").withStyle(ChatFormatting.GRAY), false); return 0; }
        MutableComponent out = Component.literal("== Guilds ==").withStyle(ChatFormatting.GOLD);
        data.guilds.values().stream().sorted((a, b) -> b.exp - a.exp).forEach(g -> {
            GuildConfig.LevelDef l = GuildService.level(g);
            out.append(Component.literal("\n" + g.name).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("  Lv" + l.level + "  " + g.members.size() + "/" + l.maxMembers + " members  master: " + g.masterName).withStyle(ChatFormatting.GRAY));
        });
        c.getSource().sendSuccess(() -> out, false);
        return 1;
    }

    private static int guildInfo(CommandContext<CommandSourceStack> c) {
        GuildData.Guild g = find(c, "guild");
        if (g == null) return 0;
        GuildConfig.LevelDef l = GuildService.level(g);
        int next = GuildService.nextLevelExp(g);
        String kingdom = "none";
        MutableComponent out = Component.literal("== " + g.name + " ==").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("\nGuildmaster: " + g.masterName).withStyle(ChatFormatting.GRAY))
                .append(Component.literal("\nVice master: " + (g.vice != null ? g.viceName : g.master == null ? "-" : g.viceDeadline > 0
                        ? "none (picked automatically in " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(Math.max(0, g.viceDeadline - System.currentTimeMillis())) + ")" : "none")).withStyle(ChatFormatting.GRAY))
                .append(Component.literal("\nLevel " + l.level + "  (" + (next < 0 ? g.exp + " guild EXP, max level" : g.exp + " / " + next + " guild EXP") + ")").withStyle(ChatFormatting.GRAY))
                .append(Component.literal("\nMembers: " + g.members.size() + " / " + l.maxMembers + "   Board sections: " + l.boardSections).withStyle(ChatFormatting.GRAY));
        c.getSource().sendSuccess(() -> out, false);
        return 1;
    }

    private static int setMain(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Guild g = find(c, "guild");
        if (g == null) return 0;
        if (!g.members.contains(p.getUUID())) { p.sendSystemMessage(Component.literal("You're not in " + g.name + ".").withStyle(ChatFormatting.RED)); return 0; }
        GuildData data = GuildData.get(p.server);
        data.member(p.getUUID()).mainGuild = g.id;
        data.setDirty();
        GuildService.refreshName(p);
        p.sendSystemMessage(Component.literal(g.name + " is now your main guild.").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int rename(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Guild g = ledGuild(p);
        if (g == null) { p.sendSystemMessage(Component.literal("You don't lead a guild.").withStyle(ChatFormatting.RED)); return 0; }
        GuildData data = GuildData.get(p.server);
        String name = GuildService.cleanName(StringArgumentType.getString(c, "name"));
        String problem = GuildService.checkName(data, name, g);
        if (problem != null) { p.sendSystemMessage(Component.literal(problem).withStyle(ChatFormatting.RED)); return 0; }
        long wait = GuildConfig.general.guildNameCooldownHours * 3_600_000L - (System.currentTimeMillis() - g.renamed);
        if (g.renamed > 0 && wait > 0 && !GuildPermissions.has(p, GuildPermissions.ADMIN)) {
            p.sendSystemMessage(Component.literal("You can rename the guild again in " + (int) Math.ceil(wait / 3_600_000.0) + " hour(s).").withStyle(ChatFormatting.RED));
            return 0;
        }
        String old = g.name;
        g.name = name;
        g.renamed = System.currentTimeMillis();
        data.setDirty();
        GuildService.refreshMembers(p.server, g);
        p.sendSystemMessage(Component.literal(old + " is now called " + name + ".").withStyle(ChatFormatting.GREEN));
        KingdomGuild.LOG.info("{} renamed guild \"{}\" to \"{}\"", p.getGameProfile().getName(), old, name);
        return 1;
    }

    private static int transfer(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerPlayer to = EntityArgument.getPlayer(c, "player");
        GuildData.Guild g = ledGuild(p);
        if (g == null) { p.sendSystemMessage(Component.literal("You don't lead a guild.").withStyle(ChatFormatting.RED)); return 0; }
        if (!g.members.contains(to.getUUID())) { p.sendSystemMessage(Component.literal(to.getGameProfile().getName() + " is not a member of " + g.name + ".").withStyle(ChatFormatting.RED)); return 0; }
        g.master = to.getUUID();
        g.masterName = to.getGameProfile().getName();
        if (to.getUUID().equals(g.vice)) { g.vice = null; g.viceName = ""; g.viceDeadline = System.currentTimeMillis() + GuildConfig.general.viceDeadlineHours * 3_600_000L; }
        GuildData.get(p.server).setDirty();
        p.sendSystemMessage(Component.literal(to.getGameProfile().getName() + " now leads " + g.name + ".").withStyle(ChatFormatting.GREEN));
        to.sendSystemMessage(Component.literal("You are now the guildmaster of " + g.name + ".").withStyle(ChatFormatting.GOLD));
        return 1;
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> memberNames(CommandContext<CommandSourceStack> c, com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        ServerPlayer p = c.getSource().getPlayer();
        GuildData.Guild g = p == null ? null : ledGuild(p);
        List<String> names = new ArrayList<>();
        if (g != null) for (UUID u : g.members) if (!u.equals(g.master)) names.add(Leadership.name(p.server, u));
        return SharedSuggestionProvider.suggest(names, b);
    }

    private static int showVice(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Guild g = GuildService.mainGuild(p);
        if (g == null) { p.sendSystemMessage(Component.literal("You're not in a guild.").withStyle(ChatFormatting.RED)); return 0; }
        String text = g.vice != null ? g.name + "'s vice master is " + g.viceName + "."
                : g.name + " has no vice master." + (g.viceDeadline > 0 ? " One will be picked automatically in "
                + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(Math.max(0, g.viceDeadline - System.currentTimeMillis())) + "." : "");
        p.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.GOLD));
        if (p.getUUID().equals(g.master)) p.sendSystemMessage(Component.literal("Name one with /guild vice <member>.").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    private static int setVice(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Guild g = ledGuild(p);
        if (g == null) { p.sendSystemMessage(Component.literal("Only the guildmaster can name a vice master.").withStyle(ChatFormatting.RED)); return 0; }
        String want = StringArgumentType.getString(c, "member");
        UUID found = null;
        for (UUID u : g.members) if (!u.equals(g.master) && Leadership.name(p.server, u).equalsIgnoreCase(want)) found = u;
        if (found == null) { p.sendSystemMessage(Component.literal(want + " isn't a member of " + g.name + " (and you can't name yourself).").withStyle(ChatFormatting.RED)); return 0; }
        Leadership.setVice(p.server, g, found);
        return 1;
    }

    private static int kick(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerPlayer who = EntityArgument.getPlayer(c, "player");
        GuildData.Guild g = ledGuild(p);
        if (g == null) { p.sendSystemMessage(Component.literal("You don't lead a guild.").withStyle(ChatFormatting.RED)); return 0; }
        if (who.getUUID().equals(p.getUUID()) || !g.members.remove(who.getUUID())) {
            p.sendSystemMessage(Component.literal(who.getGameProfile().getName() + " is not a member you can kick.").withStyle(ChatFormatting.RED));
            return 0;
        }
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(who.getUUID());
        if (g.id.equals(m.mainGuild)) m.mainGuild = null;
        data.setDirty();
        GuildService.refreshName(who);
        p.sendSystemMessage(Component.literal("Removed " + who.getGameProfile().getName() + " from " + g.name + ".").withStyle(ChatFormatting.YELLOW));
        who.sendSystemMessage(Component.literal("You were removed from " + g.name + ".").withStyle(ChatFormatting.RED));
        return 1;
    }

    private static int disband(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Guild g = find(c, "guild");
        if (g == null) return 0;
        if (!p.getUUID().equals(g.master) && !GuildPermissions.has(p, GuildPermissions.ADMIN)) {
            p.sendSystemMessage(Component.literal("Only the guildmaster can disband " + g.name + ".").withStyle(ChatFormatting.RED));
            return 0;
        }
        deleteGuild(c.getSource(), g);
        return 1;
    }

    private static void deleteGuild(CommandSourceStack src, GuildData.Guild g) {
        GuildData data = GuildData.get(src.getServer());
        data.guilds.remove(g.id);
        for (UUID u : g.members) {
            GuildData.Member m = data.peek(u);
            if (m != null && g.id.equals(m.mainGuild)) m.mainGuild = null;
        }
        data.setDirty();
        GuildService.refreshMembers(src.getServer(), g);
        src.sendSuccess(() -> Component.literal(g.name + " was disbanded. Its receptionists stop working until staff link them to another guild.").withStyle(ChatFormatting.YELLOW), true);
    }

    private static int sponsor(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(c, "player");
        if (!GuildPermissions.has(p, GuildPermissions.SPONSOR)) { p.sendSystemMessage(Component.literal("You can't sponsor guilds.").withStyle(ChatFormatting.RED)); return 0; }
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        if (k.isEmpty() || !GuildService.isSponsorRank(k.get(), p.getUUID())) {
            p.sendSystemMessage(Component.literal("Only a kingdom's " + String.join(" or ", GuildConfig.general.sponsorKingdomRanks).toLowerCase(Locale.ROOT) + " can sponsor a guild.").withStyle(ChatFormatting.RED));
            return 0;
        }
        Optional<KingdomsBridge.KingdomInfo> tk = KingdomsBridge.of(target.getUUID());
        if (tk.isEmpty() || !tk.get().id().equals(k.get().id())) {
            p.sendSystemMessage(Component.literal(target.getGameProfile().getName() + " must be a member of your kingdom.").withStyle(ChatFormatting.RED));
            return 0;
        }
        if (target.getUUID().equals(p.getUUID())) { p.sendSystemMessage(Component.literal("You can't sponsor yourself.").withStyle(ChatFormatting.RED)); return 0; }
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(target.getUUID());
        m.sponsoredBy = p.getUUID();
        m.sponsorKingdom = k.get().id();
        data.setDirty();
        p.sendSystemMessage(Component.literal("You sponsored " + target.getGameProfile().getName() + " to found a guild.").withStyle(ChatFormatting.GREEN));
        target.sendSystemMessage(Component.literal(p.getGameProfile().getName() + " sponsored you to found a guild! Use /guild create <name>.").withStyle(ChatFormatting.GOLD));
        return 1;
    }

    // ---------- staff: NPCs ----------

    private static Entity lookedAt(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1f);
        Vec3 end = eye.add(look.scale(8));
        AABB box = p.getBoundingBox().expandTowards(look.scale(8)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, end, box, e -> !e.isSpectator() && !(e instanceof Player), 64.0);
        return hit == null ? null : hit.getEntity();
    }

    private static int addNpc(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Guild g = find(c, "guild");
        if (g == null) return 0;
        Entity npc = lookedAt(p);
        if (npc == null) { p.sendSystemMessage(Component.literal("Look at the NPC (within 8 blocks) and run the command again.").withStyle(ChatFormatting.RED)); return 0; }
        GuildEvents.link(npc, g.id);
        p.sendSystemMessage(Component.literal(npc.getName().getString() + " is now a receptionist for " + g.name + ".").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int unlinkNpc(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Entity npc = lookedAt(p);
        if (npc == null || GuildEvents.linkedGuild(npc) == null) { p.sendSystemMessage(Component.literal("Look at a guild receptionist (within 8 blocks).").withStyle(ChatFormatting.RED)); return 0; }
        GuildEvents.unlink(npc);
        p.sendSystemMessage(Component.literal(npc.getName().getString() + " is no longer a receptionist.").withStyle(ChatFormatting.YELLOW));
        return 1;
    }

    // ---------- admin ----------

    private static int autoBounties(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, String what) {
        var server = c.getSource().getServer();
        GuildData gd = GuildData.get(server);
        GuildData.Guild g = gd.byName(StringArgumentType.getString(c, "guild"));
        if (g == null) { c.getSource().sendFailure(Component.literal("No guild called " + StringArgumentType.getString(c, "guild") + ".")); return 0; }
        var data = com.queenbee.kingdomguild.bounty.BountyData.get(server);
        switch (what) {
            case "on" -> {
                g.autoBounties = true; gd.setDirty();
                com.queenbee.kingdomguild.bounty.AutoBounties.plan(data, g);
                c.getSource().sendSuccess(() -> Component.literal(g.name + " now posts " + GuildConfig.bounties.autoPerDay + " of its own bounties a day, at random times. The rest of today's are planned from now."), true);
            }
            case "off" -> {
                g.autoBounties = false; gd.setDirty();
                data.autoTimes.remove(g.id); data.setDirty();
                c.getSource().sendSuccess(() -> Component.literal(g.name + " no longer posts its own bounties. Ones already up stay until they expire."), true);
            }
            case "post" -> {
                String err = com.queenbee.kingdomguild.bounty.AutoBounties.post(server, g);
                if (err != null) { c.getSource().sendFailure(Component.literal(err)); return 0; }
                c.getSource().sendSuccess(() -> Component.literal("Posted a guild bounty on " + g.name + "'s board."), true);
            }
            default -> {
                var times = data.autoTimes.getOrDefault(g.id, java.util.List.of());
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm");
                StringBuilder sb = new StringBuilder();
                for (long t : times) sb.append(sb.length() == 0 ? "" : ", ").append(f.format(new java.util.Date(t)));
                c.getSource().sendSuccess(() -> Component.literal(g.name + ": guild bounties " + (g.autoBounties ? "ON" : "OFF")
                        + (g.autoBounties ? ". Still to come today: " + (times.isEmpty() ? "none" : sb) : "")), false);
            }
        }
        return 1;
    }

    private static int exp(CommandContext<CommandSourceStack> c, boolean set) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "player");
        int amount = IntegerArgumentType.getInteger(c, "amount");
        GuildData.Member m = GuildData.get(p.server).member(p.getUUID());
        GuildService.addExp(p, set ? amount - m.exp : amount);
        int now = m.exp;
        c.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " now has " + now + " EXP."), true);
        return 1;
    }

    private static int guildExp(CommandContext<CommandSourceStack> c, boolean set) {
        GuildData.Guild g = find(c, "guild");
        if (g == null) return 0;
        int amount = IntegerArgumentType.getInteger(c, "amount");
        GuildService.addGuildExp(c.getSource().getServer(), g, set ? amount - g.exp : amount);
        c.getSource().sendSuccess(() -> Component.literal(g.name + " now has " + g.exp + " guild EXP (level " + GuildService.level(g).level + ")."), true);
        return 1;
    }

    private static int trial(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "player");
        String rank = StringArgumentType.getString(c, "rank").toUpperCase(Locale.ROOT);
        GuildData d = GuildData.get(p.server);
        GuildData.Member m = d.member(p.getUUID());
        if (rank.equals("NONE")) {
            m.trialRank = "";
        } else {
            Optional<GuildConfig.RankDef> def = GuildService.ranks().stream().filter(r -> r.trial && r.id.equalsIgnoreCase(rank)).findFirst();
            if (!GuildService.skillLockPresent()) { c.getSource().sendFailure(Component.literal("Trial ranks (SS, SSS) need OWASkillLock installed. Without it, S is the top rank.")); return 0; }
            if (def.isEmpty()) { c.getSource().sendFailure(Component.literal("Unknown trial rank: " + rank)); return 0; }
            if (GuildConfig.general.trialRanksRequireGodMode && !GuildService.isGod(p)) {
                c.getSource().sendFailure(Component.literal(p.getGameProfile().getName() + " needs God Mode before taking the " + def.get().id + " trial."));
                return 0;
            }
            m.trialRank = def.get().id;
            p.sendSystemMessage(Component.literal("You passed the trial! Your guild rank is now ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(def.get().id).withStyle(GuildService.color(def.get().color, ChatFormatting.RED), ChatFormatting.BOLD)));
        }
        d.setDirty();
        GuildService.updateCards(p);
        GuildService.refreshName(p);
        c.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " trial rank: " + (m.trialRank.isEmpty() ? "none" : m.trialRank)), true);
        return 1;
    }

    private GuildCommands() {}

    private static int trialTest(net.minecraft.commands.CommandSourceStack src, ServerPlayer p, String rank) {
        String why = TrialService.startTest(p, rank);
        if (why != null) { src.sendFailure(Component.literal(why)); return 0; }
        src.sendSuccess(() -> Component.literal("Started a test " + rank.toUpperCase(Locale.ROOT) + " trial for " + p.getGameProfile().getName()
                + " (no requirements, no fee, nothing granted, no cooldown). End it early with /guildadmin trial stop."), true);
        return 1;
    }
}
