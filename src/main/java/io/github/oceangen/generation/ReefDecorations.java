package io.github.oceangen.generation;

import io.github.oceangen.config.FeatureSettings.MarineDecorations;
import io.github.oceangen.config.GenerationSettings;
import io.github.oceangen.config.GenerationSettings.OceanBiome;
import org.bukkit.Material;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.SeaPickle;
import org.bukkit.generator.ChunkGenerator.ChunkData;

final class ReefDecorations {
    private static final Material[] CORAL = {
        Material.TUBE_CORAL_BLOCK, Material.BRAIN_CORAL_BLOCK, Material.BUBBLE_CORAL_BLOCK,
        Material.FIRE_CORAL_BLOCK, Material.HORN_CORAL_BLOCK
    };
    private static final Material[] FANS = {
        Material.TUBE_CORAL_FAN, Material.BRAIN_CORAL_FAN, Material.BUBBLE_CORAL_FAN,
        Material.FIRE_CORAL_FAN, Material.HORN_CORAL_FAN
    };
    private final int sea;
    private final MarineDecorations reef;
    private final MarineDecorations warm;
    private final MarineDecorations temperate;

    ReefDecorations(GenerationSettings settings) {
        sea = settings.seaLevel();
        reef = settings.features().hub().reef().decorations();
        var ordinary = settings.decorations();
        warm = new MarineDecorations(ordinary.coralReefs() ? 0.75 : 0, ordinary.coralReefs() ? 0.75 : 0,
                ordinary.seaPickles() ? 0.6 : 0, ordinary.seagrass() ? 0.65 : 0, 0);
        temperate = new MarineDecorations(0, 0, 0, ordinary.seagrass() ? 0.65 : 0, ordinary.kelp() ? 0.75 : 0);
    }

    void generate(ChunkData data, int x, int z, int worldX, int worldZ, int floor, long seed,
                  OceanBiome biome, HubReef.Sample hub) {
        int y = floor + 1;
        if (y >= sea - 1 || !data.getType(x, floor, z).isSolid() || data.getType(x, y, z) != Material.WATER) {
            return;
        }
        var ambient = biome == OceanBiome.WARM_OCEAN ? warm : temperate;
        var selected = hub == null ? ambient : reef;
        double reefStrength = hub == null ? 1 : hub.strength();
        long random = Noise.hash(seed ^ 0x0375FD4B11L, worldX, worldZ);
        long color = Noise.hash(seed ^ 0xBB74A0L, Math.floorDiv(worldX, 7), Math.floorDiv(worldZ, 7));
        int index = (int) Long.remainderUnsigned(color, CORAL.length);
        if (roll(random, 9, 0.14 * selected.coral() * reefStrength)) {
            int height = 1 + (int) ((random >>> 61) & 3);
            for (; height > 0 && y < sea - 1 && data.getType(x, y, z) == Material.WATER; height--, y++) {
                data.setBlock(x, y, z, CORAL[index]);
            }
        }
        if (y >= sea - 1 || data.getType(x, y, z) != Material.WATER) {
            return;
        }
        if (roll(random, 17, 0.15 * selected.fans() * reefStrength)) {
            var fan = (Waterlogged) FANS[index].createBlockData();
            fan.setWaterlogged(true);
            data.setBlock(x, y, z, fan);
        } else if (roll(random, 29, 0.11 * selected.pickles() * reefStrength)) {
            var pickle = (SeaPickle) Material.SEA_PICKLE.createBlockData();
            pickle.setPickles(1 + (int) ((random >>> 24) & 3));
            pickle.setWaterlogged(true);
            data.setBlock(x, y, z, pickle);
        } else if (y == floor + 1 && roll(random, 39, 0.22 * selected.seagrass() * reefStrength)) {
            if (y + 1 < sea - 1 && roll(random, 51, 0.27) && data.getType(x, y + 1, z) == Material.WATER) {
                var grass = (Bisected) Material.TALL_SEAGRASS.createBlockData();
                grass.setHalf(Bisected.Half.BOTTOM);
                data.setBlock(x, y, z, grass);
                grass.setHalf(Bisected.Half.TOP);
                data.setBlock(x, y + 1, z, grass);
            } else {
                data.setBlock(x, y, z, Material.SEAGRASS);
            }
        } else if (y == floor + 1 && sea - y >= 4 && roll(random, 49, 0.12 * selected.kelp() * reefStrength)) {
            int top = Math.min(sea - 2, y + 2 + (int) ((random >>> 40) & 15));
            while (y < top && data.getType(x, y + 1, z) == Material.WATER) {
                data.setBlock(x, y++, z, Material.KELP_PLANT);
            }
            data.setBlock(x, y, z, Material.KELP);
        }
    }

    private static boolean roll(long random, int salt, double chance) {
        return chance > 0 && Noise.unit(Noise.hash(random, salt, 0)) < chance;
    }
}
