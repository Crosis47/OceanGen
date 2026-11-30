package io.github.oceangen.generation;

import io.github.oceangen.config.GenerationSettings;
import io.github.oceangen.config.GenerationSettings.OceanBiome;
import io.github.oceangen.config.ProfileConfiguration;
import io.github.oceangen.config.WorldProfiles;
import io.github.oceangen.config.WorldProfiles.Snapshot;
import io.github.oceangen.paper.Paper26Worldgen;
import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.bukkit.GameRules;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

public final class OceanChunkGenerator extends ChunkGenerator {
    private final WorldProfiles snapshots;
    private final ProfileConfiguration configuration;
    private final String profileId;
    private volatile Context context;
    private volatile IllegalStateException rejected;
    private volatile Paper26Worldgen nativeWorldgen;

    public OceanChunkGenerator(WorldProfiles snapshots, ProfileConfiguration configuration, String profileId) {
        this.snapshots = snapshots;
        this.configuration = configuration;
        this.profileId = profileId;
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo worldInfo) {
        return initialize(worldInfo).provider();
    }

    public void prepare(World world) {
        Context worldContext = initialize(world);
        if (world.getBiomeProvider() != worldContext.provider()) {
            throw new IllegalArgumentException("OceanGen requires its own biome provider for " + world.getName());
        }
    }

    public void nativeReady(Paper26Worldgen prepared) {
        nativeWorldgen = prepared;
    }

    public void reject(WorldInfo world, Exception reason) {
        rejected = new IllegalStateException("OceanGen cannot generate " + world.getName() + ": " + reason.getMessage(), reason);
    }

    private Context initialize(WorldInfo world) {
        Context initialized = context;
        if (initialized == null) {
            initialized = bind(world);
        }
        if (!initialized.snapshot().id().equals(world.getUID()) || initialized.snapshot().seed() != world.getSeed()) {
            throw new IllegalStateException("One OceanGen generator instance cannot be shared between worlds");
        }
        return initialized;
    }

    private synchronized Context bind(WorldInfo world) {
        if (rejected != null) {
            throw rejected;
        }
        if (context != null) {
            return context;
        }
        try {
            if (world.getEnvironment() != World.Environment.NORMAL) {
                throw new IllegalArgumentException("OceanGen requires a normal Overworld environment");
            }
            Snapshot snapshot = snapshots.bind(world.getUID(), world.getName(), world.getSeed(),
                    world.getMinHeight(), world.getMaxHeight(), configuration, profileId);
            var settings = snapshot.settings();
            var biomes = new OceanBiomes(world.getSeed(), settings.biomes());
            var terrain = new OceanTerrain(world.getSeed(), settings);
            var features = new OceanFeatures(world.getSeed(), settings, terrain);
            context = new Context(snapshot, terrain, new OceanBiomeProvider(biomes, features, settings.features()),
                    palette(), features, settings.features().hasTerrain() ? new IslandBlocks(world.getSeed(), features, settings) : null,
                    settings.features().hasReef() ? new ReefDecorations(settings) : null);
            return context;
        } catch (IOException | RuntimeException failure) {
            reject(world, failure);
            throw rejected;
        }
    }

    public Snapshot snapshot() {
        Context current = context;
        if (current == null) {
            throw new IllegalStateException("OceanGen generator is not attached to a world");
        }
        return current.snapshot();
    }

    public OceanTerrain terrain() {
        return context.terrain();
    }

    public int oceanFloor(int x, int z) {
        return context.features().floor(x, z);
    }

    public boolean excludesStructure(int minX, int minZ, int maxX, int maxZ) {
        return context.features().excludesStructure(minX, minZ, maxX, maxZ);
    }

    private Context generating(WorldInfo world) {
        if (rejected != null) {
            throw rejected;
        }
        if (nativeWorldgen == null) {
            throw new IllegalStateException("OceanGen's native generation was not initialized for " + world.getName());
        }
        return context;
    }

    @Override
    public boolean shouldGenerateNoise() {
        return false;
    }

    @Override
    public boolean shouldGenerateSurface() {
        return false;
    }

    @Override
    public boolean shouldGenerateCaves(WorldInfo world, Random random, int chunkX, int chunkZ) {
        return generating(world).snapshot().settings().generation().caves();
    }

    @Override
    public boolean shouldGenerateStructures(WorldInfo world, Random random, int chunkX, int chunkZ) {
        return generating(world).snapshot().settings().structures().any();
    }

