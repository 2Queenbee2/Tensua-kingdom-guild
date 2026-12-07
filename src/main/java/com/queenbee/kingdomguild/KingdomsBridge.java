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

    public record Summary(UUID id, String name, UUID leader, int members) {}

    /** Every kingdom on the server. */
    public static java.util.List<Summary> all() {
        java.util.List<Summary> out = new java.util.ArrayList<>();
        if (!init()) return out;
        try {
            Object m = getInstance.invoke(null);
            java.util.List<?> ks = (java.util.List<?>) m.getClass().getMethod("getAllKingdoms").invoke(m);
            for (Object k : ks) {
                java.util.List<?> mem = (java.util.List<?>) k.getClass().getMethod("getMembers").invoke(k);
                out.add(new Summary((UUID) getKingdomId.invoke(k), (String) getName.invoke(k), (UUID) getLeaderId.invoke(k), mem == null ? 0 : mem.size()));
            }
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't list kingdoms: {}", t.toString());
        }
        return out;
    }

    /** Members of the kingdom this player is in (0 if none). */
    public static int membersOf(UUID kingdomId) {
        for (Summary s : all()) if (s.id().equals(kingdomId)) return s.members();
        return 0;
    }

    private static final String[] COIN_FIELDS = {"bronze", "silver", "gold", "stellar"};
    private static final String[] COIN_IDS = {"tensura:bronze_coin", "tensura:silver_coin", "tensura:gold_coin", "tensura:stellar_gold_coin"};

    /** Coin counts in a kingdom's vault: bronze, silver, gold, stellar (null if unknown). */
    public static long[] vaultCoins(UUID kingdomId) {
        Object v = vault(kingdomId);
        if (v == null) return null;
        try {
            long[] out = new long[4];
            for (int i = 0; i < 4; i++) { java.lang.reflect.Field f = v.getClass().getDeclaredField(COIN_FIELDS[i]); f.setAccessible(true); out[i] = f.getLong(v); }
            return out;
        } catch (Throwable t) { return null; }
    }

    private static boolean setVaultCoins(net.minecraft.server.MinecraftServer server, UUID kingdomId, long[] coins) {
        Object v = vault(kingdomId);
        if (v == null) return false;
        try {
            for (int i = 0; i < 4; i++) { java.lang.reflect.Field f = v.getClass().getDeclaredField(COIN_FIELDS[i]); f.setAccessible(true); f.setLong(v, coins[i]); }
            try {
                Object sd = Class.forName("com.kingdoms.data.KingdomSavedData").getMethod("get", net.minecraft.server.MinecraftServer.class).invoke(null, server);
                sd.getClass().getMethod("markDirtyAndSave").invoke(sd);
            } catch (Throwable ignored) {}
            return true;
        } catch (Throwable t) {
            KingdomGuild.LOG.warn("Couldn't update kingdom vault {}: {}", kingdomId, t.toString());
            return false;
        }
    }

    private static long coinValue(int i) { return GuildConfig.bounties.coinValues.getOrDefault(COIN_IDS[i], (long) Math.pow(100, i)); }

    /** Value of a kingdom's vault in bronze, using the server's coin rates (-1 if unknown). */
    public static long vaultBronze(UUID kingdomId) {
        long[] c = vaultCoins(kingdomId);
        if (c == null) return -1;
        long v = 0;
        for (int i = 0; i < 4; i++) v += c[i] * coinValue(i);
        return v;
    }

    /** Takes this much (in bronze) from a kingdom's vault, making change in its coins. */
    public static boolean vaultTake(net.minecraft.server.MinecraftServer server, UUID kingdomId, long bronze) {
        if (bronze <= 0) return true;
        long total = vaultBronze(kingdomId);
        if (total < bronze) return false;
        long rest = total - bronze;
        long[] out = new long[4];
        for (int i = 3; i >= 0; i--) { long cv = coinValue(i); out[i] = rest / cv; rest -= out[i] * cv; }
        return setVaultCoins(server, kingdomId, out);
    }

    /** Adds this much (in bronze) to a kingdom's vault, as the biggest coins possible. */
    public static boolean vaultAdd(net.minecraft.server.MinecraftServer server, UUID kingdomId, long bronze) {
        if (bronze <= 0) return true;
        long total = vaultBronze(kingdomId);
        if (total < 0) return false;
        long rest = total + bronze;
        long[] out = new long[4];
        for (int i = 3; i >= 0; i--) { long cv = coinValue(i); out[i] = rest / cv; rest -= out[i] * cv; }
        return setVaultCoins(server, kingdomId, out);
    }

    /** Empties a kingdom's vault and returns its coins as item stacks. */
    public static java.util.List<net.minecraft.world.item.ItemStack> vaultEmpty(net.minecraft.server.MinecraftServer server, UUID kingdomId) {
        java.util.List<net.minecraft.world.item.ItemStack> out = new java.util.ArrayList<>();
        long[] c = vaultCoins(kingdomId);
        if (c == null) return out;
        for (int i = 0; i < 4; i++) {
            net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(COIN_IDS[i]));
            long n = c[i];
            while (n > 0) { int k = (int) Math.min(n, item.getDefaultMaxStackSize()); out.add(new net.minecraft.world.item.ItemStack(item, k)); n -= k; }
        }
        if (!setVaultCoins(server, kingdomId, new long[4])) out.clear();
        return out;
    }

    private static Object vault(UUID kingdomId) {
        if (!init()) return null;
        try {
            Object m = getInstance.invoke(null);
            Optional<?> k = (Optional<?>) m.getClass().getMethod("getKingdom", UUID.class).invoke(m, kingdomId);
            return k.isEmpty() ? null : k.get().getClass().getMethod("getVault").invoke(k.get());
        } catch (Throwable t) { return null; }
    }

    /** A member of the player's kingdom by name: [uuid, exact name], or null. */
    public static Object[] memberByName(UUID kingdomId, String name) {
        if (!init()) return null;
        try {
            Object m = getInstance.invoke(null);
            Optional<?> k = (Optional<?>) m.getClass().getMethod("getKingdom", UUID.class).invoke(m, kingdomId);
            if (k.isEmpty()) return null;
            for (Object mem : (java.util.List<?>) k.get().getClass().getMethod("getMembers").invoke(k.get())) {
                String n = String.valueOf(mem.getClass().getMethod("getPlayerName").invoke(mem));
                if (n.equalsIgnoreCase(name)) return new Object[]{mem.getClass().getMethod("getPlayerId").invoke(mem), n};
            }
        } catch (Throwable t) { KingdomGuild.LOG.debug("memberByName: {}", t.toString()); }
        return null;
    }

    /** Disbands a kingdom through Tensura Kingdoms' own disband. */
    public static boolean disband(UUID kingdomId) {
        if (!init()) return false;
        try {
            Object m = getInstance.invoke(null);
            m.getClass().getMethod("disbandKingdom", UUID.class).invoke(m, kingdomId);
            return true;
        } catch (Throwable t) {
            KingdomGuild.LOG.error("Couldn't disband kingdom {}", kingdomId, t);
            return false;
        }
    }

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
