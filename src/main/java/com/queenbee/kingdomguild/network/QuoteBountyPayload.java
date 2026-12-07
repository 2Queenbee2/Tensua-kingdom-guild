package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client asks for a live price check while writing a bounty. type: 0 = hunt, 1 = gather */
public record QuoteBountyPayload(int bountyType, String target, int amount, String rank) implements CustomPacketPayload {
    public static final Type<QuoteBountyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "quote_bounty"));
    public static final StreamCodec<ByteBuf, QuoteBountyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, QuoteBountyPayload::bountyType,
            ByteBufCodecs.STRING_UTF8, QuoteBountyPayload::target,
            ByteBufCodecs.VAR_INT, QuoteBountyPayload::amount,
            ByteBufCodecs.STRING_UTF8, QuoteBountyPayload::rank,
            QuoteBountyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
