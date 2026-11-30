package io.github.oceangen.generation;

import io.github.oceangen.config.FeatureSettings.Surface;
import io.github.oceangen.config.FeatureSettings.Zone;
import io.github.oceangen.config.GenerationSettings.OceanBiome;
import java.util.List;
import java.util.SplittableRandom;

final class SurfaceIslands {
    private final Surface settings;
    private final int sea;
    private final double weightTotal;
    private final IslandRegions<Island> regions;

    SurfaceIslands(long seed, Surface settings, int sea, Zone exclusion) {
        this.settings = settings;
        this.sea = sea;
        weightTotal = settings.biomes().values().stream().mapToDouble(Double::doubleValue).sum();
        regions = new IslandRegions<>(settings.distribution(), seed ^ 0x7A058CA95L, reach(settings.maxRadius()), exclusion, this::island);
    }

    List<IslandRegions.Site<Island>> touching(int minX, int minZ, int maxX, int maxZ) {
        return regions.touching(minX, minZ, maxX, maxZ);
    }

    private int reach(int radius) {
        int underwater = Math.max(settings.slopeDistance(), settings.reefs().enabled() ? settings.reefs().extension() : 0);
        return (int) Math.ceil(radius * (1 + settings.irregularity())) + underwater;
    }

    private IslandRegions.Site<Island> island(int x, int z, long key, SplittableRandom random) {
        int radius = random.nextInt(settings.minRadius(), settings.maxRadius() + 1);
        String biome = IslandRegions.biome(settings.biomes(), weightTotal, random);
        int height = random.nextInt(settings.minHeight(), settings.maxHeight() + 1);
        var island = new Island(key, x, z, radius, height, settings.beaches() ? random.nextInt(settings.minBeach(),
                settings.maxBeach() + 1) : 0, random.nextDouble() < settings.cliffChance(), biome,
                settings.reefs().enabled() && (!settings.reefs().warmOnly() || IslandEcology.tropical(biome)));
        return new IslandRegions.Site<>(x, z, reach(radius), key, island);
    }

    int maximumTop(Island island) {
        return sea - 1 + Math.min(settings.maxHeight(), island.height() + settings.heightVariation());
    }

    Sample sample(Island island, int x, int z, int base) {
        double dx = x - (double) island.x();
        double dz = z - (double) island.z();
        double distance = Math.hypot(dx, dz);
        double radius = Noise.outline(island.key(), dx, dz, distance, island.radius(), settings.scale(), settings.irregularity());
        double shore = distance - radius;
        double scale = settings.scale();
        if (shore <= 0) {
            double inward = -shore;
            double hill = Noise.smoothstep(inward / (radius * 0.8));
            double cliff = 0;
            if (island.cliff() && distance > 0) {
                cliff = Noise.smoothstep((Noise.sample(island.key() ^ 0x153A2EF1L, dx / distance * 1.7,
                        dz / distance * 1.7) + 0.14) / 0.68);
                hill = Math.max(hill, cliff * 0.74 * Noise.smoothstep(inward / Math.max(4, radius * 0.19)));
            }
            double relief = Math.clamp(island.height() + Noise.sample(island.key() ^ 0x75567E61L, dx / scale, dz / scale)
                    * settings.heightVariation(), settings.minHeight(), settings.maxHeight());
            int height = Math.max(1, (int) Math.round(hill * relief));
            boolean exposed = cliff > 0.5 && height >= 4 && inward < radius * 0.37;
            boolean beach = island.beachWidth() > 0 && inward < island.beachWidth() && height <= 4 && !exposed;
            return new Sample(sea - 1 + height, island, beach, exposed, null);
        }

        int shelfWidth = island.reef() ? settings.reefs().extension() : 0;
        int underwater = Math.max(settings.slopeDistance(), shelfWidth);
        if (shore >= underwater) {
            return null;
        }
        double slope = Noise.smoothstep(shore / settings.slopeDistance());
        double floor = Math.fma(base - (sea - 1.0), slope, sea - 1.0);
        OceanBiome marine = null;
        if (shore < shelfWidth) {
            var reefs = settings.reefs();
            double reefNoise = Noise.sample(island.key() ^ 0x60E17CL, dx / 17, dz / 17) * 0.5 + 0.5;
            double shelf = sea - 1 - Math.fma(reefNoise, reefs.maxDepth() - reefs.minDepth(), reefs.minDepth());
            double shelfStrength = (1 - Noise.smoothstep((shore / shelfWidth - 0.5) * 2)) * Noise.smoothstep(shore / 4);
            floor += Math.max(0, shelf - floor) * shelfStrength;
            if (shelfStrength >= 0.22 && sea - 1 - floor >= 4) {
                marine = IslandEcology.tropical(island.biome()) ? OceanBiome.WARM_OCEAN : OceanBiome.LUKEWARM_OCEAN;
            }
        }
        boolean sand = marine != null || (island.beachWidth() > 0 && shore <= island.beachWidth());
        return new Sample((int) Math.round(floor), null, sand, false, marine);
    }

    record Island(long key, int x, int z, int radius, int height, int beachWidth, boolean cliff, String biome, boolean reef) {}
    record Sample(int floor, Island land, boolean sand, boolean exposed, OceanBiome marine) {}
}
