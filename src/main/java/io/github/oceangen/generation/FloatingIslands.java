package io.github.oceangen.generation;

import io.github.oceangen.config.FeatureSettings.Floating;
import io.github.oceangen.config.FeatureSettings.Zone;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

final class FloatingIslands {
    private static final int[] AXIS_X = {1, 0, -1, 0};
    private static final int[] AXIS_Z = {0, 1, 0, -1};
    private final Floating settings;
    private final int bottom;
    private final int minimumReference;
    private final double weightTotal;
    private final SurfaceIslands surface;
    private final IslandRegions<Cluster> regions;

    FloatingIslands(long seed, Floating settings, int sea, Zone exclusion, SurfaceIslands surface) {
        this.settings = settings;
        this.surface = surface;
        bottom = sea + settings.clearance();
        minimumReference = Math.max(settings.minY(), bottom + settings.minThickness() - 1);
        weightTotal = settings.biomes().values().stream().mapToDouble(Double::doubleValue).sum();
        var satellites = settings.satellites();
        int clusterReach = reach(settings.maxRadius()) + 3;
        if (satellites != null) {
            clusterReach += satellites.maxDistance() + 2 * reach(satellites.maxRadius()) + 3;
        }
        regions = new IslandRegions<>(settings.distribution(), seed ^ 0xAB27C2509L, clusterReach, exclusion, this::cluster);
    }

    List<IslandRegions.Site<Cluster>> touching(int minX, int minZ, int maxX, int maxZ) {
        return regions.touching(minX, minZ, maxX, maxZ);
    }

    private int reach(int radius) {
        return (int) Math.ceil(radius * (1 + settings.irregularity()));
    }

    private IslandRegions.Site<Cluster> cluster(int x, int z, long key, SplittableRandom random) {
        int radius = random.nextInt(settings.minRadius(), settings.maxRadius() + 1);
        int y = random.nextInt(minimumReference, settings.maxY() + 1);
        int thickness = Math.min(y - bottom + 1, random.nextInt(settings.minThickness(), settings.maxThickness() + 1));
        var main = new Island(key, x, z, radius, y, thickness, IslandRegions.biome(settings.biomes(), weightTotal, random));
        var islands = new ArrayList<Island>();
        islands.add(main);
        var satellites = settings.satellites();
        int radiusFromMain = reach(radius) + 3;
        if (satellites != null && random.nextDouble() < satellites.chance()) {
            int count = random.nextInt(satellites.minCount(), satellites.maxCount() + 1);
            double bearing = random.nextDouble(Math.TAU);
            for (int index = 0; index < count; index++) {
                int satelliteRadius = random.nextInt(satellites.minRadius(), satellites.maxRadius() + 1);
                int distance = reach(radius) + reach(satelliteRadius)
                        + random.nextInt(satellites.minDistance(), satellites.maxDistance() + 1);
                double angle = bearing + Math.TAU * index / count + random.nextDouble(-0.16, 0.16);
                int sx = x + (int) Math.round(Math.cos(angle) * distance);
                int sz = z + (int) Math.round(Math.sin(angle) * distance);
                int sy = Math.clamp(y + random.nextInt(-10, 11), minimumReference, settings.maxY());
                var satellite = new Island(random.nextLong(), sx, sz, satelliteRadius, sy,
                        Math.min(sy - bottom + 1, Math.max(2, satelliteRadius + satelliteRadius / 2)), main.biome());
                if (islands.stream().noneMatch(other -> overlaps(satellite, other))) {
                    islands.add(satellite);
                    radiusFromMain = Math.max(radiusFromMain, (int) Math.ceil(Math.hypot(sx - x, sz - z)) + reach(satelliteRadius) + 2);
                }
            }
        }

        List<Waterfall> waterfalls = random.nextDouble() < settings.waterfallChance()
                ? waterfalls(main, random.nextInt(4), islands) : List.of();
        var site = new IslandRegions.Site<>(x, z, radiusFromMain, key, new Cluster(List.copyOf(islands), waterfalls));
        if (surface != null && incompatibleSurface(site)) {
            return null;
        }
        return site;
    }

    private boolean overlaps(Island first, Island second) {
        double dx = first.x() - (double) second.x();
        double dz = first.z() - (double) second.z();
        double range = reach(first.radius()) + reach(second.radius());
        return dx * dx + dz * dz < range * range;
    }

