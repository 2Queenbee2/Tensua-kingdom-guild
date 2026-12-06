package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** The trial screen: receptionist's speech, the conditions checklist, fee, and whether it can start now. */
public record OpenTrialPayload(String rank, String npcName, String message, List<Req> reqs, String fee,
                               int cooldownHours, int minutes, boolean canStart) implements CustomPacketPayload {
    public record Req(String label, boolean met) {}

    public static final Type<OpenTrialPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "open_trial"));

    public static final StreamCodec<ByteBuf, OpenTrialPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                ByteBufCodecs.STRING_UTF8.encode(buf, p.rank);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.npcName);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.message);
                ByteBufCodecs.VAR_INT.encode(buf, p.reqs.size());
                for (Req r : p.reqs) { ByteBufCodecs.STRING_UTF8.encode(buf, r.label()); ByteBufCodecs.BOOL.encode(buf, r.met()); }
                ByteBufCodecs.STRING_UTF8.encode(buf, p.fee);
                ByteBufCodecs.VAR_INT.encode(buf, p.cooldownHours);
                ByteBufCodecs.VAR_INT.encode(buf, p.minutes);
                ByteBufCodecs.BOOL.encode(buf, p.canStart);
            },
            buf -> {
                String rank = ByteBufCodecs.STRING_UTF8.decode(buf);
                String npc = ByteBufCodecs.STRING_UTF8.decode(buf);
                String msg = ByteBufCodecs.STRING_UTF8.decode(buf);
                int n = ByteBufCodecs.VAR_INT.decode(buf);
                List<Req> reqs = new ArrayList<>();
                for (int i = 0; i < n; i++) reqs.add(new Req(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.BOOL.decode(buf)));
                return new OpenTrialPayload(rank, npc, msg, reqs, ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf));
            });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
