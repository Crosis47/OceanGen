package io.github.oceangen.generation;

import static io.github.oceangen.config.GenerationSettings.OceanBiome.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.oceangen.config.GenerationSettings;
import io.github.oceangen.config.GenerationSettings.OceanBiome;
import io.github.oceangen.config.ProfileConfigurationTest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class OceanSamplingTest {
    @Test
    void terrainAndBiomesHaveTheSameValuesAcrossConcurrentOutOfOrderSampling() throws Exception {
        var settings = ProfileConfigurationTest.configuration("").resolve("test", null).settings();
        var terrain = new OceanTerrain(-5971403, settings);
        var biomes = new OceanBiomes(-5971403, settings.biomes());
        var coords = new ArrayList<int[]>();
        for (int chunkX = -11; chunkX <= 11; chunkX++) {
            for (int chunkZ = -9; chunkZ <= 9; chunkZ++) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        coords.add(new int[]{(chunkX << 4) + x, (chunkZ << 4) + z});
                    }
                }
            }
        }
        int[] expectedHeights = coords.stream().mapToInt(p -> terrain.floor(p[0], p[1])).toArray();
        var expectedBiomes = coords.stream().map(p -> biomes.at(p[0], p[1])).toList();
        var shuffled = new ArrayList<>(IntStream.range(0, coords.size()).boxed().toList());
        Collections.shuffle(shuffled, new Random(234));
        var restartedTerrain = new OceanTerrain(-5971403, settings);
        var restartedBiomes = new OceanBiomes(-5971403, settings.biomes());
        shuffled.parallelStream().forEach(i -> {
            int[] p = coords.get(i);
            assertEquals(expectedHeights[i], restartedTerrain.floor(p[0], p[1]));
            assertEquals(expectedBiomes.get(i), restartedBiomes.at(p[0], p[1]));
        });
        var differentTerrain = new OceanTerrain(-5971402, settings);
        long differences = IntStream.range(0, coords.size()).filter(i -> {
            var p = coords.get(i);
            return expectedHeights[i] != differentTerrain.floor(p[0], p[1]);
        }).count();
        assertTrue(differences > coords.size() * 0.7);
    }

    @Test
    void adjacentChunksFollowTheSameSmoothTerrainInBothAxes() throws Exception {
        var settings = ProfileConfigurationTest.configuration("").resolve("test", "default").settings();
        var terrain = new OceanTerrain(Long.MIN_VALUE, settings);
        for (int boundary = -512; boundary <= 512; boundary += 16) {
            for (int other = -600; other <= 600; other++) {
                assertTrue(Math.abs(terrain.floor(boundary, other) - terrain.floor(boundary - 1, other)) <= 3);
                assertTrue(Math.abs(terrain.floor(other, boundary) - terrain.floor(other, boundary - 1)) <= 3);
            }
        }
    }

    @Test
    void samplesConfiguredDepthsAndKeepsFlatTerrainFlatAtWorldLimits() throws Exception {
        var config = ProfileConfigurationTest.configuration("");
        var settings = config.resolve("test", "deep").settings();
        var terrain = new OceanTerrain(Long.MAX_VALUE, settings);
        var flat = new OceanTerrain(0, config.resolve("test", "flat").settings());
        int minimum = Integer.MAX_VALUE;
        int maximum = Integer.MIN_VALUE;
        for (int x = -29_999_999; x < 29_999_999; x += 25597) {
            int floor = terrain.floor(x, -x);
            assertTrue(floor >= settings.seaLevel() - 1 - settings.terrain().maximumDepth());
            assertTrue(floor <= settings.seaLevel() - 1 - settings.terrain().minimumDepth());
            assertEquals(22, flat.floor(x, -x));
            minimum = Math.min(minimum, floor);
            maximum = Math.max(maximum, floor);
        }
        assertEquals(settings.seaLevel() - 1 - settings.terrain().maximumDepth(), minimum);
        assertTrue(maximum - minimum >= 45);
    }

    @Test
    void weightedBiomeRegionsAreCoherentAndExcludeZeroWeightBiomes() {
        var biomes = new OceanBiomes(782, new GenerationSettings.Biomes(128,
                Map.of(OCEAN, 60.0, WARM_OCEAN, 30.0, COLD_OCEAN, 10.0, FROZEN_OCEAN, 0.0)));
        var counts = new EnumMap<OceanBiome, Integer>(OceanBiome.class);
        int sameNeighbor = 0;
        int count = 0;
        for (int x = -10240; x < 10240; x += 79) {
            for (int z = -10240; z < 10240; z += 71) {
                var biome = biomes.at(x, z);
                counts.merge(biome, 1, Integer::sum);
                sameNeighbor += biome == biomes.at(x + 4, z) ? 1 : 0;
                count++;
            }
        }
        assertFalse(counts.containsKey(FROZEN_OCEAN));
        assertEquals(0.60, counts.get(OCEAN) / (double) count, 0.027);
        assertEquals(0.30, counts.get(WARM_OCEAN) / (double) count, 0.027);
        assertEquals(0.10, counts.get(COLD_OCEAN) / (double) count, 0.02);
        assertTrue(sameNeighbor > count * 0.93);
    }
}
