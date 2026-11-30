package io.github.oceangen.paper;

import io.github.oceangen.config.GenerationSettings;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator.ChunkData;

/**
 * Paper 26.3 has no public hook for a per-world sea level or for filtering the native feature pass.
 * Install per-world objects before the first generation task. Registry entries are never mutated.
 */
public final class Paper26Worldgen {
    private static final Set<String> SEDIMENT = Set.of("disk_sand", "disk_clay", "disk_gravel");
    private final Method getHandle;
    private final Method getChunkSource;
    private final Method getGenerator;
    private final Field delegate;
    private final Field generationSettings;
    private final Field featuresPerStep;
    private final Class<?> noiseGenerator;
    private final Class<?> biomeSource;
    private final Class<?> holder;
    private final Method holderValue;
    private final Method holderDirect;
    private final Method holderKey;
    private final Method keyIdentifier;
    private final Method noiseSettings;
    private final Class<?> plainBuilder;
    private final Method getFeatures;
    private final Method getCarvers;
    private final Method streamHolders;
    private final Method addFeature;
    private final Method addCarver;
    private final Method buildSettings;
    private final Method sortFeatures;
    private final Method getChunk;
    private final Method getHighestFilledSection;
    private final Method getSectionY;
    private final Method getHeight;
    private final Object surfaceHeightmap;

    public Paper26Worldgen() throws ReflectiveOperationException {
        Class<?> generator = type("net.minecraft.world.level.chunk.ChunkGenerator");
        Class<?> settings = type("net.minecraft.world.level.biome.BiomeGenerationSettings");
        Class<?> holderSet = type("net.minecraft.core.HolderSet");
        Class<?> craftGenerator = type("org.bukkit.craftbukkit.generator.CustomChunkGenerator");
        Class<?> serverLevel = type("net.minecraft.server.level.ServerLevel");
        getHandle = type("org.bukkit.craftbukkit.CraftWorld").getMethod("getHandle");
        getChunkSource = serverLevel.getMethod("getChunkSource");
        getGenerator = type("net.minecraft.server.level.ServerChunkCache").getMethod("getGenerator");
        delegate = field(craftGenerator, "delegate");
        generationSettings = field(generator, "generationSettingsGetter");
        featuresPerStep = field(generator, "featuresPerStep");
        noiseGenerator = type("net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator");
        biomeSource = type("net.minecraft.world.level.biome.BiomeSource");
        holder = type("net.minecraft.core.Holder");
        holderValue = holder.getMethod("value");
        holderDirect = holder.getMethod("direct", Object.class);
        holderKey = holder.getMethod("unwrapKey");
        keyIdentifier = type("net.minecraft.resources.ResourceKey").getMethod("identifier");
        noiseSettings = noiseGenerator.getMethod("generatorSettings");
        plainBuilder = type(settings.getName() + "$PlainBuilder");
        getFeatures = settings.getMethod("features");
        getCarvers = settings.getMethod("getCarvers");
        streamHolders = holderSet.getMethod("stream");
        addFeature = plainBuilder.getMethod("addFeature", int.class, holder);
        addCarver = plainBuilder.getMethod("addCarver", holder);
        buildSettings = plainBuilder.getMethod("build");
        sortFeatures = type("net.minecraft.world.level.biome.FeatureSorter")
                .getMethod("buildFeaturesPerStep", List.class, Function.class, boolean.class);
        Class<?> chunk = type("net.minecraft.world.level.chunk.ChunkAccess");
        Class<?> heightmap = type("net.minecraft.world.level.levelgen.Heightmap$Types");
        getChunk = type("org.bukkit.craftbukkit.generator.CraftChunkData").getMethod("getHandle");
        getHighestFilledSection = chunk.getMethod("getHighestFilledSectionIndex");
        getSectionY = chunk.getMethod("getSectionYFromSectionIndex", int.class);
        getHeight = chunk.getMethod("getHeight", heightmap, int.class, int.class);
        surfaceHeightmap = heightmap.getField("WORLD_SURFACE_WG").get(null);
    }

