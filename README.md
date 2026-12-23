# THE TOTEM OF NULL v3 (Paper 1.21.11)

## Requirements
- Paper 1.21.11, Java 21.
- **Citizens (recommended)**: gives real player NPCs (walking, swinging, armor animations).
  Use the latest *dev build* for your Minecraft version: https://ci.citizensnpcs.co/job/Citizens2/
  Release builds are often too old for the newest Minecraft and will not work.
- Without Citizens (or if it fails to spawn a Null) the plugin switches by itself to a built-in
  player-model Mannequin body. Force it with `body.backend: mannequin` in config.yml.

## Build
    mvn clean package
If Maven cannot find Citizens, change `<citizens.version>` in pom.xml.
Put `target/TotemOfNull.jar` (and Citizens) in `plugins/`, restart.

## Black skin
Upload `black_skin.png` to mineskin.org, paste `value` into `skin.texture` and `signature` into `skin.signature`.

## Gear
Open a Null's inventory (`/null inv <name>` or the menu). Anything you put in is used:
- armor: it wears the best helmet/chestplate/leggings/boots you give it (iron is the default)
- weapons: mace (with wind charges), or the best sword/axe
- tools: pickaxe/axe/shovel for grinding (they lose durability)
- golden apples are eaten when hurt

## /grind
    /grind                       all Nulls wander and fight around you
    /grind <null|all>            same for one Null
    /grind <null|all> diamond    mine exposed diamond ore (any depth they can reach safely) and keep the drops
    /grind <null|all> ore        any ore
    /grind <null|all> oak_log    or: logs, cobblestone, sand, coal, iron, obsidian ...
    /grind <null|all> bone       mob drops: they hunt skeletons (also string, rotten_flesh, gunpowder, mobs, animals)
    /grind stop [null|all]
Tab-complete shows your Nulls' names. A Null needs a suitable pickaxe in its inventory for ores.
They only mine blocks that are exposed (cave walls, surface), avoid lava, and drops go into their inventory.
