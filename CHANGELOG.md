# Changelog

## [0.4.12] - 2026-12-28

### Fixed

- Restored `tombstoneDisableSeasonalPerkBonuses` and the Knowledge of Death holiday icon fix for Corail Tombstone 4.8.1. Tombstone 4.8.1 retains Halloween and Christmas and removes Easter and April Fools. ECT recognizes the removed Concentration and Memento Mori bonus methods without logging unsupported targets.
- Retained Tombstone 4.7.6 support for all four events. Earned levels, equipment bonuses, other holiday effects, and the server's control of the setting are preserved.

### Changed

- Updated tested versions for the Tombstone integrations and Nutrition UEL 4.17.0. Existing Nutrition UEL 4.16.0 support is preserved.
- Made Gradle and standalone tests select the same supported mod versions from `dev-libs/mods/` and the legacy `dev-libs/` layout. Corrected the Witchery Villages fixture and enabled original-mod checks independently of the historical Bansoukou comparisons.

### Validation

- Passed 315 tests in the extended Gradle suite and 315 tests under each of ASM 5 and ASM 9 with Tombstone 4.7.6 and 4.8.1. The historical Bansoukou comparison requires unavailable fixtures. All 13 build-tool tests passed.
- The project owner confirmed that the Tombstone compatibility test build showed zero perk levels and no seasonal bonus icon during Christmas in Eternal Confluence under Cleanroom. The owner also reported successful transformations without unsupported-target warnings or transformation failures.
- Confirmed matching Nutrition handler fingerprints on 4.16.0 and 4.17.0. The project owner reported successful patch application on 4.17.0 in Eternal Confluence. In-game validation of the final serving on that version is pending.

## [0.4.11] - 2026-10-29

### Fixed

- Restored the shared Ghostly Shape targeting hook for the equivalent recompiled Minecraft method used by Cleanroom 0.7.12. Existing Forge targets remain supported, and unknown bytecode still skips safely.
- Extended `lycanitesGhostlyShape` to Lycanites' shared attack-eligibility and melee methods so protected players cannot be attacked through those paths, including Raiko's melee-triggered pickup. The existing server-authoritative switch controls the additional guards.

### Validation

- Added regression coverage for recompiled targeting bytecode, released Lycanites methods and Raiko's pickup branch, mismatched client/server switches, connection changes, disabled settings, absent potions, and ordinary targets.
- Passed 274 tests under each of ASM 5 and ASM 9, the Gradle build with 274 passing tests, and all nine build-tool tests. Unavailable fixture-dependent checks were skipped. Verified Java 8 bytecode and no bundled optional dependency classes.
- The project owner reported a successful in-game retest of the Lycanites Ghostly Shape fix.

## [0.4.10] - 2026-10-24

### Added

- Added independently configurable Corail Tombstone Lost Tablet distance tweaks for newly awakened Village/Treasure and Exploration destinations. Both Gaussian offset multipliers default to `250000`; existing awakened destinations and other structure searches remain unchanged.
- Added independent Exploration Lost Tablet exclusion of vanilla Ocean and Deep Ocean biomes. Exhausted searches defer awakening without breaking the tablet; other biomes remain eligible.
- Added `tombstoneDisableSeasonalPerkBonuses` to disable temporary Halloween, Christmas, Easter, and April Fools perk additions and the holiday bonus indicator. Earned perk levels, saved knowledge, equipment bonuses, and other holiday effects are preserved.

### Changed

- Made server settings authoritative for every shared tweak, including enable switches and numeric values, with synchronization before login. Client-only sorting and HUD preferences remain local, and received settings do not overwrite client config files.
- Prepared shared bytecode fixes independently of client-local switches and added runtime selection of original or corrected behavior. Updated registration-time and cached behavior to follow server policy, with stale settings cleared across connection changes.
- Required compatible ECT clients when enabled shared fixes affect client behavior, while retaining support for clients without ECT when only server-side fixes are active. Older ECT peers without settings synchronization are rejected; clients joining servers without ECT use original shared behavior.
- Kept Astral Sorcery formula validation authoritative on the server so conflicting client-local settings cannot prevent joining a compatible server.
- Removed generated restart and matching-config reminders while preserving config values and custom notes. Updated the README with the new Tombstone tweaks and multiplayer configuration behavior.
- Added server-authority and connection-lifecycle requirements to the repository's agent instructions.

### Validation

- Added automated coverage for Tombstone released-JAR transformations and linkage, destination selection, seasonal perk and equipment behavior, server/client setting mismatches, handshake validation, connection changes, optional mods, and startup behavior.
- Passed the standalone build with 222 tests under each of ASM 5 and ASM 9, the Gradle build with 205 passing tests, and all nine build-tool tests. Fixture-dependent checks were skipped where inputs were unavailable. Verified that the release JAR contains only ECT classes with Java 8 bytecode.
- The project owner reported passing initial in-game tests. A singleplayer log confirms successful shared-settings and Astral-threshold synchronization; further dedicated-server testing remains pending.

## [0.4.9] - 2026-10-19

### Added

