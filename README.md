# ServerTrades

A feature-rich player trading plugin for **Paper 26.4 and 26.4.1** built with Java 25, Adventure API (MiniMessage), and Brigadier commands.

---

## Features

**Interactive GUI** — 36-slot inventory showing both players' offers in real time
**Dual-accept system** — both players must accept; any item change resets acceptance
- ⏳ **Countdown confirmation** — configurable countdown before the trade executes
**Private trade chat** — toggle an in-trade chat channel between participants
**Combat integration** — optional [CombatLOG](https://github.com/henriquescrrrr/carrageis-combatlog) support to block/cancel trades during PvP
**Item blacklist** — block specific materials or items with matching lore patterns
**Interrupted trade persistence** — items from cancelled/crashed trades are safely returned on next login
**Multi-language** — ships with `en_US` and `pt_PT`, fully configurable via YAML
**Configurable sounds** — every trade action has its own sound effect
**Trade logging** — optional server-side trade log

---

## Requirements

| Requirement | Version |
|-------------|---------|
| Paper | 26.4 and 26.4.1 |
| Java | 25+ |

### Optional Soft-Dependency

| Plugin | Purpose |
|--------|---------|
| [CombatLOG](https://github.com/henriquescrrrr/carrageis-combatlog) | Block/cancel trades while players are in PvP combat |

> The plugin compiles and runs perfectly without CombatLOG installed. Combat checks are simply skipped.

---

## Installation

1. Download `ServerTrades-<version>.jar` from releases.
2. Drop it into your server's `plugins/` folder.
3. Restart the server.
4. Edit `plugins/ServerTrades/config.yml` and `lang/` files to your liking.

---

## Commands

| Command | Description | Permission |
|---------|-------------|------------|
| `/trade <player>` | Send a trade request | `servertrades.use` |
| `/trade accept` | Accept an incoming trade request | `servertrades.use` |
| `/trade deny` | Deny an incoming trade request | `servertrades.use` |
| `/trade cancel` | Cancel your active trade | `servertrades.use` |
| `/trade toggle` | Toggle accepting trade requests | `servertrades.use` |
| `/trade chat` | Toggle private trade chat on/off | `servertrades.use` |
| `/trade reload` | Reload config and lang files | `servertrades.admin` |
| `/trade` | Reopen the trade GUI (if closed) | `servertrades.use` |

**Alias:** `/t`

---

## Permissions

| Permission | Description | Default |
|------------|-------------|---------|
| `servertrades.use` | Use trade commands | `true` |
| `servertrades.admin` | Access admin commands (reload) | `op` |

---

## GUI Layout

```
┌─────────────────────────────────────────┐
│ HEAD │ YOUR OFFER (8 slots)             │  ← Your items (click to remove)
├─────────────────────────────────────────┤
│          ─── SEPARATOR ───              │  ← Black glass, not clickable
├─────────────────────────────────────────┤
│ HEAD │ THEIR OFFER (8 slots)            │  ← Read-only mirror
├─────────────────────────────────────────┤
│  ▪  │  ▪  │ ACCEPT │ CHAT │ DECLINE │  ▪  │  ▪  │  ▪  │ CANCEL │
└─────────────────────────────────────────┘
```

- **Your offer slots** — Click an item in your inventory to add it; click a filled slot to take it back.
- **Accept** (lime glass, slot 29) — Accept the current offer. Both players must accept to start the countdown. Status feedback appears on the separator row.
- **Chat** (purple glass, slot 30, glows when active) — Toggle private trade chat. Turning ON closes the GUI so you can type. Use `/trade` to reopen.
- **Decline** (red glass, slot 31) — Reset both players' acceptance status.
- **Cancel** (red wool, slot 35) — Cancel the trade and return all items.
- **Status indicator** (slot 13, center of separator) — Shows accept/decline/offer-changed feedback inside the GUI.
- During countdown, the accept button turns yellow and shows the remaining seconds.
- Closing the GUI (ESC or chat button) does **not** cancel the trade. A BossBar appears with a 2-minute timeout. Use `/trade` to reopen.

---

## Configuration

`config.yml` (defaults shown):

```yaml
language: en_US

trade:
  request-timeout: 60        # seconds before a request expires
  request-cooldown: 10       # seconds between outgoing requests
  accept-countdown: 5        # countdown seconds before trade executes
  max-distance: 20           # max blocks apart to trade (0 = disabled)
  cancel-on-damage: false    # cancel trade if a participant takes damage
  cancel-on-move: false      # cancel trade if a participant moves blocks
  background-timeout-seconds: 120  # seconds before auto-cancel when GUI closed
  max-items-per-trade: 8     # max items each player can offer (1–8)
  blacklisted-items:         # materials that cannot be traded
    - BEDROCK
    - COMMAND_BLOCK
  blacklist-by-lore:
    enabled: false
    patterns:                # lore substrings that block trading
      - "Soulbound"
      - "Untradeable"

combat:
  block-in-combat: true      # requires CombatLOG
  cancel-on-combat: true     # requires CombatLOG

persist-interrupted-trades: true
log-trades: true
```

---

## Languages

Place language files in `plugins/ServerTrades/lang/`. Set the active language with `language: <filename_without_extension>` in `config.yml`.

Built-in languages:

| File | Language |
|------|----------|
| `en_US.yml` | English |
| `pt_PT.yml` | Portuguese (Portugal) |

All messages support full [MiniMessage](https://docs.advntr.dev/minimessage/format.html) formatting, including gradients, hover events, and click events.

---

## Building from Source

```bash
git clone <repo-url>
cd Trades
./gradlew build
```

The output jar will be at `build/libs/ServerTrades-<version>.jar`.

To test locally:

```bash
./gradlew runServer
```

### Dependencies

- `io.papermc.paper:paper-api:26.4.build.71-alpha` (compile-only)
- `CombatLOG-1.0.0.jar` (compile-only, optional runtime)

---

## License

This project is licensed under the [MIT License](LICENSE).

```
MIT License — Copyright (c) 2026 Henrique
```

