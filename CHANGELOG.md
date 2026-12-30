# expTrade Changelog

Trade XP between players, with a chest-GUI request queue.
Server-side. Works in singleplayer and on servers.

Format based on [Keep a Changelog](https://keepachangelog.com/); versioning per [SemVer](https://semver.org/).

## [1.3.3] - 2026-12-30

### Added
- Minecraft **26.4** support (26.4 and 26.4.1).
- `/exptrade help`.
- `/exptrade threshold` with no number shows your current threshold.
- `/exptrade cancel <player>` cancels only your trades to that player. `/exptrade cancel` still cancels all of them.
- A player can have up to 5 outgoing trades waiting (`/exptrade config maxoutgoing`, 1 to 5).
- The trade queue window has pages when there are more than 6 trades. It updates in place once a second and after each click, so the mouse stays where it is.
- When a player dies or leaves, all their trades (sent and received) and any admin transfer they are part of are cancelled, and the other players are told.

### Changed
- **The threshold now limits requests, not offers.** Accepting a request gives at most the XP above your threshold, so `request ... all` gives everything above it. Offers, including `give ... all`, are never limited.
- The incoming queue holds up to 25 trades (default 25, was 10). `/exptrade config maxqueue` now goes from 1 to 25. Existing configs keep their value.
- Out-of-range values in `exptrade.json` are pulled back into range when it loads.
- Config and player data files are written to a temp file first, so a crash mid-save can't leave a half-written file.
- The NeoForge mod list links to the expTrade repo.

### Fixed
- **Giving levels destroyed part of the giver's XP.** Giving levels now drops the giver exactly that many levels with the XP bar at the same percentage, and the receiver gets every point removed.
- Players on the death screen can no longer trade away XP they are about to lose.
- The queue window could accept or decline a different trade from the one clicked. Each trade now has its own ID; a click on a trade that is gone says so.
- A broken `exptrade.json` or `playerdata.json` no longer stops the server from starting. It is kept as `<name>.<date_time>.bad`. `/exptrade config reload` says when the file could not be read.
- Very high levels (from `/xp`) no longer overflow or slow the server. The XP math uses 64-bit numbers.
- Trades still waiting when a singleplayer world closes are no longer carried into the next world.
- Trades no longer change the score shown on the death screen for the giver.

### Removed
- The migration of thresholds saved in player NBT by old versions. The old value is no longer read, only removed from the player's save file when they join. A player whose threshold only exists in that old NBT data needs to set it again.

### Requirements
- **Java 25**, Minecraft 26.4.x. Fabric also needs Fabric API. Minecraft 26.1 to 26.3 stay on expTrade 1.3.2.

## [1.3.2] - 2026-09-23

Minecraft 26.3 support, shipped as one jar for every 26.x release so far. No gameplay changes.

### Added
- Minecraft **26.3** support.

### Changed
- **One jar for Minecraft 26.1 through 26.3** - 26.1, 26.1.1, 26.1.2, 26.2 and 26.3 - on both Fabric and NeoForge, replacing the separate 26.1.x and 26.2.x jars. The mod's code is identical on all of them, so there is nothing to pick between.
- The jar is now named `_MC-26.1-3`, and the code lives on the `multi_26.1-3` branch (`multi_26.1` and `multi_26.2` are retired).

### Dependencies
- **Fabric:** Minecraft 26.1 to 26.3, Fabric Loader >= 0.19.3, Fabric API for your Minecraft version
- **NeoForge:** Minecraft 26.1 to 26.3, NeoForge 26.1.2.76 or newer  *(no Fabric API, no Architectury)*

## [1.3.1] - 2026-08-03

Packaging only. No gameplay changes.

### Changed
- Renamed the combined output jar from `-universal` to `-multi` for consistent naming across the mod suite.

## [1.3.0] - 2026-07-01

First multi-loader release for **Minecraft 26.x** (the 26.1.x line).

### Added
- **Fabric + NeoForge** support from a single **universal** jar (per-loader `-fabric` / `-neoforge` jars are also produced).
- Minecraft **26.1, 26.1.1, and 26.1.2** compatibility.

### Changed
- **No Architectury API required** - expTrade is now fully standalone. Events are wired natively (Fabric API on Fabric, the NeoForge event bus on NeoForge).
- Version pinned to the **26.1.x** line; the jar will not load on a different minor version.

### Dependencies
- **Fabric jar:** Minecraft 26.1.x, Fabric Loader >= 0.19.3, Fabric API 0.153.0+26.1.2
- **NeoForge jar:** Minecraft 26.1.x, NeoForge 26.1.2.76  *(no Fabric API, no Architectury)*
