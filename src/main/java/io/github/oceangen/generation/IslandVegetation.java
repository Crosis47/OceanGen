package io.github.oceangen.generation;

import io.github.oceangen.config.FeatureSettings.LandDecorations;
import io.github.oceangen.config.GenerationSettings;
import org.bukkit.Material;
import org.bukkit.block.data.Bisected;
import org.bukkit.generator.ChunkGenerator.ChunkData;

final class IslandVegetation {
    private static final Material[] FLOWERS = {
        Material.DANDELION, Material.POPPY, Material.OXEYE_DAISY, Material.AZURE_BLUET, Material.CORNFLOWER
    };
    private static final int TREE_GRID = 8;
    private static final int CANOPY_RADIUS = 3;
    private final long seed;
    private final OceanFeatures features;
    private final LandDecorations ground;
    private final LandDecorations sky;

    IslandVegetation(long seed, OceanFeatures features, GenerationSettings settings) {
        this.seed = seed;
        this.features = features;
        ground = settings.features().surface() == null ? null : settings.features().surface().decorations();
        sky = settings.features().floating() == null ? null : settings.features().floating().decorations();
    }

    void generate(ChunkData data, OceanFeatures.Plan plan, int chunkX, int chunkZ) {
        boolean surfaceNearby = ground != null && ground.any() && !plan.surface().isEmpty();
        boolean skyNearby = sky != null && sky.any() && !plan.floating().isEmpty();
        if (!surfaceNearby && !skyNearby) {
            return;
        }
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        if ((surfaceNearby && ground.trees()) || (skyNearby && sky.trees())) {
            trees(data, minX, minZ, surfaceNearby && ground.trees(), skyNearby && sky.trees());
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                var column = features.column(plan, minX + x, minZ + z);
                if (column == null) {
                    continue;
                }
                if (surfaceNearby && column.surface() != null && column.surface().land() != null) {
                    var land = column.surface();
                    plant(data, x, z, minX + x, minZ + z, land.floor(), land.land().biome(), ground,
                            land.sand() || land.exposed());
                }
                if (skyNearby) {
                    for (var island : column.sky()) {
                        plant(data, x, z, minX + x, minZ + z, island.top(), island.island().biome(), sky, false);
                    }
                }
            }
        }
    }

    private void trees(ChunkData data, int minX, int minZ, boolean groundTrees, boolean skyTrees) {
        int maxX = minX + 15;
        int maxZ = minZ + 15;
        for (int gx = Math.floorDiv(minX - CANOPY_RADIUS, TREE_GRID);
                gx <= Math.floorDiv(maxX + CANOPY_RADIUS, TREE_GRID); gx++) {
            for (int gz = Math.floorDiv(minZ - CANOPY_RADIUS, TREE_GRID);
                    gz <= Math.floorDiv(maxZ + CANOPY_RADIUS, TREE_GRID); gz++) {
                long hash = Noise.hash(seed ^ 0x76A74E13L, gx, gz);
                int x = gx * TREE_GRID + 3 + (int) ((hash >>> 12) & 3);
                int z = gz * TREE_GRID + 3 + (int) ((hash >>> 25) & 3);
                var column = columnAt(x, z);
                if (column == null) {
                    continue;
                }
                if (groundTrees && column.surface() != null && column.surface().land() != null) {
                    var land = column.surface();
                    if (!land.exposed() && !land.sand()) {
                        tree(data, minX, minZ, x, z, land.floor(), land.land().key(), land.land().biome(), hash, false);
                    }
                }
                if (skyTrees) {
                    for (var island : column.sky()) {
                        if (island.ratio() < 0.85) {
                            tree(data, minX, minZ, x, z, island.top(), island.island().key(), island.island().biome(),
                                    hash ^ island.island().key(), true);
                        }
                    }
                }
            }
        }
    }

    private void tree(ChunkData data, int minX, int minZ, int x, int z, int top, long islandKey, String biome,
                      long hash, boolean floating) {
        var ecology = IslandEcology.forBiome(biome);
        if (ecology.trunk == null || Noise.unit(hash) >= ecology.treeChance || !treeFootprint(x, z, islandKey, floating)) {
            return;
        }
        int trunk = 4 + (int) ((hash >>> 28) & 3);
        if (ecology == IslandEcology.JUNGLE || ecology == IslandEcology.CONIFER) {
            trunk += 2;
        }
        int crown = top + trunk;
        if (crown + 2 >= data.getMaxHeight()) {
            return;
        }
        int localX = x - minX;
        int localZ = z - minZ;
        if (localX >= 0 && localX < 16 && localZ >= 0 && localZ < 16) {
            for (int y = top + 1; y <= crown; y++) {
                if (data.getType(localX, y, localZ).isAir()) {
                    data.setBlock(localX, y, localZ, ecology.trunk);
                }
            }
        }
        var leaves = (org.bukkit.block.data.type.Leaves) ecology.leaves.createBlockData();
        leaves.setPersistent(true);
        for (int y = crown - 2; y <= crown + 2; y++) {
            int radius = y >= crown + 2 ? 1 : ecology == IslandEcology.CONIFER && y > crown ? 1 : CANOPY_RADIUS;
            for (int bx = Math.max(0, localX - radius); bx <= Math.min(15, localX + radius); bx++) {
                for (int bz = Math.max(0, localZ - radius); bz <= Math.min(15, localZ + radius); bz++) {
                    int dx = bx - localX;
                    int dz = bz - localZ;
                    if (dx * dx + dz * dz <= radius * radius + 1 && data.getType(bx, y, bz).isAir()) {
                        data.setBlock(bx, y, bz, leaves);
                    }
                }
            }
        }
    }

    private boolean treeFootprint(int x, int z, long key, boolean floating) {
        for (int offset = -CANOPY_RADIUS; offset <= CANOPY_RADIUS; offset += 2 * CANOPY_RADIUS) {
            if (!sameIsland(columnAt(x + offset, z), key, floating) || !sameIsland(columnAt(x, z + offset), key, floating)) {
                return false;
            }
        }
        return true;
    }

    private OceanFeatures.Column columnAt(int x, int z) {
        return features.column(features.plan(x >> 4, z >> 4), x, z);
    }

    private static boolean sameIsland(OceanFeatures.Column column, long key, boolean floating) {
        if (column == null) {
            return false;
        }
        return floating ? column.sky().stream().anyMatch(slice -> slice.island().key() == key)
                : column.surface() != null && column.surface().land() != null && column.surface().land().key() == key;
    }

    private void plant(ChunkData data, int x, int z, int worldX, int worldZ, int top, String biome, LandDecorations decor,
                       boolean bare) {
        int y = top + 1;
        if (y >= data.getMaxHeight() || !data.getType(x, y, z).isAir()) {
            return;
        }
        long hash = Noise.hash(seed ^ 0xDD107163L ^ top, worldX, worldZ);
        double chance = Noise.unit(hash);
        var ecology = IslandEcology.forBiome(biome);
        if ((ecology == IslandEcology.SAND || ecology == IslandEcology.BADLANDS || bare) && decor.biomeFeatures()
                && chance < 0.025 && data.getType(x, top, z) != Material.STONE) {
            boolean dryBiome = biome.endsWith("desert") || ecology == IslandEcology.BADLANDS;
            if (dryBiome && chance < 0.008 && x > 0 && x < 15 && z > 0 && z < 15
                    && data.getType(x - 1, y, z).isAir() && data.getType(x + 1, y, z).isAir()
                    && data.getType(x, y, z - 1).isAir() && data.getType(x, y, z + 1).isAir()) {
                data.setBlock(x, y, z, Material.CACTUS);
            } else if (data.getType(x, top, z) == Material.SAND || data.getType(x, top, z) == Material.RED_SAND) {
                data.setBlock(x, y, z, Material.DEAD_BUSH);
            }
        } else if (!bare && ecology.surface == Material.GRASS_BLOCK && data.getType(x, top, z) == Material.GRASS_BLOCK) {
            if (decor.flowers() && chance < (biome.endsWith(":flower_forest") || ecology == IslandEcology.CHERRY ? 0.20 : 0.07)) {
                Material flower = ecology == IslandEcology.CHERRY ? Material.PINK_PETALS
                        : FLOWERS[(int) Long.remainderUnsigned(hash, FLOWERS.length)];
                data.setBlock(x, y, z, flower);
            } else if (decor.biomeFeatures() && chance < 0.16) {
                data.setBlock(x, y, z, ecology == IslandEcology.JUNGLE || ecology == IslandEcology.CONIFER
                        ? Material.FERN : ecology == IslandEcology.WOODS || ecology == IslandEcology.SWAMP
                        ? Material.BROWN_MUSHROOM : Material.AZALEA);
                if (biome.endsWith(":bamboo_jungle") && y + 1 < data.getMaxHeight() && data.getType(x, y + 1, z).isAir()) {
                    data.setBlock(x, y, z, Material.BAMBOO);
                    data.setBlock(x, y + 1, z, Material.BAMBOO);
                }
            } else if (decor.grass() && chance < 0.37) {
                if (y + 1 < data.getMaxHeight() && ((hash >>> 17) & 7) == 0 && data.getType(x, y + 1, z).isAir()) {
                    var grass = (Bisected) Material.TALL_GRASS.createBlockData();
                    grass.setHalf(Bisected.Half.BOTTOM);
                    data.setBlock(x, y, z, grass);
                    grass.setHalf(Bisected.Half.TOP);
                    data.setBlock(x, y + 1, z, grass);
                } else {
                    data.setBlock(x, y, z, Material.SHORT_GRASS);
                }
            }
        }
    }
}
