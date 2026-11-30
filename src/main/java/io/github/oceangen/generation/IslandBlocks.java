package io.github.oceangen.generation;

import io.github.oceangen.config.GenerationSettings;
import org.bukkit.Material;
import org.bukkit.block.data.Levelled;
import org.bukkit.generator.ChunkGenerator.ChunkData;

final class IslandBlocks {
    private final int sea;
    private final Levelled fallingWater;
    private final IslandVegetation vegetation;

    IslandBlocks(long seed, OceanFeatures features, GenerationSettings settings) {
        sea = settings.seaLevel();
        fallingWater = settings.features().floating() == null ? null : (Levelled) Material.WATER.createBlockData();
        if (fallingWater != null) {
            fallingWater.setLevel(8);
        }
        vegetation = new IslandVegetation(seed, features, settings);
    }

    void column(ChunkData data, int x, int z, int worldX, int worldZ, OceanFeatures.Column shape) {
        var land = shape.surface();
        if (land != null && land.land() != null) {
            var ecology = IslandEcology.forBiome(land.land().biome());
            Material cap = land.sand() ? Material.SAND : land.exposed() ? Material.STONE : ecology.surface;
            Material soil = land.sand() ? Material.SANDSTONE : land.exposed() ? Material.STONE : ecology.subsoil;
            int soilBottom = Math.max(sea - 1, land.floor() - 3);
            fill(data, x, z, sea - 1, soilBottom, Material.STONE);
            fill(data, x, z, soilBottom, land.floor(), soil);
            data.setBlock(x, land.floor(), z, cap);
        }
        for (var island : shape.sky()) {
            var ecology = IslandEcology.forBiome(island.island().biome());
            int soilBottom = Math.max(island.bottom(), island.top() - 2);
            fill(data, x, z, island.bottom(), soilBottom, Material.STONE);
            fill(data, x, z, soilBottom, island.top(), ecology.subsoil);
            data.setBlock(x, island.top(), z, ecology.surface);
        }
        var fall = shape.waterfall();
        if (fall != null) {
            if (worldX == fall.lipX() && worldZ == fall.lipZ()) {
                data.setBlock(x, fall.sourceY(), z, Material.WATER);
            } else {
                data.setRegion(x, Math.max(sea, shape.floor() + 1), z, x + 1, fall.sourceY() + 1, z + 1, fallingWater);
            }
        }
    }

    void decorate(ChunkData data, OceanFeatures.Plan plan, int chunkX, int chunkZ) {
        vegetation.generate(data, plan, chunkX, chunkZ);
    }

    private static void fill(ChunkData data, int x, int z, int min, int max, Material material) {
        if (min < max) {
            data.setRegion(x, min, z, x + 1, max, z + 1, material);
        }
    }
}
