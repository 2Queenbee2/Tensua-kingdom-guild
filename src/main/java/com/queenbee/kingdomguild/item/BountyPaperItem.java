package com.queenbee.kingdomguild.item;

import com.queenbee.kingdomguild.GuildConfig;
import com.queenbee.kingdomguild.GuildService;
import com.queenbee.kingdomguild.ModItems;
import com.queenbee.kingdomguild.bounty.BountyData;
import com.queenbee.kingdomguild.bounty.WriteBountyMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/**
 * Bounty Paper. Blank -> (write) Signed, carrying its rewards -> (pin on a board) -> (take from a board) Taken
 * -> (accepted at reception) Active, with live progress -> Completed -> handed in for the reward.
 */
public class BountyPaperItem extends Item {
    public static final String KEY = "kingdom_guild_bounty";
    public static final String BLANK = "BLANK", SIGNED = "SIGNED", TAKEN = "TAKEN", ACTIVE = "ACTIVE", COMPLETE = "COMPLETE";

    public BountyPaperItem(Properties props) { super(props); }

    // ---------- data ----------

    public static CompoundTag data(ItemStack s) {
        return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY);
    }

    public static void setData(ItemStack s, CompoundTag d) {
        CompoundTag root = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (d == null || d.isEmpty()) root.remove(KEY); else root.put(KEY, d);
        if (root.isEmpty()) s.remove(DataComponents.CUSTOM_DATA); else s.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
    }

    public static String state(ItemStack s) {
        String st = data(s).getString("state");
        return st.isEmpty() ? BLANK : st;
    }

    public static UUID bountyId(ItemStack s) {
        CompoundTag d = data(s);
        return d.hasUUID("id") ? d.getUUID("id") : null;
    }

    public static boolean isPaper(ItemStack s) { return s.getItem() instanceof BountyPaperItem; }

    /** Writes the bounty's current details onto a paper for its tooltip. */
    public static void writeFrom(ItemStack s, BountyData.Bounty b, String guildName) {
        CompoundTag d = new CompoundTag();
        d.putString("state", b.state.name());
        d.putUUID("id", b.id);
        d.putString("guildName", guildName);
        d.putString("type", b.type.name());
        d.putString("target", b.target);
        d.putString("targetName", b.targetName);
        d.putString("targetKey", b.targetKey);
        d.putInt("amount", b.amount);
        d.putString("rank", b.rank);
        d.putString("rewardText", b.rewardText);
        d.putString("posterName", b.posterName);
        d.putString("holderName", b.holderName);
        d.putInt("progress", b.progress);
        d.putLong("dueAt", b.dueAt);
        if (b.type == BountyData.Type.ESCORT) { d.putString("note", b.note); d.putString("place", b.place); d.putBoolean("boss", b.boss); }
        setData(s, d);
    }

    public static ItemStack paperFor(BountyData.Bounty b, String guildName) {
        ItemStack s = new ItemStack(ModItems.BOUNTY_PAPER.get());
        writeFrom(s, b, guildName);
        return s;
    }

    public static float modelState(ItemStack s) {
        return switch (state(s)) {
            case SIGNED, TAKEN -> 0.1f;
            case ACTIVE -> 0.2f;
            case COMPLETE -> 0.3f;
            default -> 0f;
        };
    }

    // ---------- use ----------

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack s = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(s, true);
        String st = state(s);
        switch (st) {
            case BLANK -> {
                if (hand != InteractionHand.MAIN_HAND) {
                    sp.sendSystemMessage(Component.literal("Hold the paper in your main hand to write a bounty.").withStyle(ChatFormatting.GRAY));
                    break;
                }
                if (s.getCount() > 1) {
                    sp.sendSystemMessage(Component.literal("Hold a single Bounty Paper to write on it.").withStyle(ChatFormatting.GRAY));
                    break;
                }
                if (!GuildService.isMember(sp.getUUID(), sp.server)) {
                    sp.sendSystemMessage(Component.literal("You need a guild license to post bounties.").withStyle(ChatFormatting.RED));
                    break;
                }
                sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new WriteBountyMenu(id, inv), Component.literal("Write a Bounty")));
            }
            case SIGNED -> {
                if (sp.isShiftKeyDown()) {
                    // tear it up: rewards come back, paper becomes blank
                    ListTag rewards = data(s).getList("rewards", Tag.TAG_COMPOUND);
                    for (int i = 0; i < rewards.size(); i++) {
                        ItemStack r = ItemStack.parseOptional(sp.registryAccess(), rewards.getCompound(i));
                        if (!r.isEmpty() && !sp.getInventory().add(r)) sp.drop(r, false);
                    }
                    setData(s, null);
                    sp.sendSystemMessage(Component.literal("You cleared the bounty. Its rewards were returned.").withStyle(ChatFormatting.YELLOW));
                } else {
                    sp.sendSystemMessage(Component.literal("Right-click a guild's bounty board with this paper to pin it. Sneak + use to clear it.").withStyle(ChatFormatting.GRAY));
                }
            }
            case TAKEN -> sp.sendSystemMessage(Component.literal("Give this paper to a receptionist of " + data(s).getString("guildName") + " to accept the bounty.").withStyle(ChatFormatting.GRAY));
            case ACTIVE -> sp.sendSystemMessage(Component.literal(summary(s)).withStyle(ChatFormatting.GOLD));
            case COMPLETE -> sp.sendSystemMessage(Component.literal("Completed! Hand this paper to a receptionist of " + data(s).getString("guildName") + " for your reward.").withStyle(ChatFormatting.GREEN));
            default -> {}
        }
        return InteractionResultHolder.sidedSuccess(s, false);
    }

    public static String summary(ItemStack s) {
        CompoundTag d = data(s);
        if ("ESCORT".equals(d.getString("type"))) return "Protect " + d.getString("posterName") + " (" + d.getInt("amount") + "m)";
        return ("HUNT".equals(d.getString("type")) ? "Hunt " : "Gather ") + targetName(d) + ": "
                + Math.min(d.getInt("progress"), d.getInt("amount")) + " / " + d.getInt("amount");
    }

    // ---------- display ----------

    @Override
    public Component getName(ItemStack s) {
        return switch (state(s)) {
            case SIGNED -> Component.literal("Bounty (unpinned)");
            case TAKEN -> Component.literal("Bounty: " + titleOf(s));
            case ACTIVE -> Component.literal("Active Bounty: " + titleOf(s));
            case COMPLETE -> Component.literal("Completed Bounty: " + titleOf(s)).withStyle(ChatFormatting.GREEN);
            default -> super.getName(s);
        };
    }

    /** Target name: translated when this side knows the mod's language (always on the client), else the readable id. */
    public static String targetName(CompoundTag d) {
        String key = d.getString("targetKey");
        String fallback = d.getString("targetName");
        if (key.isEmpty()) return fallback;
        return Component.translatableWithFallback(key, fallback).getString();
    }

    public static String titleOf(ItemStack s) {
        CompoundTag d = data(s);
        if ("ESCORT".equals(d.getString("type"))) return "Protect " + d.getString("posterName") + " for " + d.getInt("amount") + "m";
        return ("HUNT".equals(d.getString("type")) ? "Hunt " : "Gather ") + d.getInt("amount") + "x " + targetName(d);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        String st = state(s);
        CompoundTag d = data(s);
        if (BLANK.equals(st)) {
            tip.add(Component.literal("Right-click to write a bounty.").withStyle(ChatFormatting.GRAY));
            return;
        }
        String rank = d.getString("rank");
        GuildConfig.RankDef def = GuildService.ranks().stream().filter(r -> r.id.equalsIgnoreCase(rank)).findFirst().orElse(null);
        tip.add(Component.literal(titleOf(s)).withStyle(ChatFormatting.WHITE));
        tip.add(Component.literal("Rank: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(rank).withStyle(def == null ? ChatFormatting.WHITE : GuildService.color(def.color, ChatFormatting.WHITE), ChatFormatting.BOLD)));
        boolean escort = "ESCORT".equals(d.getString("type"));
        if (escort) {
            String place = d.getString("place");
            tip.add(Component.literal("Where: " + com.queenbee.kingdomguild.bounty.BountyService.placeLabel(place) + (d.getBoolean("boss") ? ", boss fight" : "")).withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Guard against: " + d.getString("note")).withStyle(ChatFormatting.GRAY));
        }
        tip.add(Component.literal("Reward: " + d.getString("rewardText")).withStyle(ChatFormatting.GOLD));
        if (!d.getString("posterName").isEmpty()) tip.add(Component.literal("Posted by " + d.getString("posterName")).withStyle(ChatFormatting.DARK_GRAY));
        if (!d.getString("guildName").isEmpty()) tip.add(Component.literal("Guild: " + d.getString("guildName")).withStyle(ChatFormatting.DARK_GRAY));
        switch (st) {
            case SIGNED -> tip.add(Component.literal("Pin it on a bounty board.").withStyle(ChatFormatting.AQUA));
            case TAKEN -> tip.add(Component.literal("Hand it to a receptionist to accept.").withStyle(ChatFormatting.AQUA));
            case ACTIVE -> tip.add(escort ? Component.literal("Waiting for the poster's /protect start, or guarding (/protect status)").withStyle(ChatFormatting.YELLOW)
                    : Component.literal("Progress: " + Math.min(d.getInt("progress"), d.getInt("amount")) + " / " + d.getInt("amount")).withStyle(ChatFormatting.YELLOW));
            case COMPLETE -> tip.add(Component.literal("COMPLETED - return to a receptionist").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
            default -> {}
        }
        long due = d.getLong("dueAt");
        if (due > 0 && (TAKEN.equals(st) || ACTIVE.equals(st) || COMPLETE.equals(st))) {
            long left = due - System.currentTimeMillis();
            tip.add(Component.literal("Time left: " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(left))
                    .withStyle(left < 3_600_000L ? ChatFormatting.RED : ChatFormatting.GRAY));
        }
    }

    @Override
    public boolean isFoil(ItemStack s) { return COMPLETE.equals(state(s)); }
}
