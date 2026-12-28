# Hearts of Cinder

Fabric mod for Minecraft 1.20.1.

## Rules

- Players start with 10 permanent hearts; total heart capacity is configurable (default 20).
- A death removes all temporary hearts. If the player has none, the death removes one permanent heart.
- At 0 permanent hearts, the player is switched to spectator mode.
- Faint Heart is an edible item (stack size 16) in the Ingredients creative tab. Consuming one grants one temporary heart if the player is below the configured cap.
- A shaped recipe crafts one Faint Heart from netherite ingots across the top, diamonds across the middle, and emeralds across the bottom. Datapacks can override the recipe.
- Temporary hearts use an Ash & Ruby HUD texture so they are visually distinct from permanent hearts. The next temporary heart to stabilize shows progressive fill stages across 3 visual tiers.
- Faint Heart uses a flattened 2D icon in inventory/GUI slots and a 3D model when held or dropped.
- Temporary-heart regeneration time is configurable relative to normal regeneration and effects (default +75%, meaning 75% slower).
- One temporary heart stabilizes after the configured number of successful sleeps (default four). A sleep must last at least 100 world ticks to count. Progress is sequential: sleep progress applies to one temporary heart at a time. Stabilization converts that temporary heart into a permanent heart without changing total capacity.
- The debug readout is disabled by default and can be enabled in the config.

## Visuals, Audio & Death Flow

- Custom sound events cover Faint Heart consumption, heart stabilization, cracking, and shattering (with subtitles).
- Consuming a Faint Heart arcs a 3D Faint Heart from the health bar to the center of the screen, plays its spin/ember flash feedback, and arcs back into the health bar.
- Intermediate qualifying sleeps play a wordless filling-heart and pip animation (falling back to a segmented bar for more than 10 required sleeps). Final stabilization plays a permanent red heart popup with a golden halo.
- Non-final deaths play a short heart-shatter animation with pixel-patch shatter particles, remove the lost heart from the HUD as soon as the Death screen appears, and make respawn buttons immediately clickable.
- Losing the final permanent heart (`1 -> 0`) skips the Death screen, plays a heavier shatter animation, fades to black, respawns the player in spectator mode, and fades back in.

## Commands

- `/cinder resurrect [target]` (permission level 2): Clears pending sleep, death, and feedback flags, fades to black, respawns or teleports the player to their valid spawn point (bed, charged respawn anchor without consuming a charge, forced spawn, or Overworld spawn), restores them to survival mode with 1 permanent heart (0 temporary hearts, 0 sleep progress), clears status effects, fire, fall distance, and frozen ticks, restores air and hunger, and fades back in.

## Requirements

- Minecraft `~1.20.1`
- Fabric Loader `>=0.14.21`
- Fabric API
- Java `>=17`

## Configuration

The mod creates `config/hearts_of_cinder.json` with these defaults:

```json
{
  "maxHearts": 20,
  "temporaryHeartRegenerationTimePercent": 75.0,
  "successfulSleepsToStabilize": 4,
  "showDebugHud": false,
  "faintHeartRecipePattern": ["NNN", "DDD", "EEE"],
  "faintHeartRecipeKey": {
    "N": "minecraft:netherite_ingot",
    "D": "minecraft:diamond",
    "E": "minecraft:emerald"
  }
}
```

The regeneration setting is a percentage change to the time needed to regenerate temporary hearts: positive values slow regeneration; negative values speed it up. Values must be greater than -100.

The recipe pattern supports one to three rows, each one to three characters wide. Each non-space character must have a matching one-character key in `faintHeartRecipeKey`, whose value is a registered item ID. Spaces are empty crafting slots. For example, this makes a cross-shaped recipe from diamonds:

```json
"faintHeartRecipePattern": [" D ", "DDD", " D "],
"faintHeartRecipeKey": { "D": "minecraft:diamond" }
```

If the recipe pattern or key is missing or invalid, the mod logs a warning and uses the default netherite/diamond/emerald recipe. Changes to the config take effect after restarting the game or server. Datapacks can still override the recipe.

## Build

Run `gradlew.bat build`. The distributable jar is written to `build/libs/hearts-of-cinder-1.0.0.jar`.
