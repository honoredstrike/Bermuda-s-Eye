# Bermuda's Heart

An ocean-forged god mace for Paper 1.21.4+.

## Abilities
- **Tidal Shockwave** (right-click): an expanding ring of water blasts outward up to 7 blocks, damaging, launching and slowing everything it hits. 8 second cooldown.
- **Tidal Dash** (sneak + right-click): launches you the way you're looking with a burst of wind and water, like the Puff gem's dash. Your next landing takes no fall damage. 10 second cooldown.
- **The True Triangle** (ultimate): land 5 mace hits in a row on the same target, with no more than 3 seconds between hits. You and your target get pulled into a triangle-shaped domain with an island in the centre and deep water all around it.
  - Touching the water deals 2 hearts per second to your target. You're immune.
  - You deal 1.25x damage inside your domain.
  - Lasts 1:30, shown on a boss bar. It ends early if either of you dies or leaves.
  - Afterwards you both go back to where you were, and any loot dropped inside comes back with you.
  - 3 minute cooldown. Bosses (Ender Dragon, Wither) can't be pulled in.
  - Shockwave hits don't count toward the combo, but the shockwave is perfect for knocking your target into the water.

- **Stormcaller** (passive): while it's raining in your world, mace hits and shockwaves deal 15% more damage. It always rains inside The True Triangle, so in there it stacks with the 1.25x boost (about 1.44x total).

The domains are built in a separate empty world called `bermudas_heart_domain`, which the plugin creates on first start. Blocks there can't be broken or placed, and buckets don't work.
All numbers are in `plugins/BermudasHeart/config.yml`.

## Getting it
- `/bermudasheart give [player]` (alias `/bheart`, ops only)
- Or craft it:
  ```
  Prismarine Shard | Heart of the Sea | Prismarine Shard
  Nautilus Shell   | Heavy Core       | Nautilus Shell
                   | Breeze Rod       |
  ```

## Build
Needs Java 21 and Gradle (or open the folder in IntelliJ IDEA):
```
gradle build
```
The plugin jar is written to `build/libs/BermudasHeart-1.0.0.jar`. Drop it in your server's `plugins/` folder.

## Texture
Players need `BermudasHeart-ResourcePack.zip`. Either:
- put it in `.minecraft/resourcepacks/` and enable it, or
- host it and set `resource-pack=<url>` and `resource-pack-sha1=<sha1>` in `server.properties`.

The model draws the normal vanilla mace (`minecraft:item/mace`) and adds an
overlay layer with a blue-to-aqua glow on the core and coral sprouting from it.
Edit `assets/bermudas_heart/textures/item/bermudas_heart_overlay.png` to change it.
