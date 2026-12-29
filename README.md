# Starweave · 星脉

Split a plume of light into seven strands, lift mobs with them, and carry blocks across a gap. Starweave is a singleplayer magic mod for Minecraft Java Edition.

**Minecraft 1.21.1 · NeoForge 21.1.269 · Java 21 · Beta**

[中文指南](README.zh-CN.md) · [Spell combinations](docs/Spells.md) · [Changes](CHANGELOG.md)

![Starweave in third person with seven strands of light](docs/01-Starweave.png)

## Try the transformation

Start a new Creative world. Press F5 twice for a front view, then tap V. Your skin peels away in small panels as the energy form appears. H separates the plume into seven strands. Look at a cow, press G, aim at open ground and press X. Press Z instead to release it gently. Thrown mobs can take fall damage.

The Creative shortcut works before awakening. Returning to Survival ends the preview and leaves your progression intact. After awakening, hold V and select the upper-right form instead.

## Start from a blank book

1. Combine a book, lapis lazuli and paper in any arrangement. Keep the Rune Codex in your inventory and find a feather.
2. Press B and select 拼写, the middle tab. Enter **54312**, then press Enter. Hold R, select the feather and release R to float.
3. Defeat hostile mobs to build magic experience. It is separate from the vanilla levels used to check spell requirements. Sleep or eat to refill mana.
4. Learn ten spells. In the Overworld open 星途, the third tab, and select 跟随奶奶. Crouch at the center of the island altar for ten seconds to awaken.
5. Hold V to pick a form. Double-tap jump to fly in energy form. Return through the third tab or fly up to Y 244 in the Tide dimension.

Most in-game text is in Simplified Chinese. Item names and key bindings have English labels. The [spell table](docs/Spells.md) gives the English names, ingredients, levels and sequences for all twelve spells.

![Lifting a cow while keeping the crosshair clear](docs/02-Lift.png)

## Controls

| Key | Action |
| --- | --- |
| B | Open the codex |
| Hold R | Pick a learned spell and release to cast |
| V | Preview in Creative or hold to choose an unlocked form |
| H | Merge the strands or return to the previous split |
| Shift + H | Cycle from one strand to seven |
| G | Grab a visible mob within 16 blocks, one per free strand |
| X | Throw all held mobs and cancel any block preview |
| C | Preview a supported block, then aim at a free adjacent space and press again to move it |
| Z | Let go of all targets and cancel the preview |

One block can be held at a time. Its original position stays intact until you confirm the destination. Try dirt, stone or cobblestone. Containers, ores and special blocks are excluded. Bosses, the Warden, leashed mobs, riders, mounts and mobs with AI disabled cannot be grabbed.

## Install

Use the single Starweave mod JAR in the mods folder of a NeoForge 1.21.1 instance. The tested loader is 21.1.269. No additional mods are required. This build is for local singleplayer only. Multiplayer and dedicated servers are unsupported.

If upgrading from 0.1.0, return to the Overworld in human form, quit and back up the entire save. Remove the previous JAR before adding the new one. Keep a backup when removing a mod that adds a dimension.

## Build and verify

Use JDK 21. Run `./gradlew build` on Linux or macOS, or `.\gradlew.bat build` in PowerShell. The first build needs network access to download Gradle and the development dependencies. The JAR is written to `build/libs`. To start a separate development client, use the `runClient` task.

The build runs progression and wheel tests. See [test notes in Chinese](TESTS.md) for the game checks and limitations. The two programs under `art/` regenerate the item and energy textures.

## Credits and rights

The project creator designed the gameplay and supplied playtest feedback. Generative AI produced most of the code, artwork generators, text and documentation. The screenshots show the mod running in the game. Gameplay requires no AI service.

Source available for inspection. [All rights reserved](LICENSE.md). The Gradle Wrapper has its own [license](GRADLE-LICENSE.txt) and [notices](GRADLE-NOTICE.txt).

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
