package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record BoardActionPayload(String boardId, String bountyId, int action) implements CustomPacketPayload {
    public static final int TAKE = 1, WITHDRAW = 2, TAKE_PARTY = 3;
    public static final Type<BoardActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "board_action"));
    public static final StreamCodec<ByteBuf, BoardActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, BoardActionPayload::boardId,
            ByteBufCodecs.STRING_UTF8, BoardActionPayload::bountyId,
            ByteBufCodecs.VAR_INT, BoardActionPayload::action,
            BoardActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
