package io.github.oceangen.config;

import io.github.oceangen.config.FeatureSettings.*;
import io.github.oceangen.config.GenerationSettings.OceanBiome;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.NamespacedKey;

final class FeatureConfiguration {
    private static final List<String> EXTENSIONS = List.of("hub", "biome-overrides", "floating-islands", "surface-islands");
    private static final int WORLD_LIMIT = 29_999_984;

    private FeatureConfiguration() {}

    static FeatureSettings parse(Map<String, Object> options) {
        var sections = new LinkedHashMap<String, Object>();
        for (String key : EXTENSIONS) {
            if (options.containsKey(key)) {
                sections.put(key, freeze(ProfileConfiguration.mapping(options.get(key), key)));
            }
        }
        return new FeatureSettings(
                sections.containsKey("hub") ? hub(new Section(sections, "hub")) : null,
                sections.containsKey("biome-overrides") ? regions(new Section(sections, "biome-overrides")) : List.of(),
                sections.containsKey("floating-islands") ? floating(new Section(sections, "floating-islands")) : null,
                sections.containsKey("surface-islands") ? surface(new Section(sections, "surface-islands")) : null,
                Collections.unmodifiableMap(sections));
    }

    private static Hub hub(Section hub) {
        hub.keys("enabled", "center", "reef", "exclusions");
        var center = hub.child("center", "x", "z");
        int x = center.coordinate("x");
        int z = center.coordinate("z");
        var reef = hub.child("reef", "enabled", "radius", "min-depth", "max-depth", "transition-distance",
                "biome", "transition-biome", "terrain", "decorations");
        var terrain = reef.child("terrain", "noise-scale", "noise-amplitude", "boundary-irregularity");
        var decor = reef.child("decorations", "coral", "coral-fans", "sea-pickles", "seagrass", "kelp");
        var marine = new MarineDecorations(density(decor, "coral"), density(decor, "coral-fans"),
                density(decor, "sea-pickles"), density(decor, "seagrass"), density(decor, "kelp"));
        int minDepth = reef.integer("min-depth", 4, 64);
        var reefSettings = new Reef(reef.integer("radius", 8, 4096), minDepth, reef.integer("max-depth", minDepth, 64),
                reef.integer("transition-distance", 4, 4096), reef.oceanBiome("biome"),
                reef.oceanBiome("transition-biome"), terrain.number("noise-scale", 4, 1024),
                terrain.number("noise-amplitude", 0, 32), terrain.number("boundary-irregularity", 0, 0.6), marine);
        var exclusions = hub.child("exclusions", "structures-radius", "floating-islands-radius", "surface-islands-radius");
        var settings = new Hub(x, z, reef.bool("enabled") ? reefSettings : null,
                exclusions.integer("structures-radius", 0, 8192), exclusions.integer("floating-islands-radius", 0, 8192),
                exclusions.integer("surface-islands-radius", 0, 8192));
        return hub.bool("enabled") ? settings : null;
    }

    private static double density(Section decorations, String name) {
        var option = decorations.child(name, "enabled", "density");
        double density = option.number("density", 0, 4);
        return option.bool("enabled") ? density : 0;
    }

    private static List<BiomeRegion> regions(Section section) {
        section.keys("enabled", "regions");
        var definitions = section.child("regions");
        if (definitions.values.size() > 128) {
            throw definitions.invalid("accepts at most 128 regions");
        }
        var regions = new ArrayList<BiomeRegion>();
        definitions.values.keySet().forEach(id -> {
            var entry = definitions.child(id, "enabled", "biome", "shape", "center-x", "center-z",
                    "radius-x", "radius-z", "min-y", "max-y", "priority");
            var shape = entry.enumeration("shape", Shape.class);
            int radiusX = entry.integer("radius-x", 1, 65536);
            int radiusZ = entry.integer("radius-z", 1, 65536);
            if (shape == Shape.CIRCLE && radiusX != radiusZ) {
                throw entry.invalid("CIRCLE requires equal radius-x and radius-z");
            }
            int min = entry.integer("min-y", -2032, 2031);
            var region = new BiomeRegion(id, entry.biome("biome"), shape, entry.coordinate("center-x"),
                    entry.coordinate("center-z"), radiusX, radiusZ, min, entry.integer("max-y", min, 2031),
                    entry.integer("priority", -100000, 100000));
            if (entry.bool("enabled")) {
                regions.add(region);
            }
        });
        regions.sort(Comparator.comparingInt(BiomeRegion::priority).reversed().thenComparing(BiomeRegion::id));
        return section.bool("enabled") ? List.copyOf(regions) : List.of();
    }

