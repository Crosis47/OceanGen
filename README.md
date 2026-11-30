# OceanGen

OceanGen is a server-side generator for seeded ocean worlds on Paper for Minecraft 26.3. The default world is continuous open water over an underwater landscape. You can opt into a tropical reef around an existing hub, islands rising out of the sea, floating island clusters, and three-dimensional biome regions. Players can build anywhere within the normal build limits.

OceanGen uses vanilla ocean biomes, water, blocks, mobs and structures. Java clients and Bedrock clients connecting through Geyser can use the same world without a client mod or resource pack. Multiverse-Core, Chunky, BlueMap, Voxy Server Side, Geyser and Floodgate are optional.

## Installation

1. Run **Paper for Minecraft 26.3** on **Java 25**. OceanGen was built against Paper 26.3 build 271. The plugin checks for the 26.3 server internals it uses.
2. Place `OceanGen-1.2.0.jar` in `plugins/` and restart Paper to create `plugins/OceanGen/config.yml`. On an upgrade, replace the previous OceanGen JAR.
3. Configure any profiles or world overrides before creating the world. Run `/oceangen reload` after edits.
4. Select OceanGen when creating a new **normal Overworld**. Keep the world type normal and let OceanGen supply the biome provider.

OceanGen generates only for worlds assigned to it. For a primary world managed directly by Paper, configure the generator under the world name in `bukkit.yml` before the first start that creates that world.

```yaml
worlds:
  world:
    generator: OceanGen:default
```

For a primary world named something else, use its `level-name` as the key. For worlds managed by a plugin, keep the generator assignment in that plugin’s world configuration.

