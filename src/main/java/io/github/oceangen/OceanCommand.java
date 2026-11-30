package io.github.oceangen;

import io.github.oceangen.config.WorldProfiles;
import io.github.oceangen.config.WorldProfiles.Snapshot;
import io.github.oceangen.generation.OceanChunkGenerator;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;

final class OceanCommand implements TabExecutor {
    private static final List<String> SUBCOMMANDS = List.of("help", "profiles", "info", "reload");
    private final OceanGen plugin;
    private final WorldProfiles snapshots;

    OceanCommand(OceanGen plugin, WorldProfiles snapshots) {
        this.plugin = plugin;
        this.snapshots = snapshots;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String subcommand = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        if (!SUBCOMMANDS.contains(subcommand)) {
            sender.sendMessage("Unknown OceanGen command. Use /" + label + " help.");
            return true;
        }
        if (!canUse(sender, subcommand)) {
            sender.sendMessage("You do not have permission to use this OceanGen command.");
            return true;
        }
        if (args.length > (subcommand.equals("info") ? 2 : 1)) {
            sender.sendMessage("Usage: /" + label + " " + subcommand + (subcommand.equals("info") ? " [world]" : ""));
            return true;
        }
        switch (subcommand) {
            case "help" -> {
                for (String entry : SUBCOMMANDS) {
                    if (canUse(sender, entry)) {
                        sender.sendMessage("/" + label + " " + entry + (entry.equals("info") ? " [world]" : ""));
                    }
                }
            }
            case "profiles" -> {
                var profiles = plugin.profiles();
                sender.sendMessage(profiles == null ? "OceanGen configuration needs a successful reload."
                        : "OceanGen profiles: " + String.join(", ", profiles.profileNames()));
            }
            case "info" -> info(sender, args.length == 2 ? args[1] : null);
            case "reload" -> {
                try {
                    plugin.reloadProfiles();
                    sender.sendMessage("OceanGen reloaded settings for future worlds.");
                } catch (IOException | InvalidConfigurationException | IllegalArgumentException error) {
                    plugin.getLogger().log(Level.WARNING, "OceanGen reload rejected", error);
                    sender.sendMessage("OceanGen reload rejected: " + error.getMessage());
                }
            }
            default -> throw new AssertionError(subcommand);
        }
        return true;
    }

    private void info(CommandSender sender, String requested) {
        World world = requested == null ? sender instanceof Player player ? player.getWorld() : null
                : Bukkit.getWorld(requested);
        if (world != null) {
            if (world.getGenerator() instanceof OceanChunkGenerator generator) {
                describe(sender, generator.snapshot(), world.getName());
            } else {
                sender.sendMessage(world.getName() + " does not use OceanGen.");
            }
            return;
        }
        if (requested == null) {
            sender.sendMessage("Specify an OceanGen world name.");
            return;
        }
        try {
            Snapshot match = null;
            for (var id : snapshots.ids()) {
                try {
                    Snapshot candidate = snapshots.read(id);
                    if (candidate != null && candidate.name().equals(requested)) {
                        if (match != null) {
                            sender.sendMessage("Multiple snapshots have that name. Load the world to inspect its settings.");
                            return;
                        }
                        match = candidate;
                    }
                } catch (IOException error) {
                    plugin.getLogger().log(Level.WARNING, "Could not read OceanGen snapshot " + id, error);
                }
            }
            if (match != null) {
                describe(sender, match, match.name());
            } else {
                sender.sendMessage("No OceanGen world found for " + requested + ".");
            }
        } catch (IOException error) {
            sender.sendMessage("Could not read OceanGen snapshots: " + error.getMessage());
        }
    }

    private static void describe(CommandSender sender, Snapshot snapshot, String worldName) {
        var settings = snapshot.settings();
        sender.sendMessage(worldName + " uses OceanGen:" + snapshot.profile() + " with seed " + snapshot.seed() + ".");
        sender.sendMessage("Sea level " + settings.seaLevel() + ", base depths " + settings.terrain().minimumDepth()
                + "–" + settings.terrain().maximumDepth() + ".");
        String weights = settings.biomes().weights().entrySet().stream().filter(entry -> entry.getValue() > 0)
                .map(entry -> entry.getKey().name() + "=" + entry.getValue()).collect(Collectors.joining(", "));
        sender.sendMessage("Ocean biomes: " + weights);
        var modes = new java.util.ArrayList<String>();
        if (settings.features().hub() != null) {
            modes.add(settings.features().hasReef() ? "scenic reef" : "hub exclusions");
        }
        if (settings.features().floating() != null) {
            modes.add("floating islands");
        }
        if (settings.features().surface() != null) {
            modes.add("surface islands");
        }
        if (!settings.features().biomeRegions().isEmpty()) {
            modes.add(settings.features().biomeRegions().size() + " biome override regions");
        }
        if (!modes.isEmpty()) {
            sender.sendMessage("Additional generation includes " + String.join(", ", modes) + ".");
        }
        sender.sendMessage("Saved settings: plugins/OceanGen/world-settings/" + snapshot.id() + ".yml");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length <= 1) {
            return SUBCOMMANDS.stream().filter(entry -> entry.startsWith(prefix) && canUse(sender, entry)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("info") && canUse(sender, "info")) {
            return Bukkit.getWorlds().stream().filter(world -> world.getGenerator() instanceof OceanChunkGenerator)
                    .map(World::getName).filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();
        }
        return List.of();
    }

    private static boolean canUse(CommandSender sender, String subcommand) {
        return sender.hasPermission("oceangen.command." + subcommand);
    }
}
