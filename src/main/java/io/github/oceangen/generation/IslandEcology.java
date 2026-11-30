package io.github.oceangen.generation;

import org.bukkit.Material;

/** Material and vegetation policy for the generated surface of an island. */
enum IslandEcology {
    MEADOW(Material.GRASS_BLOCK, Material.DIRT, Material.OAK_LOG, Material.OAK_LEAVES, 0.18),
    WOODS(Material.GRASS_BLOCK, Material.DIRT, Material.OAK_LOG, Material.OAK_LEAVES, 0.60),
    BIRCH(Material.GRASS_BLOCK, Material.DIRT, Material.BIRCH_LOG, Material.BIRCH_LEAVES, 0.64),
    CHERRY(Material.GRASS_BLOCK, Material.DIRT, Material.CHERRY_LOG, Material.CHERRY_LEAVES, 0.58),
    CONIFER(Material.GRASS_BLOCK, Material.DIRT, Material.SPRUCE_LOG, Material.SPRUCE_LEAVES, 0.56),
    JUNGLE(Material.GRASS_BLOCK, Material.DIRT, Material.JUNGLE_LOG, Material.JUNGLE_LEAVES, 0.73),
    ACACIA(Material.GRASS_BLOCK, Material.DIRT, Material.ACACIA_LOG, Material.ACACIA_LEAVES, 0.31),
    SWAMP(Material.GRASS_BLOCK, Material.DIRT, Material.OAK_LOG, Material.OAK_LEAVES, 0.43),
    SAND(Material.SAND, Material.SANDSTONE, null, null, 0),
    BADLANDS(Material.RED_SAND, Material.RED_SANDSTONE, null, null, 0),
    ROCK(Material.STONE, Material.STONE, null, null, 0);

    final Material surface;
    final Material subsoil;
    final Material trunk;
    final Material leaves;
    final double treeChance;

    IslandEcology(Material surface, Material subsoil, Material trunk, Material leaves, double treeChance) {
        this.surface = surface;
        this.subsoil = subsoil;
        this.trunk = trunk;
        this.leaves = leaves;
        this.treeChance = treeChance;
    }

    static IslandEcology forBiome(String key) {
        String path = key.substring(key.indexOf(':') + 1);
        if (path.contains("cherry")) {
            return CHERRY;
        }
        if (path.contains("jungle")) {
            return JUNGLE;
        }
        if (path.contains("birch")) {
            return BIRCH;
        }
        if (path.contains("taiga") || path.equals("grove")) {
            return CONIFER;
        }
        if (path.contains("forest")) {
            return WOODS;
        }
        if (path.contains("savanna")) {
            return ACACIA;
        }
        if (path.contains("swamp")) {
            return SWAMP;
        }
        if (path.contains("badlands")) {
            return BADLANDS;
        }
        if (path.contains("beach") && !path.contains("snowy") || path.contains("desert")) {
            return SAND;
        }
        if (path.contains("stony") || path.contains("peaks") || path.contains("snowy") || path.contains("ice_spikes")) {
            return ROCK;
        }
        return MEADOW;
    }

    static boolean tropical(String key) {
        String path = key.substring(key.indexOf(':') + 1);
        return path.contains("jungle") || path.equals("beach") || path.contains("savanna") || path.contains("mangrove");
    }
}
