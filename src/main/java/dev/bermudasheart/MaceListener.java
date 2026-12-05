package dev.bermudasheart;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class MaceListener implements Listener {

    private static final Particle.DustOptions TIDE_DUST =
            new Particle.DustOptions(Color.fromRGB(63, 208, 255), 1.5f);
    private static final Particle.DustOptions FOAM_DUST =
            new Particle.DustOptions(Color.fromRGB(220, 255, 250), 1.0f);
    private static final int WAVE_TICKS = 10;

    private final BermudasHeartPlugin plugin;
    private final MaceItem mace;
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> dashCooldowns = new HashMap<>();
    private final Map<UUID, Long> dashFallProtection = new HashMap<>();

    public MaceListener(BermudasHeartPlugin plugin, MaceItem mace) {
        this.plugin = plugin;
        this.mace = mace;
    }

    // ---------------------------------------------------------------- Shockwave

    @EventHandler
    public void onRightClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        if (!mace.isMace(player.getInventory().getItemInMainHand())) return;
        if (!player.hasPermission("bermudasheart.use")) return;

        FileConfiguration cfg = plugin.getConfig();
        if (player.isSneaking()) {
            event.setCancelled(true);
            tryDash(player, cfg);
            return;
        }

        long now = System.currentTimeMillis();
        long readyAt = cooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now < readyAt) {
            double left = (readyAt - now) / 1000.0;
            player.sendActionBar(Component.text(
                    String.format("The tide is gathering... %.1fs", left), NamedTextColor.AQUA));
            return;
        }

        event.setCancelled(true);
        int cooldownSeconds = cfg.getInt("shockwave.cooldown", 8);
        cooldowns.put(player.getUniqueId(), now + cooldownSeconds * 1000L);

        unleashShockwave(player, cfg);
    }

    private void unleashShockwave(Player player, FileConfiguration cfg) {
        final double radius = cfg.getDouble("shockwave.radius", 7.0);
        final double damage = cfg.getDouble("shockwave.damage", 8.0);
        final double knockback = cfg.getDouble("shockwave.knockback", 1.4);
        final double lift = cfg.getDouble("shockwave.lift", 0.75);
        final int slowTicks = cfg.getInt("shockwave.slowness-seconds", 3) * 20;
        final boolean hitPlayers = cfg.getBoolean("shockwave.hit-players", true);

        final Location center = player.getLocation().clone();
        final World world = center.getWorld();
        final Set<UUID> alreadyHit = new HashSet<>();

        world.playSound(center, Sound.ITEM_TRIDENT_RIPTIDE_3, 1.2f, 0.7f);
        world.playSound(center, Sound.BLOCK_CONDUIT_ACTIVATE, 1.0f, 1.4f);
        world.playSound(center, Sound.ENTITY_GENERIC_SPLASH, 1.5f, 0.6f);
        world.spawnParticle(Particle.SPLASH, center.clone().add(0, 0.3, 0), 80, 0.6, 0.2, 0.6, 0.4);
        world.spawnParticle(Particle.NAUTILUS, center.clone().add(0, 1, 0), 40, 0.5, 0.5, 0.5, 1.0);

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (step >= WAVE_TICKS || !player.isOnline()) {
                    cancel();
                    return;
                }
                step++;
                double r = radius * step / WAVE_TICKS;
                drawRing(world, center, r);
                if (step % 3 == 0) {
                    world.playSound(center, Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_INSIDE, 0.8f, 0.8f + step * 0.05f);
                }

                for (Entity entity : world.getNearbyEntities(center, r, 3.0, r)) {
                    if (!(entity instanceof LivingEntity target)) continue;
                    if (entity.equals(player) || entity instanceof ArmorStand) continue;
                    if (entity instanceof Player && !hitPlayers) continue;
                    if (!alreadyHit.add(entity.getUniqueId())) continue;

                    Vector push = target.getLocation().toVector().subtract(center.toVector()).setY(0);
                    if (push.lengthSquared() < 1.0E-4) {
                        push = new Vector(Math.random() - 0.5, 0, Math.random() - 0.5);
                    }
                    push.normalize().multiply(knockback).setY(lift);

                    plugin.dealInternalDamage(target, damage, player);
                    target.setVelocity(push);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, 1));

                    Location hit = target.getLocation().add(0, target.getHeight() / 2, 0);
                    world.spawnParticle(Particle.SPLASH, hit, 30, 0.3, 0.4, 0.3, 0.2);
                    world.spawnParticle(Particle.BUBBLE_POP, hit, 15, 0.3, 0.4, 0.3, 0.05);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static void drawRing(World world, Location center, double r) {
        int points = Math.max(12, (int) (r * 14));
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            Location p = center.clone().add(Math.cos(angle) * r, 0.2, Math.sin(angle) * r);
            world.spawnParticle(Particle.DUST, p, 1, 0, 0, 0, 0, TIDE_DUST);
            if (i % 2 == 0) world.spawnParticle(Particle.SPLASH, p.clone().add(0, 0.3, 0), 2, 0.05, 0.1, 0.05, 0.1);
            if (i % 3 == 0) world.spawnParticle(Particle.DUST, p.clone().add(0, 0.6, 0), 1, 0, 0, 0, 0, FOAM_DUST);
            if (i % 4 == 0) world.spawnParticle(Particle.BUBBLE_POP, p, 1, 0.1, 0.2, 0.1, 0.02);
        }
    }

    // ---------------------------------------------------------------- Tidal Dash

    private void tryDash(Player player, FileConfiguration cfg) {
        long now = System.currentTimeMillis();
        long readyAt = dashCooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now < readyAt) {
            player.sendActionBar(Component.text(
                    String.format("The current is resting... %.1fs", (readyAt - now) / 1000.0), NamedTextColor.AQUA));
            return;
        }
        dashCooldowns.put(player.getUniqueId(), now + cfg.getLong("dash.cooldown", 10) * 1000L);

        double power = cfg.getDouble("dash.power", 2.2);
        double lift = cfg.getDouble("dash.lift", 0.35);
        Vector velocity = player.getLocation().getDirection().normalize().multiply(power);
        velocity.setY(Math.max(velocity.getY(), 0) + lift);
        player.setVelocity(velocity);
        player.setFallDistance(0);
        dashFallProtection.put(player.getUniqueId(), now + 6000L);

        World world = player.getWorld();
        Location start = player.getLocation();
        world.spawnParticle(Particle.GUST, start.clone().add(0, 0.5, 0), 1);
        world.spawnParticle(Particle.SPLASH, start.clone().add(0, 0.3, 0), 50, 0.5, 0.2, 0.5, 0.4);
        world.playSound(start, Sound.ENTITY_BREEZE_WIND_BURST, 1f, 1.1f);
        world.playSound(start, Sound.ITEM_TRIDENT_RIPTIDE_1, 1f, 1.2f);

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (++ticks > 14 || !player.isOnline()) {
                    cancel();
                    return;
                }
                Location at = player.getLocation().add(0, 0.6, 0);
                world.spawnParticle(Particle.DUST, at, 4, 0.2, 0.3, 0.2, 0, TIDE_DUST);
                world.spawnParticle(Particle.SPLASH, at, 6, 0.2, 0.2, 0.2, 0.05);
                world.spawnParticle(Particle.BUBBLE_POP, at, 3, 0.2, 0.3, 0.2, 0.02);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** The first landing after a dash (within 6 seconds) takes no fall damage. */
    @EventHandler(ignoreCancelled = true)
    public void onDashLanding(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!(event.getEntity() instanceof Player player)) return;
        Long until = dashFallProtection.remove(player.getUniqueId());
        if (until != null && System.currentTimeMillis() < until) {
            event.setCancelled(true);
            player.getWorld().spawnParticle(Particle.SPLASH, player.getLocation(), 30, 0.4, 0.1, 0.4, 0.3);
        }
    }

    // ---------------------------------------------------------------- Passive: Stormcaller

    /** While it's raining in your world, hits and shockwaves from the mace deal bonus damage. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRainHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (!mace.isMace(player.getInventory().getItemInMainHand())) return;
        TrueTriangle domain = plugin.getTrueTriangle();
        if (domain != null && domain.isApplyingWater()) return;
        if (!player.getWorld().hasStorm()) return;

        double multiplier = plugin.getConfig().getDouble("passives.rain-damage-multiplier", 1.15);
        event.setDamage(event.getDamage() * multiplier);
        Location at = event.getEntity().getLocation().add(0, 1, 0);
        player.getWorld().spawnParticle(Particle.FALLING_WATER, at, 12, 0.3, 0.5, 0.3, 0);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cooldowns.remove(event.getPlayer().getUniqueId());
        dashCooldowns.remove(event.getPlayer().getUniqueId());
        dashFallProtection.remove(event.getPlayer().getUniqueId());
    }
}