    @Override
    public boolean shouldGenerateDecorations(WorldInfo world, Random random, int chunkX, int chunkZ) {
        generating(world);
        // Paper places structure pieces in the same pass as biome features.
        return true;
    }

    @Override
    public boolean shouldGenerateMobs() {
        return true;
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        var generation = generating(world);
        int seaLevel = generation.snapshot().settings().seaLevel();
        // Paper uses this callback for a new world's spawn. A randomized land search has no
        // candidates here. Administrators can change the radius once they have a platform.
        world.setGameRule(GameRules.RESPAWN_RADIUS, 0);
        int firstAir = generation.snapshot().settings().features().surface() == null ? seaLevel
                : Math.max(seaLevel, generation.features().floor(0, 0) + 1);
        return new Location(world, 0.5, firstAir, 0.5);
    }

    @Override
    public int getBaseHeight(WorldInfo world, Random random, int x, int z, HeightMap heightMap) {
        Context generation = generating(world);
        var features = generation.features();
        var shape = features.column(features.plan(x >> 4, z >> 4), x, z);
        if (heightMap == HeightMap.OCEAN_FLOOR || heightMap == HeightMap.OCEAN_FLOOR_WG) {
            return (shape == null ? generation.terrain().floor(x, z) : shape.floor()) + 1;
        }
        int top = generation.snapshot().settings().seaLevel();
        if (shape != null) {
            top = Math.max(top, shape.floor() + 1);
            for (var island : shape.sky()) {
                top = Math.max(top, island.top() + 1);
            }
        }
        return top;
    }

    @Override
    public boolean canSpawn(World world, int x, int z) {
        return true;
    }

