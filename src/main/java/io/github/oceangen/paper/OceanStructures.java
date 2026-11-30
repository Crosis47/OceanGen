package io.github.oceangen.paper;

import io.github.oceangen.config.GenerationSettings.Structures;
import io.github.oceangen.generation.OceanChunkGenerator;
import io.papermc.paper.event.world.StructuresLocateEvent;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.AsyncStructureGenerateEvent;
import org.bukkit.event.world.AsyncStructureSpawnEvent;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.BoundingBox;

public final class OceanStructures implements Listener {
    private static final NamespacedKey SURFACE_GUARD = new NamespacedKey("oceangen", "structure_surface");

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onStart(AsyncStructureSpawnEvent event) {
        if (!(event.getWorld().getGenerator() instanceof OceanChunkGenerator generator)) {
            return;
        }
        var settings = generator.snapshot().settings();
        Structure structure = event.getStructure();
        if (!allowed(structure, settings.structures())) {
            event.setCancelled(true);
            return;
        }

        var box = event.getBoundingBox();
        if (structure.equals(Structure.MONUMENT)) {
            // The monument building has a fixed Y, including the ring just outside its box.
            event.setCancelled(excluded(generator, box, 5)
                    || box.getMinY() < event.getWorld().getMinHeight()
                    || box.getMaxY() >= settings.seaLevel() - 1
                    || exceedsFloorLimit(generator, box, 5, (int) box.getMinY() + 6));
            return;
        }

        int height = (int) (box.getMaxY() - box.getMinY()) + 1;
        // Shipwrecks sample an unrotated template footprint when choosing a placement height.
        // Include that footprint for every rotation without touching any neighboring chunks.
        int pad = structure.equals(Structure.SHIPWRECK)
                ? (int) Math.max(box.getWidthX(), box.getWidthZ()) + 1 : 0;
        event.setCancelled(excluded(generator, box, pad)
                || exceedsFloorLimit(generator, box, pad, settings.seaLevel() - 2 - height));
    }

    private static boolean excluded(OceanChunkGenerator generator, BoundingBox box, int pad) {
        return generator.excludesStructure((int) box.getMinX() - pad, (int) box.getMinZ() - pad,
                (int) box.getMaxX() + pad, (int) box.getMaxZ() + pad);
    }

    private static boolean exceedsFloorLimit(OceanChunkGenerator generator, BoundingBox box, int pad, int floorLimit) {
        for (int x = (int) box.getMinX() - pad; x <= (int) box.getMaxX() + pad; x++) {
            for (int z = (int) box.getMinZ() - pad; z <= (int) box.getMaxZ() + pad; z++) {
                if (generator.oceanFloor(x, z) > floorLimit) {
                    return true;
                }
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlacement(AsyncStructureGenerateEvent event) {
        if (event.getCause() != AsyncStructureGenerateEvent.Cause.WORLD_GENERATION
                || !(event.getWorld().getGenerator() instanceof OceanChunkGenerator generator)) {
            return;
        }
        // A native template may settle on top of another structure. Protect the waterline even
        // in that case. Players and administrative /place operations retain their usual behavior.
        int waterline = generator.snapshot().settings().seaLevel() - 1;
        event.setBlockTransformer(SURFACE_GUARD, (region, x, y, z, state, originals) ->
                y >= waterline ? originals.getWorld() : state);
        event.setEntityTransformer(SURFACE_GUARD, (region, x, y, z, entity, allowed) -> allowed && y < waterline);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLocate(StructuresLocateEvent event) {
        if (event.getWorld().getGenerator() instanceof OceanChunkGenerator generator) {
            var structures = generator.snapshot().settings().structures();
            var allowed = event.getStructures().stream().filter(structure -> allowed(structure, structures)).toList();
            if (allowed.isEmpty()) {
                event.setCancelled(true);
            } else {
                event.setStructures(allowed);
            }
        }
    }

    private static boolean allowed(Structure structure, Structures options) {
        return (options.oceanMonuments() && structure.equals(Structure.MONUMENT))
                || (options.oceanRuins() && (structure.equals(Structure.OCEAN_RUIN_COLD)
                || structure.equals(Structure.OCEAN_RUIN_WARM)))
                || (options.shipwrecks() && structure.equals(Structure.SHIPWRECK));
    }
}
