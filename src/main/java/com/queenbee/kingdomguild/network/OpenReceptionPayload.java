package com.queenbee.kingdomguild.network;

import com.queenbee.kingdomguild.KingdomGuild;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record OpenReceptionPayload(String guildId, String npcName, String guild, int level, int members, int maxMembers,
                                   boolean isMember, boolean isMain, boolean isMaster, boolean licensed, boolean hasCard,
                                   String regFee, String cardFee,
                                   boolean canAccept, boolean canSubmit, boolean hasActive, int deliveries,
                                   boolean inParty, boolean partyLeader, boolean partyRegisteredHere, String trial,
                                   String currentGuild, String transferCost, String joinBlock, String dues) implements CustomPacketPayload {
    public static final Type<OpenReceptionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "open_reception"));

    public static final StreamCodec<ByteBuf, OpenReceptionPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                ByteBufCodecs.STRING_UTF8.encode(buf, p.guildId);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.npcName);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.guild);
                ByteBufCodecs.VAR_INT.encode(buf, p.level);
                ByteBufCodecs.VAR_INT.encode(buf, p.members);
                ByteBufCodecs.VAR_INT.encode(buf, p.maxMembers);
                ByteBufCodecs.BOOL.encode(buf, p.isMember);
                ByteBufCodecs.BOOL.encode(buf, p.isMain);
                ByteBufCodecs.BOOL.encode(buf, p.isMaster);
                ByteBufCodecs.BOOL.encode(buf, p.licensed);
                ByteBufCodecs.BOOL.encode(buf, p.hasCard);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.regFee);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.cardFee);
                ByteBufCodecs.BOOL.encode(buf, p.canAccept);
                ByteBufCodecs.BOOL.encode(buf, p.canSubmit);
                ByteBufCodecs.BOOL.encode(buf, p.hasActive);
                ByteBufCodecs.VAR_INT.encode(buf, p.deliveries);
                ByteBufCodecs.BOOL.encode(buf, p.inParty);
                ByteBufCodecs.BOOL.encode(buf, p.partyLeader);
                ByteBufCodecs.BOOL.encode(buf, p.partyRegisteredHere);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.trial);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.currentGuild);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.transferCost);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.joinBlock);
                ByteBufCodecs.STRING_UTF8.encode(buf, p.dues);
            },
            buf -> new OpenReceptionPayload(
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
