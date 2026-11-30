package io.github.oceangen.generation;

import static org.junit.jupiter.api.Assertions.*;

import io.github.oceangen.config.FeatureSettings.Zone;
import io.github.oceangen.config.GenerationSettings;
import io.github.oceangen.config.ProfileConfigurationTest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class OceanFeaturesTest {
    private static final String MIXED = """
            defaults:
              floating-islands:
                enabled: true
                distribution: {region-size: 256, generation-chance: 1, minimum-separation: 128, minimum-distance-from-origin: 0}
                dimensions: {min-radius: 16, max-radius: 27, min-surface-y: 148, max-surface-y: 170}
                satellite-islands: {generation-chance: 1, min-count: 2, max-count: 2}
                waterfalls: {enabled: true, generation-chance: 1}
              surface-islands:
                enabled: true
                distribution: {region-size: 384, generation-chance: 0.9, minimum-separation: 125, minimum-distance-from-origin: 0}
                dimensions: {min-radius: 23, max-radius: 44}
            """;

    @Test
    void disabledExtensionsUseTheOriginalOceanSampler() throws Exception {
        var settings = settings("");
        var base = new OceanTerrain(42, settings);
        var features = new OceanFeatures(42, settings, base);
        assertFalse(settings.features().hasTerrain());
        assertTrue(settings.features().biomeRegions().isEmpty());
        for (int x = -512; x <= 512; x += 17) {
            for (int z = -512; z <= 512; z += 19) {
                assertNull(features.column(features.plan(x >> 4, z >> 4), x, z));
                assertEquals(base.floor(x, z), features.floor(x, z));
            }
        }
    }

    @Test
    void reefShelfRespectsDepthAndBlendsIntoTheBaseTerrain() throws Exception {
        var settings = settings("defaults: {hub: {enabled: true}}");
        var terrain = new OceanTerrain(-357, settings);
        var reef = new HubReef(-357, settings.features().hub(), 63);
        var features = new OceanFeatures(-357, settings, terrain);
        for (int x = -60; x <= 60; x += 4) {
            for (int z = -60; z <= 60; z += 4) {
                if (Math.hypot(x, z) <= 60) {
                    var sample = reef.sample(x, z, terrain.floor(x, z));
                    assertEquals(GenerationSettings.OceanBiome.WARM_OCEAN, sample.biome());
                    assertTrue(62 - sample.floor() >= 4 && 62 - sample.floor() <= 10);
                }
            }
        }
        assertEquals("minecraft:lukewarm_ocean", features.biome(features.plan(8, 0), 136, 48, 0));
        for (int x = -350; x < 350; x++) {
            assertTrue(Math.abs(features.floor(x, 3) - features.floor(x + 1, 3)) <= 3, "height step at " + x);
        }
        for (int x : new int[]{-360, 360}) {
            assertEquals(terrain.floor(x, 0), features.floor(x, 0));
        }
        assertTrue(features.excludesStructure(253, -4, 270, 7));
        assertFalse(features.excludesStructure(260, -4, 270, 7));
    }

    @Test
    void explicitRegionsWinByPriorityThenNameAndKeepTheReefBelow() throws Exception {
        var settings = settings("""
                defaults:
                  hub: {enabled: true}
                  biome-overrides:
                    enabled: true
                    regions:
                      low: {enabled: true, biome: FOREST, shape: RECTANGLE, center-x: 0, center-z: 0, radius-x: 32, radius-z: 48, min-y: 64, max-y: 110, priority: 1}
                      circle: {enabled: true, biome: CHERRY_GROVE, shape: CIRCLE, center-x: 0, center-z: 0, radius-x: 8, radius-z: 8, min-y: 82, max-y: 100, priority: 10}
                      alternative: {enabled: true, biome: BIRCH_FOREST, shape: ELLIPSE, center-x: 0, center-z: 0, radius-x: 5, radius-z: 12, min-y: 82, max-y: 100, priority: 10}
                """);
        var sampler = new OceanFeatures(84, settings, new OceanTerrain(84, settings));
        var plan = sampler.plan(0, 0);
        assertEquals("minecraft:warm_ocean", sampler.biome(plan, 0, 62, 0));
        assertEquals("minecraft:warm_ocean", sampler.biome(plan, 0, 64, 0));
        assertEquals("minecraft:forest", sampler.biome(plan, 0, 73, 0));
        assertEquals("minecraft:birch_forest", sampler.biome(plan, 0, 85, 0));
        assertEquals("minecraft:cherry_grove", sampler.biome(plan, 7, 85, 0));
        assertEquals("minecraft:birch_forest", sampler.biome(plan, 0, 85, 10));
        assertEquals("minecraft:forest", sampler.biome(plan, 8, 85, 8));
        assertEquals("minecraft:warm_ocean", sampler.biome(plan, 0, 111, 0));
    }

    @Test
    void candidateSpacingClearanceAndExclusionsApplyToWholeClusters() throws Exception {
        var settings = settings(MIXED);
        var surface = new SurfaceIslands(65321, settings.features().surface(), 63, null);
        var hub = new Zone(10, -12, 400);
        var sky = new FloatingIslands(65321, settings.features().floating(), 63, hub, surface);
        var islands = sky.touching(-3200, -3200, 3200, 3200);
        var shoreline = surface.touching(-4000, -4000, 4000, 4000);
        assertTrue(islands.size() > 20 && shoreline.size() > 20);
        assertTrue(islands.stream().anyMatch(site -> site.island().islands().size() > 1));
        assertTrue(islands.stream().anyMatch(site -> !site.island().waterfalls().isEmpty()));
        for (var first : islands) {
            assertFalse(hub.touches(first.x(), first.z(), first.reach()));
            for (var second : islands) {
                if (first != second) {
                    assertFalse(first.overlaps(second, Math.max(128, first.reach() + second.reach())));
                }
            }
            for (var shore : shoreline) {
                assertFalse(first.overlaps(shore, first.reach() + shore.reach()));
            }
            for (var island : first.island().islands()) {
                for (int dx = -island.radius(); dx <= island.radius(); dx += 3) {
                    var column = sky.sample(island, island.x() + dx, island.z());
                    if (column != null) {
                        assertTrue(column.bottom() >= 79);
                        assertTrue(column.top() >= 148 && column.top() <= 170);
                        assertTrue(column.bottom() <= column.top());
                    }
                }
            }
        }
    }

    @Test
    void additionalWaterfallsUseDistinctEdgesAndKeepTheFirstOutletForTheSameSeed() throws Exception {
        long seed = 65321;
        var original = settings(MIXED);
        var expanded = settings(MIXED.replace("waterfalls: {enabled: true, generation-chance: 1}",
                "waterfalls: {enabled: true, generation-chance: 1, max-per-island: 3}"));
        var surface = new SurfaceIslands(seed, original.features().surface(), 63, null);
        var originalSky = new FloatingIslands(seed, original.features().floating(), 63, null, surface);
        var expandedSky = new FloatingIslands(seed, expanded.features().floating(), 63, null, surface);
        var originalSites = originalSky.touching(-1100, -1100, 1100, 1100);
        var expandedSites = expandedSky.touching(-1100, -1100, 1100, 1100);
        var features = new OceanFeatures(seed, expanded, new OceanTerrain(seed, expanded));

        assertEquals(originalSites.size(), expandedSites.size());
        assertTrue(expandedSites.stream().anyMatch(site -> site.island().waterfalls().size() == 3));
        for (int index = 0; index < originalSites.size(); index++) {
            var oldCluster = originalSites.get(index).island();
            var newCluster = expandedSites.get(index).island();
            var falls = newCluster.waterfalls();
            assertEquals(oldCluster.islands(), newCluster.islands());
            assertTrue(oldCluster.waterfalls().size() <= 1);
            assertTrue(falls.size() <= 3);
            assertEquals(oldCluster.waterfalls(), falls.stream().limit(1).toList());
            var usedColumns = new HashSet<Point>();
            for (var fall : falls) {
                assertTrue(usedColumns.add(new Point(fall.lipX(), fall.lipZ())));
                assertTrue(usedColumns.add(new Point(fall.dropX(), fall.dropZ())));
                var lip = features.column(features.plan(fall.lipX() >> 4, fall.lipZ() >> 4), fall.lipX(), fall.lipZ());
                var drop = features.column(features.plan(fall.dropX() >> 4, fall.dropZ() >> 4), fall.dropX(), fall.dropZ());
                assertEquals(newCluster.islands().getFirst(), lip.sky().getFirst().island());
                assertEquals(lip.sky().getFirst().top() + 1, fall.sourceY());
                assertEquals(fall, lip.waterfall());
                assertEquals(fall, drop.waterfall());
                assertTrue(drop.sky().isEmpty());
            }
        }
    }

    @Test
    void mixedGeometryMatchesAfterShuffledParallelQueriesAndCacheEviction() throws Exception {
        var config = settings(MIXED.replace("region-size: 256", "region-size: 256, allow-above-surface-islands: true"));
        var first = new OceanFeatures(75, config, new OceanTerrain(75, config));
        var restarted = new OceanFeatures(75, config, new OceanTerrain(75, config));
        var points = new ArrayList<Point>();
        for (int x = -1033; x < 1033; x += 11) {
            for (int z = -1033; z < 1033; z += 17) {
                points.add(new Point(x, z));
            }
        }
        var expected = points.stream().collect(java.util.stream.Collectors.toMap(p -> p, p -> sample(first, p)));
        assertTrue(expected.values().stream().anyMatch(s -> s.floor() >= 63));
        assertTrue(expected.values().stream().anyMatch(s -> !s.sky().isEmpty()));
        var shoreline = points.stream().filter(p -> expected.get(p).floor() >= 63 && expected.get(p).floor() <= 66)
                .findFirst().orElseThrow();
        var shorePlan = first.plan(shoreline.x() >> 4, shoreline.z() >> 4);
        var shoreColumn = first.column(shorePlan, shoreline.x(), shoreline.z());
        assertEquals(shoreColumn.surface().land().biome(), first.biome(shorePlan, shoreline.x(), 60, shoreline.z()));
        Collections.shuffle(points, new Random(47));
        points.parallelStream().forEach(p -> assertEquals(expected.get(p), sample(restarted, p)));
        var surface = new SurfaceIslands(75, config.features().surface(), 63, null);
        var sky = new FloatingIslands(75, config.features().floating(), 63, null, surface);
        var land = surface.touching(-3000, -3000, 3000, 3000);
        var airborne = sky.touching(-3000, -3000, 3000, 3000);
        assertTrue(airborne.stream().anyMatch(a -> land.stream().anyMatch(b -> a.overlaps(b, a.reach() + b.reach()))));
    }

    private static Sample sample(OceanFeatures features, Point point) {
        var plan = features.plan(point.x() >> 4, point.z() >> 4);
        var shape = features.column(plan, point.x(), point.z());
        return new Sample(features.floor(point.x(), point.z()), shape == null ? List.of() : shape.sky(),
                features.biome(plan, point.x(), 60, point.z()), features.biome(plan, point.x(), 160, point.z()));
    }

    private static GenerationSettings settings(String yaml) throws Exception {
        return ProfileConfigurationTest.configuration(yaml).resolve("test", null).settings();
    }

    private record Point(int x, int z) {}
    private record Sample(int floor, List<FloatingIslands.Slice> sky, String low, String high) {}
}
