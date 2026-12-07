package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record OpenBoardPayload(String boardId, String guild, int capacity, boolean canPartyTake, List<Entry> entries) implements CustomPacketPayload {
    public record Entry(String id, String type, String target, int amount, String rank, String reward, String poster, boolean mine, long msLeft) {}

    public static final Type<OpenBoardPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "open_board"));

    public static final StreamCodec<ByteBuf, OpenBoardPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                ByteBufCodecs.STRING_UTF8.encode(buf, p.boardId);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.guild);
                ByteBufCodecs.VAR_INT.encode(buf, p.capacity);
                ByteBufCodecs.BOOL.encode(buf, p.canPartyTake);
                ByteBufCodecs.VAR_INT.encode(buf, p.entries.size());
                for (Entry en : p.entries) {
                    ByteBufCodecs.STRING_UTF8.encode(buf, en.id());
                    ByteBufCodecs.STRING_UTF8.encode(buf, en.type());
                    ByteBufCodecs.STRING_UTF8.encode(buf, en.target());
                    ByteBufCodecs.VAR_INT.encode(buf, en.amount());
                    ByteBufCodecs.STRING_UTF8.encode(buf, en.rank());
                    ByteBufCodecs.STRING_UTF8.encode(buf, en.reward());
                    ByteBufCodecs.STRING_UTF8.encode(buf, en.poster());
                    ByteBufCodecs.BOOL.encode(buf, en.mine());
                    ByteBufCodecs.VAR_LONG.encode(buf, en.msLeft());
                }
            },
            buf -> {
                String id = ByteBufCodecs.STRING_UTF8.decode(buf);
                String guild = ByteBufCodecs.STRING_UTF8.decode(buf);
                int cap = ByteBufCodecs.VAR_INT.decode(buf);
                boolean party = ByteBufCodecs.BOOL.decode(buf);
                int n = ByteBufCodecs.VAR_INT.decode(buf);
                List<Entry> list = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    list.add(new Entry(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                            ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                            ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                            ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf)));
                }
                return new OpenBoardPayload(id, guild, cap, party, list);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
