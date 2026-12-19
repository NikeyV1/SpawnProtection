package de.nikey.spawnProtection.Managers;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class NewPlayerAssistManager {

    public static final String EXEMPT_PERMISSION = "spawnprotection.assist.exempt";

    private final Plugin plugin;
    private final Set<UUID> assisted = new HashSet<>();

    public NewPlayerAssistManager(Plugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkPlayers, 20L * 30, 20L * 30);
    }

    private FileConfiguration config() {
        return plugin.getConfig();
    }

    public boolean isEnabled() {
        return config().getBoolean("new-player-assist.enabled", false);
    }

    public int getMaxPlaytimeSeconds() {
        return config().getInt("new-player-assist.max-playtime-minutes", 120) * 60;
    }

    public int getPlaytimeSeconds(Player player) {
        return player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20;
    }

    public int getRemainingSeconds(Player player) {
        return Math.max(0, getMaxPlaytimeSeconds() - getPlaytimeSeconds(player));
    }

    public boolean isNewPlayer(Player player) {
        if (!isEnabled()) return false;
        if (player.hasPermission(EXEMPT_PERMISSION)) return false;
        if (!isWorldAllowed(player.getWorld())) return false;
        return getRemainingSeconds(player) > 0;
    }

    private boolean isWorldAllowed(World world) {
        return !config().getStringList("new-player-assist.disabled-worlds").contains(world.getName());
    }

    public Player getNearestPlayer(Location location, double radius) {
        World world = location.getWorld();
        if (world == null) return null;

        double radiusSquared = radius * radius;
        Player nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        for (Player player : world.getPlayers()) {
            double distance = player.getLocation().distanceSquared(location);
            if (distance <= radiusSquared && distance < nearestDistance) {
                nearest = player;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    public double getReducedDamage(Player player, double damage) {
        String mode = config().getString("new-player-assist.mob-damage.mode", "EASY");

        if (mode.equalsIgnoreCase("MULTIPLIER")) {
            double multiplier = config().getDouble("new-player-assist.mob-damage.multiplier", 0.5);
            return Math.max(0, damage * multiplier);
        }

        Difficulty difficulty = player.getWorld().getDifficulty();
        double baseDamage = switch (difficulty) {
            case NORMAL -> damage;
            case HARD -> damage / 1.5;
            default -> -1;
        };
        if (baseDamage < 0) return damage;

        return Math.min(baseDamage / 2.0 + 1.0, baseDamage);
    }

    public void handleJoin(Player player) {
        if (isNewPlayer(player)) {
            assisted.add(player.getUniqueId());
            sendMessage(player, "messages.new-player-assist-active",
                    "&aYou are a new player! Monsters are weaker and rarer around you for &e%time%&a of playtime.",
                    getRemainingSeconds(player));
        }
    }

    public void handleQuit(Player player) {
        assisted.remove(player.getUniqueId());
    }

    private void checkPlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            boolean isNew = isNewPlayer(player);

            if (isNew) {
                assisted.add(uuid);
            } else if (assisted.remove(uuid) && isEnabled() && getRemainingSeconds(player) <= 0) {
                sendMessage(player, "messages.new-player-assist-ended",
                        "&eYou are no longer a new player. Monsters now fight at full strength!", 0);
            }
        }
    }

    public boolean isStatusCommandEnabled() {
        return config().getBoolean("new-player-assist.status-command", true);
    }

    private void sendMessage(Player player, String path, String fallback, int seconds) {
        if (!config().getBoolean("new-player-assist.show-messages", true)) return;
        String raw = config().getString(path, fallback);
        if (raw == null || raw.isEmpty()) return;
        Component message = LegacyComponentSerializer.legacyAmpersand()
                .deserialize(raw.replace("%time%", formatPretty(seconds)));
        player.sendMessage(message);
    }

    public String formatPretty(int seconds) {
        int hours = seconds / 3600;
        int minutes = (seconds % 3600) / 60;
        int secs = seconds % 60;
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m " + secs + "s";
        return secs + "s";
    }
}