    private static Floating floating(Section section) {
        section.keys("enabled", "distribution", "dimensions", "shape", "satellite-islands", "waterfalls",
                "decorations", "biomes");
        var dist = section.child("distribution");
        Distribution distribution = distribution(dist, true);
        var size = section.child("dimensions", "min-radius", "max-radius", "min-thickness", "max-thickness",
                "min-surface-y", "max-surface-y", "minimum-ocean-clearance");
        int radius = size.integer("min-radius", 4, 192);
        int thickness = size.integer("min-thickness", 3, 112);
        int minY = size.integer("min-surface-y", -2032, 2031);
        var shape = section.child("shape", "noise-scale", "horizontal-irregularity", "vertical-irregularity",
                "surface-height-variation", "underside-taper");
        var satellite = section.child("satellite-islands", "enabled", "generation-chance", "min-count", "max-count",
                "min-radius", "max-radius", "min-distance", "max-distance");
        int count = satellite.integer("min-count", 0, 8);
        int satelliteRadius = satellite.integer("min-radius", 2, 32);
        int satelliteGap = satellite.integer("min-distance", 0, 128);
        var satellites = new Satellites(satellite.probability("generation-chance"), count,
                satellite.integer("max-count", count, 8), satelliteRadius,
                satellite.integer("max-radius", satelliteRadius, 32), satelliteGap,
                satellite.integer("max-distance", satelliteGap, 128));
        var waterfall = section.child("waterfalls", "enabled", "generation-chance", "max-per-island");
        double waterfallChance = waterfall.probability("generation-chance");
        int maxWaterfalls = waterfall.values.containsKey("max-per-island")
                ? waterfall.integer("max-per-island", 1, 4) : 1;
        var settings = new Floating(distribution, dist.bool("allow-above-surface-islands"), radius,
                size.integer("max-radius", radius, 192), thickness, size.integer("max-thickness", thickness, 112),
                minY, size.integer("max-surface-y", minY, 2031), size.integer("minimum-ocean-clearance", 1, 192),
                shape.number("noise-scale", 4, 512), shape.number("horizontal-irregularity", 0, 0.65),
                shape.number("vertical-irregularity", 0, 0.75), shape.integer("surface-height-variation", 0, 32),
                shape.number("underside-taper", 0, 1), satellite.bool("enabled") ? satellites : null,
                waterfall.bool("enabled") ? waterfallChance : 0, maxWaterfalls, landDecorations(section), weights(section));
        return section.bool("enabled") ? settings : null;
    }

    private static Surface surface(Section section) {
        section.keys("enabled", "distribution", "dimensions", "terrain", "beaches", "cliffs", "reefs", "decorations", "biomes");
        Distribution dist = distribution(section.child("distribution"), false);
        var size = section.child("dimensions", "min-radius", "max-radius", "min-height-above-sea-level", "max-height-above-sea-level");
        int radius = size.integer("min-radius", 4, 256);
        int height = size.integer("min-height-above-sea-level", 1, 192);
        var terrain = section.child("terrain", "noise-scale", "shape-irregularity", "height-variation", "underwater-slope-distance");
        var beach = section.child("beaches", "enabled", "min-width", "max-width");
        int beachWidth = beach.integer("min-width", 1, 64);
        var cliffs = section.child("cliffs", "enabled", "generation-chance");
        double cliffChance = cliffs.probability("generation-chance");
        var reefs = section.child("reefs", "enabled", "radius-extension", "min-depth", "max-depth", "warm-biomes-only");
        int depth = reefs.integer("min-depth", 4, 64);
        var reefSettings = new IslandReefs(reefs.bool("enabled"), reefs.integer("radius-extension", 4, 128),
                depth, reefs.integer("max-depth", depth, 64), reefs.bool("warm-biomes-only"));
        var settings = new Surface(dist, radius, size.integer("max-radius", radius, 256), height,
                size.integer("max-height-above-sea-level", height, 192), terrain.number("noise-scale", 4, 512),
                terrain.number("shape-irregularity", 0, 0.65), terrain.integer("height-variation", 0, 64),
                terrain.integer("underwater-slope-distance", 4, 192), beach.bool("enabled"), beachWidth,
                beach.integer("max-width", beachWidth, 64), cliffs.bool("enabled") ? cliffChance : 0,
                reefSettings, landDecorations(section), weights(section));
        return section.bool("enabled") ? settings : null;
    }

