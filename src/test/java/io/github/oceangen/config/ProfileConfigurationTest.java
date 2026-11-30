package io.github.oceangen.config;

import static io.github.oceangen.config.GenerationSettings.OceanBiome.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

public class ProfileConfigurationTest {
    @Test
    void inheritsGlobalProfileAndWorldOptionsAndReplacesBiomeMaps() throws Exception {
        var config = configuration("""
                defaults:
                  sea-level: 72
                  terrain:
                    noise-scale: 420
                profiles:
                  warm:
                    terrain:
                      minimum-depth: 20
                  custom:
                    biomes:
                      weights: {OCEAN: 5}
                worlds:
                  reef:
                    profile: warm
                    terrain:
                      maximum-depth: 90
                    biomes:
                      weights: {warm_ocean: 100}
                  other:
                    profile: custom
                """);

        var reef = config.resolve("reef", null);
        assertEquals("warm", reef.name());
        assertEquals(72, reef.settings().seaLevel());
        assertEquals(420, reef.settings().terrain().noiseScale());
        assertEquals(20, reef.settings().terrain().minimumDepth());
        assertEquals(90, reef.settings().terrain().maximumDepth());
        assertEquals(Set.of(WARM_OCEAN), reef.settings().biomes().weights().keySet());
        assertEquals(Set.of(OCEAN), config.resolve("other", null).settings().biomes().weights().keySet());
        assertEquals(Set.of(WARM_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN),
                config.resolve("new", "warm").settings().biomes().weights().keySet());
        assertEquals("deep", config.resolve("reef", "deep").name());
        assertEquals(40, config.resolve("reef", "deep").settings().terrain().minimumDepth());
    }

    @Test
    void includesEveryBuiltinAndIsolatesToggles() throws Exception {
        var config = configuration("");
        assertEquals(Set.of("default", "warm", "deep", "cold", "flat", "barren"), config.profileNames());
        var barren = config.resolve("barren", "barren").settings();
        assertFalse(barren.structures().any());
        assertEquals(new GenerationSettings.Decorations(false, false, false, false), barren.decorations());
        assertTrue(barren.generation().ores());
        assertTrue(config.resolve("another", null).settings().structures().any());
        assertEquals(0.0, config.resolve("another", null).settings().biomes().weights().get(FROZEN_OCEAN));
    }

    @Test
    void rejectsInvalidSettingsAndUnknownGeneratorIds() throws Exception {
        for (String settings : new String[]{
            "defaults: {sea-level: 319}",
            "defaults: {sea-level: -10}",
            "defaults: {terrain: {maximum-depth: 125}}",
            "defaults: {terrain: {minimum-depth: 3}}",
            "defaults: {terrain: {minimum-depth: 70, maximum-depth: 60}}",
            "defaults: {terrain: {noise-scale: 0}}",
            "defaults: {terrain: {terrain-roughness: .inf}}",
            "defaults: {terrain: {trenches: {frequency: 2}}}",
            "defaults: {biomes: {weights: {PLAINS: 1}}}",
            "defaults: {biomes: {weights: {OCEAN: -1}}}",
            "defaults: {biomes: {weights: {OCEAN: 0}}}",
            "defaults: {biomes: {weights: {}}}",
            "defaults: {biomes: {weights: {OCEAN: 2, ocean: 2}}}",
            "defaults: {generation: {caves: false}}",
            "defaults: {generation: {bedrock: 1}}",
            "defaults: {restrictions: {allow-exposed-terrain: true}}",
            "profiles: {'missing space': {}}",
            "worlds: {ocean: {profile: missing}}",
            "worlds: {ocean: {profile: 1}}",
            "worlds: {ocean: {terrain: {maximum-depth: 1}}}"
        }) {
            assertThrows(IllegalArgumentException.class, () -> configuration(settings), settings);
        }
        var config = configuration("");
        assertThrows(IllegalArgumentException.class, () -> config.resolve("ocean", "missing"));
    }

    @Test
    void validatesBothEndsOfTheActualDimension() throws Exception {
        var config = configuration("");
        var settings = config.resolve("world", "deep").settings();
        assertDoesNotThrow(() -> settings.validateHeight(-54, 65));
        assertThrows(IllegalArgumentException.class, () -> settings.validateHeight(-53, 65));
        assertThrows(IllegalArgumentException.class, () -> settings.validateHeight(-64, 64));
    }

    public static ProfileConfiguration configuration(String overrides) throws Exception {
        var defaults = new YamlConfiguration();
        try (var stream = ProfileConfigurationTest.class.getResourceAsStream("/config.yml");
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            defaults.load(reader);
        }
        var supplied = new YamlConfiguration();
        supplied.options().pathSeparator('\0');
        supplied.loadFromString(overrides);
        return ProfileConfiguration.load(defaults, supplied);
    }
}
