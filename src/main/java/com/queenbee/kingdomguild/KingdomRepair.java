package com.queenbee.kingdomguild;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.reflect.Field;
import java.util.*;

/**
 * Tensura Kingdoms keeps wars, war history and alliances after a kingdom is disbanded. Its War and Alliance screens
 * then build a list of kingdom names that is shorter than the list of wars, and the packet fails to encode -
 * the player is kicked with "Failed to encode clientbound/minecraft:custom_payload".
 * This removes anything that points at a kingdom that no longer exists, plus member links to deleted kingdoms.
 * Runs at server start and once a minute (only saves when something changed). /guildadmin kingdomrepair runs it now.
 */
public final class KingdomRepair {
    private static int tick;

    @SubscribeEvent
    public static void onStart(ServerStartedEvent e) { run(e.getServer()); }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        if (++tick >= 1200) { tick = 0; run(e.getServer()); }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    private static UUID call(Object o, String m) throws Exception { return (UUID) o.getClass().getMethod(m).invoke(o); }

    /** @return number of broken entries removed, or -1 if Tensura Kingdoms isn't loaded / couldn't be read */
    public static int run(MinecraftServer server) {
        if (!ModList.get().isLoaded("tensura_kingdoms")) return -1;
        int fixed = 0;
        try {
            Object km = Class.forName("com.kingdoms.kingdom.KingdomManager").getMethod("getInstance").invoke(null);
            Map<?, ?> kingdoms = (Map<?, ?>) field(km, "kingdoms");
            Set<Object> alive = new HashSet<>(kingdoms.keySet());

            // wars (active + history)
            Object wm = Class.forName("com.kingdoms.kingdom.WarManager").getMethod("getInstance").invoke(null);
            for (String fname : new String[]{"activeWars", "warHistory"}) {
                Map<?, ?> wars = (Map<?, ?>) field(wm, fname);
                Iterator<? extends Map.Entry<?, ?>> it = wars.entrySet().iterator();
                while (it.hasNext()) {
                    Object w = it.next().getValue();
                    if (!alive.contains(call(w, "getKingdomA")) || !alive.contains(call(w, "getKingdomB"))) { it.remove(); fixed++; }
                }
            }
            Map<?, ?> timers = (Map<?, ?>) field(wm, "surrenderTimers");
            fixed += removeKeys(timers, alive);

            // alliances
            Object am = Class.forName("com.kingdoms.kingdom.AllianceManager").getMethod("getInstance").invoke(null);
            Map<?, ?> alliances = (Map<?, ?>) field(am, "alliances");
            Set<Object> deadAlliances = new HashSet<>();
            Iterator<? extends Map.Entry<?, ?>> ai = alliances.entrySet().iterator();
            while (ai.hasNext()) {
                Map.Entry<?, ?> en = ai.next();
                Object a = en.getValue();
                if (!alive.contains(call(a, "getKingdomA")) || !alive.contains(call(a, "getKingdomB"))) { deadAlliances.add(en.getKey()); ai.remove(); fixed++; }
            }
            Map<?, ?> ka = (Map<?, ?>) field(am, "kingdomAlliances");
            fixed += removeKeys(ka, alive);
            for (Object v : ka.values()) if (v instanceof List<?> l) l.removeIf(id -> deadAlliances.contains(id) || !alliances.containsKey(id));
            fixed += removeKeys((Map<?, ?>) field(am, "breakCooldowns"), alive);
            List<?> pending = (List<?>) field(am, "pendingRequests");
            int before = pending.size();
            pending.removeIf(r -> { try { return !alive.contains(call(r, "getFromKingdom")) || !alive.contains(call(r, "getToKingdom")); } catch (Exception ex) { return false; } });
            fixed += before - pending.size();

            // players linked to a kingdom they aren't in (or that no longer exists)
            Map<?, ?> pk = (Map<?, ?>) field(km, "playerKingdomMap");
            Iterator<? extends Map.Entry<?, ?>> pi = pk.entrySet().iterator();
            while (pi.hasNext()) {
                Map.Entry<?, ?> en = pi.next();
                Object k = kingdoms.get(en.getValue());
                if (k == null || k.getClass().getMethod("getMember", UUID.class).invoke(k, en.getKey()) == null) { pi.remove(); fixed++; }
            }

            if (fixed > 0) {
                Object sd = Class.forName("com.kingdoms.data.KingdomSavedData").getMethod("get", MinecraftServer.class).invoke(null, server);
                sd.getClass().getMethod("markDirtyAndSave").invoke(sd);
                KingdomGuild.LOG.info("Kingdom repair: removed {} broken war/alliance/member entries left by disbanded kingdoms", fixed);
            }
            return fixed;
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Kingdom repair couldn't run: {}", t.toString());
            return -1;
        }
    }

    private static int removeKeys(Map<?, ?> map, Set<Object> alive) {
        int n = 0;
        Iterator<?> it = map.keySet().iterator();
        while (it.hasNext()) if (!alive.contains(it.next())) { it.remove(); n++; }
        return n;
    }

    private KingdomRepair() {}
}
