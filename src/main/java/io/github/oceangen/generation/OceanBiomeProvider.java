package io.github.oceangen.generation;

import io.github.oceangen.config.GenerationSettings.OceanBiome;
import io.github.oceangen.config.FeatureSettings;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.WorldInfo;

final class OceanBiomeProvider extends BiomeProvider {
    private final OceanBiomes sampler;
    private final OceanFeatures features;
    private final EnumMap<OceanBiome, Biome> biomes = new EnumMap<>(OceanBiome.class);
    private final Map<Biome, OceanBiome> types;
    private final Map<String, Biome> configured;
    private final List<Biome> enabled;

    OceanBiomeProvider(OceanBiomes sampler, OceanFeatures features, FeatureSettings settings) {
        this.sampler = sampler;
        this.features = features;
        var possible = new java.util.LinkedHashSet<Biome>();
        var extra = new java.util.HashMap<String, Biome>();
        var reverse = new java.util.HashMap<Biome, OceanBiome>();
        sampler.enabled().forEach(type -> {
            Biome biome = Registry.BIOME.getOrThrow(NamespacedKey.minecraft(type.name().toLowerCase(Locale.ROOT)));
            biomes.put(type, biome);
            possible.add(biome);
            reverse.put(biome, type);
        });
        var keys = settings.biomeKeys();
        if (settings.hasReef()) {
            keys.add(OceanFeatures.oceanKey(settings.hub().reef().biome()));
            keys.add(OceanFeatures.oceanKey(settings.hub().reef().transitionBiome()));
        }
        if (settings.surface() != null && settings.surface().reefs().enabled()) {
            keys.add(OceanFeatures.oceanKey(OceanBiome.WARM_OCEAN));
            keys.add(OceanFeatures.oceanKey(OceanBiome.LUKEWARM_OCEAN));
        }
        for (String key : keys) {
            Biome biome = Registry.BIOME.get(NamespacedKey.fromString(key));
            if (biome == null) {
                throw new IllegalArgumentException("Unknown OceanGen biome '" + key + "'");
            }
            possible.add(biome);
            extra.put(key, biome);
            for (OceanBiome ocean : OceanBiome.values()) {
                if (key.equals(OceanFeatures.oceanKey(ocean))) {
                    reverse.put(biome, ocean);
                    break;
                }
            }
        }
        enabled = List.copyOf(possible);
        configured = Map.copyOf(extra);
        types = Map.copyOf(reverse);
    }

    OceanBiome typeOf(Biome biome) {
        return types.getOrDefault(biome, OceanBiome.OCEAN);
    }

    @Override
    public Biome getBiome(WorldInfo worldInfo, int x, int y, int z) {
        if (!configured.isEmpty()) {
            String key = features.biome(features.plan(x >> 4, z >> 4), x, y, z);
            if (key != null) {
                return configured.get(key);
            }
        }
        return biomes.get(sampler.at(x, z));
    }

    @Override
    public List<Biome> getBiomes(WorldInfo worldInfo) {
        return enabled;
    }
}
