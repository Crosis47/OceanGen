package io.github.oceangen.generation;

import io.github.oceangen.config.FeatureSettings;
import io.github.oceangen.config.FeatureSettings.BiomeRegion;
import io.github.oceangen.config.FeatureSettings.Zone;
import io.github.oceangen.config.GenerationSettings;
import io.github.oceangen.config.GenerationSettings.OceanBiome;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

final class OceanFeatures {
    private static final String[] OCEAN_KEYS = java.util.Arrays.stream(OceanBiome.values())
            .map(biome -> "minecraft:" + biome.name().toLowerCase(java.util.Locale.ROOT)).toArray(String[]::new);
    private static final Column UNCHANGED = new Column(0, null, null, List.of(), List.of(), null);
    private static final Plan EMPTY = new Plan(false, List.of(), List.of(), List.of(), null);
    private final OceanTerrain terrain;
    private final FeatureSettings settings;
    private final int sea;
    private final HubReef reef;
    private final SurfaceIslands surface;
    private final FloatingIslands floating;
    private final Zone structureExclusion;
    private final CoordinateCache<Plan> chunks = new CoordinateCache<>(256);

    OceanFeatures(long seed, GenerationSettings settings, OceanTerrain terrain) {
        this.settings = settings.features();
        this.terrain = terrain;
        sea = settings.seaLevel();
        var hub = this.settings.hub();
        reef = this.settings.hasReef() ? new HubReef(seed, hub, sea) : null;
        surface = this.settings.surface() == null ? null : new SurfaceIslands(seed, this.settings.surface(), sea,
                hub == null ? null : zone(hub.x(), hub.z(), hub.surfaceRadius()));
        floating = this.settings.floating() == null ? null : new FloatingIslands(seed, this.settings.floating(), sea,
                hub == null ? null : zone(hub.x(), hub.z(), hub.floatingRadius()), surface);
        structureExclusion = hub == null ? null : zone(hub.x(), hub.z(), hub.structureRadius());
    }

    Plan plan(int chunkX, int chunkZ) {
        if (!settings.hasTerrain() && settings.biomeRegions().isEmpty()) {
            return EMPTY;
        }
        return chunks.get(chunkX, chunkZ, this::planChunk);
    }

    private Plan planChunk(int chunkX, int chunkZ) {
        int x = chunkX << 4;
        int z = chunkZ << 4;
        boolean hasReef = reef != null && reef.near(x, z, x + 15, z + 15);
        var land = surface == null ? List.<IslandRegions.Site<SurfaceIslands.Island>>of()
                : surface.touching(x, z, x + 15, z + 15);
        var sky = floating == null ? List.<IslandRegions.Site<FloatingIslands.Cluster>>of()
                : floating.touching(x - 4, z - 4, x + 19, z + 19);
        var biomeRegions = settings.biomeRegions().stream().filter(region ->
                x <= (long) region.x() + region.radiusX() && x + 15 >= (long) region.x() - region.radiusX()
                && z <= (long) region.z() + region.radiusZ() && z + 15 >= (long) region.z() - region.radiusZ()).toList();
        if (!hasReef && land.isEmpty() && sky.isEmpty() && biomeRegions.isEmpty()) {
            return EMPTY;
        }
        return new Plan(hasReef, land, sky, biomeRegions,
                hasReef || !land.isEmpty() || !sky.isEmpty() ? new AtomicReferenceArray<>(256) : null);
    }

    Column column(Plan plan, int x, int z) {
        if (plan.columns() == null) {
            return null;
        }
        int index = (x & 15) * 16 + (z & 15);
        Column value = plan.columns().get(index);
        if (value == null) {
            value = sample(plan, x, z);
            plan.columns().set(index, value);
        }
        return value == UNCHANGED ? null : value;
    }

