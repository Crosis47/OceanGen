package io.github.oceangen.generation;

import java.util.Random;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;

final class PickleFreeReefs extends BlockPopulator {
    private static final Material[] CORAL = {
        Material.TUBE_CORAL_BLOCK, Material.BRAIN_CORAL_BLOCK, Material.BUBBLE_CORAL_BLOCK,
        Material.FIRE_CORAL_BLOCK, Material.HORN_CORAL_BLOCK
    };
    private static final Material[] FANS = {
        Material.TUBE_CORAL_FAN, Material.BRAIN_CORAL_FAN, Material.BUBBLE_CORAL_FAN,
        Material.FIRE_CORAL_FAN, Material.HORN_CORAL_FAN
    };
    private final OceanChunkGenerator generator;

    PickleFreeReefs(OceanChunkGenerator generator) {
        this.generator = generator;
    }

    @Override
    public void populate(WorldInfo world, Random random, int chunkX, int chunkZ, LimitedRegion region) {
        int ceiling = generator.snapshot().settings().seaLevel() - 2;
        int startX = (chunkX << 4) + 4 + random.nextInt(8);
        int startZ = (chunkZ << 4) + 4 + random.nextInt(8);
        for (int i = 0, branches = 6 + random.nextInt(9); i < branches; i++) {
            int x = startX + random.nextInt(-4, 5);
            int z = startZ + random.nextInt(-4, 5);
            // LimitedRegion delegates to WorldGenRegion, whose height is the first free Y.
            int y = region.getHighestBlockYAt(x, z, HeightMap.OCEAN_FLOOR_WG);
            if (y >= ceiling || !region.getBiome(x, y, z).equals(Biome.WARM_OCEAN)
                    || region.getType(x, y, z) != Material.WATER || !region.getType(x, y - 1, z).isSolid()) {
                continue;
            }
            int color = random.nextInt(CORAL.length);
            int height = 1 + random.nextInt(4);
            while (height-- > 0 && y < ceiling && region.getType(x, y, z) == Material.WATER) {
                region.setType(x, y++, z, CORAL[color]);
            }
            if (y < ceiling && region.getType(x, y, z) == Material.WATER && random.nextBoolean()) {
                region.setType(x, y, z, FANS[color]);
            }
        }
    }
}
