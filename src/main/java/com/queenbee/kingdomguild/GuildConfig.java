package com.queenbee.kingdomguild;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** JSON config in config/kingdom_guild/. Edit the files and run /guildadmin reload. */
public final class GuildConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Most characters the Guild Card banner can show at full size. Names are never allowed past this. */
    public static final int GUILD_NAME_HARD_MAX = 15;

    public static class Fee {
        public String item = "tensura:silver_coin";
        public int count = 0;
        public Fee() {}
        public Fee(String item, int count) { this.item = item; this.count = count; }
        public boolean isFree() { return count <= 0 || item == null || item.isBlank(); }
    }

    public static class General {
        public String _readme = "Guild settings. Run /guildadmin reload after editing.";
        public String defaultGuildName = "Free Guild";
        public boolean requireKingdomToRegister = false;
        public Fee registrationFee = new Fee("tensura:silver_coin", 0);
        public Fee replacementCardFee = new Fee("tensura:silver_coin", 5);
        public boolean showGuildTag = true;
        public String guildTagColor = "gold";
        public boolean showRankInTag = true;
        public int guildNameMinLength = 3;
        public int guildNameMaxLength = GUILD_NAME_HARD_MAX; // capped at 15 so the name fits the card banner
        public int guildNameCooldownHours = 24;
        public List<String> blockedNameWords = new ArrayList<>();
    }

    public static class RankDef {
        public String id;
        public int exp;
        public String color;
        public boolean trial;
        public RankDef() {}
        public RankDef(String id, int exp, String color, boolean trial) { this.id = id; this.exp = exp; this.color = color; this.trial = trial; }
    }

    public static class Ranks {
        public String _readme = "Ranks in order. Non-trial ranks are reached by guild EXP. Trial ranks (SS, SSS) are only given by passing a trial (/guildadmin trial).";
        public List<RankDef> ranks = defaults();

        static List<RankDef> defaults() {
            List<RankDef> l = new ArrayList<>();
            l.add(new RankDef("F", 0, "gray", false));
            l.add(new RankDef("E", 100, "white", false));
            l.add(new RankDef("D", 300, "green", false));
            l.add(new RankDef("C", 700, "aqua", false));
            l.add(new RankDef("B", 1500, "blue", false));
            l.add(new RankDef("A", 3000, "light_purple", false));
            l.add(new RankDef("S", 6000, "gold", false));
            l.add(new RankDef("SS", 0, "red", true));
            l.add(new RankDef("SSS", 0, "dark_red", true));
            return l;
        }
    }

    public static General general = new General();
    public static Ranks ranks = new Ranks();

    public static Path dir() { return FMLPaths.CONFIGDIR.get().resolve(KingdomGuild.MODID); }

    public static void load() {
        general = read("general.json", General.class, new General());
        ranks = read("ranks.json", Ranks.class, new Ranks());
        if (general.guildNameMaxLength > GUILD_NAME_HARD_MAX || general.guildNameMaxLength < 1) general.guildNameMaxLength = GUILD_NAME_HARD_MAX;
        if (ranks.ranks == null || ranks.ranks.isEmpty()) ranks.ranks = Ranks.defaults();
    }

    private static <T> T read(String name, Class<T> type, T fallback) {
        Path p = dir().resolve(name);
        try {
            Files.createDirectories(dir());
            if (Files.exists(p)) {
                try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                    T v = GSON.fromJson(r, type);
                    if (v != null) { write(p, v); return v; } // rewrite to add new keys
                }
            }
            write(p, fallback);
        } catch (Exception e) {
            KingdomGuild.LOG.error("Could not read {} - using defaults", p, e);
        }
        return fallback;
    }

    private static void write(Path p, Object v) throws Exception {
        try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) { GSON.toJson(v, w); }
    }

    private GuildConfig() {}
}
