# VaraBlockReset

Block reset plugin for **Vara**: Paper 1.21.x, Java 21.

| Feature | What it does |
|---|---|
| ⌛ Block reset | On a timer, removes every block players placed and puts back what was there before (air, water, grass...). Warnings before each reset, restored in batches so the server doesn't freeze, saved across restarts. |
| ⛏ Break restriction | Players can only break blocks that players placed, blocks inside **CataMines** mines, and blocks in allowed **WorldGuard** regions. The map and natural blocks can't be broken. |

Both can be turned off in `config.yml` (`block-reset.enabled`, `break-restriction.enabled`).

---

## Install
1. Put `VaraBlockReset.jar` in `plugins/`.
2. Optional: **WorldGuard** (protected / allowed regions), **CataMines** (mine blocks can be broken), **PlaceholderAPI** (placeholders).
3. Start the server, edit `config.yml` / `messages.yml`, then `/blockreset reload`.

> Don't run it next to RevonBoxPvPCore with its `block-reset` module on: both would track and reset the same blocks.

## Build
No Maven needed: `powershell -ExecutionPolicy Bypass -File .\build.ps1` → `target\VaraBlockReset.jar`
(uses the Paper / PlaceholderAPI jars in your local `~/.m2`). `mvn package` works too if Maven is installed.

---

## Commands

Times can be written as `90`, `30s`, `15m`, `1h30m`, `2d`.

| Command | Permission | Description |
|---|---|---|
| `/blockreset` | — | Without `varablockreset.admin`: shows the time until the next reset. With it: help. |
| `/blockreset now` | `varablockreset.admin` | Reset all placed blocks now |
| `/blockreset stats` | `varablockreset.admin` | Tracked blocks, interval, time left |
| `/blockreset time` | `varablockreset.admin` | Time until the next reset |
| `/blockreset interval <time>` | `varablockreset.admin` | Change the interval (min 1m), saved to `config.yml` |
| `/blockreset reload` | `varablockreset.admin` | Reload `config.yml` and `messages.yml` |

Aliases: `/breset`, `/vreset`.

## Permissions

| Permission | Default | Description |
|---|---|---|
| `varablockreset.admin` | op | Every `/blockreset` subcommand |
| `varablockreset.break.bypass` | false | Break any block (skips the break restriction) |
| `varablockreset.permanent` | false | Your block changes are part of the map and never reset, in any gamemode |

## Placeholders (PlaceholderAPI)

| Placeholder | Example | Description |
|---|---|---|
| `%varablockreset_time%` | `12m 4s` | Time until the next reset |
| `%varablockreset_seconds%` | `724` | Same, in seconds |
| `%varablockreset_tracked%` | `318` | Placed blocks waiting for the reset |
| `%varablockreset_interval%` | `15m` | Time between resets |

Inside `messages.yml`: `%time%` `%count%` `%interval%` `%label%` `%input%` (each message uses its own).

---

## What can players break?

| Block | How it got there | Reset? | Normal players can break it? |
|---|---|---|---|
| Player block | Placed in survival / adventure | ✅ Removed at the next reset | ✅ |
| Mine block | Inside a CataMines mine | — (CataMines refills it) | ✅ (`allow-mine-blocks`) |
| Allowed region block | Inside a region in `allowed-regions` | — | ✅ |
| Map block | Already there, or placed in creative | ❌ Permanent | ❌ |

- **Creative players** can break anything (`creative-bypass: true`) and their changes are permanent
  (`creative-changes-are-permanent: true`): blocks they place are never reset, and a player block
  they replace or break stops being tracked. Build the map in creative.
- **Spectators** are never tracked.
- WorldGuard still applies on top: this plugin only adds limits.

## What gets tracked

| Case | Setting |
|---|---|
| Normal placing, including both halves of doors, beds and tall flowers | always |
| Water / lava from buckets | `track-buckets` |
| Liquid flowing out of those buckets (only into empty space) | `track-liquid-flow` |
| Player blocks pushed by pistons (where they land) | `track-pistons` |
| Player sand / gravel falling (where it lands) | `track-falling-blocks` |
| Blocks in `protected-regions` (WorldGuard) or `disabled-worlds` | never tracked |

**Anti-dupe:** breaking a player block stops tracking it (the spot is air again), except when the original was
a liquid, so water under a placed block still comes back. Pistons only move tracked player blocks into tracking,
never natural blocks, and water washing away a natural torch or flower is not tracked (it already dropped as an item).

## Plugin folder
```
plugins/VaraBlockReset/
├─ config.yml     block reset + break restriction settings, text shadow
├─ messages.yml   every message (MiniMessage; &-codes also work)
└─ data.txt       tracked placed blocks (don't edit while the server runs)
```
