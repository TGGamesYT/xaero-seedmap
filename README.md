# Xaero Seed Map

A client-only Minecraft mod for Fabric, Forge and NeoForge.

Fills the unexplored parts of [Xaero's World Map](https://modrinth.com/mod/xaeros-world-map) and [Minimap](https://modrinth.com/mod/xaeros-minimap) with what the world's seed generates there: terrain as it will look on the map once you have been there, and the structures. Only the client needs it, it works on any server.

One jar works on every supported Minecraft version and mod loader:

| Minecraft | Fabric | Forge | NeoForge |
|---|---|---|---|
| 1.20, 1.20.1 | yes | yes | no |
| 1.20.3 | yes | no | no |
| 1.20.4, 1.21, 1.21.1 | yes | yes | yes |
| 1.21.3, 1.21.4, 1.21.5 | yes | yes | yes |
| 1.21.8, 1.21.10, 1.21.11 | yes | yes | yes |
| 26.1, 26.1.1 | yes | no | no |
| 26.1.2, 26.2, 26.3, 26.4, 26.4.1 | yes | yes | yes |

The gaps are where Xaero's World Map has no build, only an old one that works differently, or one that crashes (Forge 1.20.3). Newer versions of Minecraft need an update of this mod, because it uses the world generator directly and that changes often.

## What it does

- **Terrain:** unexplored land is generated in the background with Minecraft's own world generator, and drawn with Xaero's own colours, slopes, light and map settings. It looks like explored land because it is made in the same way. Where you have been, you see Xaero's normal map, with everything that was built there.
- **Steps of detail:** the rough colours of the land far around are made in advance, so moving the map doesn't uncover black. What you look at then gets a better preview made from the biome and height noise. Then come the exact ground and water, then trees, plants and structures. Finished terrain is saved in `xaeroseedmap/` in the game folder, so it only has to be generated once.
- **Structures:** icons are map elements like waypoints and players: hover over one for its name, right-click it to teleport, create a waypoint or hide that kind. The game's own code lays out each structure before it is shown, so there are no icons where the biome or the ground doesn't allow one. Structures of data packs are shown too. Minecraft generates abandoned camps since 26.3.
- Works in the Overworld, the Nether, the End and in cave mode.

Trees, kelp and the like can differ in single chunks. Which of two overlapping trees is there depends on the order in which chunks were loaded, so not even two worlds with the same seed are the same there.

## The seed

In singleplayer the seed is known. On servers there are these ways to set it:

- **Map Seed** in the settings of Xaero's World Map
- `/setmapseed <seed>`
- `/seed`, if you are allowed to use it: the mod reads the answer
- [SeedCrackerX](https://github.com/19MisterX98/SeedcrackerX) (Fabric only): once it has found the seed, the map uses it

It is remembered for each server. If the server's world isn't a normal one, also set the **World Type** under **Seed Map...** in the same settings.

## Settings

The house on the left of the world map opens the settings. They are also in those of Xaero's World Map, under **Seed Map...**

- **Map Seed** and **World Type**
- **Terrain** on or off, separately for the world map and the minimap. When it's off, only what you have explored in this world is shown.
- **Structures** on or off, also for both maps
- **Exact Distance:** how far terrain is generated exactly
- **Background:** a PNG or JPG that covers the whole screen behind the world map. It is seen wherever the map shows nothing: everything unexplored if terrain is off, and otherwise for example around the islands of the End. Choose it with **Browse...**, type its path or drop the file onto the window.
- **Choose Structures...** opens a list of all kinds of structures

Mineshafts and nether fossils are hidden at first because there are so many. `/showstructureonmap <structure> <true|false>` does the same as a command.

The number of threads that generate terrain can be set in `config/xaeroseedmap.json`. 0 picks one that leaves enough for the game.

## Needed mods

- [Xaero's World Map](https://modrinth.com/mod/xaeros-world-map) 1.47.0 or newer. For Minecraft 1.21.4 and 1.21.5 it's 1.46.0, for 1.21.3 it's 1.40.6
- [Xaero's Minimap](https://modrinth.com/mod/xaeros-minimap), only for the minimap

## Build

Needs a Java 25 JDK. One command builds everything:

```
./gradlew build
```

The jar ends up in `build/libs/xaeroseedmap-<mod version>.jar`.

## How it works

- `src/shared` has the code that is the same in every Minecraft version.
- Each folder in `versions` has only the classes that changed in that version. Everything else comes from the version before.
- `src/main` has `MixinSelector`, which picks the right version when the game starts.

The build compiles the whole mod once for each version, in a package of its own, and puts all of them into one jar.

## Try it

`./gradlew runClient` starts the newest version with the mod, on Fabric. In IntelliJ, the button is called "Minecraft 26.4.1" and appears after loading the Gradle project. For an older one, use for example `./gradlew :1.21.11:runClient`. To try Forge or NeoForge, put the built jar in the `mods` folder of a normal install.

## License

[MIT](LICENSE.txt)
