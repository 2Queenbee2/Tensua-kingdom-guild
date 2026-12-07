package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.GuildData;
import com.queenbee.kingdomguild.GuildEvents;
import com.queenbee.kingdomguild.GuildService;
import com.queenbee.kingdomguild.bounty.BountyService;
import java.util.UUID;
import com.queenbee.kingdomguild.client.ClientHandlers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

public final class GuildNetwork {
    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("4");
        r.playToClient(OpenCardPayload.TYPE, OpenCardPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openCard(p)));
        r.playToClient(OpenReceptionPayload.TYPE, OpenReceptionPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openReception(p)));
        r.playToClient(OpenTrialPayload.TYPE, OpenTrialPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openTrial(p)));
        r.playToClient(OpenBoardPayload.TYPE, OpenBoardPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openBoard(p)));
        r.playToServer(BoardActionPayload.TYPE, BoardActionPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> {
                    if (!(ctx.player() instanceof ServerPlayer sp)) return;
                    try {
                        UUID board = UUID.fromString(p.boardId()), bounty = UUID.fromString(p.bountyId());
                        if (p.action() == BoardActionPayload.TAKE) BountyService.take(sp, board, bounty, false);
                        else if (p.action() == BoardActionPayload.TAKE_PARTY) BountyService.take(sp, board, bounty, true);
                        else if (p.action() == BoardActionPayload.WITHDRAW) BountyService.withdraw(sp, board, bounty);
                    } catch (IllegalArgumentException ignored) {}
                }));
        r.playToServer(QuoteBountyPayload.TYPE, QuoteBountyPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) BountyService.sendQuote(sp, p.bountyType(), p.target(), p.amount(), p.rank());
                }));
        r.playToClient(BountyQuotePayload.TYPE, BountyQuotePayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.bountyQuote(p)));
        r.playToServer(SignBountyPayload.TYPE, SignBountyPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) BountyService.sign(sp, p.bountyType(), p.target(), p.amount(), p.rank());
                }));
        r.playToServer(RegisterPartyPayload.TYPE, RegisterPartyPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> {
                    if (!(ctx.player() instanceof ServerPlayer sp)) return;
                    UUID visited = GuildEvents.recentGuild(sp);
                    if (visited == null || !visited.toString().equals(p.guildId())) return;
                    GuildData.Guild g = GuildData.get(sp.server).guild(visited);
                    if (g != null) com.queenbee.kingdomguild.PartyCommands.registerAt(sp, g, p.name());
                }));
        r.playToServer(ReceptionActionPayload.TYPE, ReceptionActionPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> {
                    if (!(ctx.player() instanceof ServerPlayer sp)) return;
                    UUID visited = GuildEvents.recentGuild(sp);
                    if (visited == null || !visited.toString().equals(p.guildId())) return; // must have just talked to this guild's receptionist
                    GuildData data = GuildData.get(sp.server);
                    GuildData.Guild g = data.guild(visited);
                    if (g == null) return;
                    switch (p.action()) {
                        case ReceptionActionPayload.JOIN -> GuildService.join(sp, g);
                        case ReceptionActionPayload.REPLACE_CARD -> GuildService.replaceCard(sp);
                        case ReceptionActionPayload.VIEW_CARD -> GuildService.openCard(sp);
                        case ReceptionActionPayload.LEAVE -> GuildService.leave(sp, g);
                        case ReceptionActionPayload.ACCEPT -> BountyService.accept(sp, g);
                        case ReceptionActionPayload.SUBMIT -> BountyService.submit(sp, g);
                        case ReceptionActionPayload.COLLECT -> BountyService.collect(sp);
                        case ReceptionActionPayload.ABANDON -> BountyService.abandon(sp, g);
                        case ReceptionActionPayload.PARTY_DISBAND -> com.queenbee.kingdomguild.PartyCommands.disband(sp);
                        case ReceptionActionPayload.START_TRIAL -> com.queenbee.kingdomguild.TrialService.start(sp);
                        case ReceptionActionPayload.OPEN_TRIAL -> com.queenbee.kingdomguild.TrialService.openScreen(sp, GuildEvents.lastNpcName(sp));
                        case ReceptionActionPayload.PAY_DUES -> com.queenbee.kingdomguild.Dues.pay(sp, g);
                        case ReceptionActionPayload.SET_MAIN -> {
                            if (g.members.contains(sp.getUUID())) {
                                data.member(sp.getUUID()).mainGuild = g.id;
                                data.setDirty();
                                GuildService.refreshName(sp);
                                sp.sendSystemMessage(Component.literal(g.name + " is now your main guild.").withStyle(ChatFormatting.GREEN));
                            }
                        }
                        default -> {}
                    }
                }));
    }

    private GuildNetwork() {}
}
