package com.queenbee.kingdomguild;

import com.queenbee.kingdomguild.item.GuildCardItem;
import com.queenbee.kingdomguild.network.OpenCardPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Shared guild logic: ranks, registration, cards, fees and the guild tag. */
public final class GuildService {

    // ---------- ranks ----------

    public static List<GuildConfig.RankDef> ranks() { return GuildConfig.ranks.ranks; }

    /** Index into ranks() for this member. */
    public static int rankIndex(GuildData.Member m) {
        List<GuildConfig.RankDef> r = ranks();
        if (m != null && m.trialRank != null && !m.trialRank.isEmpty()) {
            for (int i = 0; i < r.size(); i++) if (r.get(i).trial && r.get(i).id.equalsIgnoreCase(m.trialRank)) return i;
        }
        int best = 0;
        int exp = m == null ? 0 : m.exp;
        for (int i = 0; i < r.size(); i++) {
            GuildConfig.RankDef d = r.get(i);
            if (!d.trial && exp >= d.exp) best = i;
        }
        return best;
    }

    public static GuildConfig.RankDef rank(GuildData.Member m) { return ranks().get(rankIndex(m)); }

    /** Name of the next EXP rank, or "" at the top. */
    public static String nextRankId(GuildData.Member m) {
        List<GuildConfig.RankDef> r = ranks();
        int idx = rankIndex(m);
        if (r.get(idx).trial) return "";
        for (int i = idx + 1; i < r.size(); i++) if (!r.get(i).trial) return r.get(i).id;
        return "";
    }

    /** EXP needed for the next EXP rank, or -1 if the member is at the top EXP rank (or above). */
    public static int nextExp(GuildData.Member m) {
        List<GuildConfig.RankDef> r = ranks();
        int idx = rankIndex(m);
        if (r.get(idx).trial) return -1;
        for (int i = idx + 1; i < r.size(); i++) if (!r.get(i).trial) return r.get(i).exp;
        return -1;
    }

    public static ChatFormatting color(String name, ChatFormatting fallback) {
        ChatFormatting f = name == null ? null : ChatFormatting.getByName(name);
        return f != null && f.isColor() ? f : fallback;
    }

    // ---------- guild names ----------

    public static String guildName(ServerPlayer p) {
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        if (k.isPresent()) {
            String n = GuildData.get(p.server).kingdomGuildNames.get(k.get().id());
            if (n != null && !n.isBlank()) return n;
        }
        return GuildConfig.general.defaultGuildName;
    }

