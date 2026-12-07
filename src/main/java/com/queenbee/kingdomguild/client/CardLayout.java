package com.queenbee.kingdomguild.client;

import com.google.gson.Gson;
import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.Reader;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Where everything sits on a Guild Card design. One file per rank in assets/kingdom_guild/card_layouts/<rank>.json
 * (e.g. s.json, ss.json); ranks without their own file use default.json. Coordinates are pixels of the card art.
 * Text scales are for a card drawn 400 GUI pixels wide. A resource pack can replace any of these.
 */
public class CardLayout {
    public String texture;
    public int artWidth, artHeight, texWidth, texHeight;
    public int[] portrait;
    public Text name, guild, next;
    public Rank rank;
    public int[] bar;
    public String barColor;           // optional "#RRGGBB"; otherwise the rank colour
    public Quest quest;
    public Text party;                // optional position of the party plaque; default: right after the drawn rank
    public String partyColor;         // "#RRGGBB" ribbon colour of the party plaque (the card's colour)

    public int partyColor(int fallback) {
        try { return partyColor == null ? fallback : 0xFF000000 | Integer.parseInt(partyColor.replace("#", ""), 16); }
        catch (NumberFormatException e) { return fallback; }
    }

    public static class Text { public int x, cx, cy, maxWidth; public float scale = 1f; }
    public static class Rank { public boolean draw = true; public int x, cy; public float scale = 2.4f; }
    public static class Quest { public int x, cy1, cy2, maxWidth; }

    private static final Gson GSON = new Gson();
    private static final Map<String, CardLayout> CACHE = new HashMap<>();

    public static CardLayout forRank(String rank) {
        String key = rank == null ? "default" : rank.toLowerCase(Locale.ROOT);
        return CACHE.computeIfAbsent(key, k -> {
            CardLayout l = load(k);
            return l != null ? l : load("default");
        });
    }

    /** Forget cached layouts (after a resource reload). */
    public static void clear() { CACHE.clear(); }

    private static CardLayout load(String key) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "card_layouts/" + key + ".json");
        Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(id);
        if (res.isEmpty()) return null;
        try (Reader r = res.get().openAsReader()) {
            return GSON.fromJson(r, CardLayout.class);
        } catch (Exception e) {
            KingdomGuild.LOG.error("Bad card layout {}", id, e);
            return null;
        }
    }

    public ResourceLocation textureId() { return ResourceLocation.parse(texture); }

    public int barColor(int fallback) {
        if (barColor != null && barColor.startsWith("#") && barColor.length() == 7) {
            try { return 0xFF000000 | Integer.parseInt(barColor.substring(1), 16); } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }
}
