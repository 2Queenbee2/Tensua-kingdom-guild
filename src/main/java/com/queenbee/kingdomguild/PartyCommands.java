package com.queenbee.kingdomguild;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Guild parties: up to maxPartySize players who share bounty progress, EXP and rewards. */
public final class PartyCommands {
    private record Invite(UUID party, long time) {}
    private static final Map<UUID, Invite> invites = new HashMap<>();

    private static Component red(String s) { return Component.literal(s).withStyle(ChatFormatting.RED); }

    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        d.register(Commands.literal("party")
                .executes(PartyCommands::info)
                .then(Commands.literal("create").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                        .executes(c -> { create(c.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name")); return 1; })))
                .then(Commands.literal("chest").executes(c -> { PartyChest.open(c.getSource().getPlayerOrException()); return 1; })
                        .then(Commands.literal("lock").executes(c -> lock(c, true)))
                        .then(Commands.literal("unlock").executes(c -> lock(c, false))))
                .then(Commands.literal("invite").then(Commands.argument("player", EntityArgument.player()).executes(PartyCommands::invite)))
                .then(Commands.literal("accept").executes(PartyCommands::accept))
                .then(Commands.literal("leave").executes(c -> { leave(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("kick").then(Commands.argument("player", EntityArgument.player()).executes(PartyCommands::kick)))
                .then(Commands.literal("disband").executes(c -> { disband(c.getSource().getPlayerOrException()); return 1; })));
    }

    private static String name(MinecraftServer server, UUID u) {
        ServerPlayer p = server.getPlayerList().getPlayer(u);
        if (p != null) return p.getGameProfile().getName();
        return server.getProfileCache() == null ? u.toString().substring(0, 8)
                : server.getProfileCache().get(u).map(gp -> gp.getName()).orElse(u.toString().substring(0, 8));
    }

    private static void tellParty(MinecraftServer server, GuildData.Party party, Component msg) {
        for (UUID u : party.members) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p != null) p.sendSystemMessage(msg);
        }
    }

    public static void create(ServerPlayer p, String rawName) {
        GuildData data = GuildData.get(p.server);
        if (!GuildService.isMember(p.getUUID(), p.server)) { p.sendSystemMessage(red("You need a guild license to form a party.")); return; }
        if (data.partyOf(p.getUUID()) != null) { p.sendSystemMessage(red("You're already in a party. Leave it first.")); return; }
        String name = rawName.replaceAll("\\s+", " ").trim();
        if (name.length() < 3 || name.length() > 16 || !name.matches("[A-Za-z0-9 '\\-]+")) {
            p.sendSystemMessage(red("Party names are 3-16 letters, numbers, spaces, ' or -."));
            return;
        }
        if (data.partyByName(name) != null) { p.sendSystemMessage(red("A party called \"" + name + "\" already exists.")); return; }
        GuildData.Party party = new GuildData.Party();
        party.id = UUID.randomUUID();
        party.name = name;
        party.leader = p.getUUID();
        party.members.add(p.getUUID());
        data.parties.put(party.id, party);
        data.setDirty();
        p.sendSystemMessage(Component.literal("Party \"" + name + "\" formed. Invite up to " + (GuildConfig.general.maxPartySize - 1) + " more with /party invite <player>, then register it at a guild receptionist.").withStyle(ChatFormatting.GREEN));
    }

    private static int invite(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(c, "player");
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = data.partyOf(p.getUUID());
        if (party == null || !party.leader.equals(p.getUUID())) { p.sendSystemMessage(red("Only a party leader can invite. Start one with /party create.")); return 0; }
        if (party.members.size() >= GuildConfig.general.maxPartySize) { p.sendSystemMessage(red("Your party is full (" + GuildConfig.general.maxPartySize + ").")); return 0; }
        if (data.partyOf(target.getUUID()) != null) { p.sendSystemMessage(red(target.getGameProfile().getName() + " is already in a party.")); return 0; }
        if (!GuildService.isMember(target.getUUID(), p.server)) { p.sendSystemMessage(red(target.getGameProfile().getName() + " has no guild license.")); return 0; }
        invites.put(target.getUUID(), new Invite(party.id, System.currentTimeMillis()));
        MutableComponent accept = Component.literal("[Accept]").withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/party accept")));
        target.sendSystemMessage(Component.literal(p.getGameProfile().getName() + " invited you to their guild party. ").withStyle(ChatFormatting.AQUA).append(accept));
        p.sendSystemMessage(Component.literal("Invited " + target.getGameProfile().getName() + ".").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int accept(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Invite inv = invites.remove(p.getUUID());
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = inv == null ? null : data.parties.get(inv.party());
        if (party == null || System.currentTimeMillis() - inv.time() > 120_000L) { p.sendSystemMessage(red("You have no pending party invite.")); return 0; }
        if (data.partyOf(p.getUUID()) != null) { p.sendSystemMessage(red("Leave your current party first.")); return 0; }
        if (party.members.size() >= GuildConfig.general.maxPartySize) { p.sendSystemMessage(red("That party is full.")); return 0; }
        party.members.add(p.getUUID());
        data.setDirty();
        tellParty(p.server, party, Component.literal(p.getGameProfile().getName() + " joined the party (" + party.members.size() + "/" + GuildConfig.general.maxPartySize + ").").withStyle(ChatFormatting.AQUA));
        return 1;
    }

    public static void leave(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = data.partyOf(p.getUUID());
        if (party == null) { p.sendSystemMessage(red("You're not in a party.")); return; }
        if (party.leader.equals(p.getUUID())) { disband(p); return; }
        party.members.remove(p.getUUID());
        data.setDirty();
        p.sendSystemMessage(Component.literal("You left the party.").withStyle(ChatFormatting.YELLOW));
        tellParty(p.server, party, Component.literal(p.getGameProfile().getName() + " left the party.").withStyle(ChatFormatting.YELLOW));
    }

    private static int kick(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(c, "player");
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = data.partyOf(p.getUUID());
        if (party == null || !party.leader.equals(p.getUUID())) { p.sendSystemMessage(red("Only the party leader can kick.")); return 0; }
        if (target == p || !party.members.remove(target.getUUID())) { p.sendSystemMessage(red(target.getGameProfile().getName() + " isn't in your party.")); return 0; }
        data.setDirty();
        target.sendSystemMessage(red("You were removed from the party."));
        tellParty(p.server, party, Component.literal(target.getGameProfile().getName() + " was removed from the party.").withStyle(ChatFormatting.YELLOW));
        return 1;
    }

    public static void disband(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = data.partyOf(p.getUUID());
        if (party == null) { p.sendSystemMessage(red("You're not in a party.")); return; }
        if (!party.leader.equals(p.getUUID())) { p.sendSystemMessage(red("Only the party leader can disband the party.")); return; }
        PartyChest.emptyToLeader(p.server, party);
        tellParty(p.server, party, Component.literal("The party was disbanded. Anything in the party chest went to the leader's bounty chest (/bounty chest).").withStyle(ChatFormatting.YELLOW));
        data.parties.remove(party.id);
        data.setDirty();
    }

    /** Registers the player's party with a guild at its receptionist; they must type the party's exact name. */
    public static void registerAt(ServerPlayer p, GuildData.Guild g, String typed) {
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = data.partyOf(p.getUUID());
        if (party == null) { p.sendSystemMessage(red("You're not in a party. Create one with /party create <name>.")); return; }
        if (!party.leader.equals(p.getUUID())) { p.sendSystemMessage(red("Only the party leader can register the party.")); return; }
        if (!party.name.equals(typed.trim())) { p.sendSystemMessage(red("That isn't your party's name. Type it exactly: it's case-sensitive.")); return; }
        party.registered = true;
        party.guild = g.id;
        data.setDirty();
        tellParty(p.server, party, Component.literal("Party \"" + party.name + "\" is registered with " + g.name + ". Bounties you accept are shared, and rewards go to the party chest (/party chest).").withStyle(ChatFormatting.GREEN));
    }

    private static int lock(CommandContext<CommandSourceStack> c, boolean locked) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData data = GuildData.get(p.server);
        GuildData.Party party = data.partyOf(p.getUUID());
        if (party == null || !party.leader.equals(p.getUUID())) { p.sendSystemMessage(red("Only the party leader can lock the party chest.")); return 0; }
        party.chestLocked = locked;
        data.setDirty();
        tellParty(p.server, party, Component.literal("The party chest is now " + (locked ? "locked: only the leader can open it." : "open to all members.")).withStyle(ChatFormatting.YELLOW));
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Party party = GuildData.get(p.server).partyOf(p.getUUID());
        if (party == null) { p.sendSystemMessage(Component.literal("You're not in a party. /party create to start one.").withStyle(ChatFormatting.GRAY)); return 0; }
        GuildData.Guild rg = GuildData.get(p.server).guild(party.guild);
        MutableComponent out = Component.literal("== " + party.name + " (" + party.members.size() + "/" + GuildConfig.general.maxPartySize + ") ==").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(party.registered && rg != null ? "\nRegistered with " + rg.name : "\nNot registered: visit a guild receptionist").withStyle(ChatFormatting.GRAY));
        for (UUID u : party.members) {
            out.append(Component.literal("\n" + name(p.server, u) + (u.equals(party.leader) ? " (leader)" : "")).withStyle(ChatFormatting.WHITE));
        }
        p.sendSystemMessage(out);
        return 1;
    }

    private PartyCommands() {}
}
