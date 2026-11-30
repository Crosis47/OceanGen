package io.github.oceangen.integration;

import io.github.oceangen.generation.OceanChunkGenerator;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Optional probe plugin built from the test classes. Only install on a disposable Paper server.
 */
public final class OceanGenProbe extends JavaPlugin {
    private static final int BATCH = 24;

    @Override
    public void onEnable() {
        Objects.requireNonNull(getCommand("oceangenprobe")).setExecutor(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 4) {
            return false;
        }
        World world = Bukkit.getWorld(args[0]);
        if (world == null || !(world.getGenerator() instanceof OceanChunkGenerator ocean)) {
            sender.sendMessage("Expected a loaded OceanGen world");
            return true;
        }
        try {
            int centerX = Integer.parseInt(args[1]);
            int centerZ = Integer.parseInt(args[2]);
            int radius = Integer.parseInt(args[3]);
            if (radius < 0 || radius > 64) {
                return false;
            }
            var chunks = new java.util.ArrayList<Position>();
            for (int x = centerX - radius; x <= centerX + radius; x++) {
                for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                    chunks.add(new Position(x, z));
                }
            }
            Collections.shuffle(chunks, new java.util.Random(6632));
            var probe = new Probe(world, ocean, new ArrayDeque<>(chunks));
            probe.next();
        } catch (NumberFormatException e) {
            return false;
        }
        return true;
    }

    private final class Probe {
        private final World world;
        private final OceanChunkGenerator generator;
        private final ArrayDeque<Position> chunks;
        private final int seaLevel;
        private final boolean allowsLand;
        private final EnumMap<Material, Long> aboveWater = new EnumMap<>(Material.class);
        private final HashMap<String, Integer> islandBiomes = new HashMap<>();
        private final EnumMap<Material, Long> blocks = new EnumMap<>(Material.class);
        private final HashMap<String, Integer> biomes = new HashMap<>();
        private final HashMap<String, Integer> structures = new HashMap<>();
        private final java.util.HashSet<String> seenStructures = new java.util.HashSet<>();
        private final HashMap<String, Integer> loot = new HashMap<>();
        private int scanned;
        private int failures;
        private int drySurface;
        private int surfaceIntrusions;
        private int biomeMismatches;
        private int minimumFloor = Integer.MAX_VALUE;
        private int maximumFloor = Integer.MIN_VALUE;
        private long exposedAir;
        private long caveOpenings;
        private long sampleDigest;
        private int elderGuardians;
        private int aquaticAboveWater;
        private int lowestFloatingRock = Integer.MAX_VALUE;
        private int highestRock = Integer.MIN_VALUE;
        private int islandStructureOverlaps;
        private int waterfallColumns;

        Probe(World world, OceanChunkGenerator generator, ArrayDeque<Position> chunks) {
            this.world = world;
            this.generator = generator;
            this.chunks = chunks;
            seaLevel = generator.snapshot().settings().seaLevel();
            var features = generator.snapshot().settings().features();
            allowsLand = features.surface() != null || features.floating() != null;
        }

        void next() {
            if (chunks.isEmpty()) {
                report();
                return;
            }
            var active = new java.util.ArrayList<CompletableFuture<?>>();
            for (int i = 0; i < BATCH && !chunks.isEmpty(); i++) {
                var position = chunks.removeFirst();
                active.add(world.getChunkAtAsync(position.x(), position.z(), true).thenAccept(this::scan)
                        .exceptionally(error -> {
                            failures++;
                            getLogger().severe("Chunk probe failed at " + position + ": " + error);
                            return null;
                        }));
            }
            CompletableFuture.allOf(active.toArray(CompletableFuture<?>[]::new))
                    .thenRun(() -> Bukkit.getScheduler().runTask(OceanGenProbe.this, this::next));
        }

        private void scan(Chunk chunk) {
            var snapshot = chunk.getChunkSnapshot(true, true, false);
            int min = world.getMinHeight();
            long chunkDigest = ((long) chunk.getX() << 32) ^ chunk.getZ();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int worldX = (chunk.getX() << 4) + x;
                    int worldZ = (chunk.getZ() << 4) + z;
                    int floor = generator.oceanFloor(worldX, worldZ);
                    chunkDigest = 31 * chunkDigest + floor;
                    minimumFloor = Math.min(minimumFloor, floor);
                    maximumFloor = Math.max(maximumFloor, floor);
                    var surface = snapshot.getBlockData(x, seaLevel - 1, z);
                    if (floor < seaLevel - 1 && !naturalWaterBlock(surface.getMaterial())
                            && (!(surface instanceof Waterlogged waterlogged) || !waterlogged.isWaterlogged())) {
                        drySurface++;
                        if (drySurface <= 3) {
                            getLogger().warning("Dry surface " + surface.getMaterial() + " at " + worldX + ", " + worldZ);
                        }
                    }
                    if (!allowsLand && (!snapshot.getBlockType(x, seaLevel, z).isAir()
                            || snapshot.getHighestBlockYAt(x, z) > seaLevel)) {
                        surfaceIntrusions++;
                        if (surfaceIntrusions <= 3) {
                            getLogger().warning("Surface intrusion height " + snapshot.getHighestBlockYAt(x, z)
                                    + " at " + worldX + ", " + worldZ);
                        }
                    }
                    if (allowsLand) {
                        int highest = snapshot.getHighestBlockYAt(x, z);
                        if (highest >= seaLevel && snapshot.getBlockType(x, highest, z) == Material.WATER) {
                            waterfallColumns++;
                        }
                    }
                    if ((x & 3) == 0 && (z & 3) == 0) {
                        var actualBiome = snapshot.getBiome(x, seaLevel - 1, z);
                        chunkDigest = 31 * chunkDigest + actualBiome.getKey().hashCode();
                        biomes.merge(actualBiome.getKey().toString(), 1, Integer::sum);
                        if (!actualBiome.equals(world.getBiomeProvider().getBiome(world, worldX, (seaLevel - 1) & ~3, worldZ))) {
                            biomeMismatches++;
                        }
                        for (int y = min; y < seaLevel; y++) {
                            var material = snapshot.getBlockType(x, y, z);
                            chunkDigest = 31 * chunkDigest + material.ordinal();
                            blocks.merge(material, 1L, Long::sum);
                            if (y > floor && material.isAir()) {
                                exposedAir++;
                            }
                            if (y < floor && (material.isAir() || material == Material.WATER || material == Material.LAVA)) {
                                caveOpenings++;
                            }
                        }
                        if (allowsLand && snapshot.getHighestBlockYAt(x, z) >= seaLevel) {
                            chunkDigest = 31 * chunkDigest + scanIsland(snapshot, x, z, floor);
                        }
                    }
                }
            }
            var generated = chunk.getStructures();
            for (var structure : generated) {
                String key = Registry.STRUCTURE.getKeyOrThrow(structure.getStructure()).asString();
                if (seenStructures.add(key + structure.getBoundingBox())) {
                    structures.merge(key, 1, Integer::sum);
                    var bounds = structure.getBoundingBox();
                    if (generator.excludesStructure((int) bounds.getMinX(), (int) bounds.getMinZ(),
                            (int) bounds.getMaxX(), (int) bounds.getMaxZ())) {
                        islandStructureOverlaps++;
                    }
                }
            }
            for (var state : chunk.getTileEntities()) {
                if (state instanceof Chest chest && chest.getLootTable() != null) {
                    loot.merge(chest.getLootTable().getKey().toString(), 1, Integer::sum);
                }
            }
            if (!generated.isEmpty()) {
                for (var entity : chunk.getEntities()) {
                    if (entity instanceof org.bukkit.entity.ElderGuardian) {
                        elderGuardians++;
                    }
                }
            }
            sampleDigest ^= Long.rotateLeft(chunkDigest, (chunk.getX() + chunk.getZ()) & 63);
            scanned++;
        }

        private long scanIsland(org.bukkit.ChunkSnapshot snapshot, int x, int z, int floor) {
            long digest = 0;
            boolean gap = false;
            int highestSolid = Integer.MIN_VALUE;
            for (int y = seaLevel; y <= snapshot.getHighestBlockYAt(x, z); y++) {
                Material material = snapshot.getBlockType(x, y, z);
                digest = 31 * digest + material.ordinal();
                if (material.isAir()) {
                    gap = true;
                    continue;
                }
                aboveWater.merge(material, 1L, Long::sum);
                if (material != Material.WATER && (naturalWaterBlock(material) || material.name().contains("CORAL")
                        || material == Material.SEA_PICKLE)) {
                    aquaticAboveWater++;
                }
                if (material == Material.STONE || material == Material.GRASS_BLOCK || material == Material.SAND
                        || material == Material.DIRT) {
                    highestSolid = y;
                    highestRock = Math.max(highestRock, y);
                    if (gap || floor < seaLevel) {
                        lowestFloatingRock = Math.min(lowestFloatingRock, y);
                    }
                }
            }
            if (highestSolid != Integer.MIN_VALUE) {
                islandBiomes.merge(snapshot.getBiome(x, highestSolid, z).getKey().toString(), 1, Integer::sum);
            }
            return digest;
        }

        private void report() {
            var spawn = world.getSpawnLocation();
            getLogger().info("OceanGen probe " + world.getName() + " chunks=" + scanned + " failures=" + failures
                    + " sea=" + world.getSeaLevel() + " spawn=" + spawn.getBlockY()
                    + " baseFloor=" + minimumFloor + ".." + maximumFloor + " drySurface=" + drySurface
                    + " surfaceIntrusions=" + surfaceIntrusions + " waterColumnAirSamples=" + exposedAir
                    + " undergroundVoidOrFluidSamples=" + caveOpenings
                    + " biomeMismatches=" + biomeMismatches + " sampleDigest=" + Long.toHexString(sampleDigest));
            getLogger().info("Biomes=" + biomes + " starts=" + structures + " loot=" + loot
                    + " elderGuardiansInStartChunks=" + elderGuardians + " excludedStructureOverlaps=" + islandStructureOverlaps);
            if (allowsLand) {
                getLogger().info("Island biomes=" + islandBiomes + " lowestFloatingRock="
                        + (lowestFloatingRock == Integer.MAX_VALUE ? "none" : lowestFloatingRock) + " highestRock="
                        + (highestRock == Integer.MIN_VALUE ? "none" : highestRock)
                        + " aquaticBlocksAboveWater=" + aquaticAboveWater + " waterfallColumns=" + waterfallColumns
                        + " aboveWaterBlocks=" + aboveWater);
            }
            var notable = new EnumMap<Material, Long>(blocks);
            notable.keySet().removeIf(material -> {
                String name = material.name();
                return !name.contains("SEAGRASS") && !name.contains("KELP") && !name.contains("CORAL")
                        && !name.contains("ICE") && !name.endsWith("_ORE") && !name.contains("PRISMARINE")
                        && material != Material.SEA_PICKLE && material != Material.BEDROCK && material != Material.CAVE_AIR;
            });
            getLogger().info("Sampled blocks=" + notable);
        }
    }

    private static boolean naturalWaterBlock(Material material) {
        return switch (material) {
            case WATER, KELP, KELP_PLANT, SEAGRASS, TALL_SEAGRASS, BUBBLE_COLUMN -> true;
            default -> false;
        };
    }

    private record Position(int x, int z) {}
}
