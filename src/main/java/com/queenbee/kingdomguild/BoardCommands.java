package com.queenbee.kingdomguild;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.queenbee.kingdomguild.bounty.BountyData;
import com.queenbee.kingdomguild.bounty.BountyService;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /board create <guild>, /board remove, /board info - staff, while looking at the board's back wall. */
public final class BoardCommands {

    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("board")
                .requires(s -> s.getPlayer() == null ? s.hasPermission(2) : GuildPermissions.has(s.getPlayer(), GuildPermissions.ADD))
                .then(Commands.literal("create").then(Commands.argument("guild", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(GuildData.get(c.getSource().getServer()).guilds.values().stream().map(g -> g.name), b))
                        .executes(BoardCommands::create)))
                .then(Commands.literal("remove").executes(BoardCommands::remove))
                .then(Commands.literal("info").executes(BoardCommands::info)));
    }

    private static BlockHitResult looked(ServerPlayer p) {
        HitResult hr = p.pick(8.0, 1f, false);
        return hr instanceof BlockHitResult b && hr.getType() == HitResult.Type.BLOCK ? b : null;
    }

    private static int create(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        GuildData.Guild g = GuildData.get(p.server).byName(GuildService.cleanName(StringArgumentType.getString(c, "guild")));
        if (g == null) { p.sendSystemMessage(Component.literal("No guild by that name. See /guild list.").withStyle(ChatFormatting.RED)); return 0; }
        BlockHitResult hit = looked(p);
        if (hit == null) { p.sendSystemMessage(Component.literal("Look at the board's back wall (within 8 blocks).").withStyle(ChatFormatting.RED)); return 0; }
        BountyService.createBoard(p, g, hit.getBlockPos(), hit.getDirection());
        return 1;
    }

    private static BountyData.Board lookedBoard(ServerPlayer p) {
        BlockHitResult hit = looked(p);
        return hit == null ? null : BountyData.get(p.server).boardAt(p.level().dimension().location(), hit.getBlockPos());
    }

    private static int remove(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        BountyData.Board b = lookedBoard(p);
        if (b == null) { p.sendSystemMessage(Component.literal("Look at a bounty board.").withStyle(ChatFormatting.RED)); return 0; }
        BountyService.removeBoard(p, b);
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        BountyData.Board b = lookedBoard(p);
        if (b == null) { p.sendSystemMessage(Component.literal("That isn't a bounty board.").withStyle(ChatFormatting.GRAY)); return 0; }
        GuildData.Guild g = GuildData.get(p.server).guild(b.guild);
        int pinned = BountyData.get(p.server).onBoard(b.id).size();
        p.sendSystemMessage(Component.literal("Bounty board of " + (g == null ? "a deleted guild" : g.name) + ": " + b.width + "x" + b.height + ", " + pinned + "/" + b.capacity() + " bounties pinned.").withStyle(ChatFormatting.GOLD));
        return 1;
    }

    private BoardCommands() {}
}
