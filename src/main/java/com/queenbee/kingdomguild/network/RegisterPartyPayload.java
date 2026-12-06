package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record RegisterPartyPayload(String guildId, String name) implements CustomPacketPayload {
    public static final Type<RegisterPartyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "register_party"));
    public static final StreamCodec<ByteBuf, RegisterPartyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, RegisterPartyPayload::guildId,
            ByteBufCodecs.STRING_UTF8, RegisterPartyPayload::name,
            RegisterPartyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
