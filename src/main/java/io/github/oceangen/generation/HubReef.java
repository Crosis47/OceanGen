package io.github.oceangen.generation;

import io.github.oceangen.config.FeatureSettings.Hub;
import io.github.oceangen.config.FeatureSettings.Reef;
import io.github.oceangen.config.FeatureSettings.Zone;
import io.github.oceangen.config.GenerationSettings.OceanBiome;

final class HubReef {
    private final long seed;
    private final Hub hub;
    private final Reef reef;
    private final int sea;
    private final double reach;

    HubReef(long seed, Hub hub, int sea) {
        this.seed = seed ^ 0xE06AC91BDL;
        this.hub = hub;
        reef = hub.reef();
        this.sea = sea;
        reach = reef.radius() * (1 + reef.irregularity()) + reef.transition();
    }

    boolean near(int minX, int minZ, int maxX, int maxZ) {
        return new Zone(hub.x(), hub.z(), (int) Math.ceil(reach)).touchesBox(minX, minZ, maxX, maxZ);
    }

    Sample sample(int x, int z, int base) {
        double dx = x - (double) hub.x();
        double dz = z - (double) hub.z();
        if (Math.abs(dx) > reach || Math.abs(dz) > reach) {
            return null;
        }
        double distance = Math.hypot(dx, dz);
        double radius = Noise.outline(seed, dx, dz, distance, reef.radius(), reef.scale(), reef.irregularity());
        double edge = distance - radius;
        if (edge >= reef.transition()) {
            return null;
        }
        double noise = Noise.sample(seed ^ 0xAB02FC1L, dx / reef.scale(), dz / reef.scale()) * reef.amplitude();
        double depth = Math.clamp((reef.minDepth() + reef.maxDepth()) * 0.5 + noise, reef.minDepth(), reef.maxDepth());
        double strength = 1 - Noise.smoothstep(edge / reef.transition());
        int floor = (int) Math.round(Math.fma(sea - 1 - depth - base, strength, base));
        return new Sample(floor, edge <= 0 ? reef.biome() : reef.transitionBiome(), strength);
    }

    record Sample(int floor, OceanBiome biome, double strength) {}
}
