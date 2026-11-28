# Magnetization 1.4.8 release audit — 2026-11-28

Version 1.4.8 refines meteorite craters, petrified trees, ore and lodestone
textures, and Overworld and End helium-3 geodes. It retains the Minecraft
1.21.1 / NeoForge requirements and the 1.4.7 gameplay and configuration.

## Release checks

| Check | Result |
|---|---|
| Unit tests | 293 passed; no failures, errors, or skips |
| Core and regression GameTests | 176 and 21 required tests passed |
| Minimal dedicated server | Reached ready state and stopped cleanly |
| Minimal client | Rendered the main menu with Magnetization, Create, and Sable |
| Release JAR verifier | Passed; metadata reports 1.4.8 |
| Resource validation | 1,171 main and 685 generated resource JSON files parsed; all 167 block textures are 16 × 16 pixels |
| Configuration reference and patch whitespace | Generator `--check` and `git diff --check` passed |

The new regression GameTests exercise configured End and Overworld geodes,
crater placement on dry terrain and slopes, shoreline debris, rejected terrain,
and petrified tree branch orientation. These use controlled terrain rather than
a sampled naturally generated world. The client check establishes resource
loading and startup, not an in-world screenshot of every new texture. The
full optional-mod compatibility matrix and natural End-geode frequency were
not remeasured for this release.

The new aggregate `c:ores` block tag references ten mineral subtags. Four of
these (bastnasite, borax, cobaltite, and monazite) are supplied by tracked
generated resources; the other six are in main resources. Both resource roots
were checked so the aggregate tag has no missing child definitions.

The intermittent Create/Registrate development-startup issue documented in
the [1.4.6 audit](../1.4.6/README.md) remains an upstream dependency issue,
not a blocker attributed to this mod. Publish the JAR from green CI on the
final tagged commit to GitHub, Modrinth, and CurseForge.