    private boolean incompatibleSurface(IslandRegions.Site<Cluster> site) {
        var islands = surface.touching(site.x() - site.reach(), site.z() - site.reach(),
                site.x() + site.reach(), site.z() + site.reach());
        for (var island : islands) {
            if (!site.overlaps(island, site.reach() + island.reach())) {
                continue;
            }
            if (!settings.allowAboveSurface()) {
                return true;
            }
            for (Island sky : site.island().islands()) {
                int estimatedBottom = Math.max(bottom, sky.y() - settings.heightVariation()
                        - (int) Math.ceil(sky.thickness() * (1 + settings.verticalIrregularity())) + 1);
                if (estimatedBottom <= surface.maximumTop(island.island()) + 2) {
                    return true;
                }
            }
        }
        return false;
    }

    Slice sample(Island island, int x, int z) {
        int extent = reach(island.radius());
        double dx = x - (double) island.x();
        double dz = z - (double) island.z();
        if (Math.abs(dx) > extent || Math.abs(dz) > extent) {
            return null;
        }
        double distance = Math.hypot(dx, dz);
        double scale = settings.scale();
        double outline = Noise.outline(island.key(), dx, dz, distance, island.radius(), scale, settings.irregularity());
        if (distance > outline) {
            return null;
        }
        double ratio = distance / outline;
        double relief = 0.8 * Noise.sample(island.key() ^ 0x50E1AF01L, dx / scale, dz / scale)
                + 0.2 * Noise.sample(island.key() ^ 0xB0239CL, dx * 2.5 / scale, dz * 2.5 / scale);
        double coreFade = Noise.smoothstep(ratio * 2.8);
        int top = Math.clamp(island.y() + (int) Math.round(relief * settings.heightVariation() * coreFade),
                Math.max(bottom + 1, settings.minY()), settings.maxY());
        double taper = Math.pow(1 - ratio * ratio, 0.55 + settings.taper() * 0.85);
        double thickness = island.thickness() * taper;
        double deformation = Noise.volume(island.key() ^ 0xEFE289CAL, dx / scale, (top - thickness) / scale, dz / scale);
        thickness *= 1 + deformation * settings.verticalIrregularity() * coreFade;
        int rockDepth = Math.clamp((int) Math.round(thickness), 2, settings.maxThickness());
        int underside = Math.max(bottom, top - rockDepth + 1);
        return new Slice(island, underside, top, ratio);
    }

    Slice biomeSlice(Island island, int x, int z) {
        int extent = reach(island.radius()) + 4;
        double dx = x - (double) island.x();
        double dz = z - (double) island.z();
        if (Math.abs(dx) > extent || Math.abs(dz) > extent) {
            return null;
        }
        double distance = Math.hypot(dx, dz);
        double outline = Noise.outline(island.key(), dx, dz, distance, island.radius(), settings.scale(), settings.irregularity());
        if (distance <= outline) {
            return sample(island, x, z);
        }
        if (distance > outline + 4) {
            return null;
        }
        double fraction = Math.max(0, outline - 1.5) / distance;
        return sample(island, island.x() + (int) Math.round(dx * fraction), island.z() + (int) Math.round(dz * fraction));
    }

    private List<Waterfall> waterfalls(Island island, int initial, List<Island> islands) {
        var falls = new ArrayList<Waterfall>(settings.maxWaterfalls());
        for (int i = 0; i < 4 && falls.size() < settings.maxWaterfalls(); i++) {
            int direction = (initial + i) & 3;
            int dx = AXIS_X[direction];
            int dz = AXIS_Z[direction];
            int edge = (int) Math.floor(Noise.outline(island.key(), dx, dz, 1, island.radius(), settings.scale(), settings.irregularity()));
            int lipX = island.x() + dx * edge;
            int lipZ = island.z() + dz * edge;
            int dropX = lipX + dx;
            int dropZ = lipZ + dz;
            var lip = sample(island, lipX, lipZ);
            if (lip != null && islands.stream().noneMatch(other -> sample(other, dropX, dropZ) != null)) {
                falls.add(new Waterfall(lipX, lipZ, dropX, dropZ, lip.top() + 1));
            }
        }
        return List.copyOf(falls);
    }

    record Island(long key, int x, int z, int radius, int y, int thickness, String biome) {}
    record Cluster(List<Island> islands, List<Waterfall> waterfalls) {}
    record Slice(Island island, int bottom, int top, double ratio) {}
    record Waterfall(int lipX, int lipZ, int dropX, int dropZ, int sourceY) {}
}
