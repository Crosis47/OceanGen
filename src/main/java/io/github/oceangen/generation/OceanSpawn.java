package io.github.oceangen.generation;

import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class OceanSpawn implements Listener {
    @EventHandler(priority = EventPriority.LOWEST)
    public void onFirstJoin(AsyncPlayerSpawnLocationEvent event) {
        if (!event.isNewPlayer()) {
            return;
        }
        var selected = event.getSpawnLocation();
        var world = selected.getWorld();
        if (world == null || !(world.getGenerator() instanceof OceanChunkGenerator generator)) {
            return;
        }
        var savedSpawn = world.getSpawnLocation();
        int seaLevel = generator.snapshot().settings().seaLevel();
        // When Paper finds no solid, dry landing spot it can choose the ocean floor.
        // Correct that fallback only at OceanGen's original spawn. An admin's spawn
        // and a dry spawn found by Paper both keep their regular behavior.
        if (savedSpawn.getBlockX() == 0 && savedSpawn.getBlockY() == seaLevel && savedSpawn.getBlockZ() == 0
                && selected.getY() < seaLevel && selected.getBlockX() == 0 && selected.getBlockZ() == 0) {
            savedSpawn.setX(0.5);
            savedSpawn.setZ(0.5);
            event.setSpawnLocation(savedSpawn);
        }
    }
}