    private Column sample(Plan plan, int x, int z) {
        int floor = terrain.floor(x, z);
        var hub = plan.hasReef() ? reef.sample(x, z, floor) : null;
        if (hub != null) {
            floor = hub.floor();
        }
        SurfaceIslands.Sample land = null;
        for (var site : plan.surface()) {
            if (site.touches(x, z, x, z)) {
                land = surface.sample(site.island(), x, z, floor);
                if (land != null) {
                    floor = land.floor();
                    break;
                }
            }
        }

        List<FloatingIslands.Slice> sky = null;
        List<FloatingIslands.Slice> halo = null;
        FloatingIslands.Waterfall waterfall = null;
        for (var site : plan.floating()) {
            if (!site.touches(x - 4, z - 4, x + 4, z + 4)) {
                continue;
            }
            for (var island : site.island().islands()) {
                var slice = floating.sample(island, x, z);
                if (slice != null) {
                    if (sky == null) {
                        sky = new ArrayList<>(1);
                    }
                    sky.add(slice);
                } else {
                    var nearby = floating.biomeSlice(island, x, z);
                    if (nearby != null) {
                        if (halo == null) {
                            halo = new ArrayList<>(1);
                        }
                        halo.add(nearby);
                    }
                }
            }
            for (var fall : site.island().waterfalls()) {
                if ((x == fall.lipX() && z == fall.lipZ()) || (x == fall.dropX() && z == fall.dropZ())) {
                    waterfall = fall;
                    break;
                }
            }
        }
        if (hub == null && land == null && sky == null && halo == null && waterfall == null) {
            return UNCHANGED;
        }
        return new Column(floor, hub, land, sky == null ? List.of() : List.copyOf(sky),
                halo == null ? List.of() : List.copyOf(halo), waterfall);
    }

    String override(Plan plan, int x, int y, int z) {
        for (var region : plan.overrides()) {
            if (region.contains(x, y, z) && (region.minY() < sea || y >= sea + 4)) {
                return region.biome();
            }
        }
        return null;
    }

    String biome(Plan plan, int x, int y, int z) {
        String override = override(plan, x, y, z);
        if (override != null) {
            return override;
        }
        Column column = column(plan, x, z);
        if (column == null) {
            return null;
        }
        // Leave a full biome cell above the water as a buffer against Minecraft's biome zoom.
        if (y >= sea + 4) {
            for (var island : column.sky()) {
                if (skyBiomeHeight(island, y)) {
                    return island.island().biome();
                }
            }
            for (var island : column.skyHalo()) {
                if (skyBiomeHeight(island, y)) {
                    return island.island().biome();
                }
            }
        }
        // The first dry block can share a biome cell whose origin is below sea level.
        // Only dry island columns own this cell, leaving submerged columns oceanic.
        if (column.surface() != null && column.surface().land() != null && y >= (sea & ~3) && y <= column.floor() + 12) {
            return column.surface().land().biome();
        }
        OceanBiome marine = column.marineBiome();
        return marine != null ? oceanKey(marine) : null;
    }

    int floor(int x, int z) {
        Column column = column(plan(x >> 4, z >> 4), x, z);
        return column == null ? terrain.floor(x, z) : column.floor();
    }

    boolean excludesStructure(int minX, int minZ, int maxX, int maxZ) {
        return (structureExclusion != null && structureExclusion.touchesBox(minX, minZ, maxX, maxZ))
                || (surface != null && !surface.touching(minX, minZ, maxX, maxZ).isEmpty())
                || (floating != null && !floating.touching(minX, minZ, maxX, maxZ).isEmpty());
    }

    static String oceanKey(OceanBiome biome) {
        return OCEAN_KEYS[biome.ordinal()];
    }

    private boolean skyBiomeHeight(FloatingIslands.Slice island, int y) {
        return y >= Math.max(sea + 4, island.bottom() - 4) && y <= island.top() + 12;
    }

    private static Zone zone(int x, int z, int radius) {
        return radius > 0 ? new Zone(x, z, radius) : null;
    }

    record Plan(boolean hasReef, List<IslandRegions.Site<SurfaceIslands.Island>> surface,
                List<IslandRegions.Site<FloatingIslands.Cluster>> floating, List<BiomeRegion> overrides,
                AtomicReferenceArray<Column> columns) {}

    record Column(int floor, HubReef.Sample hub, SurfaceIslands.Sample surface, List<FloatingIslands.Slice> sky,
                  List<FloatingIslands.Slice> skyHalo, FloatingIslands.Waterfall waterfall) {
        OceanBiome marineBiome() {
            if (surface != null && surface.marine() != null) {
                return surface.marine();
            }
            return hub == null ? null : hub.biome();
        }

        boolean sand() {
            return (surface != null && surface.sand()) || (hub != null && hub.strength() > 0.35);
        }
    }
}
