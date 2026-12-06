package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** type: 0 = hunt, 1 = gather */
public record SignBountyPayload(int bountyType, String target, int amount, String rank) implements CustomPacketPayload {
    public static final Type<SignBountyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "sign_bounty"));
    public static final StreamCodec<ByteBuf, SignBountyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SignBountyPayload::bountyType,
            ByteBufCodecs.STRING_UTF8, SignBountyPayload::target,
            ByteBufCodecs.VAR_INT, SignBountyPayload::amount,
            ByteBufCodecs.STRING_UTF8, SignBountyPayload::rank,
            SignBountyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
