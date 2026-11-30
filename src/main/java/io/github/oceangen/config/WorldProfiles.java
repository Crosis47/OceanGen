package io.github.oceangen.config;

import io.github.oceangen.config.ProfileConfiguration.ResolvedProfile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

public final class WorldProfiles {
    private static final int GENERATOR_VERSION = 1;
    private static final Pattern SNAPSHOT_FILE =
            Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.yml");
    private final Path directory;

    public WorldProfiles(Path directory) {
        this.directory = directory;
    }

    public synchronized Snapshot bind(UUID id, String name, long seed, int minHeight, int maxHeight,
                                      ProfileConfiguration config, String profileId) throws IOException {
        Snapshot existing = read(id);
        if (existing != null) {
            if (existing.seed() != seed) {
                throw new IOException("The saved OceanGen seed does not match world " + name);
            }
            existing.settings().validateHeight(minHeight, maxHeight);
            return existing;
        }
        if (config == null) {
            throw new IllegalArgumentException("OceanGen config.yml is invalid and no saved settings exist for " + name);
        }
        ResolvedProfile resolved = config.resolve(name, profileId);
        resolved.settings().validateHeight(minHeight, maxHeight);
        Snapshot snapshot = new Snapshot(id, name, seed, resolved.name(), resolved.settings());
        var yaml = new YamlConfiguration();
        yaml.options().pathSeparator('\0');
        yaml.set("generator-version", GENERATOR_VERSION);
        yaml.set("world", name);
        yaml.set("seed", seed);
        yaml.set("profile", resolved.name());
        yaml.createSection("settings", ProfileConfiguration.serialize(resolved.settings()));

        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, id.toString(), ".tmp");
        try {
            Files.writeString(temporary, yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(temporary, snapshotPath(id), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return snapshot;
    }

    public Snapshot read(UUID id) throws IOException {
        var yaml = new YamlConfiguration();
        yaml.options().pathSeparator('\0');
        try {
            yaml.load(snapshotPath(id).toFile());
        } catch (java.io.FileNotFoundException missing) {
            if (Files.notExists(snapshotPath(id))) {
                return null;
            }
            throw missing;
        } catch (InvalidConfigurationException invalid) {
            throw new IOException("Invalid OceanGen snapshot " + id, invalid);
        }
        if (yaml.getInt("generator-version") != GENERATOR_VERSION) {
            throw new IOException("Unsupported OceanGen snapshot generator version for " + id);
        }
        Object seed = yaml.get("seed");
        String name = yaml.getString("world");
        String profile = yaml.getString("profile");
        if (!(seed instanceof Long || seed instanceof Integer) || name == null || profile == null) {
            throw new IOException("Missing world, seed or profile in OceanGen snapshot " + id);
        }
        try {
            var settings = ProfileConfiguration.parseSettings(ProfileConfiguration.mapping(
                    yaml.getConfigurationSection("settings"), "snapshot settings"));
            return new Snapshot(id, name, ((Number) seed).longValue(), profile, settings);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid OceanGen snapshot " + id + ": " + invalid.getMessage(), invalid);
        }
    }

    public List<UUID> ids() throws IOException {
        if (Files.notExists(directory)) {
            return List.of();
        }
        try (var files = Files.list(directory)) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> SNAPSHOT_FILE.matcher(name).matches())
                    .map(name -> UUID.fromString(name.substring(0, 36)))
                    .toList();
        }
    }

    private Path snapshotPath(UUID id) {
        return directory.resolve(id + ".yml");
    }

    public record Snapshot(UUID id, String name, long seed, String profile, GenerationSettings settings) {}
}
