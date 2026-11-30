package io.github.oceangen.generation;

import io.github.oceangen.config.FeatureSettings.Distribution;
import io.github.oceangen.config.FeatureSettings.Zone;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

final class IslandRegions<T> {
    private static final int WORLD_LIMIT = 29_999_984;
    private final Distribution distribution;
    private final long seed;
    private final int maxReach;
    private final Zone hub;
    private final Factory<T> factory;
    private final CoordinateCache<Site<T>> proposals = new CoordinateCache<>(1024);
    private final CoordinateCache<Site<T>> accepted = new CoordinateCache<>(1024);

    IslandRegions(Distribution distribution, long seed, int maxReach, Zone hub, Factory<T> factory) {
        this.distribution = distribution;
        this.seed = seed;
        this.maxReach = maxReach;
        this.hub = hub;
        this.factory = factory;
    }

    List<Site<T>> touching(int minX, int minZ, int maxX, int maxZ) {
        if (distribution.chance() == 0) {
            return List.of();
        }
        int size = distribution.regionSize();
        List<Site<T>> result = null;
        for (int rx = Math.floorDiv(minX - maxReach, size); rx <= Math.floorDiv(maxX + maxReach, size); rx++) {
            for (int rz = Math.floorDiv(minZ - maxReach, size); rz <= Math.floorDiv(maxZ + maxReach, size); rz++) {
                Site<T> site = accepted.get(rx, rz, this::accept);
                if (site != null && site.touches(minX, minZ, maxX, maxZ)) {
                    if (result == null) {
                        result = new ArrayList<>();
                    }
                    result.add(site);
                }
            }
        }
        return result == null ? List.of() : List.copyOf(result);
    }

    private Site<T> accept(int rx, int rz) {
        Site<T> site = proposals.get(rx, rz, this::propose);
        if (site == null) {
            return null;
        }
        // A higher-priority proposal wins without recursively resolving its own neighbors.
        // This means the same centers win regardless of query order or cache eviction.
        int range = Math.max(distribution.separation(), site.reach() + maxReach);
        int size = distribution.regionSize();
        for (int x = Math.floorDiv(site.x() - range, size); x <= Math.floorDiv(site.x() + range, size); x++) {
            for (int z = Math.floorDiv(site.z() - range, size); z <= Math.floorDiv(site.z() + range, size); z++) {
                if (x == rx && z == rz) {
                    continue;
                }
                Site<T> other = proposals.get(x, z, this::propose);
                if (other != null && precedes(other, site)
                        && site.overlaps(other, Math.max(distribution.separation(), site.reach() + other.reach()))) {
                    return null;
                }
            }
        }
        return site;
    }

    private Site<T> propose(int rx, int rz) {
        long key = Noise.hash(seed, rx, rz);
        var random = new SplittableRandom(key);
        if (random.nextDouble() >= distribution.chance()) {
            return null;
        }
        int size = distribution.regionSize();
        int x = rx * size + random.nextInt(size);
        int z = rz * size + random.nextInt(size);
        var site = factory.create(x, z, key, random);
        if (site == null || Math.abs((long) x) + site.reach() > WORLD_LIMIT || Math.abs((long) z) + site.reach() > WORLD_LIMIT) {
            return null;
        }
        int origin = distribution.originDistance();
        if ((origin > 0 && new Zone(0, 0, origin).touches(x, z, site.reach()))
                || (hub != null && hub.touches(x, z, site.reach()))) {
            return null;
        }
        for (Zone zone : distribution.zones()) {
            if (zone.touches(x, z, site.reach())) {
                return null;
            }
        }
        return site;
    }

    private static boolean precedes(Site<?> first, Site<?> second) {
        int rank = Long.compareUnsigned(first.rank(), second.rank());
        return rank < 0 || (rank == 0 && (first.x() < second.x() || (first.x() == second.x() && first.z() < second.z())));
    }

    static String biome(Map<String, Double> weights, double total, SplittableRandom random) {
        double roll = random.nextDouble(total);
        String last = null;
        for (var entry : weights.entrySet()) {
            last = entry.getKey();
            roll -= entry.getValue();
            if (roll < 0) {
                return last;
            }
        }
        return last;
    }

    @FunctionalInterface
    interface Factory<T> {
        Site<T> create(int x, int z, long key, SplittableRandom random);
    }

    record Site<T>(int x, int z, int reach, long rank, T island) {
        boolean touches(int minX, int minZ, int maxX, int maxZ) {
            int dx = x - Math.clamp(x, minX, maxX);
            int dz = z - Math.clamp(z, minZ, maxZ);
            return (long) dx * dx + (long) dz * dz <= (long) reach * reach;
        }

        boolean overlaps(Site<?> other, int distance) {
            long dx = x - (long) other.x();
            long dz = z - (long) other.z();
            return dx * dx + dz * dz < (long) distance * distance;
        }
    }
}
