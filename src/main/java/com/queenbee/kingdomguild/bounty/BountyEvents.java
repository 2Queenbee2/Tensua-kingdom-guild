package com.queenbee.kingdomguild.bounty;

import com.queenbee.kingdomguild.GuildData;
import com.queenbee.kingdomguild.GuildPermissions;
import com.queenbee.kingdomguild.item.BountyPaperItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

public final class BountyEvents {

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)   // still works where claim mods (FTB Chunks, Flan) block clicks
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel().isClientSide()) {
            // still cancel on the client so nothing else happens (doors, chests...) - the server decides the rest
            return;
        }
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Level level = e.getLevel();
        BountyData data = BountyData.get(p.server);
        BountyData.Board board = data.boardAt(level.dimension().location(), e.getPos());
        if (board == null) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getHand() != InteractionHand.MAIN_HAND) return;
        BoardVisuals.markDirty(board.id); // also repairs papers for boards made before they were shown

        ItemStack held = p.getMainHandItem();
        if (BountyPaperItem.isPaper(held)) {
            String st = BountyPaperItem.state(held);
            if (BountyPaperItem.SIGNED.equals(st)) { BountyService.pin(p, board, held); return; }
            if (BountyPaperItem.TAKEN.equals(st)) { returnToBoard(p, board, held); return; }
        }
        BountyService.openBoard(p, board);
    }

    /** A taken (not yet accepted) paper can be put back on its guild's board. */
    private static void returnToBoard(ServerPlayer p, BountyData.Board board, ItemStack paper) {
        BountyData data = BountyData.get(p.server);
        UUID id = BountyPaperItem.bountyId(paper);
        BountyData.Bounty b = id == null ? null : data.bounties.get(id);
        if (b == null || !b.guild.equals(board.guild)) { p.sendSystemMessage(Component.literal("This paper belongs to another guild's board.").withStyle(ChatFormatting.RED)); return; }
        if (data.onBoard(board.id).size() >= board.capacity()) { p.sendSystemMessage(Component.literal("This board is full.").withStyle(ChatFormatting.RED)); return; }
        b.state = BountyData.State.OPEN;
        b.board = board.id;
        b.slot = -1;
        BoardVisuals.markDirty(board.id);
        b.holder = null;
        b.holderName = "";
        data.setDirty();
        paper.shrink(1);
        p.sendSystemMessage(Component.literal("You put the bounty back on the board.").withStyle(ChatFormatting.YELLOW));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof Level level) || level.isClientSide()) return;
        if (!(e.getPlayer() instanceof ServerPlayer p)) return;
        BountyData data = BountyData.get(p.server);
        BountyData.Board board = data.boardAt(level.dimension().location(), e.getPos());
        if (board == null) return;
        if (!GuildPermissions.has(p, GuildPermissions.ADD)) {
            e.setCanceled(true);
            p.sendSystemMessage(Component.literal("This is a guild bounty board.").withStyle(ChatFormatting.RED));
            return;
        }
        if (!p.isShiftKeyDown()) {
            e.setCanceled(true);
            p.sendSystemMessage(Component.literal("Sneak while breaking to remove this bounty board, or use /board remove.").withStyle(ChatFormatting.YELLOW));
            return;
        }
        BountyService.removeBoard(p, board);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide()) return;
        if (e.getEntity().getServer() != null) com.queenbee.kingdomguild.TrialService.onDeath(e.getEntity(), e.getEntity().getServer());
        if (e.getEntity() instanceof ServerPlayer deadPlayer) EscortService.onDeath(deadPlayer);
        Entity src = e.getSource().getEntity();
        if (src instanceof Projectile proj) src = proj.getOwner();
        // kills by a player's tamed monsters, summons and subordinates count for their owner
        if (src instanceof net.minecraft.world.entity.OwnableEntity own && own.getOwner() instanceof ServerPlayer owner) src = owner;
        if (src instanceof ServerPlayer p) BountyService.onKill(p, e.getEntity().getType());
    }

    /** Clicking a pinned paper works like clicking the board; the frames can't be broken or turned. */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)   // still works where claim mods (FTB Chunks, Flan) block clicks
    public static void onFrameInteract(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof net.minecraft.world.entity.decoration.ItemFrame frame)) return;
        UUID boardId = BoardVisuals.boardOf(frame);
        if (boardId == null) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p)) return;
        BountyData.Board board = BountyData.get(p.server).boards.get(boardId);
        if (board == null) { frame.discard(); return; }
        ItemStack held = p.getMainHandItem();
        if (BountyPaperItem.isPaper(held)) {
            String st = BountyPaperItem.state(held);
            if (BountyPaperItem.SIGNED.equals(st)) { BountyService.pin(p, board, held); return; }
            if (BountyPaperItem.TAKEN.equals(st)) { returnToBoard(p, board, held); return; }
        }
        BountyService.openBoard(p, board);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)   // still works where claim mods (FTB Chunks, Flan) block clicks
    public static void onFrameAttack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent e) {
        if (e.getTarget() instanceof net.minecraft.world.entity.decoration.ItemFrame frame && BoardVisuals.boardOf(frame) != null) e.setCanceled(true);
    }

    /** Trial bosses: only the challenger can hurt them. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide()) return;
        Entity attacker = e.getSource().getEntity();
        if (attacker instanceof Projectile proj) attacker = proj.getOwner();
        if (com.queenbee.kingdomguild.TrialService.blockDamage(e.getEntity(), attacker)) e.setCanceled(true);
    }

    /** A trial boss left over from before a restart is removed when it loads. */
    @SubscribeEvent
    public static void onJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (!e.getLevel().isClientSide() && e.loadedFromDisk() && com.queenbee.kingdomguild.TrialService.isOrphanBoss(e.getEntity())) e.setCanceled(true);
    }

    private static int tick;

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        if (tick % 20 == 0) { BoardVisuals.tick(e.getServer()); com.queenbee.kingdomguild.TrialService.tick(e.getServer()); }
        if (tick % 200 == 0) { BountyService.expire(e.getServer()); AutoBounties.tick(e.getServer()); }
        if (++tick % 40 != 0) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            if (!BountyData.get(e.getServer()).heldBy(p.getUUID()).isEmpty()) BountyService.updateGather(p);
            BountyService.syncPapers(p);
        }
    }

    private BountyEvents() {}
}
