package io.github.oceangen.config;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

public record GenerationSettings(
        int seaLevel, Terrain terrain, Biomes biomes, Underground generation,
        Decorations decorations, Structures structures, FeatureSettings features
) {
    public record Terrain(
            int minimumDepth, int maximumDepth, double noiseScale, double roughness, Trenches trenches
    ) {}

    public record Trenches(boolean enabled, double frequency, double strength) {}

    public record Biomes(double scale, Map<OceanBiome, Double> weights) {
        public Biomes {
            var copy = new EnumMap<OceanBiome, Double>(OceanBiome.class);
            copy.putAll(weights);
            weights = Collections.unmodifiableMap(copy);
        }
    }

    public enum OceanBiome {
        OCEAN, DEEP_OCEAN, WARM_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN,
        COLD_OCEAN, DEEP_COLD_OCEAN, FROZEN_OCEAN, DEEP_FROZEN_OCEAN
    }

    public record Underground(boolean bedrock, boolean ores, boolean caves, boolean aquifers) {}

    public record Decorations(boolean kelp, boolean seagrass, boolean coralReefs, boolean seaPickles) {}

    public record Structures(boolean oceanMonuments, boolean oceanRuins, boolean shipwrecks) {
        public boolean any() {
            return oceanMonuments || oceanRuins || shipwrecks;
        }
    }

    public void validateHeight(int minHeight, int maxHeight) {
        if (seaLevel < minHeight || seaLevel > (long) maxHeight - 2) {
            throw new IllegalArgumentException("sea-level must leave room for a player within world height ["
                    + minHeight + ", " + maxHeight + ")");
        }
        if ((long) seaLevel - 1 - terrain.maximumDepth < (long) minHeight + 6) {
            throw new IllegalArgumentException("maximum-depth places the seabed within six blocks of world minimum Y "
                    + minHeight);
        }
        features.validateHeight(seaLevel, minHeight, maxHeight);
    }
}
