# SB Utilities

Hypixel Skyblock QOL utilities mod for Minecraft 1.21.11 (Fabric).

## About

SB Utilities is a client-side Fabric mod built for Hypixel Skyblock. It adds a collection of quality-of-life features designed to reduce repetitive manual actions and give you better information while playing.

**HUD** — A draggable overlay showing live TPS, ping, FPS, and an optional real-world clock, all with configurable colors and transparency.

**Tool Swapper** — Automatically switches to the right tool in your hotbar when you start mining a block, then swaps back when you're done. Supports custom rules per block pattern and tool name, wildcard matching, and an optional inventory search.

**Weapon Swapper** — Automatically equips a matching weapon when a target entity is nearby or targeting you. Supports per-entity rules, wildcard matching, and an optional attack-on-swap to immediately strike with the new weapon.

**No Break** — Prevents you from accidentally breaking blocks. Supports a whitelist or blacklist of block patterns, per-tool rules (e.g. only block breaking gemstones when holding a Pickonimbus), and comma-separated block lists per rule.

**No Interact** — Prevents accidental right-click interactions with blocks or entities. Same rule system as No Break, with additional options to block item abilities and general item use.

**Wind Assist** — Tracks the wind direction shown in the Hypixel Skyblock scoreboard and optionally nudges your aim or arrow trajectory to compensate. Configurable speed, invert, and crouching/breaking conditions.

**Block Highlight** — Fills a translucent colored overlay on matched blocks nearby, with full color/pattern control including RGB Mode, Color Cycle, Outlined (two-color) patterns, and an optional striped border. Mesh Mode bakes the highlight directly into the chunk mesh for real-time performance at large scan radii, going through Sodium's own culling like any other block face.

**Mob Hitbox** — Draws a wireframe (and optional translucent fill) around matched entities' actual hitboxes, with per-pattern color and smooth position interpolation so fast-moving mobs don't visibly step between ticks.

**Material Goals / Stat Goals** — Set a target amount for a material (tracked across inventory, sacks, and genuine gains over time) or a general stat, including kill counts for specific mobs. Progress bars shown in an always-on HUD alongside a dedicated goal-management screen.

**Held Item HUD** — Draws the currently-held item near the crosshair with vanilla's own cooldown wipe overlay, so ability cooldowns are readable without glancing at the hotbar. A companion Cooldown Timers HUD lists every active cooldown by name and remaining time, and a Cooldown Icons HUD shows a row of icons (with the same wipe overlay) for every on-cooldown item across your hotbar and optionally your whole inventory.

**Attackable Indicator** — A small marker under the crosshair whenever whatever you're looking at is a live, attackable target. Purely informational, never touches your aim.

**Deploy Helper** — A sound and countdown reminder to redeploy an item before its timed effect expires.

**Creeper Warning / Angry Mob Warning** — Alerts (sound + optional chat message) when a creeper is nearby, or when a mob is genuinely angry/targeting you — not just standing nearby — with a directional arrow around the crosshair pointing toward it.

**Teleport Guard** — Treats every server-forced reposition (staff checks arrive over the same packet as ordinary teleports, so this can't tell them apart and doesn't try) as "better safe than sorry": briefly pauses configured automation and alerts you, so a check catches you looking normal instead of mid-autopilot.

**Menu Throttle Detection** — Detects Hypixel's menu rate-limit message and alerts you clearly instead of leaving you wondering if the game is lagging, with an optional auto-close for the now-frozen menu.

**Optimal Mining Helper** — Visual guidance toward the most efficient block to mine next, based on configurable priorities.

**Auto Throw Exp Bottles** — Re-throws a held Experience Bottle automatically while right-click is held, with randomized timing so it doesn't look metronomic.

**Scrollable Tooltips** — Optionally scroll long item tooltips with the mouse wheel instead of them running off-screen.

**Center Crosshair** — Fixes vanilla's crosshair being a fraction of a pixel off true screen center due to integer rounding.

This mod is mainly uploaded on **[Modrinth Page](https://modrinth.com/project/93DUqQup)**.

The latest public release is **[2.0.0](https://modrinth.com/mod/ssbu/version/5oTyMVw0)**.

## Previous Versions

- [1.0.0](https://modrinth.com/mod/ssbu/version/1.0.0)