    public void prepare(World world, GenerationSettings options) throws ReflectiveOperationException {
        Object level = getHandle.invoke(world);
        Object wrapper = getGenerator.invoke(getChunkSource.invoke(level));
        Object original = delegate.get(wrapper);
        if (!noiseGenerator.isInstance(original)) {
            throw new IllegalArgumentException("OceanGen requires the normal noise-based world type");
        }
        Object source = noiseGenerator.getMethod("getBiomeSource").invoke(original);
        Object nativeSettings = holderValue.invoke(noiseSettings.invoke(original));
        Object configuredSettings = configureNoise(nativeSettings, options);
        Object nativeDelegate = noiseGenerator.getConstructor(biomeSource, holder)
                .newInstance(source, holderDirect.invoke(null, configuredSettings));

        @SuppressWarnings("unchecked")
        var originalSettings = (Function<Object, Object>) generationSettings.get(wrapper);
        var possibleBiomes = List.copyOf((Set<?>) biomeSource.getMethod("possibleBiomes").invoke(source));
        var filtered = new HashMap<Object, Object>();
        for (Object biome : possibleBiomes) {
            filtered.put(biome, filter(originalSettings.apply(biome), options));
        }
        Map<Object, Object> biomeSettings = Map.copyOf(filtered);
        Function<Object, Object> settingsByBiome = biomeSettings::get;
        Function<Object, Object> featuresByBiome = biome -> {
            try {
                return getFeatures.invoke(settingsByBiome.apply(biome));
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot read Paper biome features", failure);
            }
        };
        Object orderedFeatures = sortFeatures.invoke(null, possibleBiomes, featuresByBiome, true);

        delegate.set(wrapper, nativeDelegate);
        generationSettings.set(wrapper, settingsByBiome);
        featuresPerStep.set(wrapper, (Supplier<Object>) () -> orderedFeatures);
        // The delegate owns carvers, aquifers and vanilla mob spawning. Keep its native biome settings.
        if (world.getSeaLevel() != options.seaLevel()) {
            throw new IllegalStateException("Paper did not accept OceanGen's sea level");
        }
    }

    public void clearCarverOverflow(ChunkData data, int seaLevel) {
        try {
            Object chunk = getChunk.invoke(data);
            int sectionIndex = (int) getHighestFilledSection.invoke(chunk);
            if (sectionIndex < 0 || (((int) getSectionY.invoke(chunk, sectionIndex) + 1) << 4) <= seaLevel) {
                return;
            }
            // Paper tracks this heightmap during carving. Only touch columns where a native
            // aquifer entered the otherwise empty space above the configured sea level.
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int top = (int) getHeight.invoke(chunk, surfaceHeightmap, x, z);
                    if (top >= seaLevel) {
                        data.setRegion(x, seaLevel, z, x + 1, top + 1, z + 1, Material.AIR);
                    }
                }
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot verify native aquifer height", failure);
        }
    }

    private Object configureNoise(Object original, GenerationSettings options)
            throws ReflectiveOperationException {
        Class<?> type = original.getClass();
        var components = type.getRecordComponents();
        Object[] values = new Object[components.length];
        Class<?>[] types = new Class<?>[components.length];
        for (int i = 0; i < components.length; i++) {
            var component = components[i];
            types[i] = component.getType();
            values[i] = switch (component.getName()) {
                case "seaLevel" -> options.seaLevel();
                case "aquifers" -> options.generation().aquifers() ? component.getAccessor().invoke(original) : Optional.empty();
                default -> component.getAccessor().invoke(original);
            };
        }
        return type.getConstructor(types).newInstance(values);
    }

    private Object filter(Object settings, GenerationSettings options) throws ReflectiveOperationException {
        Object builder = plainBuilder.getConstructor().newInstance();
        for (Object carver : (Iterable<?>) getCarvers.invoke(settings)) {
            addCarver.invoke(builder, carver);
        }
        List<?> steps = (List<?>) getFeatures.invoke(settings);
        for (int step = 0; step < steps.size(); step++) {
            try (Stream<?> features = (Stream<?>) streamHolders.invoke(steps.get(step))) {
                for (Object feature : features.toList()) {
                    Optional<?> key = (Optional<?>) holderKey.invoke(feature);
                    if (key.isPresent() && permits(keyIdentifier.invoke(key.get()).toString(), options)) {
                        addFeature.invoke(builder, step, feature);
                    }
                }
            }
        }
        return buildSettings.invoke(builder);
    }

    private static boolean permits(String key, GenerationSettings options) {
        if (!key.startsWith("minecraft:")) {
            return false;
        }
        String path = key.substring("minecraft:".length());
        var decorations = options.decorations();
        return SEDIMENT.contains(path)
                || (options.generation().ores() && path.startsWith("ore_"))
                || (!options.features().hasReef() && (
                    (decorations.kelp() && path.startsWith("kelp_"))
                    || (decorations.seagrass() && path.startsWith("seagrass_"))
                    || (decorations.seaPickles() && path.equals("sea_pickle"))
                    || (decorations.coralReefs() && decorations.seaPickles() && path.equals("warm_ocean_vegetation"))));
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, false, Paper26Worldgen.class.getClassLoader());
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
