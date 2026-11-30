package io.github.oceangen.config;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FeatureConfigurationTest {
    @TempDir Path temporary;

    @Test
    void validatesNewRangesAndActualBuildHeight() throws Exception {
        for (String invalid : new String[] {
                "defaults: {hub: {reef: {min-depth: 2}}}",
                "defaults: {hub: {reef: {decorations: {coral: {density: 4.01}}}}}",
                "defaults: {hub: {reef: {biome: FOREST}}}",
                "defaults: {floating-islands: {distribution: {generation-chance: 1.01}}}",
                "defaults: {floating-islands: {distribution: {region-size: 128, minimum-separation: 257}}}",
                "defaults: {floating-islands: {waterfalls: {max-per-island: 0}}}",
                "defaults: {floating-islands: {waterfalls: {max-per-island: 5}}}",
                "defaults: {floating-islands: {enabled: true, dimensions: {max-surface-y: 318, minimum-ocean-clearance: 192, min-thickness: 98, max-thickness: 99}}}",
                "defaults: {floating-islands: {enabled: true, dimensions: {max-surface-y: 319}}}",
                "defaults: {floating-islands: {enabled: true, dimensions: {min-surface-y: -65}}}",
                "defaults: {surface-islands: {enabled: true, dimensions: {max-height-above-sea-level: 192}}, sea-level: 250}",
                "defaults: {surface-islands: {biomes: {weights: {FOREST: 0}}}}",
                "defaults: {surface-islands: {beaches: {min-width: 18, max-width: 2}}}",
                "defaults: {biome-overrides: {regions: {hub-island: {shape: CIRCLE}}}}",
                "defaults: {surface-islands: {terrain: {wrong-option: 5}}}"
        }) {
            assertThrows(IllegalArgumentException.class, () -> ProfileConfigurationTest.configuration(invalid), invalid);
        }
        var settings = ProfileConfigurationTest.configuration("defaults: {floating-islands: {enabled: true}}")
                .resolve("test", null).settings();
        assertDoesNotThrow(() -> settings.validateHeight(-64, 182));
        assertThrows(IllegalArgumentException.class, () -> settings.validateHeight(-64, 181));
    }

    @Test
    void featureMapsInheritAndReplaceTheirNamedEntries() throws Exception {
        var config = ProfileConfigurationTest.configuration("""
                profiles:
                  scene:
                    hub: {enabled: true, center: {x: -75}}
                    floating-islands:
                      enabled: true
                      biomes:
                        weights: {CHERRY_GROVE: 99}
                worlds:
                  custom:
                    profile: scene
                    hub: {center: {z: 84}, reef: {radius: 120}}
                    floating-islands:
                      distribution:
                        exclusion-zones:
                          docks: {center-x: 42, center-z: -10, radius: 70}
                """);
        var features = config.resolve("custom", null).settings().features();
        assertEquals(-75, features.hub().x());
        assertEquals(84, features.hub().z());
        assertEquals(120, features.hub().reef().radius());
        assertEquals(160, features.hub().reef().transition());
        assertEquals(Set.of("minecraft:cherry_grove"), features.floating().biomes().keySet());
        assertEquals(new FeatureSettings.Zone(42, -10, 70), features.floating().distribution().zones().getFirst());
        assertNull(features.surface());
    }

    @Test
    void savedWorldWithoutWaterfallLimitKeepsOneWaterfall() throws Exception {
        var config = ProfileConfigurationTest.configuration("""
                defaults:
                  floating-islands:
                    enabled: true
                    waterfalls: {enabled: true, generation-chance: 1, max-per-island: 3}
                """);
        var profiles = new WorldProfiles(temporary);
        UUID id = UUID.randomUUID();
        var saved = profiles.bind(id, "test", -52, -64, 320, config, null);
        assertEquals(3, saved.settings().features().floating().maxWaterfalls());
        assertEquals(saved, profiles.read(id));

        Path file = temporary.resolve(id + ".yml");
        var legacy = new YamlConfiguration();
        legacy.load(file.toFile());
        legacy.set("settings.floating-islands.waterfalls.max-per-island", null);
        String before = legacy.saveToString();
        Files.writeString(file, before);
        var floating = profiles.bind(id, "test", -52, -64, 320, config, null).settings().features().floating();
        assertEquals(1, floating.maxWaterfalls());
        assertEquals(1.0, floating.waterfallChance());
        assertEquals(before, Files.readString(file));
    }

    @Test
    void retainsEffectiveSettingsAndReadsLegacySnapshotsWithoutRewriting() throws Exception {
        var config = ProfileConfigurationTest.configuration("""
                defaults:
                  hub: {enabled: true}
                  floating-islands:
                    enabled: true
                    biomes:
                      weights: {'custom:grove.v2': 100}
                """);
        var profiles = new WorldProfiles(temporary);
        UUID id = UUID.randomUUID();
        var newSnapshot = profiles.bind(id, "test", -52, -64, 320, config, null);
        assertEquals(newSnapshot, profiles.read(id));
        Path file = temporary.resolve(id + ".yml");
        var legacy = new YamlConfiguration();
        legacy.load(file.toFile());
        for (String key : newSnapshot.settings().features().options().keySet()) {
            legacy.set("settings." + key, null);
        }
        String before = legacy.saveToString();
        Files.writeString(file, before);
        var snapshot = profiles.bind(id, "test", -52, -64, 320, config, null);
        assertFalse(snapshot.settings().features().hasTerrain());
        assertEquals(before, Files.readString(file));
    }
}
