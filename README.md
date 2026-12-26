# Hearts of Cinder

Fabric mod for Minecraft 1.20.1.

## Rules

- Players start with 10 permanent hearts; the total capacity is capped at 20 hearts.
- A death removes all temporary hearts. If the player has none, the death removes one permanent heart.
- At 0 permanent hearts, the player is switched to spectator mode.
- Faint Heart is a creative-tab item. Consuming one grants one temporary heart if the player is below the 20-heart cap.
- Temporary hearts use an ember-orange HUD texture so they are visually distinct from permanent hearts.
- Temporary-heart healing is halved while the player's health is in the temporary-heart portion of their health pool.
- One temporary heart stabilizes after three successful sleeps on separate nights. A sleep must last at least 100 world ticks to count. Progress is sequential: sleep progress applies to one temporary heart at a time. Stabilization converts that temporary heart into a permanent heart without changing total capacity.
- While temporary hearts or sleep results are present, a debug readout at the top-left shows permanent/temporary counts, stabilization progress, and whether the last sleep counted.

## Build

Run `gradlew.bat build`. The distributable jar is written to `build/libs/hearts-of-cinder-1.0.0.jar`.
