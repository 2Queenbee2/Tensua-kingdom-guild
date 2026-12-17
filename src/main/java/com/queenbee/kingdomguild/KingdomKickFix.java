package com.queenbee.kingdomguild;

import com.mojang.authlib.GameProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.CommandEvent;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finishes Tensura Kingdoms kicks. Its kick removes the member on the server but never tells the kicked
 * player's client (so their kingdom screen still shows them as a member), and its FTB team removal can fail quietly.
 * After any "/kingdom kick" (the GUI Kick button runs it too) and after /kingdom kickoffline, this:
 *  - makes sure the player is out of the kingdom's FTB team, using FTB Teams' own kick
 *  - tells the kicked player's client to refresh, and tells them they were removed.
 */
public final class KingdomKickFix {
    private static final Pattern KICK = Pattern.compile("^/?kingdom\\s+kick\\s+(\\S+)\\s*$", Pattern.CASE_INSENSITIVE);

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCommand(CommandEvent e) {
        if (e.isCanceled() || !ModList.get().isLoaded("tensura_kingdoms")) return;
        Matcher m = KICK.matcher(e.getParseResults().getReader().getString());
        if (!m.matches()) return;
        MinecraftServer server = e.getParseResults().getContext().getSource().getServer();
        ServerPlayer target = server.getPlayerList().getPlayerByName(m.group(1));
        if (target == null) return;
        UUID tid = target.getUUID();
        UUID kid = kingdomOf(tid);
        if (kid == null) return;
        String kname = kingdomName(kid);
        Object team = kingdomTeam(kid);
        // run right after the command has finished
        server.tell(new TickTask(server.getTickCount() + 1, () -> {
            if (kid.equals(kingdomOf(tid))) return; // kick was refused - nothing to finish
            finish(server, tid, target.getGameProfile().getName(), kname, team);
        }));
    }

    /** Clean up after a member has been removed from a kingdom. team = the kingdom's FTB team captured before the kick (may be null). */
    public static void finish(MinecraftServer server, UUID tid, String tname, String kname, Object team) {
        if (team != null && ModList.get().isLoaded("ftbteams")) removeFromFtbTeam(server, team, tid, tname);
        ServerPlayer p = server.getPlayerList().getPlayer(tid);
        if (p != null) {
            try {
                Class.forName("com.kingdoms.network.NetworkHandler")
                        .getMethod("sendStateUpdateToPlayer", ServerPlayer.class, String.class, String.class)
                        .invoke(null, p, "MEMBER_KICKED", kname == null ? "" : kname);
            } catch (Throwable t) { KingdomGuild.LOG.debug("kick sync failed: {}", t.toString()); }
            p.sendSystemMessage(Component.literal("You were removed from " + (kname == null ? "your kingdom" : kname) + ".").withStyle(ChatFormatting.RED));
        }
    }

    private static void removeFromFtbTeam(MinecraftServer server, Object team, UUID tid, String tname) {
        try {
            @SuppressWarnings("unchecked")
            Set<UUID> members = (Set<UUID>) Class.forName("dev.ftb.mods.ftbteams.api.Team").getMethod("getMembers").invoke(team);
            if (members == null || !members.contains(tid)) return; // already out
            team.getClass().getMethod("kick", net.minecraft.commands.CommandSourceStack.class, Collection.class)
                    .invoke(team, server.createCommandSourceStack().withPermission(4).withSuppressedOutput(),
                            new ArrayList<>(List.of(new GameProfile(tid, tname == null ? "" : tname))));
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't remove {} from the kingdom's FTB team: {}", tname, t.toString());
        }
    }

    // ---- Tensura Kingdoms lookups (reflection) ----
    private static Object mgr() throws Exception {
        return Class.forName("com.kingdoms.kingdom.KingdomManager").getMethod("getInstance").invoke(null);
    }
    public static UUID kingdomOf(UUID player) {
        try { Object m = mgr(); return (UUID) m.getClass().getMethod("getPlayerKingdomId", UUID.class).invoke(m, player); }
        catch (Throwable t) { return null; }
    }
    public static String kingdomName(UUID kid) {
        try {
            Object m = mgr();
            Object k = m.getClass().getMethod("getKingdom", UUID.class).invoke(m, kid);
            if (k instanceof Optional<?> o) k = o.orElse(null);
            return k == null ? null : String.valueOf(k.getClass().getMethod("getName").invoke(k));
        } catch (Throwable t) { return null; }
    }
    public static Object kingdomTeam(UUID kid) {
        try {
            Object m = mgr();
            Map<?, ?> map = (Map<?, ?>) m.getClass().getMethod("getKingdomTeamMap").invoke(m);
            return map == null ? null : map.get(kid);
        } catch (Throwable t) { return null; }
    }

    private KingdomKickFix() {}
}
