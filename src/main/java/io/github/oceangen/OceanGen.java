package io.github.oceangen;

import io.github.oceangen.config.ProfileConfiguration;
import io.github.oceangen.config.WorldProfiles;
import io.github.oceangen.generation.OceanChunkGenerator;
import io.github.oceangen.generation.OceanSpawn;
import io.github.oceangen.paper.OceanStructures;
import io.github.oceangen.paper.Paper26Worldgen;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldInitEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

public final class OceanGen extends JavaPlugin implements Listener {
    private WorldProfiles snapshots;
    private volatile ProfileConfiguration configuration;
    private Paper26Worldgen nativeWorldgen;
    private Exception nativeFailure;

    @Override
    public void onEnable() {
        snapshots = new WorldProfiles(getDataFolder().toPath().resolve("world-settings"));
        try {
            saveDefaultConfig();
            reloadProfiles();
        } catch (IOException | InvalidConfigurationException | RuntimeException failure) {
            getLogger().log(Level.SEVERE, "OceanGen config.yml was rejected. Existing saved worlds can still use "
                    + "their snapshots. Correct the configuration and run /oceangen reload.", failure);
        }
        try {
            if (!Bukkit.getMinecraftVersion().equals("26.3")) {
                throw new IllegalStateException("OceanGen requires Paper for Minecraft 26.3");
            }
            nativeWorldgen = new Paper26Worldgen();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            nativeFailure = failure;
            getLogger().log(Level.SEVERE, "OceanGen could not initialize Paper 26.3 generation. OceanGen worlds "
                    + "will fail generation until a compatible build is installed.", failure);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(new OceanStructures(), this);
        Bukkit.getPluginManager().registerEvents(new OceanSpawn(), this);
        var commands = new OceanCommand(this, snapshots);
        var command = Objects.requireNonNull(getCommand("oceangen"));
        command.setExecutor(commands);
        command.setTabCompleter(commands);
    }

    @Override
    public ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        // Paper catches exceptions and falls back to its default generator at this entry point.
        // Resolve and validate in the biome-provider callback, once the actual world identity is known.
        return new OceanChunkGenerator(snapshots, configuration, id);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorldInit(WorldInitEvent event) {
        var world = event.getWorld();
        if (!(world.getGenerator() instanceof OceanChunkGenerator generator)) {
            return;
        }
        try {
            generator.prepare(world);
            if (nativeFailure != null) {
                throw new IllegalStateException("Paper 26.3 world generation integration unavailable", nativeFailure);
            }
            nativeWorldgen.prepare(world, generator.snapshot().settings());
            generator.nativeReady(nativeWorldgen);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            generator.reject(world, failure);
            getLogger().log(Level.SEVERE, "OceanGen generation stopped for " + world.getName(), failure);
        }
    }

    ProfileConfiguration profiles() {
        return configuration;
    }

    void reloadProfiles() throws IOException, InvalidConfigurationException {
        var bundled = new YamlConfiguration();
        var configured = new YamlConfiguration();
        configured.options().pathSeparator('\0');
        try (var stream = Objects.requireNonNull(getResource("config.yml"));
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            bundled.load(reader);
        }
        configured.load(getDataFolder().toPath().resolve("config.yml").toFile());
        configuration = ProfileConfiguration.load(bundled, configured,
                key -> Registry.BIOME.get(NamespacedKey.fromString(key)) != null);
    }
}
