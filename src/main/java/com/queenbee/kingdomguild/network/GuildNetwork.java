package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.GuildEvents;
import com.queenbee.kingdomguild.GuildService;
import com.queenbee.kingdomguild.client.ClientHandlers;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class GuildNetwork {
    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(OpenCardPayload.TYPE, OpenCardPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openCard(p)));
        r.playToClient(OpenReceptionPayload.TYPE, OpenReceptionPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ClientHandlers.openReception(p)));
        r.playToServer(ReceptionActionPayload.TYPE, ReceptionActionPayload.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> {
                    if (!(ctx.player() instanceof ServerPlayer sp)) return;
                    if (!GuildEvents.recentlyAtReception(sp)) return;
                    switch (p.action()) {
                        case ReceptionActionPayload.REGISTER -> GuildService.register(sp);
                        case ReceptionActionPayload.REPLACE_CARD -> GuildService.replaceCard(sp);
                        case ReceptionActionPayload.VIEW_CARD -> GuildService.openCard(sp);
                        default -> {}
                    }
                }));
    }

    private GuildNetwork() {}
}
