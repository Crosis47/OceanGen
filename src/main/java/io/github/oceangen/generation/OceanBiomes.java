package io.github.oceangen.generation;

import io.github.oceangen.config.GenerationSettings;
import io.github.oceangen.config.GenerationSettings.OceanBiome;
import java.util.List;

public final class OceanBiomes {
    private final long seed;
    private final double scale;
    private final List<OceanBiome> enabled;
    private final double[] thresholds;
    private final double total;

    public OceanBiomes(long seed, GenerationSettings.Biomes settings) {
        this.seed = seed;
        scale = settings.scale();
        enabled = settings.weights().entrySet().stream().filter(entry -> entry.getValue() > 0)
                .map(java.util.Map.Entry::getKey).toList();
        thresholds = new double[enabled.size()];
        double cumulative = 0;
        for (int i = 0; i < thresholds.length; i++) {
            cumulative += settings.weights().get(enabled.get(i));
            thresholds[i] = cumulative;
        }
        total = cumulative;
    }

    public List<OceanBiome> enabled() {
        return enabled;
    }

    public OceanBiome at(int x, int z) {
        if (enabled.size() == 1) {
            return enabled.getFirst();
        }

        double px = x / scale;
        double pz = z / scale;
        double wx = px + 0.31 * Noise.sample(seed ^ 0x1A6821DFL, px * 1.9, pz * 1.9);
        double wz = pz + 0.31 * Noise.sample(seed ^ 0x76CE4EE4L, px * 1.9, pz * 1.9);
        int cellX = (int) Math.floor(wx);
        int cellZ = (int) Math.floor(wz);
        int nearestX = cellX;
        int nearestZ = cellZ;
        double nearest = Double.POSITIVE_INFINITY;
        for (int sx = cellX - 1; sx <= cellX + 1; sx++) {
            for (int sz = cellZ - 1; sz <= cellZ + 1; sz++) {
                long hash = Noise.hash(seed ^ 0x844857E9L, sx, sz);
                double dx = sx + 0.2 + 0.6 * Noise.unit(hash) - wx;
                double dz = sz + 0.2 + 0.6 * Noise.unit(Long.rotateLeft(hash, 31)) - wz;
                double distance = dx * dx + dz * dz;
                if (distance < nearest) {
                    nearest = distance;
                    nearestX = sx;
                    nearestZ = sz;
                }
            }
        }
        double roll = Noise.unit(Noise.hash(seed ^ 0xCE3293B9L, nearestX, nearestZ)) * total;
        for (int i = 0; i < thresholds.length; i++) {
            if (roll < thresholds[i]) {
                return enabled.get(i);
            }
        }
        return enabled.getLast();
    }
}