    /** The prefix shown before the player's name, or null when they are not a guild member. */
    public static MutableComponent tag(ServerPlayer p) {
        if (!GuildConfig.general.showGuildTag) return null;
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) return null;
        ChatFormatting tagColor = color(GuildConfig.general.guildTagColor, ChatFormatting.GOLD);
        MutableComponent c = Component.literal("[").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(guildName(p)).withStyle(tagColor));
        if (GuildConfig.general.showRankInTag) {
            GuildConfig.RankDef r = rank(m);
            c.append(Component.literal(" " + r.id).withStyle(color(r.color, ChatFormatting.WHITE)));
        }
        return c.append(Component.literal("] ").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** Key that changes whenever the tag would look different. */
    public static String tagKey(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered || !GuildConfig.general.showGuildTag) return "";
        return guildName(p) + "|" + rankIndex(m) + "|" + GuildConfig.general.showRankInTag + "|" + GuildConfig.general.guildTagColor;
    }

    public static void refreshName(ServerPlayer p) {
        p.refreshDisplayName();
        p.refreshTabListName();
    }

    // ---------- fees ----------

    public static String feeText(GuildConfig.Fee fee) {
        if (fee == null || fee.isFree()) return "Free";
        Item item = feeItem(fee);
        return fee.count + "x " + (item == Items.AIR ? fee.item : item.getDescription().getString());
    }

    private static Item feeItem(GuildConfig.Fee fee) {
        ResourceLocation id = ResourceLocation.tryParse(fee.item);
        return id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
    }

    /** Takes the fee from the player's inventory. Returns false (and takes nothing) if they can't pay. */
    public static boolean takeFee(ServerPlayer p, GuildConfig.Fee fee) {
        if (fee == null || fee.isFree() || p.isCreative()) return true;
        Item item = feeItem(fee);
        if (item == Items.AIR) return true;
        Inventory inv = p.getInventory();
        int have = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) have += s.getCount();
        }
        if (have < fee.count) return false;
        int left = fee.count;
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
            }
        }
        inv.setChanged();
        return true;
    }

    // ---------- cards ----------

    public static boolean hasOwnCard(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof GuildCardItem && p.getUUID().equals(GuildCardItem.owner(s))) return true;
        }
        return false;
    }

    public static void giveCard(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).member(p.getUUID());
        ItemStack card = GuildCardItem.create(p.getUUID(), p.getGameProfile().getName(), rankIndex(m));
        if (!p.getInventory().add(card)) p.drop(card, false);
    }

    /** Keeps the rank shown on the player's own cards up to date. */
    public static void updateCards(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null) return;
        int idx = rankIndex(m);
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof GuildCardItem && p.getUUID().equals(GuildCardItem.owner(s)) && GuildCardItem.rankIndex(s) != idx) {
                GuildCardItem.setRankIndex(s, idx);
            }
        }
    }

    public static void openCard(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) {
            p.sendSystemMessage(Component.literal("You are not a guild member. Visit a guild receptionist to register.").withStyle(ChatFormatting.RED));
            return;
        }
        GuildConfig.RankDef r = rank(m);
        String kingdom = KingdomsBridge.of(p.getUUID()).map(KingdomsBridge.KingdomInfo::name).orElse("No kingdom");
        Integer color = color(r.color, ChatFormatting.WHITE).getColor();
        PacketDistributor.sendToPlayer(p, new OpenCardPayload(p.getGameProfile().getName(), kingdom, guildName(p),
                r.id, color == null ? 0xFFFFFF : color, m.exp, nextExp(m), nextRankId(m)));
    }

    // ---------- registration ----------

    public static void register(ServerPlayer p) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(p.getUUID());
        if (m.registered) { p.sendSystemMessage(Component.literal("You are already a guild member.").withStyle(ChatFormatting.YELLOW)); return; }
        if (GuildConfig.general.requireKingdomToRegister && KingdomsBridge.of(p.getUUID()).isEmpty()) {
            p.sendSystemMessage(Component.literal("You must belong to a kingdom to join the guild.").withStyle(ChatFormatting.RED));
            return;
        }
        if (!takeFee(p, GuildConfig.general.registrationFee)) {
            p.sendSystemMessage(Component.literal("You need " + feeText(GuildConfig.general.registrationFee) + " to register.").withStyle(ChatFormatting.RED));
            return;
        }
        m.registered = true;
        data.setDirty();
        giveCard(p);
        refreshName(p);
        p.sendSystemMessage(Component.literal("Welcome to the " + guildName(p) + "! You start at rank " + rank(m).id + ".").withStyle(ChatFormatting.GREEN));
    }

    public static void replaceCard(ServerPlayer p) {
        GuildData.Member m = GuildData.get(p.server).peek(p.getUUID());
        if (m == null || !m.registered) { p.sendSystemMessage(Component.literal("You are not a guild member.").withStyle(ChatFormatting.RED)); return; }
        if (hasOwnCard(p)) { p.sendSystemMessage(Component.literal("You already carry your Guild Card.").withStyle(ChatFormatting.YELLOW)); return; }
        if (!takeFee(p, GuildConfig.general.replacementCardFee)) {
            p.sendSystemMessage(Component.literal("A replacement card costs " + feeText(GuildConfig.general.replacementCardFee) + ".").withStyle(ChatFormatting.RED));
            return;
        }
        giveCard(p);
        p.sendSystemMessage(Component.literal("Here is your new Guild Card.").withStyle(ChatFormatting.GREEN));
    }

    public static void addExp(ServerPlayer p, int amount) {
        GuildData data = GuildData.get(p.server);
        GuildData.Member m = data.member(p.getUUID());
        int before = rankIndex(m);
        m.exp = Math.max(0, m.exp + amount);
        data.setDirty();
        int after = rankIndex(m);
        if (after > before && m.registered) {
            GuildConfig.RankDef r = rank(m);
            p.sendSystemMessage(Component.literal("Guild rank up! You are now rank ")
                    .withStyle(ChatFormatting.GREEN)
                    .append(Component.literal(r.id).withStyle(color(r.color, ChatFormatting.WHITE), ChatFormatting.BOLD)));
        }
        updateCards(p);
        refreshName(p);
    }

    public static boolean isMember(UUID id, net.minecraft.server.MinecraftServer server) {
        GuildData.Member m = GuildData.get(server).peek(id);
        return m != null && m.registered;
    }

    private GuildService() {}
}
