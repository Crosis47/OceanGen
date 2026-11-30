package io.github.oceangen.generation;

import io.github.oceangen.config.GenerationSettings;

public final class OceanTerrain {
    private final long seed;
    private final GenerationSettings settings;

    public OceanTerrain(long seed, GenerationSettings settings) {
        this.seed = seed;
        this.settings = settings;
    }

    public int floor(int x, int z) {
        var terrain = settings.terrain();
        int range = terrain.maximumDepth() - terrain.minimumDepth();
        if (range == 0) {
            return settings.seaLevel() - 1 - terrain.minimumDepth();
        }

        double px = x / terrain.noiseScale();
        double pz = z / terrain.noiseScale();
        double wx = px + 0.38 * Noise.sample(seed ^ 0x6FFD5B08L, px * 0.48, pz * 0.48);
        double wz = pz + 0.38 * Noise.sample(seed ^ 0x7928D54BL, px * 0.48, pz * 0.48);
        double basin = Noise.sample(seed ^ 0xA3E184BF1L, wx * 0.38, wz * 0.38);
        double relief = Noise.sample(seed ^ 0x191F9873L, wx, wz) * 0.23
                + Noise.sample(seed ^ 0x6AF98C22L, wx * 2, wz * 2) * 0.072
                + Noise.sample(seed ^ 0x46D54051L, wx * 4, wz * 4) * 0.021;
        double fraction = 0.48 + 0.30 * basin + terrain.roughness() * relief;
        var trenches = terrain.trenches();
        if (trenches.enabled() && trenches.strength() > 0) {
            double ridge = Math.abs(Noise.sample(seed ^ 0x9DDBA997L, wx * 0.77, wz * 0.77));
            fraction += 0.36 * trenches.strength() * Noise.smoothstep(1 - ridge / trenches.frequency());
        }
        int depth = terrain.minimumDepth() + (int) Math.round(range * Math.clamp(fraction, 0, 1));
        return settings.seaLevel() - 1 - depth;
    }

    double sediment(int x, int z) {
        return 0.7 * Noise.sample(seed ^ 0x3348871EL, x / 38.0, z / 38.0)
                + 0.3 * Noise.sample(seed ^ 0x35A98BE9L, x / 11.0, z / 11.0);
    }

    long columnHash(int x, int z) {
        return Noise.hash(seed ^ 0xB3DE3C1FL, x, z);
    }
}