    private static Distribution distribution(Section dist, boolean floating) {
        if (floating) {
            dist.keys("region-size", "generation-chance", "minimum-separation", "minimum-distance-from-origin",
                    "exclusion-zones", "allow-above-surface-islands");
        } else {
            dist.keys("region-size", "generation-chance", "minimum-separation", "minimum-distance-from-origin", "exclusion-zones");
        }
        int size = dist.integer("region-size", 128, 8192);
        var definitions = dist.child("exclusion-zones");
        if (definitions.values.size() > 128) {
            throw definitions.invalid("accepts at most 128 zones");
        }
        var zones = new ArrayList<Zone>();
        definitions.values.keySet().forEach(name -> {
            var zone = definitions.child(name, "center-x", "center-z", "radius");
            zones.add(new Zone(zone.coordinate("center-x"), zone.coordinate("center-z"), zone.integer("radius", 1, 8192)));
        });
        return new Distribution(size, dist.probability("generation-chance"), dist.integer("minimum-separation", 0, size * 2),
                dist.integer("minimum-distance-from-origin", 0, WORLD_LIMIT), List.copyOf(zones));
    }

    private static LandDecorations landDecorations(Section section) {
        var decor = section.child("decorations", "trees", "flowers", "grass", "biome-features");
        return new LandDecorations(decor.bool("trees"), decor.bool("flowers"), decor.bool("grass"), decor.bool("biome-features"));
    }

    private static Map<String, Double> weights(Section section) {
        var weights = section.child("biomes", "weights").child("weights");
        var result = new java.util.TreeMap<String, Double>();
        for (String key : weights.values.keySet()) {
            double value = weights.number(key, 0, 1_000_000);
            String biome = weights.biomeKey(key, key);
            if (result.putIfAbsent(biome, value) != null) {
                throw weights.invalid("contains duplicate biome " + biome);
            }
        }
        result.values().removeIf(weight -> weight == 0);
        if (result.isEmpty()) {
            throw weights.invalid("requires a positive biome weight");
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Object> freeze(Map<String, Object> map) {
        var copy = new LinkedHashMap<String, Object>();
        map.forEach((key, value) -> copy.put(key, value instanceof Map<?, ?>
                ? freeze(ProfileConfiguration.mapping(value, key)) : value));
        return Collections.unmodifiableMap(copy);
    }

    private record Section(String path, Map<String, Object> values) {
        Section(Map<String, Object> parent, String name) {
            this(name, ProfileConfiguration.mapping(parent.get(name), name));
        }

        Section child(String key, String... children) {
            String name = path + "." + key;
            var section = new Section(name, ProfileConfiguration.mapping(values.get(key), name));
            if (children.length != 0) {
                section.keys(children);
            }
            return section;
        }

        void keys(String... keys) {
            var allowed = Set.of(keys);
            for (String key : values.keySet()) {
                if (!allowed.contains(key)) {
                    throw invalid("contains unknown option '" + key + "'");
                }
            }
        }

        IllegalArgumentException invalid(String why) {
            return new IllegalArgumentException(path + " " + why);
        }

        boolean bool(String key) {
            if (values.get(key) instanceof Boolean result) {
                return result;
            }
            throw invalid(key + " must be true or false");
        }

        int integer(String key, int min, int max) {
            if (values.get(key) instanceof Integer result && result >= min && result <= max) {
                return result;
            }
            throw invalid(key + " must be an integer from " + min + " through " + max);
        }

        int coordinate(String key) {
            return integer(key, -WORLD_LIMIT, WORLD_LIMIT);
        }

        double number(String key, double min, double max) {
            if (values.get(key) instanceof Number number) {
                double result = number.doubleValue();
                if (result >= min && result <= max) {
                    return result;
                }
            }
            throw invalid(key + " must be a number from " + min + " through " + max);
        }

        double probability(String key) {
            return number(key, 0, 1);
        }

        String string(String key) {
            if (values.get(key) instanceof String value && !value.isBlank()) {
                return value;
            }
            throw invalid(key + " must be a nonempty string");
        }

        <T extends Enum<T>> T enumeration(String key, Class<T> type) {
            try {
                return Enum.valueOf(type, string(key).toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException error) {
                throw invalid(key + " must be one of " + java.util.Arrays.toString(type.getEnumConstants()));
            }
        }

        OceanBiome oceanBiome(String key) {
            String biome = biome(key);
            try {
                return OceanBiome.valueOf(biome.replace("minecraft:", "").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                throw invalid(key + " must be a vanilla ocean biome");
            }
        }

        String biome(String key) {
            return biomeKey(key, string(key));
        }

        String biomeKey(String key, String name) {
            var biome = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
            if (biome == null) {
                throw invalid(key + " has an invalid biome key '" + name + "'");
            }
            return biome.toString();
        }
    }
}
