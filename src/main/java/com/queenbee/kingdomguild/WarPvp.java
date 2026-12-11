package com.queenbee.kingdomguild;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.*;

/**
 * Kingdom wars force PvP: while two kingdoms (and the allies who joined their sides) are at war in
 * Tensura Kingdoms, their members can always hurt each other, whatever the server's PvP setting or PvP flags say.
 * Everyone else keeps the normal PvE rules.
 */
public final class WarPvp {
    private static volatile Map<UUID, UUID> playerKingdom = Map.of();        // online player -> kingdom
    private static volatile List<UUID[][]> wars = List.of();                 // each war: [sideA kingdoms, sideB kingdoms]
    private static final Map<UUID, String> announced = new HashMap<>();      // war id -> "a|b" for start/end messages
    private static Method getInstance, getAllActiveWars, getWarId, getKingdomA, getKingdomB, getAlliesA, getAlliesB;
    private static boolean init, ok;

    private static boolean init() {
        if (init) return ok;
        init = true;
        try {
            Class<?> wm = Class.forName("com.kingdoms.kingdom.WarManager");
            Class<?> w = Class.forName("com.kingdoms.kingdom.War");
            getInstance = wm.getMethod("getInstance");
            getAllActiveWars = wm.getMethod("getAllActiveWars");
            getWarId = w.getMethod("getWarId");
            getKingdomA = w.getMethod("getKingdomA");
            getKingdomB = w.getMethod("getKingdomB");
            getAlliesA = w.getMethod("getAlliesA");
            getAlliesB = w.getMethod("getAlliesB");
            ok = true;
        } catch (Throwable t) {
            KingdomGuild.LOG.info("Tensura Kingdoms wars not found; war PvP is off.");
        }
        return ok;
    }

    /** True when these two players are on opposite sides of an active kingdom war. */
    public static boolean enemies(Player a, Player b) {
        if (!GuildConfig.general.warForcesPvp || a == b) return false;
        UUID ka = playerKingdom.get(a.getUUID()), kb = playerKingdom.get(b.getUUID());
        if (ka == null || kb == null || ka.equals(kb)) return false;
        for (UUID[][] w : wars) {
            boolean aA = contains(w[0], ka), aB = contains(w[1], ka), bA = contains(w[0], kb), bB = contains(w[1], kb);
            if ((aA && bB) || (aB && bA)) return true;
        }
        return false;
    }

    private static boolean contains(UUID[] side, UUID k) {
        for (UUID u : side) if (u.equals(k)) return true;
        return false;
    }

    /** Every second: refresh who is in which kingdom and which wars are active; announce wars starting and ending. */
    public static void tick(MinecraftServer server) {
        if (!GuildConfig.general.warForcesPvp || !init()) { wars = List.of(); return; }
        Map<UUID, UUID> pk = new HashMap<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            KingdomsBridge.of(p.getUUID()).ifPresent(k -> pk.put(p.getUUID(), k.id()));
        playerKingdom = pk;
        List<UUID[][]> list = new ArrayList<>();
        Set<UUID> live = new HashSet<>();
        try {
            Object mgr = getInstance.invoke(null);
            for (Object w : (Collection<?>) getAllActiveWars.invoke(mgr)) {
                UUID id = (UUID) getWarId.invoke(w), a = (UUID) getKingdomA.invoke(w), b = (UUID) getKingdomB.invoke(w);
                List<UUID> sa = new ArrayList<>(List.of(a)), sb = new ArrayList<>(List.of(b));
                for (Object o : (List<?>) getAlliesA.invoke(w)) if (o instanceof UUID u) sa.add(u);
                for (Object o : (List<?>) getAlliesB.invoke(w)) if (o instanceof UUID u) sb.add(u);
                list.add(new UUID[][]{sa.toArray(new UUID[0]), sb.toArray(new UUID[0])});
                live.add(id);
                if (!announced.containsKey(id)) {
                    announced.put(id, a + "|" + b);
                    announce(server, pk, sa, sb, true);
                }
            }
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't read kingdom wars", t);
        }
        wars = list;
        for (Iterator<Map.Entry<UUID, String>> it = announced.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, String> e = it.next();
            if (live.contains(e.getKey())) continue;
            String[] ab = e.getValue().split("\\|");
            announce(server, pk, List.of(UUID.fromString(ab[0])), List.of(UUID.fromString(ab[1])), false);
            it.remove();
        }
    }

    private static String name(UUID kingdom) {
        for (KingdomsBridge.Summary s : KingdomsBridge.all()) if (s.id().equals(kingdom)) return s.name();
        return "another kingdom";
    }

    private static void announce(MinecraftServer server, Map<UUID, UUID> pk, List<UUID> sa, List<UUID> sb, boolean start) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID k = pk.get(p.getUUID());
            if (k == null) continue;
            List<UUID> foes = sa.contains(k) ? sb : sb.contains(k) ? sa : null;
            if (foes == null) continue;
            String foe = name(foes.get(0));
            p.sendSystemMessage(start
                    ? Component.literal("⚔ War with " + foe + " has begun! PvP is forced on: you can attack their members, and they can attack you, anywhere.").withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                    : Component.literal("☮ The war with " + foe + " is over. PvP is back to normal.").withStyle(ChatFormatting.GREEN));
        }
    }

    /** Reminder for players who log in during a war. */
    public static void onLogin(ServerPlayer p) {
        if (!GuildConfig.general.warForcesPvp || wars.isEmpty()) return;
        KingdomsBridge.of(p.getUUID()).ifPresent(k -> {
            for (UUID[][] w : wars) {
                UUID[] foes = contains(w[0], k.id()) ? w[1] : contains(w[1], k.id()) ? w[0] : null;
                if (foes != null) {
                    p.sendSystemMessage(Component.literal("⚔ Your kingdom is at war with " + name(foes[0]) + ". PvP with their members is forced on.").withStyle(ChatFormatting.RED));
                    return;
                }
            }
        });
    }

    private WarPvp() {}
}
