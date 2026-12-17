package com.queenbee.kingdomguild;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/**
 * /kingdom kickoffline <name> - removes a member who is offline (Tensura Kingdoms' own kick only works on online players).
 * Uses Tensura Kingdoms' own kick, so its FTB team and data are updated the normal way.
 */
public final class KingdomKick {

    private static Object member(Object kingdom, UUID id) throws Exception {
        return kingdom.getClass().getMethod("getMember", UUID.class).invoke(kingdom, id);
    }
    private static int level(Object member) throws Exception {
        Object rank = member.getClass().getMethod("getRank").invoke(member);
        return (int) rank.getClass().getMethod("getPermissionLevel").invoke(rank);
    }
    private static boolean canKick(Object member) throws Exception {
        Object rank = member.getClass().getMethod("getRank").invoke(member);
        return (boolean) rank.getClass().getMethod("canKick").invoke(rank);
    }

    private static int run(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("Run this as a player.")); return 0; }
        String name = StringArgumentType.getString(c, "player");
        if (!KingdomsBridge.available()) { src.sendFailure(Component.literal("Tensura Kingdoms isn't loaded.")); return 0; }
        try {
            Class<?> mgrC = Class.forName("com.kingdoms.kingdom.KingdomManager");
            Object mgr = mgrC.getMethod("getInstance").invoke(null);
            Optional<?> ok = (Optional<?>) mgrC.getMethod("getPlayerKingdom", UUID.class).invoke(mgr, p.getUUID());
            if (ok.isEmpty()) { src.sendFailure(Component.literal("You're not in a kingdom.")); return 0; }
            Object kingdom = ok.get();
            UUID kid = (UUID) kingdom.getClass().getMethod("getKingdomId").invoke(kingdom);
            Object[] target = KingdomsBridge.memberByName(kid, name);
            if (target == null) { src.sendFailure(Component.literal(name + " isn't in your kingdom.")); return 0; }
            UUID tid = (UUID) target[0];
            String tname = (String) target[1];
            if (tid.equals(p.getUUID())) { src.sendFailure(Component.literal("You can't kick yourself.")); return 0; }
            if (p.server.getPlayerList().getPlayer(tid) != null) { src.sendFailure(Component.literal(tname + " is online. Use the normal kick (/kingdom kick).")); return 0; }
            Object me = member(kingdom, p.getUUID()), them = member(kingdom, tid);
            boolean staff = GuildService.bypass(p);
            if (!staff) {
                if (!canKick(me)) { src.sendFailure(Component.literal("Your rank can't kick members.")); return 0; }
                if (level(them) >= level(me)) { src.sendFailure(Component.literal("You can only kick members ranked below you.")); return 0; }
            }
            String kname = KingdomKickFix.kingdomName(kid);
            Object team = KingdomKickFix.kingdomTeam(kid);
            boolean done = (boolean) mgrC.getMethod("kickPlayer", UUID.class, UUID.class, ServerPlayer.class).invoke(mgr, kid, tid, p);
            if (!done) { src.sendFailure(Component.literal("Couldn't kick " + tname + " (the King can't be kicked).")); return 0; }
            Object sd = Class.forName("com.kingdoms.data.KingdomSavedData").getMethod("get", net.minecraft.server.MinecraftServer.class).invoke(null, p.server);
            sd.getClass().getMethod("markDirtyAndSave").invoke(sd);
            KingdomKickFix.finish(p.server, tid, tname, kname, team);
            src.sendSuccess(() -> Component.literal("Removed " + tname + " from the kingdom.").withStyle(ChatFormatting.GREEN), true);
            return 1;
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("kickoffline failed: {}", t.toString());
            src.sendFailure(Component.literal("Couldn't kick: " + t.getClass().getSimpleName()));
            return 0;
        }
    }

    /** Offline members of the caller's kingdom, for tab-complete. */
    private static List<String> offlineNames(CommandSourceStack src) {
        List<String> out = new ArrayList<>();
        ServerPlayer p = src.getPlayer();
        if (p == null) return out;
        KingdomsBridge.of(p.getUUID()).ifPresent(k -> {
            try {
                Object mgr = Class.forName("com.kingdoms.kingdom.KingdomManager").getMethod("getInstance").invoke(null);
                Optional<?> kk = (Optional<?>) mgr.getClass().getMethod("getKingdom", UUID.class).invoke(mgr, k.id());
                if (kk.isEmpty()) return;
                for (Object mem : (List<?>) kk.get().getClass().getMethod("getMembers").invoke(kk.get())) {
                    UUID id = (UUID) mem.getClass().getMethod("getPlayerId").invoke(mem);
                    if (p.server.getPlayerList().getPlayer(id) == null) out.add(String.valueOf(mem.getClass().getMethod("getPlayerName").invoke(mem)));
                }
            } catch (Throwable ignored) {}
        });
        return out;
    }

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("kingdom").then(Commands.literal("kickoffline")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(offlineNames(c.getSource()), b))
                        .executes(KingdomKick::run))));
    }

    private KingdomKick() {}
}
