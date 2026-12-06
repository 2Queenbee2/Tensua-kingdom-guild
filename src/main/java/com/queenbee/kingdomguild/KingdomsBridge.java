package com.queenbee.kingdomguild;

import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Talks to Tensura Kingdoms & Factions by reflection so the guild mod still loads without it.
 * Uses com.kingdoms.kingdom.KingdomManager (getPlayerKingdom), Kingdom and KingdomMember.
 */
public final class KingdomsBridge {
    public record KingdomInfo(UUID id, String name, UUID leader, String rank) {
        public boolean isKing(UUID player) { return leader != null && leader.equals(player); }
    }

    private static boolean tried;
    private static Method getInstance, getPlayerKingdom, getKingdomId, getName, getLeaderId, getMember, getRank;

    private static boolean init() {
        if (tried) return getInstance != null;
        tried = true;
        if (!ModList.get().isLoaded("tensura_kingdoms")) return false;
        try {
            Class<?> mgr = Class.forName("com.kingdoms.kingdom.KingdomManager");
            Class<?> kingdom = Class.forName("com.kingdoms.kingdom.Kingdom");
            Class<?> member = Class.forName("com.kingdoms.kingdom.KingdomMember");
            getInstance = mgr.getMethod("getInstance");
            getPlayerKingdom = mgr.getMethod("getPlayerKingdom", UUID.class);
            getKingdomId = kingdom.getMethod("getKingdomId");
            getName = kingdom.getMethod("getName");
            getLeaderId = kingdom.getMethod("getLeaderId");
            getMember = kingdom.getMethod("getMember", UUID.class);
            getRank = member.getMethod("getRank");
            return true;
        } catch (Throwable t) {
            KingdomGuild.LOG.error("Tensura Kingdoms found but its API did not match - kingdom features are off", t);
            getInstance = null;
            return false;
        }
    }

    public static boolean available() { return init(); }

    public static Optional<KingdomInfo> of(UUID player) {
        if (!init()) return Optional.empty();
        try {
            Object m = getInstance.invoke(null);
            Optional<?> opt = (Optional<?>) getPlayerKingdom.invoke(m, player);
            if (opt.isEmpty()) return Optional.empty();
            Object k = opt.get();
            UUID id = (UUID) getKingdomId.invoke(k);
            String name = (String) getName.invoke(k);
            UUID leader = (UUID) getLeaderId.invoke(k);
            String rank = "CITIZEN";
            Object mem = getMember.invoke(k, player);
            if (mem != null) {
                Object r = getRank.invoke(mem);
                if (r instanceof Enum<?> en) rank = en.name();
            }
            return Optional.of(new KingdomInfo(id, name, leader, rank));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    private KingdomsBridge() {}
}
