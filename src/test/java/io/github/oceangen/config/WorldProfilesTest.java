package io.github.oceangen.config;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldProfilesTest {
    @TempDir Path directory;

    @Test
    void readsTheSavedProfileAfterRestartAndKeepsOtherWorldsIndependent() throws Exception {
        var initialConfig = ProfileConfigurationTest.configuration("");
        var laterConfig = ProfileConfigurationTest.configuration("defaults: {sea-level: 84}");
        UUID originalId = UUID.randomUUID();
        var saved = new WorldProfiles(directory).bind(originalId, "ocean", -8, -64, 320, initialConfig, "warm");

        var restarted = new WorldProfiles(directory);
        assertEquals(saved, restarted.bind(originalId, "renamed", -8, -64, 320, laterConfig, "deep"));
        assertEquals(saved, restarted.bind(originalId, "ocean", -8, -64, 320, null, "missing"));
        assertEquals(63, saved.settings().seaLevel());
        var newWorld = restarted.bind(UUID.randomUUID(), "ocean", -8, -64, 320, laterConfig, "deep");
        assertEquals(84, newWorld.settings().seaLevel());
        assertEquals("deep", newWorld.profile());
        assertEquals(2, restarted.ids().size());
    }

    @Test
    void neverOverridesInvalidSnapshotsOrSavesInvalidWorlds() throws Exception {
        var configuration = ProfileConfigurationTest.configuration("");
        var store = new WorldProfiles(directory);
        UUID world = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> store.bind(world, "ocean", 0, -64, 320, null, null));
        assertThrows(IllegalArgumentException.class, () -> store.bind(world, "ocean", 0, -64, 320, configuration, "typo"));
        assertThrows(IllegalArgumentException.class, () -> store.bind(world, "ocean", 0, -16, 320, configuration, null));
        assertTrue(store.ids().isEmpty());
        store.bind(world, "ocean", 0, -64, 320, configuration, null);
        assertThrows(IOException.class, () -> store.bind(world, "ocean", 1, -64, 320, configuration, null));
        Path file = directory.resolve(world + ".yml");
        Files.writeString(file, "generator-version: 2");
        assertThrows(IOException.class, () -> store.bind(world, "ocean", 0, -64, 320, configuration, null));
        assertEquals("generator-version: 2", Files.readString(file));
    }
}
