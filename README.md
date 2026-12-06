# Tensura Kingdom Guild

A guild system for NeoForge 1.21.1 built around **Tensura Kingdoms & Factions**. Replaces TenSura Guild.

## How guilds work
- **Guilds are named places.** There is no default guild. A **king** founds one with `/guild create <name>` (3-15 characters, so it always fits the card banner). No NPC is needed to found it.
- **Sponsorship:** a kingdom's **King or Lord** can `/sponsor <player>` a member of their own kingdom. That member can then found one guild with `/guild create`. Ranks that can sponsor are set in `sponsorKingdomRanks`.
- **Front desk:** staff look at a CustomNPC and run `/guild add <guild name>`. Every NPC linked to the same guild shares its name and data. `/guild unlink` removes the link; the Guild Seal shows which guild an NPC belongs to (sneak-click to unlink).
- **Joining:** players right-click a guild's receptionist. Their first join gives them a **Guild Card** (their license). Players can be in several guilds (`maxGuildsPerPlayer`); their **main guild** shows in their name tag and on the card.
- **Player rank** F → S from EXP follows the player across guilds. **SS / SSS** only exist when **OWASkillLock** is installed (without it, S is the top rank). They're earned by passing a **trial** and need SkillLock **God Mode** (`trialRanksRequireGodMode`; detected from the `owaskilllock.unlocked_godmode` permission or the `owa_godmode` tag).
- **Guild level** comes from the guild's own EXP (`guild_levels.json`). Higher levels allow more members and more open bounties.
- **Guild Card**: soulbound, can't be dropped, comes back after death, texture changes with rank. Right-click to open it.


## Bounties (batch 2)
- **Bounty Paper**: craft 4 from paper + ink sac. Right-click a blank one to write a bounty: **Hunt** (kill X of a creature) or **Gather** (bring X of an item), a rank **F-S** (sets EXP and the minimum rank to accept) and up to 3 reward stacks, which are held on the paper. Sneak + use a signed paper to clear it and get the rewards back.
- **Bounty boards**: build any frame with a back wall exactly **2 blocks tall and 3, 6, 9... wide**, made of a different block from its surroundings. Staff look at the wall and run `/board create <guild>`. Each 3x2 is one **board section**; a guild's level sets how many sections it may own (`boardSections` in `guild_levels.json`). Each wall block holds one bounty. `/board info`, `/board remove` (or sneak-break as staff).
- **Posting**: right-click the board with a signed paper. Only members of the guild's kingdom can post (`postRequiresSameKingdom`). Right-click empty-handed to see the board, take a bounty **Solo** or as a **Party** (registered party, every member online), or **Withdraw** your own.
- **Receptionist**: **Accept bounty** (needs the rank), **Hand in bounty** (Gather takes the items, which go to the poster as a delivery), **Give up bounty**, **Bounty chest**, **New card**.
- **Bounty chest** (`/bounty chest`): a take-only double chest per player where gathered goods for posters, refunds, offline party shares and party chest leftovers land. If it's full, items queue and move in as you make room.
- **EXP**: player EXP by bounty rank (`rankExp` in `bounties.json`); the guild gets `guildExpShare` (10%). Bounties are the only EXP source.
- Hihi'Irokane (`tensura:hihiirokane*`) can't be a reward (`rewardBlacklist`).

## Trials (SS / SSS)
- Needs OWASkillLock and God Mode. SS: rank S with `requiredExp` (default 10,000). SSS: SS first, then 20,000 EXP. A fee in Tensura coins (`trials.json`).
- Licensed players with a trial ahead see an **SS Trial** / **SSS Trial** button at the receptionist. It opens the trial screen: the receptionist's speech (`npcMessage` per trial, with `{fee}`, `{time}`, `{exp}`), every condition with a tick or cross, the fee, and **Start Trial** (only clickable once everything is met). They're teleported to the arena and fight **the guild's founder**: a fresh copy of the trial clone (your stats/AI/gear template) wearing the founder's skin and name, titled "Guildmaster of <guild>". Solo (nobody else can damage it).
- Win: rank granted, server-wide announcement, teleported back, and the guild whose receptionist they took it at gains `guildExpReward` guild EXP (default 2,000 SS / 5,000 SSS). The EXP requirement is the player's own EXP; the guild's level doesn't matter. Fail (death, leaving the arena radius, logging out, time limit): boss removed, teleported back, cooldown (`cooldownHours`, default 72).
- Setup per trial: save the boss with the CNPC cloner, then `/guildadmin trial setup SS player` (stand where the challenger appears), `/guildadmin trial setup SS boss` (where the boss spawns), `/guildadmin trial setup SS clone <tab> <clone name>`. `/guildadmin trial info` shows what's set. `/guildadmin trial grant <player> <SS|SSS|none>` for manual changes.

## Parties
- `/party create <name>` (max 5 by `maxPartySize`), `/party invite <player>`, `/party accept`, `/party leave`, `/party kick <player>`, `/party disband` (also at a receptionist), `/party` for info.
- The leader registers the party at a receptionist (**Register party**, type the exact name). Registered parties share bounties: kills by any member count, every member gets the bounty's full EXP, and the reward goes once into the **party chest** (`/party chest`, members only; `/party chest lock|unlock` by the leader). `partyRewardMode`: `chest` (default), `split`, or `submitter`.

## Card designs
Each rank can have its own card art: `assets/kingdom_guild/card_layouts/<rank>.json` (e.g. `s.json`, `ss.json`, `sss.json`) points at a texture and says where the portrait, name, guild name, EXP bar and quest text go, in pixels of the art. Ranks without a file use `default.json`. A resource pack can replace or add any of them.

## Commands
| Command | Who |
|---|---|
| `/guild` | Your license, rank and guilds |
| `/guild card` | Open your Guild Card |
| `/guild list` / `/guild info <guild>` | All guilds / one guild's details |
| `/guild create <name>` | A kingdom's King, or a member sponsored by their King/Lord (must be in a kingdom) |
| `/sponsor <player>` (also `/guild sponsor`) | King or Lord, for a member of their kingdom |
| `/guild main <guild>` / `/guild leave <guild>` | Members |
| `/guild rename <name>` / `/guild transfer <player>` / `/guild kick <player>` / `/guild disband <guild>` | Guildmaster |
| `/guild add <guild>` / `/guild unlink` | Staff (`kingdom_guild.add`), while looking at an NPC |
| `/guildadmin reload \| exp \| guildexp \| trial \| card \| player \| sponsor \| delete \| setmaster` | Staff (`kingdom_guild.admin`) |

## Permission nodes (LuckPerms)
| Node | Default | Allows |
|---|---|---|
| `kingdom_guild.create` | nobody | Found guilds without being King or sponsored (still needs a kingdom when Tensura Kingdoms is installed) |
| `kingdom_guild.sponsor` | everyone | Use `/sponsor` (still needs King/Lord rank) |
| `kingdom_guild.add` | ops | `/guild add`, `/guild unlink`, the Guild Seal |
| `kingdom_guild.admin` | ops | `/guildadmin` |

## Config
`config/kingdom_guild/general.json`, `ranks.json` and `guild_levels.json` (created on first launch). Edit, then `/guildadmin reload`.

## Building
GitHub Actions builds every push to `main` and posts the jar as a release named `build-N`.

## Coming next
- Batch 2: bounty board (kingdom members post, anyone takes; item or Tensura coin rewards held in escrow)
- Batch 3: SS/SSS trials, rank perks, a real "Guild" job in the CustomNPCs job menu
