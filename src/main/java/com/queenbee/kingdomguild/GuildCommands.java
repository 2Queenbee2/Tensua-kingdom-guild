package com.queenbee.kingdomguild;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Collection;
import java.util.Locale;
import java.util.Optional;

public final class GuildCommands {

    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();

        d.register(Commands.literal("guild")
                .executes(GuildCommands::info)
                .then(Commands.literal("card").executes(c -> { GuildService.openCard(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("name")
                        .executes(GuildCommands::showName)
                        .then(Commands.literal("reset").executes(GuildCommands::resetName))
                        .then(Commands.argument("name", StringArgumentType.greedyString()).executes(GuildCommands::setName))));

        d.register(Commands.literal("guildadmin")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("reload").executes(c -> {
                    GuildConfig.load();
                    c.getSource().sendSuccess(() -> Component.literal("Kingdom Guild config reloaded."), true);
                    return 1;
                }))
                .then(Commands.literal("exp")
                        .then(Commands.literal("add").then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("amount", IntegerArgumentType.integer()).executes(c -> exp(c, false)))))
                        .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0)).executes(c -> exp(c, true))))))
                .then(Commands.literal("trial").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("rank", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(trialIds(), b))
                                .executes(GuildCommands::trial))))
                .then(Commands.literal("register").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    GuildData d2 = GuildData.get(p.server);
                    d2.member(p.getUUID()).registered = true;
                    d2.setDirty();
                    if (!GuildService.hasOwnCard(p)) GuildService.giveCard(p);
                    GuildService.refreshName(p);
                    c.getSource().sendSuccess(() -> Component.literal("Registered " + p.getGameProfile().getName() + " in the guild."), true);
                    return 1;
                })))
                .then(Commands.literal("unregister").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    GuildData d2 = GuildData.get(p.server);
                    d2.members.remove(p.getUUID());
                    d2.setDirty();
                    GuildService.refreshName(p);
                    c.getSource().sendSuccess(() -> Component.literal("Removed " + p.getGameProfile().getName() + " from the guild (rank and EXP wiped)."), true);
                    return 1;
                })))
                .then(Commands.literal("card").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    if (!GuildService.isMember(p.getUUID(), p.server)) {
                        c.getSource().sendFailure(Component.literal(p.getGameProfile().getName() + " is not a guild member."));
                        return 0;
                    }
                    GuildService.giveCard(p);
                    c.getSource().sendSuccess(() -> Component.literal("Gave " + p.getGameProfile().getName() + " a new Guild Card."), true);
                    return 1;
                })))
                .then(Commands.literal("info").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    c.getSource().sendSuccess(() -> describe(p), false);
                    return 1;
                })))
                .then(Commands.literal("receptionist").then(Commands.argument("targets", EntityArgument.entities())
                        .then(Commands.literal("on").executes(c -> receptionist(c, true)))
                        .then(Commands.literal("off").executes(c -> receptionist(c, false)))))
                .then(Commands.literal("kingdomname").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.literal("reset").executes(c -> adminResetKingdomName(c))))));
    }

    private static java.util.List<String> trialIds() {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (GuildConfig.RankDef r : GuildService.ranks()) if (r.trial) l.add(r.id);
        l.add("none");
        return l;
    }

    private static Component describe(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) return Component.literal(p.getGameProfile().getName() + " is not a guild member.").withStyle(ChatFormatting.GRAY);
        GuildConfig.RankDef r = GuildService.rank(m);
        int next = GuildService.nextExp(m);
        String kingdom = KingdomsBridge.of(p.getUUID()).map(KingdomsBridge.KingdomInfo::name).orElse("none");
        return Component.literal("== " + p.getGameProfile().getName() + " ==\n").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("Guild: ").withStyle(ChatFormatting.GRAY)).append(Component.literal(GuildService.guildName(p) + "\n").withStyle(ChatFormatting.WHITE))
                .append(Component.literal("Kingdom: ").withStyle(ChatFormatting.GRAY)).append(Component.literal(kingdom + "\n").withStyle(ChatFormatting.WHITE))
                .append(Component.literal("Rank: ").withStyle(ChatFormatting.GRAY)).append(Component.literal(r.id).withStyle(GuildService.color(r.color, ChatFormatting.WHITE), ChatFormatting.BOLD))
                .append(Component.literal("\nGuild EXP: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(next < 0 ? m.exp + " (max EXP rank)" : m.exp + " / " + next).withStyle(ChatFormatting.WHITE));
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        p.sendSystemMessage(describe(p));
        return 1;
    }

    private static int exp(CommandContext<CommandSourceStack> c, boolean set) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "player");
        int amount = IntegerArgumentType.getInteger(c, "amount");
        if (set) {
            GuildData.Member m = GuildData.get(p.server).member(p.getUUID());
            GuildService.addExp(p, amount - m.exp);
        } else {
            GuildService.addExp(p, amount);
        }
        int now = GuildData.get(p.server).member(p.getUUID()).exp;
        c.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " now has " + now + " guild EXP."), true);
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
            if (def.isEmpty()) { c.getSource().sendFailure(Component.literal("Unknown trial rank: " + rank)); return 0; }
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

    private static int receptionist(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
        Collection<? extends Entity> targets = EntityArgument.getEntities(c, "targets");
        int n = 0;
        for (Entity e : targets) {
            if (e instanceof ServerPlayer) continue;
            if (on) e.addTag(GuildEvents.RECEPTIONIST_TAG); else e.removeTag(GuildEvents.RECEPTIONIST_TAG);
            n++;
        }
        int count = n;
        c.getSource().sendSuccess(() -> Component.literal((on ? "Made " : "Removed ") + count + " guild receptionist(s)."), true);
        return n;
    }

    // ---------- kingdom guild names ----------

    private static int showName(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        p.sendSystemMessage(Component.literal("Guild name: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(GuildService.guildName(p)).withStyle(ChatFormatting.GOLD)));
        return 1;
    }

    private static Optional<KingdomsBridge.KingdomInfo> requireKing(ServerPlayer p) {
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        if (k.isEmpty()) { p.sendSystemMessage(Component.literal("You are not in a kingdom.").withStyle(ChatFormatting.RED)); return Optional.empty(); }
        if (!k.get().isKing(p.getUUID())) { p.sendSystemMessage(Component.literal("Only the king can name the kingdom's guild.").withStyle(ChatFormatting.RED)); return Optional.empty(); }
        return k;
    }

    private static int setName(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Optional<KingdomsBridge.KingdomInfo> k = requireKing(p);
        if (k.isEmpty()) return 0;
        GuildConfig.General g = GuildConfig.general;
        String name = StringArgumentType.getString(c, "name").replaceAll("\\s+", " ").trim();
        if (name.length() < g.guildNameMinLength || name.length() > g.guildNameMaxLength) {
            p.sendSystemMessage(Component.literal("The name must be " + g.guildNameMinLength + "-" + g.guildNameMaxLength + " characters.").withStyle(ChatFormatting.RED));
            return 0;
        }
        if (!name.matches("[A-Za-z0-9 '\\-]+")) {
            p.sendSystemMessage(Component.literal("Use letters, numbers, spaces, apostrophes and dashes only.").withStyle(ChatFormatting.RED));
            return 0;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String w : g.blockedNameWords) {
            if (!w.isBlank() && lower.contains(w.toLowerCase(Locale.ROOT))) {
                p.sendSystemMessage(Component.literal("That name is not allowed.").withStyle(ChatFormatting.RED));
                return 0;
            }
        }
        GuildData d = GuildData.get(p.server);
        long now = System.currentTimeMillis();
        long last = d.kingdomNameChanged.getOrDefault(k.get().id(), 0L);
        long wait = g.guildNameCooldownHours * 3_600_000L - (now - last);
        if (wait > 0 && !p.hasPermissions(2)) {
            p.sendSystemMessage(Component.literal("You can rename the guild again in " + (int) Math.ceil(wait / 3_600_000.0) + " hour(s).").withStyle(ChatFormatting.RED));
            return 0;
        }
        d.kingdomGuildNames.put(k.get().id(), name);
        d.kingdomNameChanged.put(k.get().id(), now);
        d.setDirty();
        p.sendSystemMessage(Component.literal("Your kingdom's guild is now \"" + name + "\".").withStyle(ChatFormatting.GREEN));
        KingdomGuild.LOG.info("{} named kingdom {}'s guild \"{}\"", p.getGameProfile().getName(), k.get().name(), name);
        return 1;
    }

    private static int resetName(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Optional<KingdomsBridge.KingdomInfo> k = requireKing(p);
        if (k.isEmpty()) return 0;
        GuildData d = GuildData.get(p.server);
        d.kingdomGuildNames.remove(k.get().id());
        d.setDirty();
        p.sendSystemMessage(Component.literal("Your kingdom's guild name was reset to \"" + GuildConfig.general.defaultGuildName + "\".").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int adminResetKingdomName(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "player");
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        if (k.isEmpty()) { c.getSource().sendFailure(Component.literal(p.getGameProfile().getName() + " is not in a kingdom.")); return 0; }
        GuildData d = GuildData.get(p.server);
        d.kingdomGuildNames.remove(k.get().id());
        d.setDirty();
        c.getSource().sendSuccess(() -> Component.literal("Reset the guild name of kingdom " + k.get().name() + "."), true);
        return 1;
    }

    private GuildCommands() {}
}
