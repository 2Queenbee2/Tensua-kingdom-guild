package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record OpenReceptionPayload(String npcName, String guild, boolean registered, boolean hasCard, String regFee, String cardFee)
        implements CustomPacketPayload {
    public static final Type<OpenReceptionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "open_reception"));

    public static final StreamCodec<ByteBuf, OpenReceptionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, OpenReceptionPayload::npcName,
            ByteBufCodecs.STRING_UTF8, OpenReceptionPayload::guild,
            ByteBufCodecs.BOOL, OpenReceptionPayload::registered,
            ByteBufCodecs.BOOL, OpenReceptionPayload::hasCard,
            ByteBufCodecs.STRING_UTF8, OpenReceptionPayload::regFee,
            ByteBufCodecs.STRING_UTF8, OpenReceptionPayload::cardFee,
            OpenReceptionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
