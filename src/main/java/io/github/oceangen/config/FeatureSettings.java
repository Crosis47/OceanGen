package io.github.oceangen.config;

import io.github.oceangen.config.GenerationSettings.OceanBiome;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record FeatureSettings(
        Hub hub, List<BiomeRegion> biomeRegions, Floating floating, Surface surface, Map<String, Object> options
) {
    public boolean hasReef() {
        return hub != null && hub.reef() != null;
    }

    public boolean hasTerrain() {
        return hasReef() || floating != null || surface != null;
    }

    public Set<String> biomeKeys() {
        var keys = new LinkedHashSet<String>();
        biomeRegions.forEach(region -> keys.add(region.biome()));
        if (floating != null) {
            keys.addAll(floating.biomes().keySet());
        }
        if (surface != null) {
            keys.addAll(surface.biomes().keySet());
        }
        return keys;
    }

    void validateHeight(int sea, int min, int max) {
        if (hasReef() && sea - 1 - hub.reef().maxDepth() < min + 6) {
            throw new IllegalArgumentException("hub.reef.max-depth leaves less than six blocks above the world bottom");
        }
        if (surface != null) {
            if (sea - 1 + surface.maxHeight() > max - 2) {
                throw new IllegalArgumentException("surface-islands maximum height exceeds the world's build height");
            }
            if (surface.reefs().enabled() && sea - 1 - surface.reefs().maxDepth() < min + 6) {
                throw new IllegalArgumentException("surface-islands.reefs.max-depth is too deep for the world");
            }
        }
        if (floating != null) {
            int low = Math.max(floating.minY(), sea + floating.clearance() + floating.minThickness() - 1);
            if (floating.minY() < min || low > floating.maxY() || floating.maxY() > max - 2) {
                throw new IllegalArgumentException("floating-islands elevations cannot fit their thickness, ocean clearance and relief");
            }
        }
        for (BiomeRegion region : biomeRegions) {
            if (region.minY() < min || region.maxY() >= max) {
                throw new IllegalArgumentException("biome-overrides.regions." + region.id() + " extends outside the build height");
            }
        }
    }

    public record Hub(int x, int z, Reef reef, int structureRadius, int floatingRadius, int surfaceRadius) {}

    public record Reef(int radius, int minDepth, int maxDepth, int transition, OceanBiome biome,
                       OceanBiome transitionBiome, double scale, double amplitude, double irregularity,
                       MarineDecorations decorations) {}

    public record MarineDecorations(double coral, double fans, double pickles, double seagrass, double kelp) {}

    public enum Shape { RECTANGLE, ELLIPSE, CIRCLE }

    public record BiomeRegion(String id, String biome, Shape shape, int x, int z, int radiusX, int radiusZ,
                              int minY, int maxY, int priority) {
        public boolean contains(int blockX, int y, int blockZ) {
            if (y < minY || y > maxY) {
                return false;
            }
            double dx = (blockX - (double) x) / radiusX;
            double dz = (blockZ - (double) z) / radiusZ;
            return shape == Shape.RECTANGLE ? Math.abs(dx) <= 1 && Math.abs(dz) <= 1
                    : dx * dx + dz * dz <= 1;
        }
    }

    public record Zone(int x, int z, int radius) {
        public boolean touches(int centerX, int centerZ, double otherRadius) {
            double dx = centerX - (double) x;
            double dz = centerZ - (double) z;
            double total = radius + otherRadius;
            return dx * dx + dz * dz <= total * total;
        }

        public boolean touchesBox(double minX, double minZ, double maxX, double maxZ) {
            double dx = x - Math.clamp(x, minX, maxX);
            double dz = z - Math.clamp(z, minZ, maxZ);
            return dx * dx + dz * dz <= (double) radius * radius;
        }
    }

    public record Distribution(int regionSize, double chance, int separation, int originDistance, List<Zone> zones) {}

    public record LandDecorations(boolean trees, boolean flowers, boolean grass, boolean biomeFeatures) {
        public boolean any() {
            return trees || flowers || grass || biomeFeatures;
        }
    }

    public record Floating(Distribution distribution, boolean allowAboveSurface, int minRadius, int maxRadius,
                           int minThickness, int maxThickness, int minY, int maxY, int clearance, double scale,
                           double irregularity, double verticalIrregularity, int heightVariation, double taper,
                           Satellites satellites, double waterfallChance, int maxWaterfalls, LandDecorations decorations,
                           Map<String, Double> biomes) {}

    public record Satellites(double chance, int minCount, int maxCount, int minRadius, int maxRadius,
                             int minDistance, int maxDistance) {}

    public record Surface(Distribution distribution, int minRadius, int maxRadius, int minHeight, int maxHeight,
                          double scale, double irregularity, int heightVariation, int slopeDistance,
                          boolean beaches, int minBeach, int maxBeach, double cliffChance,
                          IslandReefs reefs, LandDecorations decorations, Map<String, Double> biomes) {}

    public record IslandReefs(boolean enabled, int extension, int minDepth, int maxDepth, boolean warmOnly) {}
}
