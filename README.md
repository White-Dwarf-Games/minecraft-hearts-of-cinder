# Hearts of Cinder

Fabric mod for Minecraft 1.20.1.

## Rules

- Players start with 10 permanent hearts; total heart capacity is configurable (default 20).
- A death removes all temporary hearts. If the player has none, the death removes one permanent heart.
- At 0 permanent hearts, the player is switched to spectator mode.
- Faint Heart is a creative-tab item. Consuming one grants one temporary heart if the player is below the configured cap.
- A shaped recipe crafts one Faint Heart from netherite ingots across the top, diamonds across the middle, and emeralds across the bottom. Datapacks can override the recipe.
- Temporary hearts use an ember-orange HUD texture so they are visually distinct from permanent hearts.
- Temporary-heart regeneration time is configurable relative to normal regeneration and effects (default +75%, meaning 75% slower).
- One temporary heart stabilizes after the configured number of successful sleeps (default four). A sleep must last at least 100 world ticks to count. Progress is sequential: sleep progress applies to one temporary heart at a time. Stabilization converts that temporary heart into a permanent heart without changing total capacity.
- The debug readout is disabled by default and can be enabled in the config.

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
