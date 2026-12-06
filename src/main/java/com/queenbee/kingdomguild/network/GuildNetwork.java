package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.GuildData;
import com.queenbee.kingdomguild.GuildEvents;
import com.queenbee.kingdomguild.GuildService;
import com.queenbee.kingdomguild.client.ClientHandlers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

public final class GuildNetwork {
    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("2");
        r.playToClient(OpenCardPayload.TYPE, OpenCardPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openCard(p)));
        r.playToClient(OpenReceptionPayload.TYPE, OpenReceptionPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openReception(p)));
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
