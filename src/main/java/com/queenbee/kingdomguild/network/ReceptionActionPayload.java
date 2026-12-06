package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> server: a button pressed in the reception screen. */
public record ReceptionActionPayload(int action) implements CustomPacketPayload {
    public static final int REGISTER = 1, REPLACE_CARD = 2, VIEW_CARD = 3;

    public static final Type<ReceptionActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "reception_action"));
    public static final StreamCodec<ByteBuf, ReceptionActionPayload> CODEC =
            ByteBufCodecs.VAR_INT.map(ReceptionActionPayload::new, ReceptionActionPayload::action);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