[Paper requirements](https://docs.papermc.io/paper/getting-started/) · [Paper 26.3 release](https://papermc.io/news/26-3/)

### Multiverse-Core

The following examples use Multiverse-Core 5.8.2. `-g` is its shorthand for `--generator`. Add `-s 12345` or `--seed 12345` to supply a seed.

```text
/mv create ocean normal -g OceanGen --no-adjust-spawn
/mv create ocean_warm normal -g OceanGen:warm --no-adjust-spawn
/mv create ocean_deep normal -g OceanGen:deep --no-adjust-spawn
/mv create ocean_cold normal -g OceanGen:cold --no-adjust-spawn
/mv create ocean_flat normal -g OceanGen:flat --no-adjust-spawn
/mv create ocean_barren normal -g OceanGen:barren --no-adjust-spawn
```

OceanGen sets Paper’s initial spawn at X=0, Z=0 with the player’s feet at sea level. It sets the new world’s respawn radius to zero to avoid a search for land. Players begin above the water and can swim after dropping into it. `--no-adjust-spawn` keeps Multiverse’s separate spawn destination there. Multiverse’s default adjustment searches for a solid floor and can move that destination to the seabed. If Multiverse refuses to teleport to open water, use `/mv tp w:ocean --unsafe` for the initial visit. Administrators can set a new spawn and respawn radius after building a platform.

[Multiverse commands and flags](https://mvplugins.org/core/fundamentals/commands-usage/)

## Profiles and configuration

| Profile | Generation |
| --- | --- |
| `default` | Mixed ocean biomes with varied underwater terrain |
| `warm` | Warm and lukewarm biomes, with coral reefs in warm oceans |
| `deep` | Deeper basins, valleys and stronger trenches |
| `cold` | Cold and deep cold ocean biomes with open water |
| `flat` | Level base seabed under 40 blocks of water by default |
| `barren` | Natural terrain with vegetation and structures disabled |

Settings inherit from global `defaults`, then the selected `profiles` entry, then the `worlds` entry. Define reusable profiles under `profiles` with lowercase letters, digits, underscores or hyphens. A world’s `profile` entry applies when the generator has no explicit ID. Use the exact Bukkit world name shown by `/oceangen info` as the `worlds` key.

Each supplied biome weights map replaces the inherited map. Missing biomes in the replacement have zero weight. The nine supported biomes are `OCEAN`, `DEEP_OCEAN`, `WARM_OCEAN`, `LUKEWARM_OCEAN`, `DEEP_LUKEWARM_OCEAN`, `COLD_OCEAN`, `DEEP_COLD_OCEAN`, `FROZEN_OCEAN` and `DEEP_FROZEN_OCEAN`. Frozen biomes have zero weight by default.

```yaml
worlds:
  reef:
    profile: warm
    sea-level: 70
    terrain:
      minimum-depth: 25
    biomes:
      weights:
        WARM_OCEAN: 100
```

| Setting | Effect |
| --- | --- |
| `sea-level` | First air block. The default of 63 gives a water surface at Y=62. Leave two blocks of headroom within the dimension. |
| `terrain.minimum-depth`, `terrain.maximum-depth` | Water depth above the base seabed. The minimum is 4 and the deepest base seabed must be at least six blocks above the world minimum. Equal limits give a flat base. Cave openings and placed features can change the local shape. |
| `terrain.noise-scale`, `terrain.terrain-roughness` | Horizontal height noise scale in blocks and the amplitude of its finer detail. |
| `terrain.trenches` | Enable or disable trenches and control their width and carving strength with `frequency` and `strength`. |
| `biomes.scale`, `biomes.weights` | Horizontal size of coherent biome regions and their relative occurrence. Zero disables a biome. |
| `generation.bedrock`, `generation.ores` | Control the tapered bottom bedrock layer and vanilla ore feature placements. |
| `generation.caves`, `generation.aquifers` | Control native cave and canyon carvers and their native local aquifers. Set both to `false` to disable caves. |
| `decorations.kelp`, `decorations.seagrass`, `decorations.coral-reefs`, `decorations.sea-pickles` | Toggle ocean vegetation by category. Seagrass includes tall seagrass. Coral uses a smaller, pickle-free generator when coral is enabled and sea pickles are disabled. |
| `structures.ocean-monuments`, `structures.ocean-ruins`, `structures.shipwrecks` | Control the three native underwater structure families. The server or world manager must also enable vanilla structure generation for the world. |

Unknown keys, invalid ranges, nonexistent profiles and empty biome selections are configuration errors. An invalid generator ID aborts creation. A failed reload leaves the last valid configuration active. If the startup config is invalid, new OceanGen worlds require a successful reload. Existing OceanGen worlds load from their validated snapshots.

## Scenic hubs, islands and biome overrides

Each additional mode is disabled by default. Set its section under `defaults`, a profile, or a world override. The shipped [config.yml](src/main/resources/config.yml) lists every setting with its units and range. As with ocean biome weights, a supplied `regions`, `exclusion-zones` or island `weights` map replaces the inherited map.

| Section | Behavior |
| --- | --- |
| `hub` | Adds an irregular sandy reef around `center.x` and `center.z`. The shelf stays within the requested depth range. The transition interpolates into the original seabed using a smooth curve. A larger transition distance gives a longer, gentler slope. The shelf and transition use their configured ocean biomes. |
| `hub.exclusions` | Circles with separate radii for native underwater structures, floating clusters and surface islands. A candidate's projected footprint must stay clear of the relevant circle. The exclusions can remain active with `hub.reef.enabled: false`. |
| `biome-overrides` | Applies the registered biome in each 3D region. Rectangles use independent half widths on X and Z. Ellipses use both radii and circles use one equal radius. Y limits are inclusive. Highest priority wins. Ties go to the alphabetically first region ID. |
| `floating-islands` | Uses a warped horizontal outline, a gently varied top, and a tapered rock underside deformed by 3D noise. Radius measures the nominal horizontal size before perturbation. Thickness measures depth at the core before noise, taper and sea clearance. The configured Y interval caps rock surface elevations. |
| `floating-islands.satellite-islands` | Rolls once for each main island. Satellites inherit its biome and vary in altitude and size. The distance range is the requested gap between the main and satellite outline bounds. Crowded proposals can yield fewer satellites. |
| `floating-islands.waterfalls` | `generation-chance` rolls once per main island. A selected island gets up to `max-per-island` waterfalls across usable edges. Set the limit from 1 to 4. Profiles and saved worlds without the setting default to 1. Water can descend to the ocean, or to a surface island below if vertical coexistence is enabled. |
| `surface-islands` | Builds hills from the seabed. Radius is measured at the nominal waterline. The sampled summit, including relief, stays within the configured summit range measured above the highest water block. The shore slopes back to the base seabed over `underwater-slope-distance`. |
| `surface-islands.beaches`, `cliffs`, `reefs` | Beaches add sand inside the coastline. Cliffs roll once per island and steepen selected coastal sections. Reef shelf depth targets apply away from the shore and fade out towards the ordinary seabed. `warm-biomes-only` limits shelves to tropical biome choices. |
| `*.distribution` | Each square region rolls once for a proposal and chooses one seed-based center. The separation value is a minimum distance between main centers in the same family. Even with separation set to zero, their reserved footprints cannot overlap. Distance from origin and named exclusion circles apply to the whole proposal. |
| `*.biomes.weights`, `*.decorations` | Biomes are sampled using relative weights. The resulting biome drives surface materials, tree types and vegetation. Trees, flowers, grass and additional biome vegetation have separate switches. An explicit biome override takes precedence for the biome stored in the chunk. |

Floating island clearance is measured between `sea-level` and the lowest permitted rock block. Thickness can be shortened on an island close to that limit. With `allow-above-surface-islands: false`, a floating cluster's projected footprint must clear surface islands and their slopes. With it enabled, an overlapping cluster needs vertical clearance above the surface island's possible summit. Both modes can share a world.

The first active biome override wins over the generated biome, followed by floating island, surface island, reef or shallows, and the usual ocean distribution. Minecraft stores biomes in four-block cells and blends their visible edges. Sky-only overrides that start at or above sea level get a one-cell buffer above the water, so their lower boundary can round upward. To intentionally override underwater biomes, set the region's lower bound below sea level.

### Reef vegetation rates

In the scenic reef, each density multiplies that feature's initial per-column attempt rate. At density 1, the rates are 14% for a coral formation, 15% for a fan, 11% for sea pickles, 22% for seagrass, and 12% for kelp. Density 0 or `enabled: false` prevents that type. The transition tapers attempt rates, underwater depth limits height, and features compete for space. Coral can support fans or pickles above it. Fans, pickles, seagrass and kelp compete in that order when more than one roll passes.

### Five example profiles

Add these entries beneath the existing `profiles` key. Pass the selected name as the generator ID, for example `/mv create hub_test normal -g OceanGen:scenic-hub --no-adjust-spawn`.

```yaml
profiles:
  pure-ocean:
    hub: {enabled: false}
    biome-overrides: {enabled: false}
    floating-islands: {enabled: false}
    surface-islands: {enabled: false}

  scenic-hub:
    hub:
      enabled: true
      center: {x: 0, z: 0}
    biome-overrides:
      enabled: true
      regions:
        hub:
          enabled: true
          biome: FOREST
          shape: RECTANGLE
          center-x: 0
          center-z: 0
          radius-x: 32
          radius-z: 48
          min-y: 80
          max-y: 112
          priority: 100
    biomes:
      scale: 128
      weights: {OCEAN: 15, DEEP_OCEAN: 15, WARM_OCEAN: 30, LUKEWARM_OCEAN: 25, DEEP_LUKEWARM_OCEAN: 15}

  sky-islands:
    floating-islands:
      enabled: true
      waterfalls: {enabled: true, generation-chance: 1.0, max-per-island: 3}

  tropical-islands:
    biomes:
      weights: {WARM_OCEAN: 55, LUKEWARM_OCEAN: 30, DEEP_LUKEWARM_OCEAN: 15}
    surface-islands:
      enabled: true
      biomes:
        weights: {JUNGLE: 45, BEACH: 25, FOREST: 20, CHERRY_GROVE: 10}

  mixed-islands:
    floating-islands:
      enabled: true
      distribution: {allow-above-surface-islands: false}
    surface-islands:
      enabled: true
```

### Preserving a built hub

1. Back up the world and OceanGen settings. Create a separate example world first and inspect the reef and its transitions before deciding whether to change generation for the hub world.
2. Set the hub center to the build's center. The example biome rectangle covers a 42×66-block build with walkable surfaces near Y85–100. For a differently placed build, update the override center as well as the hub center.
3. Keep the generator assignment and backup together. The settings apply to newly generated chunks. Existing architecture, saved biomes and ocean blocks stay as they were. If the sea under the hub already exists in saved chunks, OceanGen will generate the reef only where those chunks end.
4. For a world that already has an OceanGen snapshot, follow the intentional settings-change procedure below while the server is stopped. Use the hub exclusion radii to protect the surrounding area from future native structures or procedural islands.

## Seeds, reloads and existing worlds

The same seed and effective settings reproduce OceanGen’s terrain, biome distribution and custom island and reef placement, including negative coordinates and shuffled chunk requests. Native features and structures use Minecraft’s placement logic. Overlapping vanilla kelp or seagrass placements can vary with the order of neighboring feature passes. Native results can also change with Minecraft or Paper updates, server feature seed settings or world generation datapacks.

Each world’s effective settings are written to `plugins/OceanGen/world-settings/<world-UUID>.yml` before generation begins. The snapshot takes precedence over the current defaults, profiles, overrides and generator ID. A 1.0 snapshot without the new sections still loads as the same ocean. Keep the snapshot with the world’s backup, including its `uid.dat`. `/oceangen info` displays the snapshot path.

To intentionally change an existing world, first stop Paper and back up both the world and its snapshot. Edit the snapshot’s `settings` directly to change what new chunks use, or move the snapshot aside to bind the world to the current configuration on the next start. Restore the backup if the result is wrong. Already-generated chunks keep their blocks and biomes. Changing depths, sea level, seed-based layout or biomes can produce abrupt borders between old and new chunks.

## Commands and permissions

| Command | Permission | Result |
| --- | --- | --- |
| `/oceangen help` | `oceangen.command.help` | List available commands. |
| `/oceangen profiles` | `oceangen.command.profiles` | List configured profile IDs. |
| `/oceangen info [world]` | `oceangen.command.info` | Show the world’s profile, seed, depths, biome weights and snapshot path. In-game, the world argument defaults to the player’s world. |
| `/oceangen reload` | `oceangen.command.reload` | Validate and reload configuration for future worlds. |

`oceangen.admin` grants all four permissions and defaults to operators. Tab completion respects permissions.

## Chunky and renderers

Install Chunky for Paper and select the ocean world before starting pregeneration. For example, this generates a square centered at the origin with a radius of 500 blocks.

```text
chunky start ocean square 0 0 500
chunky progress
```

Chunky accepts the world name or dimension key shown by its world selector. Use `pause-when-empty-seconds=-1` in `server.properties` if the server needs to keep generating with nobody online. After pregeneration, point BlueMap or Voxy Server Side at the ocean world as you would for another Paper world. They consume ordinary generated chunks.

[Chunky pregeneration](https://github.com/pop4959/Chunky/wiki/Pregeneration) · [Chunky commands](https://github.com/pop4959/Chunky/wiki/Commands)

## Generation details and limits

- OceanGen supplies terrain, sediment, bedrock and the sea level. Paper runs native cave and canyon carvers with native aquifer logic. Density-formed noise caves, large ore veins from the vanilla density pipeline, and vanilla land surface rules are outside this pipeline. Native ore features and underwater sediment disks still run.
- The Paper 26.3 adapter limits the native feature pass to supported underwater and ore features. It leaves the biome registry and other worlds alone. A small version-specific hook supplies the configured sea level to Minecraft. Scenic reef worlds use OceanGen's water-bounded vegetation scatter because vanilla's nested warm-ocean feature cannot honor per-area fan, coral and pickle switches. Outside the scenic area in those worlds, scatter follows the world’s existing ocean vegetation toggles and the selected ocean biome.
- Paper samples the biome provider in parallel. OceanGen computes the base ocean and reef blend, surface shelves and land, then floating shapes using coordinates and seed alone. It applies explicit biome priority through the provider. The chunk callback lays submerged terrain before native carvers and places above-water terrain and its vegetation after carvers, so aquifer cleanup cannot erase the islands. Island foliage uses deterministic, biome-driven shapes clipped to each chunk. It does not run vanilla land feature lists or need to load a neighboring chunk.
- Monuments, cold and warm ruins, and submerged shipwrecks retain native starts, templates, loot and spawn rules. OceanGen rejects starts that lack clearance, including monuments with a sea level below their fixed height or a seabed too high for the monument to sit on. A placement guard protects the water line if native structures would overlap at the surface. Beached shipwrecks, buried treasure and other structure families are excluded. Native shipwreck map loot tables still run, so a treasure map may have no buried-treasure destination in an OceanGen world.
- Fish, dolphins, squid, glow squid, drowned and other creatures use the server’s normal biome, structure and difficulty rules. Guardian spawning applies at accepted monuments. OceanGen also preserves native elder guardian generation.
- Frozen biomes are generated without surface ice and icebergs. Vanilla weather and gameplay can still form ice after generation. Avoid datapacks that replace the allowed vanilla structures or underwater feature definitions if you require the built-in surface behavior.
- OceanGen uses immutable per-world parameters and seed-based sampling, with no database, background tasks or per-chunk plugin metadata. The extra modes use fixed-size caches for nearby proposals and chunk plans. Cached results can be replaced and recomputed without changing terrain. The Paper server still performs its usual neighboring work for native features and structures.

[Paper ChunkGenerator contract](https://javadocs.papermc.io/paper/26.3/org/bukkit/generator/ChunkGenerator.html) · [Paper generation wrapper](https://github.com/PaperMC/Paper/blob/f03aa8b33b427440d90190ab33f2ea769de44d42/paper-server/src/main/java/org/bukkit/craftbukkit/generator/CustomChunkGenerator.java)

## Build and test

Use a Java 25 JDK and Maven 3.9 or newer.

```sh
mvn clean verify
```

The plugin JAR is `target/OceanGen-1.2.0.jar`. Automated tests cover seed variance, continuity across adjacent chunks, negative coordinates, concurrent out-of-order sampling, height bounds, flat terrain, biome weights, configuration inheritance, rejection and per-world snapshot persistence. Extension tests exercise disabled modes, 3D priority, reef depth and slope, exclusion footprints, spacing, altitude, satellites, waterfalls and shuffled concurrent sampling in mixed worlds.

### Paper integration checks

Use a disposable Paper 26.3 server. To run the optional in-server probe, build its separate JAR after `mvn verify`, install it alongside OceanGen, and restart.

```sh
jar --create --file target/OceanGenProbe.jar -C target/test-classes io/github/oceangen/integration -C integration plugin.yml
```

1. Create all six Multiverse examples. Confirm the initial spawn matches sea level and `/oceangen info` shows the right profile. An unknown generator ID should fail creation. Confirm that a first visit puts the player above the water and that players can place blocks above it.
2. Run `oceangenprobe ocean 0 0 20` in the console. It requests a square of chunks in shuffled, concurrent batches and checks the waterline, exposed blocks, sampled water-column air, biome consistency, native structures and blocks. The three coordinates are center chunk X, center chunk Z and radius in chunks. Repeat at a negative center and compare a flat and a barren world.
3. Create a warm world with a `WARM_OCEAN: 100` override if the origin is lukewarm. Check living coral, fans and sea pickles. Repeat with pickles disabled. Create a frozen-only world and pregenerate it before visiting to check generation-time ice suppression.
4. In deep-biome waters, locate an ocean monument. Inspect its roof, rooms and elder guardians. Locate ruins and shipwrecks, then inspect their chests and loot. Probe a world with a low sea level and shallow water to exercise structure rejection.
5. Change a default, reload and generate a new world. Confirm that an older world still uses its original settings, including after a full restart. Start a Chunky task, wait for completion and probe its selection. Check above-sea player builds after restart.
6. For a deployment that uses Geyser and Floodgate, join with Java and Bedrock and test swimming, spawning and building in the same world. With BlueMap and Voxy Server Side, render or stream the pregenerated region and verify its underwater terrain and waterline. Remove the probe when finished.
7. Create separate scenic, floating, surface and mixed worlds from the examples. Pregenerate each with Chunky. For the scenic world, compare biome reads at Y62 and Y90 under the hub and inspect the full reef transition. Try turning coral off while leaving fans on in a separate world. In the island worlds, walk shorelines and chunk boundaries, check that tree canopies remain intact there, and verify that waterfalls and the optional vertical overlap behave as configured.
