package io.github.oceangen.config;

import io.github.oceangen.config.GenerationSettings.*;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

public final class ProfileConfiguration {
    private static final Pattern PROFILE_NAME = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}");
    private static final int OVERWORLD_MIN = -64;
    private static final int OVERWORLD_MAX = 320;

    private final Map<String, Map<String, Object>> profiles;
    private final Map<String, Map<String, Object>> worlds;
    private final Predicate<String> knownBiome;

    private ProfileConfiguration(Map<String, Map<String, Object>> profiles, Map<String, Map<String, Object>> worlds,
                                 Predicate<String> knownBiome) {
        this.profiles = Collections.unmodifiableMap(profiles);
        this.worlds = Collections.unmodifiableMap(worlds);
        this.knownBiome = knownBiome;
    }

    public static ProfileConfiguration load(ConfigurationSection bundled, ConfigurationSection configured) {
        return load(bundled, configured, ignored -> true);
    }

    public static ProfileConfiguration load(ConfigurationSection bundled, ConfigurationSection configured,
                                            Predicate<String> knownBiome) {
        Map<String, Object> root = mapping(configured, "config");
        requireKeys(root, "config", "defaults", "profiles", "worlds");
        Map<String, Object> builtin = mapping(bundled, "bundled config");
        var defaults = merge(section(builtin, "defaults"), section(root, "defaults"));
        checkedSettings(defaults, "defaults", knownBiome);

        var definitions = merge(section(builtin, "profiles"), section(root, "profiles"));
        var profiles = new LinkedHashMap<String, Map<String, Object>>();
        definitions.forEach((name, options) -> {
            if (!PROFILE_NAME.matcher(name).matches()) {
                throw new IllegalArgumentException("Invalid profile name '" + name + "'");
            }
            var settings = merge(defaults, mapping(options, "profiles." + name));
            checkedSettings(settings, "profiles." + name, knownBiome);
            profiles.put(name, settings);
        });

        var worlds = new LinkedHashMap<String, Map<String, Object>>();
        section(root, "worlds").forEach((name, options) ->
                worlds.put(name, mapping(options, "worlds." + name)));
        var config = new ProfileConfiguration(profiles, worlds, knownBiome);
        worlds.keySet().forEach(world -> config.resolve(world, null));
        return config;
    }

    public ResolvedProfile resolve(String worldName, String id) {
        var overrides = new LinkedHashMap<>(worlds.getOrDefault(worldName, Map.of()));
        Object worldProfile = overrides.remove("profile");
        if (worldProfile != null && !(worldProfile instanceof String)) {
            throw new IllegalArgumentException("worlds." + worldName + ".profile must be a profile name");
        }
        if (worldProfile != null && !profiles.containsKey(worldProfile)) {
            throw new IllegalArgumentException("Unknown profile '" + worldProfile + "' for world " + worldName);
        }
        String profile = id == null || id.isEmpty()
                ? worldProfile instanceof String configured ? configured : "default"
                : id;
        Map<String, Object> inherited = profiles.get(profile);
        if (inherited == null) {
            throw new IllegalArgumentException("Unknown OceanGen profile '" + profile + "' for world " + worldName);
        }
        return new ResolvedProfile(profile, checkedSettings(merge(inherited, overrides), "world " + worldName, knownBiome));
    }

    public Set<String> profileNames() {
        return profiles.keySet();
    }

    public record ResolvedProfile(String name, GenerationSettings settings) {}

    private static GenerationSettings checkedSettings(Map<String, Object> options, String name, Predicate<String> knownBiome) {
        try {
            GenerationSettings settings = parseSettings(options);
            settings.validateHeight(OVERWORLD_MIN, OVERWORLD_MAX);
            for (String key : settings.features().biomeKeys()) {
                if (!knownBiome.test(key)) {
                    throw new IllegalArgumentException("Unknown OceanGen biome '" + key + "'");
                }
            }
            return settings;
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException(name + ": " + failure.getMessage(), failure);
        }
    }

    static GenerationSettings parseSettings(Map<String, Object> options) {
        requireKeys(options, "settings", "sea-level", "terrain", "biomes", "generation", "decorations", "structures",
                "hub", "biome-overrides", "floating-islands", "surface-islands");
        int seaLevel = integer(options, "sea-level");
        var terrain = section(options, "terrain");
        requireKeys(terrain, "terrain", "minimum-depth", "maximum-depth", "noise-scale", "terrain-roughness", "trenches");
        int minDepth = integer(terrain, "minimum-depth");
        int maxDepth = integer(terrain, "maximum-depth");
        if (minDepth < 4 || maxDepth < minDepth) {
            throw new IllegalArgumentException("depths must satisfy 4 <= minimum-depth <= maximum-depth");
        }
        var trenches = section(terrain, "trenches");
        requireKeys(trenches, "trenches", "enabled", "frequency", "strength");
        var terrainSettings = new Terrain(minDepth, maxDepth, number(terrain, "noise-scale", 16, 32768),
                number(terrain, "terrain-roughness", 0, 4), new Trenches(bool(trenches, "enabled"),
                number(trenches, "frequency", 0.01, 1), number(trenches, "strength", 0, 4)));

        var biomes = section(options, "biomes");
        requireKeys(biomes, "biomes", "scale", "weights");
        var weights = new EnumMap<OceanBiome, Double>(OceanBiome.class);
        var configuredWeights = section(biomes, "weights");
        for (String name : configuredWeights.keySet()) {
            OceanBiome biome;
            try {
                biome = OceanBiome.valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Unknown ocean biome '" + name + "'");
            }
            if (weights.put(biome, number(configuredWeights, name, 0, 1_000_000)) != null) {
                throw new IllegalArgumentException("Duplicate ocean biome weight for " + biome);
            }
        }
        if (weights.values().stream().noneMatch(weight -> weight > 0)) {
            throw new IllegalArgumentException("biomes.weights must contain at least one positive weight");
        }
        var biomeSettings = new Biomes(number(biomes, "scale", 32, 65536), weights);

        var underground = section(options, "generation");
        requireKeys(underground, "generation", "bedrock", "ores", "caves", "aquifers");
        var undergroundSettings = new Underground(bool(underground, "bedrock"), bool(underground, "ores"),
                bool(underground, "caves"), bool(underground, "aquifers"));
        if (undergroundSettings.aquifers() && !undergroundSettings.caves()) {
            throw new IllegalArgumentException("generation.aquifers requires generation.caves");
        }

        var decorations = section(options, "decorations");
        requireKeys(decorations, "decorations", "kelp", "seagrass", "coral-reefs", "sea-pickles");
        var decorationSettings = new Decorations(bool(decorations, "kelp"), bool(decorations, "seagrass"),
                bool(decorations, "coral-reefs"), bool(decorations, "sea-pickles"));

        var structures = section(options, "structures");
        requireKeys(structures, "structures", "ocean-monuments", "ocean-ruins", "shipwrecks");
        return new GenerationSettings(seaLevel, terrainSettings, biomeSettings, undergroundSettings, decorationSettings,
                new Structures(bool(structures, "ocean-monuments"), bool(structures, "ocean-ruins"),
                        bool(structures, "shipwrecks")), FeatureConfiguration.parse(options));
    }

    static Map<String, Object> serialize(GenerationSettings settings) {
        var terrain = settings.terrain();
        var trenches = terrain.trenches();
        var generation = settings.generation();
        var decorations = settings.decorations();
        var structures = settings.structures();
        var weights = new LinkedHashMap<String, Double>();
        settings.biomes().weights().forEach((biome, weight) -> weights.put(biome.name(), weight));
        var options = new LinkedHashMap<String, Object>();
        options.put("sea-level", settings.seaLevel());
        options.put("terrain", Map.of("minimum-depth", terrain.minimumDepth(), "maximum-depth", terrain.maximumDepth(),
                "noise-scale", terrain.noiseScale(), "terrain-roughness", terrain.roughness(), "trenches",
                Map.of("enabled", trenches.enabled(), "frequency", trenches.frequency(), "strength", trenches.strength())));
        options.put("biomes", Map.of("scale", settings.biomes().scale(), "weights", weights));
        options.put("generation", Map.of("bedrock", generation.bedrock(), "ores", generation.ores(),
                "caves", generation.caves(), "aquifers", generation.aquifers()));
        options.put("decorations", Map.of("kelp", decorations.kelp(), "seagrass", decorations.seagrass(),
                "coral-reefs", decorations.coralReefs(), "sea-pickles", decorations.seaPickles()));
        options.put("structures", Map.of("ocean-monuments", structures.oceanMonuments(),
                "ocean-ruins", structures.oceanRuins(), "shipwrecks", structures.shipwrecks()));
        options.putAll(settings.features().options());
        return options;
    }

    private static Map<String, Object> merge(Map<String, Object> base, Map<String, Object> override) {
        var result = new LinkedHashMap<>(base);
        override.forEach((key, value) -> {
            if (!Set.of("weights", "regions", "exclusion-zones").contains(key)
                    && value instanceof Map<?, ?> && result.get(key) instanceof Map<?, ?>) {
                result.put(key, merge(mapping(result.get(key), key), mapping(value, key)));
            } else {
                result.put(key, value);
            }
        });
        return result;
    }

    private static Map<String, Object> section(Map<String, Object> options, String key) {
        return options.containsKey(key) ? mapping(options.get(key), key) : Map.of();
    }

    static Map<String, Object> mapping(Object object, String name) {
        Map<?, ?> values;
        if (object instanceof ConfigurationSection section) {
            values = section.getValues(false);
        } else if (object instanceof Map<?, ?> map) {
            values = map;
        } else {
            throw new IllegalArgumentException(name + " must be a mapping");
        }
        var result = new LinkedHashMap<String, Object>();
        values.forEach((key, value) -> {
            if (!(key instanceof String text)) {
                throw new IllegalArgumentException(name + " has a non-text key");
            }
            result.put(text, value instanceof ConfigurationSection ? mapping(value, name + "." + text) : value);
        });
        return result;
    }

    private static void requireKeys(Map<String, Object> options, String name, String... keys) {
        var allowed = Set.of(keys);
        for (String key : options.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException("Unknown option " + name + "." + key);
            }
        }
    }

    private static boolean bool(Map<String, Object> options, String key) {
        if (options.get(key) instanceof Boolean value) {
            return value;
        }
        throw new IllegalArgumentException(key + " must be true or false");
    }

    private static int integer(Map<String, Object> options, String key) {
        if (options.get(key) instanceof Integer value) {
            return value;
        }
        throw new IllegalArgumentException(key + " must be an integer");
    }

    private static double number(Map<String, Object> options, String key, double min, double max) {
        if (options.get(key) instanceof Number number) {
            double value = number.doubleValue();
            if (Double.isFinite(value) && value >= min && value <= max) {
                return value;
            }
        }
        throw new IllegalArgumentException(key + " must be a finite number between " + min + " and " + max);
    }
}
