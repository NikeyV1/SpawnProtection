package de.nikey.spawnProtection.Listener;

import de.nikey.spawnProtection.Managers.NewPlayerAssistManager;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class NewPlayerAssistListener implements Listener {

    private final Plugin plugin;
    private final NewPlayerAssistManager manager;

    public NewPlayerAssistListener(Plugin plugin, NewPlayerAssistManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private FileConfiguration config() {
        return plugin.getConfig();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        manager.handleJoin(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        manager.handleQuit(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!manager.isEnabled()) return;
        if (!config().getBoolean("new-player-assist.mob-spawns.enabled", true)) return;
        if (!(event.getEntity() instanceof Enemy)) return;

        List<String> reasons = config().getStringList("new-player-assist.mob-spawns.spawn-reasons");
        if (reasons.isEmpty()) reasons = List.of("NATURAL");
        if (!reasons.contains(event.getSpawnReason().name())) return;

        Location location = event.getLocation();
        double checkRadius = config().getDouble("new-player-assist.mob-spawns.check-radius", 128);
        Player nearest = manager.getNearestPlayer(location, checkRadius);
        if (nearest == null || !manager.isNewPlayer(nearest)) return;

        int reduction = config().getInt("new-player-assist.mob-spawns.reduction-percent", 50);
        if (ThreadLocalRandom.current().nextInt(100) < reduction) {
            event.setCancelled(true);
            return;
        }

        int maxNearby = config().getInt("new-player-assist.mob-spawns.max-nearby-monsters", 15);
        if (maxNearby < 0) return;

        double nearbyRadius = config().getDouble("new-player-assist.mob-spawns.nearby-radius", 48);
        long nearbyMonsters = nearest.getWorld()
                .getNearbyEntities(nearest.getLocation(), nearbyRadius, nearbyRadius, nearbyRadius,
                        entity -> entity instanceof Enemy)
                .size();

        if (nearbyMonsters >= maxNearby) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!config().getBoolean("new-player-assist.mob-damage.enabled", true)) return;
        if (!isMobAttacker(event.getDamager())) return;
        if (!manager.isNewPlayer(victim)) return;

        event.setDamage(manager.getReducedDamage(victim, event.getDamage()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStarvation(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.STARVATION) return;
        if (!(event.getEntity() instanceof Player player)) return;
        if (!config().getBoolean("new-player-assist.easy-starvation", true)) return;
        if (player.getWorld().getDifficulty() == Difficulty.EASY) return;
        if (!manager.isNewPlayer(player)) return;

        if (player.getHealth() <= 10.0) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMobEffect(EntityPotionEffectEvent event) {
        if (event.getCause() != EntityPotionEffectEvent.Cause.ATTACK) return;
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getAction() != EntityPotionEffectEvent.Action.ADDED
                && event.getAction() != EntityPotionEffectEvent.Action.CHANGED) return;
        if (!config().getBoolean("new-player-assist.block-mob-attack-effects", true)) return;
        if (!manager.isNewPlayer(player)) return;

        event.setCancelled(true);
    }

    private boolean isMobAttacker(Entity damager) {
        if (damager instanceof Projectile projectile) {
            if (!(projectile.getShooter() instanceof LivingEntity shooter)) return false;
            damager = shooter;
        }

        if (!(damager instanceof LivingEntity)) return false;
        if (damager instanceof Player) return false;
        return !(damager instanceof Tameable tameable && tameable.getOwner() != null);
    }
}
