package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server's answer: info lines for the writing screen, and the problem stopping the bounty ("" = ready to sign). */
public record BountyQuotePayload(List<String> lines, String problem) implements CustomPacketPayload {
    public static final Type<BountyQuotePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "bounty_quote"));
    public static final StreamCodec<ByteBuf, BountyQuotePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), BountyQuotePayload::lines,
            ByteBufCodecs.STRING_UTF8, BountyQuotePayload::problem,
            BountyQuotePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
