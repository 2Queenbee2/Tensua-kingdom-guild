package com.queenbee.kingdomguild.item;

import com.queenbee.kingdomguild.GuildConfig;
import com.queenbee.kingdomguild.GuildService;
import com.queenbee.kingdomguild.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/** Soulbound Guild Card. Bound to one player; the texture changes with their rank. */
public class GuildCardItem extends Item {
    private static final String ROOT = "kingdom_guild";

    public GuildCardItem(Properties props) { super(props); }

    public static ItemStack create(UUID owner, String ownerName, int rankIndex) {
        ItemStack s = new ItemStack(ModItems.GUILD_CARD.get());
        CompoundTag t = new CompoundTag();
        t.putUUID("owner", owner);
        t.putString("ownerName", ownerName);
        t.putInt("rank", rankIndex);
        write(s, t);
        return s;
    }

    private static CompoundTag read(ItemStack s) {
        return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(ROOT);
    }

    private static void write(ItemStack s, CompoundTag data) {
        CompoundTag root = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        root.put(ROOT, data);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
    }

    public static UUID owner(ItemStack s) {
        CompoundTag t = read(s);
        return t.hasUUID("owner") ? t.getUUID("owner") : null;
    }

    public static String ownerName(ItemStack s) { return read(s).getString("ownerName"); }

    public static int rankIndex(ItemStack s) { return read(s).getInt("rank"); }

    public static void setRankIndex(ItemStack s, int idx) {
        CompoundTag t = read(s);
        t.putInt("rank", idx);
        write(s, t);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack s = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp) {
            UUID owner = owner(s);
            if (owner == null) {
                sp.sendSystemMessage(Component.literal("This card is blank. Get yours from a guild receptionist.").withStyle(ChatFormatting.GRAY));
            } else if (!owner.equals(sp.getUUID())) {
                sp.sendSystemMessage(Component.literal("This Guild Card belongs to " + ownerName(s) + ".").withStyle(ChatFormatting.RED));
            } else {
                GuildService.updateCards(sp);
                GuildService.openCard(sp);
            }
        }
        return InteractionResultHolder.sidedSuccess(s, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        UUID owner = owner(s);
        if (owner == null) {
            tooltip.add(Component.literal("Blank card").withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.literal("Holder: ").withStyle(ChatFormatting.GRAY).append(Component.literal(ownerName(s)).withStyle(ChatFormatting.WHITE)));
        List<GuildConfig.RankDef> ranks = GuildConfig.ranks.ranks;
        int idx = rankIndex(s);
        if (idx >= 0 && idx < ranks.size()) {
            GuildConfig.RankDef r = ranks.get(idx);
            tooltip.add(Component.literal("Rank: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(r.id).withStyle(GuildService.color(r.color, ChatFormatting.WHITE), ChatFormatting.BOLD)));
        }
        tooltip.add(Component.literal("Soulbound - right-click to view").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
    }

    @Override
    public boolean isFoil(ItemStack s) {
        List<GuildConfig.RankDef> ranks = GuildConfig.ranks.ranks;
        int idx = rankIndex(s);
        return idx >= 0 && idx < ranks.size() && ranks.get(idx).trial;
    }
}
