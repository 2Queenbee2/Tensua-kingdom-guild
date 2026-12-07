package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: a button pressed in the reception screen of one guild. */
public record ReceptionActionPayload(String guildId, int action) implements CustomPacketPayload {
    public static final int JOIN = 1, REPLACE_CARD = 2, VIEW_CARD = 3, LEAVE = 4, SET_MAIN = 5,
            ACCEPT = 6, SUBMIT = 7, COLLECT = 8, ABANDON = 9, PARTY_DISBAND = 11, START_TRIAL = 12, OPEN_TRIAL = 13, PAY_DUES = 14;

    public static final Type<ReceptionActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "reception_action"));
    public static final StreamCodec<ByteBuf, ReceptionActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ReceptionActionPayload::guildId,
            ByteBufCodecs.VAR_INT, ReceptionActionPayload::action,
            ReceptionActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