    @Override
    public void generateNoise(WorldInfo world, Random random, int chunkX, int chunkZ, ChunkData data) {
        Context generation = generating(world);
        var settings = generation.snapshot().settings();
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        int bottom = data.getMinHeight();
        var plan = generation.features().plan(chunkX, chunkZ);
        // Every column shares this deep deepslate layer.
        int deepTop = Math.max(bottom, Math.min(-8, settings.seaLevel() - settings.terrain().maximumDepth() - 4));
        if (plan.hasReef()) {
            deepTop = Math.min(deepTop, settings.seaLevel() - settings.features().hub().reef().maxDepth() - 4);
        }
        data.setRegion(0, bottom, 0, 16, deepTop, 16, generation.blocks().get(Material.DEEPSLATE));
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int worldX = startX + x;
                int worldZ = startZ + z;
                var column = generation.features().column(plan, worldX, worldZ);
                int floor = column == null ? generation.terrain().floor(worldX, worldZ) : Math.min(settings.seaLevel() - 1, column.floor());
                long hash = generation.terrain().columnHash(worldX, worldZ);
                int sedimentDepth = (int) ((hash >>> 8) & 3) + 1;
                int rockTop = floor + 1 - sedimentDepth;
                int stoneStart = Math.clamp(-(int) ((hash >>> 16) & 7), deepTop, rockTop);
                fillColumn(data, x, z, deepTop, stoneStart, generation.blocks().get(Material.DEEPSLATE));
                fillColumn(data, x, z, stoneStart, rockTop, generation.blocks().get(Material.STONE));
                var biome = generation.provider().typeOf(data.getBiome(x, floor, z));
                var sediment = column != null && column.sand() ? Material.SAND
                        : sediment(biome, generation.terrain().sediment(worldX, worldZ));
                fillColumn(data, x, z, rockTop, floor + 1, generation.blocks().get(sediment));

                if (settings.generation().bedrock()) {
                    BlockData bedrock = generation.blocks().get(Material.BEDROCK);
                    data.setBlock(x, bottom, z, bedrock);
                    for (int layer = 1; layer < 5; layer++) {
                        if (((hash >>> (layer * 4)) & 15) < (5 - layer) * 3) {
                            data.setBlock(x, bottom + layer, z, bedrock);
                        }
                    }
                }
            }
        }
    }

    @Override
    public void generateCaves(WorldInfo world, Random random, int chunkX, int chunkZ, ChunkData data) {
        Context generation = generating(world);
        var settings = generation.snapshot().settings();
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        int ceiling = settings.seaLevel() - settings.terrain().minimumDepth();
        if (settings.generation().aquifers()) {
            nativeWorldgen.clearCarverOverflow(data, settings.seaLevel());
        }
        var plan = generation.features().plan(chunkX, chunkZ);
        if (plan.columns() != null || generation.reefDecorations() != null) {
            finishEnhancedChunk(generation, plan, chunkX, chunkZ, data);
            return;
        }
        // The native carver mask also visits air. Fill the ocean after carving so those visits
        // cannot leave holes or lava in the water column.
        BlockData water = generation.blocks().get(Material.WATER);
        data.setRegion(0, ceiling, 0, 16, settings.seaLevel(), 16, water);
        boolean flat = settings.terrain().minimumDepth() == settings.terrain().maximumDepth();
        if (flat && !settings.generation().caves()) {
            return;
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int floor = generation.terrain().floor(startX + x, startZ + z);
                fillColumn(data, x, z, floor + 1, ceiling, water);
                if (flat) {
                    // Keep the flat profile's base floor level even when a carver crosses it.
                    var biome = generation.provider().typeOf(data.getBiome(x, floor, z));
                    var sediment = sediment(biome, generation.terrain().sediment(startX + x, startZ + z));
                    data.setBlock(x, floor, z, generation.blocks().get(sediment));
                }
            }
        }
    }

    private void finishEnhancedChunk(Context context, OceanFeatures.Plan plan, int chunkX, int chunkZ, ChunkData data) {
        var settings = context.snapshot().settings();
        int sea = settings.seaLevel();
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        BlockData water = context.blocks().get(Material.WATER);
        boolean flat = settings.terrain().minimumDepth() == settings.terrain().maximumDepth();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int worldX = startX + x;
                int worldZ = startZ + z;
                var shape = context.features().column(plan, worldX, worldZ);
                int floor = shape == null ? context.terrain().floor(worldX, worldZ) : shape.floor();
                if (floor < sea) {
                    fillColumn(data, x, z, floor + 1, sea, water);
                    var biome = context.provider().typeOf(data.getBiome(x, floor, z));
                    if (flat || (shape != null && (shape.hub() != null || shape.surface() != null))) {
                        Material sediment = shape != null && shape.sand() ? Material.SAND
                                : sediment(biome, context.terrain().sediment(worldX, worldZ));
                        data.setBlock(x, floor, z, context.blocks().get(sediment));
                    }
                    if (context.reefDecorations() != null) {
                        context.reefDecorations().generate(data, x, z, worldX, worldZ, floor, context.snapshot().seed(),
                                biome, shape == null ? null : shape.hub());
                    }
                }
                if (shape != null) {
                    context.islandBlocks().column(data, x, z, worldX, worldZ, shape);
                }
            }
        }
        context.islandBlocks().decorate(data, plan, chunkX, chunkZ);
    }

    @Override
    public List<BlockPopulator> getDefaultPopulators(World world) {
        var settings = initialize(world).snapshot().settings();
        var decorations = settings.decorations();
        if (!settings.features().hasReef() && decorations.coralReefs() && !decorations.seaPickles()) {
            return List.of(new PickleFreeReefs(this));
        }
        return List.of();
    }

    private static void fillColumn(ChunkData data, int x, int z, int bottom, int top, BlockData material) {
        if (bottom < top) {
            data.setRegion(x, bottom, z, x + 1, top, z + 1, material);
        }
    }

    private static Material sediment(OceanBiome biome, double noise) {
        return switch (biome) {
            case WARM_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN ->
                    noise > 0.72 ? Material.CLAY : noise < -0.72 ? Material.GRAVEL : Material.SAND;
            case COLD_OCEAN, DEEP_COLD_OCEAN, FROZEN_OCEAN, DEEP_FROZEN_OCEAN ->
                    noise > 0.64 ? Material.CLAY : noise < -0.60 ? Material.STONE : Material.GRAVEL;
            default -> noise > 0.62 ? Material.CLAY : noise > 0.12 ? Material.SAND
                    : noise < -0.52 ? Material.STONE : Material.GRAVEL;
        };
    }

    private static Map<Material, BlockData> palette() {
        var blocks = new EnumMap<Material, BlockData>(Material.class);
        for (Material material : List.of(Material.DEEPSLATE, Material.STONE, Material.WATER, Material.BEDROCK,
                Material.SAND, Material.CLAY, Material.GRAVEL)) {
            blocks.put(material, material.createBlockData());
        }
        return java.util.Collections.unmodifiableMap(blocks);
    }

    private record Context(Snapshot snapshot, OceanTerrain terrain, OceanBiomeProvider provider,
                           Map<Material, BlockData> blocks, OceanFeatures features, IslandBlocks islandBlocks,
                           ReefDecorations reefDecorations) {}
}
