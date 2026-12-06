# Tensura Kingdom Guild

A guild system for NeoForge 1.21.1 built around **Tensura Kingdoms & Factions**. Replaces TenSura Guild.

## How guilds work
- **Guilds are named places.** There is no default guild. A **king** founds one with `/guild create <name>` (3-15 characters, so it always fits the card banner). No NPC is needed to found it.
- **Sponsorship:** a kingdom's **King or Lord** can `/sponsor <player>` a member of their own kingdom. That member can then found one guild with `/guild create`. Ranks that can sponsor are set in `sponsorKingdomRanks`.
- **Front desk:** staff look at a CustomNPC and run `/guild add <guild name>`. Every NPC linked to the same guild shares its name and data. `/guild unlink` removes the link; the Guild Seal shows which guild an NPC belongs to (sneak-click to unlink).
- **Joining:** players right-click a guild's receptionist. Their first join gives them a **Guild Card** (their license). Players can be in several guilds (`maxGuildsPerPlayer`); their **main guild** shows in their name tag and on the card.
- **Player rank** F → S from EXP follows the player across guilds. **SS / SSS** are trial ranks (`/guildadmin trial`).
- **Guild level** comes from the guild's own EXP (`guild_levels.json`). Higher levels allow more members and more open bounties.
- **Guild Card**: soulbound, can't be dropped, comes back after death, texture changes with rank. Right-click to open it.

## Commands
| Command | Who |
|---|---|
| `/guild` | Your license, rank and guilds |
| `/guild card` | Open your Guild Card |
| `/guild list` / `/guild info <guild>` | All guilds / one guild's details |
| `/guild create <name>` | Kings, sponsored members, or `kingdom_guild.create` |
| `/sponsor <player>` (also `/guild sponsor`) | King or Lord, for a member of their kingdom |
| `/guild main <guild>` / `/guild leave <guild>` | Members |
| `/guild rename <name>` / `/guild transfer <player>` / `/guild kick <player>` / `/guild disband <guild>` | Guildmaster |
| `/guild add <guild>` / `/guild unlink` | Staff (`kingdom_guild.add`), while looking at an NPC |
| `/guildadmin reload \| exp \| guildexp \| trial \| card \| player \| sponsor \| delete \| setmaster` | Staff (`kingdom_guild.admin`) |

## Permission nodes (LuckPerms)
| Node | Default | Allows |
|---|---|---|
| `kingdom_guild.create` | ops | Found guilds without being a king or sponsored |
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
