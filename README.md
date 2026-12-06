# Tensura Kingdom Guild

A guild system for NeoForge 1.21.1 built around **Tensura Kingdoms & Factions**. Replaces TenSura Guild.

## Batch 1 (this version)
- **Guild ranks** F → E → D → C → B → A → S from guild EXP. **SS** and **SSS** are trial ranks (granted with `/guildadmin trial`).
- **Guild Card**: soulbound, bound to its owner, can't be dropped, comes back after death, and the texture changes with rank. Right-click to open the full card.
- **Kingdom guild names**: the king names their kingdom's guild (`/guild name <name>`, 3-15 characters so it always fits the card banner at full size). Members show `[Guild Name RANK]` before their name in chat and the tab list.
- **Guild receptionists**: right-click any CustomNPC with the **Guild Seal** (admin item, Operator tab) or use `/guildadmin receptionist <targets> on`. Players right-click the NPC to register, view their card, or replace a lost card. Sneak-click in creative still lets staff edit the NPC.

## Commands
| Command | Who |
|---|---|
| `/guild` | Your guild info |
| `/guild card` | Open your Guild Card |
| `/guild name [<name>\|reset]` | Show / set / reset your kingdom's guild name (king only to change) |
| `/guildadmin reload` | Reload config |
| `/guildadmin exp add\|set <player> <amount>` | Change guild EXP |
| `/guildadmin trial <player> <SS\|SSS\|none>` | Grant or remove a trial rank |
| `/guildadmin register\|unregister <player>` | Force-register / wipe a member |
| `/guildadmin card <player>` | Give a new card |
| `/guildadmin info <player>` | Show a player's guild info |
| `/guildadmin receptionist <targets> on\|off` | Make NPCs receptionists |
| `/guildadmin kingdomname <player> reset` | Reset that player's kingdom guild name |

## Config
`config/kingdom_guild/general.json` and `ranks.json` (created on first launch). Edit, then `/guildadmin reload`.

## Building
GitHub Actions builds every push to `main` and posts the jar as a release named `build-N`.

## Coming next
- Batch 2: bounty board (kingdom members post, anyone takes; item or Tensura coin rewards held in escrow)
- Batch 3: SS/SSS trials, rank perks, a real "Guild" job in the CustomNPCs job menu
