package com.queenbee.kingdomguild.bounty;

import com.queenbee.kingdomguild.GuildData;
import com.queenbee.kingdomguild.item.BountyPaperItem;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Escort duty: a guard accepts, the poster runs /escort start, the guard is teleported to them and must stay
 * close for the bought time. Poster or guard death fails it (back on the board, guard sent back);
 * the poster can end it early and still pays. The timer only runs while both are online and together.
 */
public final class EscortService {
    private static final Map<UUID, Integer> outOfRange = new HashMap<>();   // guard -> seconds spent too far away
    private static final Map<String, Integer> countdown = new HashMap<>();  // bounty id -> seconds until the guard is teleported
    private static final int COUNTDOWN = 5;

    private static void title(ServerPlayer p, String big, String small, ChatFormatting color) {
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(0, 25, 5));
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(Component.literal(small).withStyle(ChatFormatting.WHITE)));
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.literal(big).withStyle(color, ChatFormatting.BOLD)));
    }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("protect")
                .executes(c -> { status(c.getSource().getPlayerOrException()); return 1; })
                .then(Commands.literal("start").executes(c -> { start(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("end").executes(c -> { end(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("status").executes(c -> { status(c.getSource().getPlayerOrException()); return 1; })));
    }

    private static Component gold(String s) { return Component.literal(s).withStyle(ChatFormatting.GOLD); }
    private static Component red(String s) { return Component.literal(s).withStyle(ChatFormatting.RED); }

    private static BountyData.Bounty asPoster(MinecraftServer server, UUID u) {
        for (BountyData.Bounty b : BountyData.get(server).bounties.values())
            if (b.type == BountyData.Type.ESCORT && u.equals(b.poster) && b.state == BountyData.State.ACTIVE) return b;
        return null;
    }

    private static BountyData.Bounty asGuard(MinecraftServer server, UUID u) {
        for (BountyData.Bounty b : BountyData.get(server).bounties.values())
            if (b.type == BountyData.Type.ESCORT && u.equals(b.holder) && (b.state == BountyData.State.ACTIVE)) return b;
        return null;
    }

    private static void updatePaper(ServerPlayer holder, BountyData.Bounty b, boolean remove) {
        if (holder == null) return;
        Inventory inv = holder.getInventory();
        GuildData.Guild g = GuildData.get(holder.server).guild(b.guild);
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (BountyPaperItem.isPaper(s) && b.id.equals(BountyPaperItem.bountyId(s))) {
                if (remove) inv.setItem(i, ItemStack.EMPTY);
                else BountyPaperItem.writeFrom(s, b, g == null ? "" : g.name);
                return;
            }
        }
    }

    static void start(ServerPlayer poster) {
        BountyData.Bounty b = asPoster(poster.server, poster.getUUID());
        if (b == null) { poster.sendSystemMessage(red("You don't have an accepted protection bounty waiting.")); return; }
        if (b.running) { poster.sendSystemMessage(red("Your protection job is already running: " + BountyData.Bounty.left(b.escortLeft) + " left.")); return; }
        ServerPlayer guard = poster.server.getPlayerList().getPlayer(b.holder);
        if (guard == null) { poster.sendSystemMessage(red(b.holderName + " is offline right now.")); return; }
        if (countdown.containsKey(b.id)) { poster.sendSystemMessage(red(b.holderName + " is already on the way.")); return; }
        countdown.put(b.id, COUNTDOWN);
        title(guard, "Teleporting in " + COUNTDOWN, "to " + b.posterName + " for your protection job", ChatFormatting.GOLD);
        guard.sendSystemMessage(gold("⚔ " + b.posterName + " started the protection job. You'll be teleported to them in " + COUNTDOWN + " seconds."));
        poster.sendSystemMessage(gold("⚔ " + b.holderName + " will be teleported to you in " + COUNTDOWN + " seconds."));
    }

    /** End of the countdown: teleport the guard and start the clock. */
    private static void arrive(MinecraftServer server, BountyData.Bounty b) {
        ServerPlayer guard = server.getPlayerList().getPlayer(b.holder);
        ServerPlayer poster = b.poster == null ? null : server.getPlayerList().getPlayer(b.poster);
        if (guard == null || poster == null) {
            if (poster != null) poster.sendSystemMessage(red(b.holderName + " went offline. Run /protect start again when they're back."));
            if (guard != null) guard.sendSystemMessage(red(b.posterName + " went offline, so the teleport was cancelled."));
            return;
        }
        b.retDim = guard.level().dimension().location().toString();
        b.retX = guard.getX(); b.retY = guard.getY(); b.retZ = guard.getZ();
        b.running = true;
        b.startBy = 0;
        b.escortLeft = b.amount * 60_000L;
        BountyData.get(poster.server).setDirty();
        guard.teleportTo(poster.serverLevel(), poster.getX(), poster.getY(), poster.getZ(), poster.getYRot(), poster.getXRot());
        title(guard, "Protect " + b.posterName, "Stay within " + com.queenbee.kingdomguild.GuildConfig.bounties.escortLeashBlocks + " blocks for " + b.amount + " minutes", ChatFormatting.GOLD);
        guard.sendSystemMessage(gold("⚔ Protection job started! Stay within " + com.queenbee.kingdomguild.GuildConfig.bounties.escortLeashBlocks + " blocks of "
                + b.posterName + " for " + b.amount + " minutes. Guard against: " + b.note));
        poster.sendSystemMessage(gold("⚔ Protection job started. " + b.holderName + " is guarding you for " + b.amount + " minutes. Use /protect end to finish early (they're still paid)."));
    }

    static void end(ServerPlayer poster) {
        BountyData.Bounty b = asPoster(poster.server, poster.getUUID());
        if (b == null || !b.running) { poster.sendSystemMessage(red("You don't have a running protection job.")); return; }
        complete(poster.server, b, "ended early by " + b.posterName);
    }

    static void status(ServerPlayer p) {
        BountyData.Bounty b = asPoster(p.server, p.getUUID());
        if (b == null) b = asGuard(p.server, p.getUUID());
        if (b == null) { p.sendSystemMessage(red("You're not in a protection job.")); return; }
        String who = p.getUUID().equals(b.poster) ? "Guard: " + b.holderName : "Protecting: " + b.posterName;
        String state = b.running ? BountyData.Bounty.left(b.escortLeft) + " of guarding left"
                : "waiting for /protect start (" + BountyData.Bounty.left(Math.max(0, b.startBy - System.currentTimeMillis())) + " left)";
        p.sendSystemMessage(gold("Protection (" + b.amount + "m, " + b.targetName + "). " + who + ". " + state + "."));
    }

    private static void complete(MinecraftServer server, BountyData.Bounty b, String why) {
        b.running = false;
        b.escortLeft = 0;
        b.state = BountyData.State.COMPLETE;
        BountyData.get(server).setDirty();
        ServerPlayer guard = server.getPlayerList().getPlayer(b.holder);
        ServerPlayer poster = b.poster == null ? null : server.getPlayerList().getPlayer(b.poster);
        updatePaper(guard, b, false);
        if (guard != null) guard.sendSystemMessage(gold("⚔ Protection job complete (" + why + ")! Hand the paper to the receptionist for your reward."));
        if (poster != null) poster.sendSystemMessage(gold("⚔ Your protection job is complete (" + why + "). Thanks for using the guild."));
    }

    /** Back on the board (or refunded if the boards are full); the guard's paper is taken back. */
    private static void fail(MinecraftServer server, BountyData.Bounty b, String why, boolean sendGuardBack) {
        ServerPlayer guard = server.getPlayerList().getPlayer(b.holder);
        ServerPlayer poster = b.poster == null ? null : server.getPlayerList().getPlayer(b.poster);
        if (guard != null && sendGuardBack && b.running && !b.retDim.isEmpty()) {
            ServerLevel lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(b.retDim)));
            if (lvl != null) guard.teleportTo(lvl, b.retX, b.retY, b.retZ, guard.getYRot(), guard.getXRot());
        }
        updatePaper(guard, b, true);
        outOfRange.remove(b.holder);
        countdown.remove(b.id);
        boolean back = BountyService.requeue(server, b);
        if (!back) BountyService.refundToPoster(server, b, "the protection job failed and the boards are full");
        String where = back ? " It's back on the board." : " The boards were full, so the reward went back to its poster.";
        if (guard != null) guard.sendSystemMessage(red("Protection job failed: " + why + "." + where));
        if (poster != null) poster.sendSystemMessage(red("Your protection job failed: " + why + "." + where));
    }

    /** Called when any player dies. */
    public static void onDeath(ServerPlayer dead) {
        MinecraftServer server = dead.server;
        BountyData.Bounty asPoster = asPoster(server, dead.getUUID());
        if (asPoster != null && asPoster.running) { fail(server, asPoster, asPoster.posterName + " died", true); return; }
        BountyData.Bounty asGuard = asGuard(server, dead.getUUID());
        if (asGuard != null && asGuard.running) fail(server, asGuard, asGuard.holderName + " died", false);
    }

    /** Every second. */
    public static void tick(MinecraftServer server) {
        BountyData data = BountyData.get(server);
        long now = System.currentTimeMillis();
        int leash = Math.max(8, com.queenbee.kingdomguild.GuildConfig.bounties.escortLeashBlocks);
        for (BountyData.Bounty b : new ArrayList<>(data.bounties.values())) {
            if (b.type != BountyData.Type.ESCORT || b.state != BountyData.State.ACTIVE) continue;
            if (!b.running) {
                Integer secs = countdown.get(b.id);
                if (secs != null) {
                    secs--;
                    if (secs <= 0) { countdown.remove(b.id); arrive(server, b); }
                    else {
                        countdown.put(b.id, secs);
                        ServerPlayer g = server.getPlayerList().getPlayer(b.holder);
                        if (g != null) title(g, "Teleporting in " + secs, "to " + b.posterName + " for your protection job", ChatFormatting.GOLD);
                    }
                    continue;
                }
                if (b.startBy > 0 && now > b.startBy) fail(server, b, b.posterName + " didn't start it in time", false);
                continue;
            }
            ServerPlayer guard = server.getPlayerList().getPlayer(b.holder);
            ServerPlayer poster = b.poster == null ? null : server.getPlayerList().getPlayer(b.poster);
            if (guard == null || poster == null || guard.isDeadOrDying() || poster.isDeadOrDying()) continue;   // paused
            boolean sameWorld = guard.level() == poster.level();
            double dist = sameWorld ? guard.distanceTo(poster) : Double.MAX_VALUE;
            if (dist > leash) {
                int secs = outOfRange.merge(guard.getUUID(), 1, Integer::sum);
                if (secs == 1) guard.sendSystemMessage(red("Stay with " + b.posterName + "! Get back within " + leash + " blocks."));
                if (secs >= 4) {
                    guard.teleportTo(poster.serverLevel(), poster.getX(), poster.getY(), poster.getZ(), guard.getYRot(), guard.getXRot());
                    guard.sendSystemMessage(red("You were pulled back to " + b.posterName + "."));
                    outOfRange.remove(guard.getUUID());
                }
                continue;   // no time counts while apart
            }
            outOfRange.remove(guard.getUUID());
            b.escortLeft -= 1000;
            data.setDirty();
            if (b.escortLeft <= 0) complete(server, b, "time's up");
            else if (b.escortLeft % 60_000 == 0) guard.displayClientMessage(Component.literal("Protection: " + BountyData.Bounty.left(b.escortLeft) + " left").withStyle(ChatFormatting.GOLD), true);
        }
    }

    private EscortService() {}
}
