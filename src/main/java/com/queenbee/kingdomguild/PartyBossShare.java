package com.queenbee.kingdomguild;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.*;

/**
 * When a member of a registered guild party kills a boss, every other party member who was nearby
 * also gets the kill counted for their FTB Quests kill tasks (each FTB team once).
 */
public final class PartyBossShare {
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse("c:bosses"));
    private static Boolean quests;

    public static boolean isBoss(LivingEntity e) {
        if (e instanceof Player) return false;
        if (e.getType().is(BOSSES)) return true;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        if (GuildConfig.general.partyBossMobs.contains(id)) return true;
        return GuildConfig.general.partyBossMinHealth > 0 && e.getMaxHealth() >= GuildConfig.general.partyBossMinHealth;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDeath(LivingDeathEvent e) {
        if (e.isCanceled() || !GuildConfig.general.partyBossShare) return;
        if (quests == null) quests = ModList.get().isLoaded("ftbquests");
        if (!quests) return;
        if (!(e.getSource().getEntity() instanceof ServerPlayer killer)) return;
        LivingEntity boss = e.getEntity();
        if (boss.level().isClientSide() || !isBoss(boss)) return;
        GuildData.Party party = GuildData.get(killer.server).partyOf(killer.getUUID());
        if (party == null || !party.registered) return;
        List<ServerPlayer> others = new ArrayList<>();
        double range = GuildConfig.general.partyBossRange;
        for (UUID u : party.members) {
            if (u.equals(killer.getUUID())) continue;
            ServerPlayer m = killer.server.getPlayerList().getPlayer(u);
            if (m == null || m.isSpectator()) continue;
            if (range > 0 && (m.level() != boss.level() || m.distanceTo(boss) > range)) continue;
            others.add(m);
        }
        if (others.isEmpty()) return;
        try {
            List<ServerPlayer> credited = FtbQuestsShare.credit(killer, others, boss);
            String what = boss.getType().getDescription().getString();
            for (ServerPlayer m : credited)
                m.displayClientMessage(net.minecraft.network.chat.Component.literal("Party boss kill: " + what + " counts for your quests.").withStyle(net.minecraft.ChatFormatting.GOLD), true);
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't share a party boss kill with FTB Quests: {}", t.toString());
        }
    }

    private PartyBossShare() {}
}