- Added an independently configurable Cooking for Blockheads wrench sort button with `cookingForBlockheadsMissingToolsSort`, enabled by default. The Cooking Book and Cooking Table can now place craftable outputs first and outputs missing tools or ovens last, with case-insensitive A-Z names within each group and a fixed sorting direction.
- Added the custom wrench texture and localized tooltip. Existing sorting options, recipe visibility, tool detection, and crafting behavior remain unchanged. Registration runs only on enabled clients with Cooking for Blockheads present.

### Fixed

- Preserved the wrench sort order after inventory or kitchen updates, which otherwise let CfB reinsert a selected output into its previous slot after sorting. The targeted correction applies only to the new sort mode.

### Validation

- Verified against Cooking for Blockheads 6.5.0 with automated comparator, bytecode, client/server lifecycle, optional-mod, and release-linkage checks. The project owner reported passing in-game tests.

## [0.4.8] - 2026-10-19

### Added

- Added independently configurable Astral Sorcery perk leveling with `astralPerkLevelFormulaEnabled` and `astralPerkLevelFormula`. The default formula is `prev + 1000 * i * i`, with validation and clear errors for unusable curves.
- Added server-authoritative perk XP thresholds synchronized before login. Clients follow the server's curve and global cap regardless of local settings, while Astral Sorcery's Game Stages restrictions, fractional XP, research, and existing perks are preserved.
- Added a README section explaining the Astral Sorcery tweak, its implementation, config settings, and compatibility requirements.

### Changed

- Placed the Astral enable toggle directly above its formula setting, below the explanatory comments. Removed the Astral Level Nerf and restart reminders from those generated comments; existing configs refresh without losing user settings.
- Moved README dividers between complete tweak entries and simplified the Astral Sorcery description.

## [0.4.7] - 2026-10-16

### Changed
- Standardized every generated config entry with its target mods, tested versions, and a single-line description. Simplified the Ghostly Shape descriptions and clarified the Waystones weight setting.
- Existing configs refresh their generated comments on launch while preserving toggle values, village weight, custom notes, and unknown options. No manual config deletion is needed.
- Reorganized the README into a section for each tweak, with a plain-language description followed by an implementation summary, mod requirements, tested versions, and config keys.

## [0.4.6] - 2026-10-16

### Changed
- Split the VFP fixes into two independent settings: `vanillaFoodPantryServings` for hunger restoration above 20, and `vanillaFoodPantryFoodValues` for Spice of Life: Carrot Edition tasted-foods progress. Both default to enabled; existing choices from the combined option are preserved when adding the new setting.
- Updated both VFP config entries with clearer descriptions, the target mod combinations, and tested version information. Existing generated comments are replaced without changing user toggle values.
- Added plain-language and technical README explanations of both VFP fixes, their intended EC compatibility cases, and how they interact.

## [0.4.5] - 2026-10-16

### Fixed
- Fixed Vanilla Food Pantry multi-use foods subtracting hunger and saturation above 20 hunger. Servings now respect AppleCore's per-player maximum hunger, and invalid or empty servings leave the food unchanged.
- Fixed temporary VFP serving nutrition affecting unrelated food queries during consumption, which could lower Spice of Life: Carrot Edition progress and milestone health bonuses. Serving values now apply only to the consumed stack, with cleanup after nested consumption or event failures.
- Added the independently configurable `vanillaFoodPantryServings` option, enabled by default. Preserves existing food NBT, portion rules, effects, containers, and dietary modifiers on client and server.

## [0.4.4] - 2026-10-16

### Fixed
- Fixed dedicated-server disconnects and repeated login failures when correcting negative player saturation. The safeguard now accesses the shared saturation field instead of calling a client-only Minecraft method.
- Added error handling for saturation field access failures so they are logged without throwing from the player tick handler.

## [0.4.3] - 2026-10-15

### Fixed
- Added an independently configurable safeguard that resets negative player saturation to zero on the server and client, preserving positive values above 20 without requiring Scaling Feast or AppleCore.
- Prevented Scaling Feast's saturation HUD from crashing on negative saturation while keeping its saturation display enabled. The HUD protection works independently of player saturation correction.

## [0.4.2] - 2026-10-15

### Fixed
- Restored Nutrition UEL awards for food consumed from Spice of Life lunchboxes and lunchbags when the food stack is depleted.

## [0.4.1] - 2026-09-27

### Added
- Added optional Witchery Villages wall routing around ToroQuest village structures.

### Changed
- Witchery Villages guard replacement now suppresses guard spawns in ToroQuest Provinces without a Lord.

## [0.4.0] - 2026-09-27

### Added
- Added optional Witchery Villages guard replacement with ToroQuest guards affiliated with the local Province for ToroQuest crime and reputation behavior.

## [0.3.1] - 2026-09-27

### Changed
- Added explanations for the Waystones enable switch and village weight to the generated config.

## [0.3.0] - 2026-09-27

### Added
- Added an optional Waystones village-generation weight setting, defaulting to 100.

### Changed
- Renamed the project to Eternal Confluence Tweaks and updated the mod ID and generated config filename.
