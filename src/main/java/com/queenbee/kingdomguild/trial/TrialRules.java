package com.queenbee.kingdomguild.trial;

import com.queenbee.kingdomguild.GuildConfig;
import com.queenbee.kingdomguild.TrialService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.SolidBucketItem;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Arena rules while a trial runs: no building or breaking, no buckets/fire, and a totem limit (SS 1, SSS 2). */
public final class TrialRules {
    private static final Map<UUID, Integer> TOTEMS_USED = new HashMap<>();
    private static final Map<UUID, Long> LAST_WARN = new HashMap<>();

    public static void begin(UUID player) { TOTEMS_USED.remove(player); }
    public static void end(UUID player) { TOTEMS_USED.remove(player); LAST_WARN.remove(player); }

    private static boolean inTrial(Player p) { return p instanceof ServerPlayer && TrialService.inTrial(p.getUUID()); }

    private static void warn(Player p, String msg) {
        long now = System.currentTimeMillis();
        if (now - LAST_WARN.getOrDefault(p.getUUID(), 0L) < 1500) return;
        LAST_WARN.put(p.getUUID(), now);
        p.displayClientMessage(Component.literal(msg).withStyle(ChatFormatting.RED), true);
    }

    private static boolean bannedTool(ItemStack st) {
        return st.getItem() instanceof BucketItem || st.getItem() instanceof MobBucketItem || st.getItem() instanceof SolidBucketItem
                || st.getItem() instanceof FlintAndSteelItem || st.getItem() instanceof FireChargeItem;
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (!inTrial(e.getPlayer())) return;
        e.setCanceled(true);
        warn(e.getPlayer(), "You can't break blocks during a trial.");
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof Player p) || !inTrial(p)) return;
        e.setCanceled(true);
        warn(p, "You can't place blocks during a trial.");
    }

    @SubscribeEvent
    public static void onUseOnBlock(PlayerInteractEvent.RightClickBlock e) {
        if (!inTrial(e.getEntity())) return;
        ItemStack st = e.getItemStack();
        if (bannedTool(st) || st.getItem() instanceof BlockItem) {
            e.setCanceled(true);
            warn(e.getEntity(), st.getItem() instanceof BlockItem ? "You can't place blocks during a trial." : "That isn't allowed during a trial.");
        }
    }

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem e) {
        if (!inTrial(e.getEntity()) || !bannedTool(e.getItemStack())) return;
        e.setCanceled(true);
        warn(e.getEntity(), "That isn't allowed during a trial.");
    }

    @SubscribeEvent
    public static void onTotem(LivingUseTotemEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !inTrial(p)) return;
        String rank = TrialService.trialRankOf(p.getUUID());
        GuildConfig.Trial t = rank == null ? null : GuildConfig.trials.trials.get(rank);
        int max = t == null ? 1 : t.maxTotems;
        int used = TOTEMS_USED.getOrDefault(p.getUUID(), 0);
        if (used >= max) {
            e.setCanceled(true);
            p.sendSystemMessage(Component.literal("Your totem has no power here: the " + rank + " trial allows only " + max + ".").withStyle(ChatFormatting.RED));
            return;
        }
        TOTEMS_USED.put(p.getUUID(), used + 1);
        int left = max - used - 1;
        p.sendSystemMessage(Component.literal("Totem used (" + (used + 1) + "/" + max + ")." + (left == 0 ? " The next one won't save you." : "")).withStyle(ChatFormatting.GOLD));
    }

    private TrialRules() {}
}
