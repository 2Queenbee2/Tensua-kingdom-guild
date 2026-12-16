package com.queenbee.kingdomguild;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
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
        public String _partyBoss = "partyBossShare: when someone in a registered guild party kills a boss, other party members within partyBossRange blocks (0 = anywhere online) also get the kill for FTB Quests kill tasks. "
                + "A boss is any mob in the c:bosses tag, listed in partyBossMobs, or with at least partyBossMinHealth max health (0 = off).";
        public boolean partyBossShare = true;
        public double partyBossRange = 96;
        public double partyBossMinHealth = 150;
        public java.util.List<String> partyBossMobs = new java.util.ArrayList<>();
        public String _readme = "Guild settings. Run /guildadmin reload after editing.";
        public Fee registrationFee = new Fee("tensura:silver_coin", 0);   // one-time guild license (first guild only)
        public Fee joinFee = new Fee("tensura:bronze_coin", 10);         // paid each time a player joins a guild
        public Fee replacementCardFee = new Fee("tensura:silver_coin", 5);
        public Fee guildCreateFee = new Fee("tensura:gold_coin", 0);
        public boolean requireKingdomToJoin = false;
        public int maxGuildsPerPlayer = 1;       // one guild at a time; joining another is a transfer
        public Fee transferFee = new Fee("tensura:bronze_coin", 50);     // "asset transfer fee" when moving from one guild to another (on top of joinFee)
        public int transferLockHours = 24;       // after joining or transferring, how long before they may transfer again
        public int rejoinWaitHours = 24;         // after leaving a guild, how long before they may join any guild
        public String _duesReadme = "Weekly guild dues per adventurer, by rank, in bronze. Paid at a receptionist; it goes into the guild's kingdom vault "
                + "(guilds with no kingdom just take it out of circulation). Unpaid: no bounty board access; after duesKickWeeks unpaid weeks they're removed from the guild.";
        public boolean duesEnabled = true;
        public int duesIntervalDays = 7;
        public int duesKickWeeks = 3;
        public Map<String, Long> duesByRank = new LinkedHashMap<>(Map.of("F", 10L, "E", 20L, "D", 30L, "C", 45L, "B", 60L, "A", 80L, "S", 100L, "SS", 100L, "SSS", 100L));
        public String _quotaReadme = "Weekly bounty quota by rank. Miss it and you get a strike with quotaGraceHours to catch up; still short = back to rank F with 0 EXP. "
                + "Staff can pause someone with /guildadmin quota pause <player> <weeks>.";
        public boolean quotaEnabled = true;
        public int quotaGraceHours = 48;
        public Map<String, Integer> quotaByRank = new LinkedHashMap<>(Map.of("F", 1, "E", 2, "D", 3, "C", 5, "B", 6, "A", 8, "S", 10, "SS", 15, "SSS", 20));
        public int soloKingdomMinutes = 4320;    // a kingdom down to just its King must gain a member within this many minutes (72 h) or it disbands (0 = off)
        public List<String> soloKingdomExempt = new ArrayList<>();   // kingdom names never auto-disbanded (staff kingdoms)
        public int activeDays = 14;              // players seen within this many days count as active
        public String _growthReadme = "Kingdom growth (off until /guildadmin kingdomgrowth on): each kingdom must reach growthMilestones members by the given age in days. "
                + "Short of it, the kingdom vault pays taxPerMissingMember (in bronze) every taxIntervalDays for each missing member. "
                + "What the vault can't cover becomes debt: while in debt the kingdom's guilds are suspended and it can't claim territory or buy land.";
        public boolean growthEnabled = false;
        public List<Milestone> growthMilestones = new ArrayList<>(List.of(new Milestone(14, 5), new Milestone(28, 10), new Milestone(56, 15)));
        public long taxPerMissingMember = 5000;  // 50 silver
        public int taxIntervalDays = 7;
        public List<String> debtBlockedCommands = new ArrayList<>(List.of("kingdom claim", "flanrent claim"));

        public static class Milestone {
            public int days, members;
            public Milestone() {}
            Milestone(int d, int m) { days = d; members = m; }
        }
        public String _foundReadme = "To found a guild the founder's kingdom needs members: 2 under 20 active players, 3 from 20, 5 from 40 (foundMembersSteps: activePlayers=members).";
        public java.util.Map<String, Integer> foundMembersSteps = new java.util.LinkedHashMap<>(java.util.Map.of("0", 2, "20", 3, "40", 5));
        public int maxGuildsLedPerPlayer = 1;
        public String _viceReadme = "Every guild with 2+ members needs a vice master (named by the master with /guild vice). Without one for viceDeadlineHours the top contributor is picked. "
                + "The vice takes over when the master leaves or hasn't logged in for masterInactiveDays.";
        public int viceDeadlineHours = 72;
        public String _warReadme = "warForcesPvp: while two kingdoms are at war (Tensura Kingdoms), their members and joined allies can always hurt each other, even on a PvE server or with PvP flags off.";
        public boolean warForcesPvp = true;
        public int masterInactiveDays = 14;
        public int maxPartySize = 5;
        public boolean trialRanksRequireGodMode = true;            // SS / SSS only for players with OWASkillLock God Mode
        public String godModePermission = "owaskilllock.unlocked_godmode";
        public String godModeTag = "owa_godmode";
        public String partyRewardMode = "chest"; // chest: rewards go into the party chest (/party chest); split: equal shares, rest to whoever hands in; submitter: all to whoever hands in
        public List<String> sponsorKingdomRanks = new ArrayList<>(List.of("KING", "LORD"));
        public boolean showGuildTag = true;
        public String guildTagColor = "gold";
        public boolean showRankInTag = true;
        public int guildNameMinLength = 3;
        public int guildNameMaxLength = GUILD_NAME_HARD_MAX; // capped at 15 so the name fits the card banner
        public int guildNameCooldownHours = 24;
        public List<String> blockedNameWords = new ArrayList<>();
    }

    public static class LevelDef {
        public int level;
        public int exp;
        public int maxMembers;
        public int boardSections;
        public LevelDef() {}
        public LevelDef(int level, int exp, int maxMembers, int boardSections) { this.level = level; this.exp = exp; this.maxMembers = maxMembers; this.boardSections = boardSections; }
    }

    public static class Levels {
        public String _readme = "Guild levels, lowest first. A guild reaches a level when its guild EXP is at least 'exp'. maxMembers caps who can join; boardSections = how many 3x2 board sections the guild may own in total (e.g. 2 = one 6x2 board or two 3x2 boards). Each wall block of a board holds one bounty.";
        public List<LevelDef> levels = defaults();

        static List<LevelDef> defaults() {
            List<LevelDef> l = new ArrayList<>();
            l.add(new LevelDef(1, 0, 10, 1));
            l.add(new LevelDef(2, 500, 15, 2));
            l.add(new LevelDef(3, 1500, 20, 3));
            l.add(new LevelDef(4, 4000, 30, 4));
            l.add(new LevelDef(5, 10000, 50, 6));
            return l;
        }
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
            l.add(new RankDef("SS", 0, "dark_purple", true));
            l.add(new RankDef("SSS", 0, "dark_red", true));
            return l;
        }
    }

    public static class Bounties {
        public String _readme = "Bounty settings. rankExp = player EXP for finishing a bounty of that rank. guildExpShare = part of that EXP the guild also gets. rewardBlacklist entries ending in * match by prefix.";
        public java.util.Map<String, Integer> rankExp = new java.util.LinkedHashMap<>(java.util.Map.of());
        public double guildExpShare = 0.10;
        public List<String> rewardBlacklist = new ArrayList<>(List.of("tensura:hihiirokane*"));
        public String _huntBlacklistReadme = "Creatures that can't be hunted (not offered, not accepted). Entity ids; entries ending in * match by prefix, e.g. beyond_gacha_c:* for a whole mod.";
        public List<String> huntBlacklist = new ArrayList<>(List.of("beyond_gacha_c:*"));
        public boolean postRequiresSameKingdom = true;
        public int maxPostedPerPlayer = 0;        // 0 = no limit on how many bounties a player can have up
        public int postsPerCycle = 0;             // 0 = no posting cycle             // after posting this many, a player waits postCooldownHours before posting again
        public int postCooldownHours = 24;
        public int sameTargetCooldownHours = 24;   // a poster can't post another bounty for the same item/creature for this long
        public int maxActivePerPlayer = 3;
        public int maxAmount = 256;
        public int minAmount = 10;                // no "kill 1 zombie" / "bring 1 apple" bounties
        public String _coinReadme = "coinValues: what each coin is worth in bronze (your server converts 100:1). minRewardValue: the reward (coins + items at market price, see item_prices.json) must be worth at least this much in bronze. "
                + "guildBonusPercent: on completion the guild pays this share of the reward's coin value on top, in coins, to whoever completes it.";
        public java.util.Map<String, Long> coinValues = new java.util.LinkedHashMap<>();
        public long minRewardValue = 10;
        public String _autoReadme = "Guild bounties: guilds staff switch on with /guildadmin autobounties <guild> on post autoPerDay bounties of their own each day, at random times, "
                + "paid by the guild (nobody's coins), worth autoRewardMultiplier x the market price. They stay up autoBoardHours. "
                + "autoHunts / autoGathers: what they can ask for - target id, min and max amount (10-256), and optionally a rank (empty = worked out from the mob or reward).";
        public int autoPerDay = 6;
        public double autoRewardMultiplier = 1.5;
        public int autoBoardHours = 24;
        public java.util.List<AutoEntry> autoHunts = new java.util.ArrayList<>(java.util.List.of(
                new AutoEntry("minecraft:zombie", 10, 30), new AutoEntry("minecraft:skeleton", 10, 30), new AutoEntry("minecraft:spider", 10, 25),
                new AutoEntry("minecraft:creeper", 10, 20), new AutoEntry("minecraft:enderman", 10, 16), new AutoEntry("minecraft:witch", 10, 15),
                new AutoEntry("minecraft:slime", 10, 25), new AutoEntry("minecraft:drowned", 10, 20), new AutoEntry("minecraft:pillager", 10, 15),
                new AutoEntry("minecraft:blaze", 10, 20), new AutoEntry("minecraft:magma_cube", 10, 20), new AutoEntry("minecraft:wither_skeleton", 10, 15)));
        public java.util.List<AutoEntry> autoGathers = new java.util.ArrayList<>(java.util.List.of(
                new AutoEntry("minecraft:oak_log", 32, 64), new AutoEntry("minecraft:cobblestone", 64, 128), new AutoEntry("minecraft:wheat", 32, 64),
                new AutoEntry("minecraft:coal", 32, 64), new AutoEntry("minecraft:iron_ingot", 16, 32), new AutoEntry("minecraft:gold_ingot", 10, 24),
                new AutoEntry("minecraft:redstone", 32, 64), new AutoEntry("minecraft:leather", 16, 32), new AutoEntry("minecraft:string", 16, 32),
                new AutoEntry("minecraft:bone", 16, 32), new AutoEntry("minecraft:sugar_cane", 32, 64), new AutoEntry("minecraft:glowstone_dust", 16, 32)));
        public static class AutoEntry {
            public String target = ""; public int min = 10, max = 32; public String rank = "";
            public AutoEntry() {}
            AutoEntry(String t, int a, int b) { target = t; min = a; max = b; }
        }
        public double guildBonusPercent = 0.10;
        public String _huntReadme = "Hunt pricing by mob strength (max health + 2x attack damage). Each tier: the mob's rank, the strongest mob it covers (maxStrength), "
                + "the lowest reward per kill (minPerKill) and the market price per kill (fairPerKill), in bronze. A hunt must pay at least minPerKill x amount. "
                + "Posters may pay more, but the guild's bonus is only worked out on the market price. rankTolerance: how many ranks the bounty may sit above or below the mob's rank. "
                + "gatherMinShare: a gather bounty must pay at least this share of the items' market price.";
        public List<HuntTier> huntTiers = new ArrayList<>(List.of(
                new HuntTier("F", 30, 1, 3), new HuntTier("E", 50, 3, 6), new HuntTier("D", 100, 5, 12),
                new HuntTier("C", 200, 15, 30), new HuntTier("B", 400, 40, 80), new HuntTier("A", 800, 100, 200),
                new HuntTier("S", Integer.MAX_VALUE, 250, 600)));
        public int rankTolerance = 1;
        public double gatherMinShare = 0.5;

        public String _escortReadme = "Protection duty bounties: the poster pays per length (minutes -> bronze), plus escortBossExtra for a boss fight. "
                + "After a guard accepts, the poster has escortStartMinutes to run /protect start. One protection job post per escortCooldownHours.";
        public Map<String, Integer> escortPrices = new LinkedHashMap<>(Map.of("10", 20, "30", 50, "60", 90));
        public int escortBossExtra = 10;
        public int escortStartMinutes = 5;
        public int escortCooldownHours = 24;
        public int escortLeashBlocks = 32;
        public int escortNoteMaxLength = 60;
        public String _mobRanksReadme = "Per-mob rank overrides for hunts, when the strength formula puts a mob in the wrong rank. Entity id -> rank (F to S); "
                + "ids ending in * match by prefix. Set in game with /guildadmin mobrank <entity> <rank|clear>.";
        public Map<String, String> mobRanks = new LinkedHashMap<>();

        public static class HuntTier {
            public String rank; public int maxStrength; public double minPerKill, fairPerKill;
            public HuntTier() {}
            HuntTier(String r, int s, double min, double fair) { rank = r; maxStrength = s; minPerKill = min; fairPerKill = fair; }
        }
        public int boardHeight = 2;
        public int boardSectionWidth = 3;
        public String _timeReadme = "boardHours: how long a bounty stays on the board before it expires and the reward goes back to the poster's /bounty chest. "
                + "huntHours: once someone takes a bounty, how long they have to accept, finish and hand it in; if they run out it goes back on the board. 0 = no limit.";
        public java.util.Map<String, Integer> boardHours = new java.util.LinkedHashMap<>();
        public java.util.Map<String, Integer> huntHours = new java.util.LinkedHashMap<>();

        Bounties() {
            rankExp.put("F", 10); rankExp.put("E", 20); rankExp.put("D", 40); rankExp.put("C", 80);
            rankExp.put("B", 150); rankExp.put("A", 300); rankExp.put("S", 600);
            boardHours.put("F", 72); boardHours.put("E", 96); boardHours.put("D", 120); boardHours.put("C", 168);
            boardHours.put("B", 240); boardHours.put("A", 288); boardHours.put("S", 336);
            huntHours.put("F", 24); huntHours.put("E", 24); huntHours.put("D", 48); huntHours.put("C", 48);
            huntHours.put("B", 72); huntHours.put("A", 96); huntHours.put("S", 120);
            coinValues.put("tensura:bronze_coin", 1L); coinValues.put("tensura:silver_coin", 100L);
            coinValues.put("tensura:gold_coin", 10_000L); coinValues.put("tensura:stellar_gold_coin", 1_000_000L);
        }

        public long boardMs(String rank) { return boardHours.getOrDefault(rank, 0) * 3_600_000L; }
        public long huntMs(String rank) { return huntHours.getOrDefault(rank, 0) * 3_600_000L; }
    }

    public static class Trial {
        public int requiredExp;
        public Fee fee = new Fee("tensura:gold_coin", 10);
        public int cooldownHours = 72;
        public int timeLimitSeconds = 600;
        public int arenaRadius = 30;
        public String dimension = "";
        public double[] playerSpawn;      // x, y, z
        public double[] bossSpawn;        // x, y, z
        public String npcMessage = "";    // what the receptionist says on the trial screen ({fee}, {time}, {exp}, {founder}, {guild} are filled in)
        public int guildExpReward;        // guild EXP for the guild the trial was taken at, when passed
        public Trial() {}
        Trial(int exp, int guildExp, String msg) { requiredExp = exp; guildExpReward = guildExp; npcMessage = msg; }
        public int maxTotems = 1;         // totems that work for the challenger during the trial
        public double shadowPower = 1.0;  // Shadow's health and damage compared to the challenger (1.0 = exactly them)
        public boolean ready() { return !dimension.isBlank() && playerSpawn != null && bossSpawn != null; }
    }

    public static class Trials {
        public String _readme = "SS/SSS trials (need OWASkillLock + God Mode). The challenger fights their own Shadow: a copy of themselves as they are when the trial starts "
                + "(skin, gear, stats, energy, current race) that fights the way the guild recorded them fighting since rank F, using 3 of their current combat skills. "
                + "Set the arena with /guildadmin trial setup <SS|SSS> player|boss. During a trial the challenger can't place or break blocks, use buckets/fire, ender pearls or chorus fruit, or cast trialBannedSkills, and only maxTotems totems work. shadowPower scales its health and damage. shadowSkillBlocklist: skill ids (or 'mod:*') the Shadow must never pick.";
        public java.util.List<String> shadowSkillBlocklist = new java.util.ArrayList<>();
        public String _nonCombatReadme = "The Shadow only picks attack skills: ones whose code deals damage. These are skipped even so (support, movement, sensing). Toggle-only skills are skipped too.";
        public java.util.List<String> shadowNonCombatSkills = new java.util.ArrayList<>(java.util.List.of(
                "*perception*", "*sense*", "*researcher*", "*analyst*", "*sage*", "*appraisal*", "*detection*", "*telepathy*", "*search*", "*observ*", "*identification*",
                "*heal*", "*recovery*", "*antidote*", "*barrier*", "*protection*", "*teleport*", "*warp*", "*gate*", "*escape*", "*float*", "*lighten*",
                "*storage*", "*invisible*", "*reinforcement*", "*strength_magic*", "*agility*", "*seer*", "*seeker*", "*traveler*", "*reincarnation*",
                "*summon*", "*doppelganger*", "*body_double*", "*create_undead*", "*shrink*", "*_wall*", "*gourmet*", "*gourmand*"));
        public String _buildingReadme = "Skills that build, break or reshape blocks. Neither the challenger nor the Shadow can use these during a trial. Wildcards allowed.";
        public java.util.List<String> trialBannedSkills = new java.util.ArrayList<>(java.util.List.of(
                "*earth_manipulation*", "*earth_domination*", "*molecular_manipulation*", "*earth_magic*", "*earth_lock*",
                "*liquidize*", "*drainage*", "*freeze*", "*fusionist*", "*degenerate*"));
        public String _healingReadme = "Healing skills the challenger has are always copied to the Shadow (on top of its 3 combat skills) but kept at base level (unmastered) even if the challenger mastered them. Wildcards: '*regeneration*', 'tensura:*'.";
        public java.util.List<String> shadowBaseHealingSkills = new java.util.ArrayList<>(java.util.List.of("*regeneration*", "*heal*", "*recovery*"));
        public java.util.Map<String, Trial> trials = new java.util.LinkedHashMap<>();
        Trials() {
            trials.put("SS", new Trial(10000, 1000, "So, you wish to stand among the SS rank. Few gods have tried, fewer still have returned. "
                    + "The guild has watched every fight you've fought since you were rank F. In the arena you will face the one who knows you best: yourself. "
                    + "Defeat your Shadow alone within {time} minutes. Fall, flee or run out of time, and you must wait before trying again. The fee is {fee}."));
            Trial sss = new Trial(20000, 2500, "The SSS trial... I haven't opened that gate in a long time. "
                    + "Your Shadow will meet you there stronger than you are, holding nothing back. Defeat it alone within {time} minutes, and your name will be known across every kingdom. "
                    + "The fee is {fee}. Are you certain?");
            sss.shadowPower = 1.5;
            sss.maxTotems = 2;
            trials.put("SSS", sss);
        }
    }

    public static class Prices {
        public String _readme = "Market prices the guild uses for its 10% completion bonus on item rewards, in bronze per item. Taken from the Spud's Shops price guide quests (midpoint of each range). "
                + "match: item ids, 'mod:*' wildcards, '#tag', or 'meal:<mod>' (that mod's filling meals). First match wins. Enchanted books are priced automatically (low 125, max level 350, Mending 1500). Unlisted items count as 0, but the bonus is never below 1 bronze.";
        public List<Price> prices = defaults();

        public static class Price {
            public List<String> match = new ArrayList<>();
            public double price;
            public String section;
            public Price() {}
            Price(List<String> m, double p, String s) { match = new ArrayList<>(m); price = p; section = s.isEmpty() ? null : s; }
        }

        static List<Price> defaults() {
            List<Price> l = new ArrayList<>();
            l.add(new Price(java.util.List.of(), 0, "Ores & metals (from the Spud's Shops price guide; midpoint of each range, per item, in bronze)"));
            l.add(new Price(java.util.List.of("minecraft:coal", "minecraft:copper_ingot", "minecraft:raw_copper"), 1.17, ""));
            l.add(new Price(java.util.List.of("minecraft:redstone", "minecraft:lapis_lazuli"), 3.0, ""));
            l.add(new Price(java.util.List.of("minecraft:iron_ingot", "minecraft:raw_iron"), 7.5, ""));
            l.add(new Price(java.util.List.of("minecraft:gold_ingot", "minecraft:raw_gold"), 11.5, ""));
            l.add(new Price(java.util.List.of("tensura:raw_silver", "tensura:silver_ingot"), 15.0, ""));
            l.add(new Price(java.util.List.of("minecraft:emerald"), 50.0, ""));
            l.add(new Price(java.util.List.of("minecraft:diamond"), 250.0, ""));
            l.add(new Price(java.util.List.of("minecraft:ancient_debris"), 750.0, ""));
            l.add(new Price(java.util.List.of("minecraft:netherite_ingot"), 3000.0, ""));
            l.add(new Price(java.util.List.of(), 0, "Monster materials"));
            l.add(new Price(java.util.List.of("tensura:monster_leather_d"), 1.5, ""));
            l.add(new Price(java.util.List.of("tensura:monster_leather_c"), 7.5, ""));
            l.add(new Price(java.util.List.of("tensura:monster_leather_b"), 102.5, ""));
            l.add(new Price(java.util.List.of("tensura:monster_leather_a", "tensura:monster_leather_special_a"), 300.0, ""));
            l.add(new Price(java.util.List.of("tensura:giant_ant_carapace", "tensura:insectar_carapace", "tensura:knight_spider_carapace", "tensura:armorsaurus_scale", "tensura:armorsaurus_shell", "tensura:serpent_scale", "tensura:charybdis_scale", "tensura:spider_fang", "tensura:centipede_stinger", "tensura:copper_shell"), 875.0, ""));
            l.add(new Price(java.util.List.of("tensura:low_quality_magic_crystal"), 17.5, ""));
            l.add(new Price(java.util.List.of("tensura:medium_quality_magic_crystal"), 45.0, ""));
            l.add(new Price(java.util.List.of("tensura:high_quality_magic_crystal"), 350.0, ""));
            l.add(new Price(java.util.List.of("tensura:magic_ore"), 375.0, ""));
            l.add(new Price(java.util.List.of("tensura:elemental_essence", "tensura:dragon_essence", "tensura:daemon_essence"), 1750.0, ""));
            l.add(new Price(java.util.List.of(), 0, "Rare metals & cores"));
            l.add(new Price(java.util.List.of("tensura:low_magisteel_ingot"), 225.0, ""));
            l.add(new Price(java.util.List.of("tensura:high_magisteel_ingot"), 750.0, ""));
            l.add(new Price(java.util.List.of("tensura:pure_magisteel_ingot"), 2250.0, ""));
            l.add(new Price(java.util.List.of("tensura:mithril_ingot"), 4000.0, ""));
            l.add(new Price(java.util.List.of("tensura:orichalcum_ingot"), 7500.0, ""));
            l.add(new Price(java.util.List.of("tensura:adamantite_ingot"), 15000.0, ""));
            l.add(new Price(java.util.List.of("tensura:unicorn_horn"), 1750.0, ""));
            l.add(new Price(java.util.List.of("minecraft:heavy_core", "mysticism:darkness_core"), 400.0, ""));
            l.add(new Price(java.util.List.of("tensura:blade_tiger_tail"), 10000.0, ""));
            l.add(new Price(java.util.List.of("tensura:daemon_core", "tensura:warp_core"), 35000.0, ""));
            l.add(new Price(java.util.List.of(), 0, "Food & farming"));
            l.add(new Price(java.util.List.of("minecraft:wheat", "minecraft:carrot", "minecraft:potato", "minecraft:beetroot", "minecraft:sugar_cane", "minecraft:melon_slice"), 0.7, ""));
            l.add(new Price(java.util.List.of("minecraft:bread", "minecraft:cooked_beef", "minecraft:cooked_cod", "minecraft:cooked_salmon"), 2.8, ""));
            l.add(new Price(java.util.List.of("meal:farmersdelight", "meal:croptopia"), 17.5, ""));
            l.add(new Price(java.util.List.of("minecraft:golden_apple"), 250.0, ""));
            l.add(new Price(java.util.List.of("tensura:raw_*_meat", "tensura:knight_spider_leg"), 250.0, ""));
            l.add(new Price(java.util.List.of(), 0, "Mob drops"));
            l.add(new Price(java.util.List.of("minecraft:rotten_flesh"), 0.12, ""));
            l.add(new Price(java.util.List.of("minecraft:bone", "minecraft:string", "minecraft:spider_eye"), 0.7, ""));
            l.add(new Price(java.util.List.of("minecraft:gunpowder", "minecraft:slime_ball"), 2.3, ""));
            l.add(new Price(java.util.List.of("minecraft:ender_pearl", "minecraft:blaze_rod"), 15.0, ""));
            l.add(new Price(java.util.List.of("minecraft:shulker_shell"), 150.0, ""));
            l.add(new Price(java.util.List.of("minecraft:nether_star"), 12500.0, ""));
            l.add(new Price(java.util.List.of(), 0, "Building blocks"));
            l.add(new Price(java.util.List.of("minecraft:dirt", "minecraft:cobblestone", "minecraft:sand", "minecraft:gravel", "minecraft:netherrack"), 0.23, ""));
            l.add(new Price(java.util.List.of("#minecraft:logs"), 0.94, ""));
            l.add(new Price(java.util.List.of("minecraft:stone", "#minecraft:planks", "minecraft:glass", "minecraft:smooth_stone", "minecraft:bricks"), 0.86, ""));
            l.add(new Price(java.util.List.of("minecraft:*_concrete", "minecraft:*terracotta", "minecraft:quartz", "minecraft:prismarine"), 2.3, ""));
            l.add(new Price(java.util.List.of(), 0, "Gear (enchanted books: low level 125, max level 350, Mending 1500 - handled automatically)"));
            l.add(new Price(java.util.List.of("tensura:knight_spider_carapace_helmet*", "tensura:knight_spider_carapace_chestplate*", "tensura:knight_spider_carapace_leggings*", "tensura:knight_spider_carapace_boots*", "tensura:serpent_scalemail_helmet*", "tensura:serpent_scalemail_chestplate*", "tensura:serpent_scalemail_leggings*", "tensura:serpent_scalemail_boots*"), 250.0, ""));
            l.add(new Price(java.util.List.of("tensura:armorsaurus_scalemail_helmet*", "tensura:armorsaurus_scalemail_chestplate*", "tensura:armorsaurus_scalemail_leggings*", "tensura:armorsaurus_scalemail_boots*", "tensura:low_magisteel_helmet", "tensura:low_magisteel_chestplate", "tensura:low_magisteel_leggings", "tensura:low_magisteel_boots"), 625.0, ""));
            l.add(new Price(java.util.List.of("minecraft:iron_sword", "minecraft:iron_pickaxe", "minecraft:iron_axe", "minecraft:iron_shovel", "minecraft:iron_hoe", "minecraft:iron_helmet", "minecraft:iron_chestplate", "minecraft:iron_leggings", "minecraft:iron_boots"), 100.0, ""));
            l.add(new Price(java.util.List.of("minecraft:diamond_sword", "minecraft:diamond_pickaxe", "minecraft:diamond_axe", "minecraft:diamond_shovel", "minecraft:diamond_hoe", "minecraft:diamond_helmet", "minecraft:diamond_chestplate", "minecraft:diamond_leggings", "minecraft:diamond_boots"), 500.0, ""));
            l.add(new Price(java.util.List.of("minecraft:netherite_sword", "minecraft:netherite_pickaxe", "minecraft:netherite_axe", "minecraft:netherite_shovel", "minecraft:netherite_hoe", "minecraft:netherite_helmet", "minecraft:netherite_chestplate", "minecraft:netherite_leggings", "minecraft:netherite_boots"), 4000.0, ""));
            return l;
        }
    }

    public static Prices prices = new Prices();

    public static class Jobs {
        public String _readme = "Kingdom jobs (/job). Players in a kingdom take one job at a time; it lasts jobHours, then the same job can't be retaken for cooldownHours. "
                + "Doing the work earns job XP (capped per real day) and pays coins every payEverySeconds. Job levels give a small attribute perk. "
                + "Each job: label, desc, counts (what earns XP), attr (attribute for the perk), perLevel (perk per level), xp per action, pay (coin multiplier).";
        public boolean enabled = true;
        public boolean payFromVault = false;     // false: coins are new (given to the worker). true: paid out of the kingdom vault
        public int xpPerBronze = 250;            // job XP worth 1 bronze coin (each job's pay multiplies this)
        public int dailyXpCap = 3000;
        public int maxLevel = 20;
        public int jobHours = 24;
        public int cooldownHours = 24;
        public int payEverySeconds = 60;
        public List<String> assignRanks = new ArrayList<>(List.of("KING", "LORD"));
        public String coin = "tensura:bronze_coin";
        public int bossHealth = 100;             // non-monster mobs with this much health still count for Guards
        public Map<String, Job> jobs = new LinkedHashMap<>();

        public static class Job {
            public String label, desc, counts, attr;
            public double perLevel, pay;
            public int xp;
            public Job() {}
            Job(String label, String desc, String counts, String attr, double perLevel, int xp, double pay) {
                this.label = label; this.desc = desc; this.counts = counts; this.attr = attr; this.perLevel = perLevel; this.xp = xp; this.pay = pay;
            }
        }

        Jobs() {
            jobs.put("guard", new Job("Guard", "Kill hostile mobs.", "Hostile monsters and bosses (anything with 100+ health, even if it drops no XP). Not animals, villagers or tamed pets.", "minecraft:generic.attack_damage", 0.15, 10, 1.5));
            jobs.put("miner", new Job("Miner", "Mine ores.", "Any ore block, including modded ores. Stone and other blocks do not count.", "minecraft:player.mining_efficiency", 0.4, 8, 1.25));
            jobs.put("farmer", new Job("Farmer", "Harvest fully grown crops.", "Crops only when fully grown (wheat, carrots, potatoes, beetroot and similar). Unripe crops do not count.", "minecraft:generic.luck", 0.1, 4, 1));
            jobs.put("hunter", new Job("Hunter", "Hunt animals and mobs that drop food.", "Any animal or mob that drops a food item (meat, fish, eggs and similar). Tamed pets, villagers and players do not count.", "minecraft:generic.movement_speed", 0.002, 6, 1.1));
            jobs.put("fisher", new Job("Fisher", "Catch fish with a fishing rod.", "Each successful catch with a fishing rod. Junk and treasure count too.", "minecraft:generic.oxygen_bonus", 0.15, 5, 1));
            jobs.put("lumberjack", new Job("Lumberjack", "Chop logs.", "Any log, including stripped logs. Planks and leaves do not count.", "minecraft:player.block_break_speed", 0.04, 2, 0.75));
        }
    }

    public static Jobs jobs = new Jobs();

    public static General general = new General();
    public static Trials trials = new Trials();
    public static Bounties bounties = new Bounties();
    public static Ranks ranks = new Ranks();
    public static Levels levels = new Levels();

    public static Path dir() { return FMLPaths.CONFIGDIR.get().resolve(KingdomGuild.MODID); }

    public static void load() {
        general = read("general.json", General.class, new General());
        ranks = read("ranks.json", Ranks.class, new Ranks());
        levels = read("guild_levels.json", Levels.class, new Levels());
        bounties = read("bounties.json", Bounties.class, new Bounties());
        trials = read("trials.json", Trials.class, new Trials());
        prices = read("item_prices.json", Prices.class, new Prices());
        jobs = read("jobs.json", Jobs.class, new Jobs());
        for (LevelDef d : levels.levels) if (d.boardSections <= 0) d.boardSections = 1;
        if (levels.levels == null || levels.levels.isEmpty()) levels.levels = Levels.defaults();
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

    public static void saveBounties() {
        try { write(dir().resolve("bounties.json"), bounties); } catch (Exception e) { KingdomGuild.LOG.error("Could not save bounties.json", e); }
    }

    public static void saveGeneral() {
        try { write(dir().resolve("general.json"), general); } catch (Exception e) { KingdomGuild.LOG.error("Could not save general.json", e); }
    }

    public static void saveTrials() {
        try { write(dir().resolve("trials.json"), trials); } catch (Exception e) { KingdomGuild.LOG.error("Could not save trials.json", e); }
    }

    private static void write(Path p, Object v) throws Exception {
        try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) { GSON.toJson(v, w); }
    }

    private GuildConfig() {}
}
