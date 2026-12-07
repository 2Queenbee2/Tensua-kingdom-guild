package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record OpenCardPayload(String name, String kingdom, String guild, String rank, int rankColor, int exp, int nextExp, String nextRank, String quest, String questProgress, String party)
        implements CustomPacketPayload {
    public static final Type<OpenCardPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "open_card"));

    public static final StreamCodec<ByteBuf, OpenCardPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                ByteBufCodecs.STRING_UTF8.encode(buf, p.name);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.kingdom);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.guild);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.rank);
                ByteBufCodecs.INT.encode(buf, p.rankColor);
                ByteBufCodecs.INT.encode(buf, p.exp);
                ByteBufCodecs.INT.encode(buf, p.nextExp);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.nextRank);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.quest);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.questProgress);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.party);
            },
            buf -> new OpenCardPayload(
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.INT.decode(buf), ByteBufCodecs.INT.decode(buf), ByteBufCodecs.INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
