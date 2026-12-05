package dev.bermudasheart;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The True Triangle: land enough mace hits in a row on one target and you both get
 * pulled into a triangle-shaped domain. An island sits in the middle and deadly
 * water surrounds it. The domain lasts a set time, then everyone is sent back.
 */
public final class TrueTriangle implements Listener {

    public static final String WORLD_NAME = "bermudas_heart_domain";

    private static final TextColor ABYSS = TextColor.color(0x3FD0FF);
    private static final int SLOT_SPACING = 1000;     // blocks between arenas in the domain world
    private static final double CIRCUMRADIUS = 34;    // triangle size (centre to corner)
    private static final double ISLAND_RADIUS = 7;
    private static final double WALL_THICKNESS = 2;
    private static final int Y_FLOOR = 58;            // floor at 57-58, water 59-62
    private static final int Y_ISLAND = 63;           // island surface
    private static final int Y_CEILING = 78;          // barrier roof

    private final BermudasHeartPlugin plugin;
    private final MaceItem mace;
    private World world;

    private final Map<UUID, Combo> combos = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<Integer, Domain> domains = new HashMap<>();
    private final Map<UUID, Domain> byEntity = new HashMap<>();
    private boolean applyingWater;

    private static final class Combo {
        UUID target;
        int count;
        long lastHit;
    }

    private static final class Domain {
        final int slot;
        final Location center;
        final Player caster;
        final LivingEntity target;
        final Map<UUID, Location> returnTo = new HashMap<>();
        final BossBar bar;
        final long startedAt;
        final long endsAt;
        BukkitTask task;
        boolean ending;

        Domain(int slot, Location center, Player caster, LivingEntity target, BossBar bar, long durationMs) {
            this.slot = slot;
            this.center = center;
            this.caster = caster;
            this.target = target;
            this.bar = bar;
            this.startedAt = System.currentTimeMillis();
            this.endsAt = startedAt + durationMs;
        }

        List<LivingEntity> participants() {
            return List.of(caster, target);
        }
    }

    public TrueTriangle(BermudasHeartPlugin plugin, MaceItem mace) {
        this.plugin = plugin;
        this.mace = mace;
    }

    // ---------------------------------------------------------------- Lifecycle

    public void enable() {
        world = new WorldCreator(WORLD_NAME)
                .generator(new VoidGenerator())
                .generateStructures(false)
                .createWorld();
        if (world == null) {
            plugin.getLogger().severe("Could not create the domain world. The True Triangle is disabled.");
            return;
        }
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setTime(18000);
        world.setStorm(true);
        world.setThundering(false);
    }

    /** True while the domain's water is hurting someone, so damage boosts skip it. */
    public boolean isApplyingWater() {
        return applyingWater;
    }

    public void disable() {
        for (Domain d : new ArrayList<>(domains.values())) end(d);
    }

    // ---------------------------------------------------------------- Combo

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (plugin.isInternalDamage()) return;                  // shockwave and water damage don't count
        if (!(event.getDamager() instanceof Player player)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;
        if (!mace.isMace(player.getInventory().getItemInMainHand())) return;
        if (!player.hasPermission("bermudasheart.use")) return;

        FileConfiguration cfg = plugin.getConfig();
        if (world == null || !cfg.getBoolean("ultimate.enabled", true)) return;
        if (byEntity.containsKey(player.getUniqueId())) return;  // already inside a domain

        long now = System.currentTimeMillis();
        long window = (long) (cfg.getDouble("ultimate.combo-window-seconds", 3.0) * 1000);
        int needed = Math.max(1, cfg.getInt("ultimate.hits-needed", 5));

        Combo combo = combos.computeIfAbsent(player.getUniqueId(), k -> new Combo());
        if (!target.getUniqueId().equals(combo.target) || now - combo.lastHit > window) {
            combo.target = target.getUniqueId();
            combo.count = 0;
        }
        combo.count++;
        combo.lastHit = now;

        if (combo.count < needed) {
            player.sendActionBar(progressBar(combo.count, needed));
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f,
                    0.6f + combo.count * (1.2f / needed));
            return;
        }

        combo.count = 0;
        combo.target = null;

        long cooldownLeft = cooldowns.getOrDefault(player.getUniqueId(), 0L) - now;
        if (cooldownLeft > 0) {
            player.sendActionBar(Component.text(
                    "The True Triangle is recharging... " + (cooldownLeft / 1000 + 1) + "s", NamedTextColor.GRAY));
            return;
        }
        if (!canBePulled(target)) {
            player.sendActionBar(Component.text("The sea will not take this one.", NamedTextColor.GRAY));
            return;
        }

        // Open next tick so the hit that triggered it has finished applying.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && !player.isDead() && target.isValid() && !target.isDead()
                    && !byEntity.containsKey(player.getUniqueId()) && !byEntity.containsKey(target.getUniqueId())) {
                open(player, target);
            }
        });
    }

    private boolean canBePulled(LivingEntity target) {
        if (target instanceof Boss || target instanceof ArmorStand) return false;
        if (target.getWorld().equals(world)) return false;
        if (byEntity.containsKey(target.getUniqueId())) return false;
        if (target instanceof Player p) {
            GameMode mode = p.getGameMode();
            return mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE;
        }
        return true;
    }

    private static Component progressBar(int count, int needed) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < needed; i++) sb.append(i < count ? "▲ " : "△ ");
        return Component.text(sb.toString(), ABYSS)
                .append(Component.text(" The True Triangle", NamedTextColor.GRAY));
    }

    /** Inside their own domain, the caster deals boosted damage (melee, shockwave and projectiles). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCasterDamage(EntityDamageByEntityEvent event) {
        if (applyingWater) return;
        Entity source = event.getDamager();
        if (source instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
            source = shooter;
        }
        if (!(source instanceof Player player)) return;
        Domain d = byEntity.get(player.getUniqueId());
        if (d == null || !d.caster.getUniqueId().equals(player.getUniqueId())) return;
        double multiplier = plugin.getConfig().getDouble("ultimate.caster-damage-multiplier", 1.25);
        event.setDamage(event.getDamage() * multiplier);
    }

    // ---------------------------------------------------------------- Opening

    private void open(Player caster, LivingEntity target) {
        FileConfiguration cfg = plugin.getConfig();
        int slot = 0;
        while (domains.containsKey(slot)) slot++;

        Location center = new Location(world, slot * SLOT_SPACING + 0.5, Y_ISLAND + 1, 0.5);
        build(center);

        long durationMs = cfg.getLong("ultimate.duration-seconds", 90) * 1000L;
        BossBar bar = BossBar.bossBar(barTitle(durationMs), 1f, BossBar.Color.BLUE, BossBar.Overlay.NOTCHED_10);
        Domain d = new Domain(slot, center, caster, target, bar, durationMs);
        domains.put(slot, d);

        for (LivingEntity e : d.participants()) {
            byEntity.put(e.getUniqueId(), d);
            d.returnTo.put(e.getUniqueId(), e.getLocation().clone());
            if (e.isInsideVehicle()) e.leaveVehicle();
            e.eject();
        }

        Location casterSpot = center.clone().add(-3, 0, 0);
        casterSpot.setYaw(-90);   // facing +X, towards the target
        Location targetSpot = center.clone().add(3, 0, 0);
        targetSpot.setYaw(90);
        caster.teleport(casterSpot);
        target.teleport(targetSpot);

        Title title = Title.title(
                Component.text("The True Triangle", ABYSS).decorate(TextDecoration.BOLD),
                Component.text("Nothing that enters ever leaves.", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(2500), Duration.ofMillis(800)));
        for (LivingEntity e : d.participants()) {
            e.setFallDistance(0);
            if (e instanceof Player p) {
                p.showTitle(title);
                p.showBossBar(bar);
            }
        }
        target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 30, 0));
        world.playSound(center, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 1.5f, 0.8f);
        world.playSound(center, Sound.BLOCK_CONDUIT_ACTIVATE, 1.5f, 0.6f);
        world.spawnParticle(Particle.NAUTILUS, center, 150, 3, 1.5, 3, 1.5);

        cooldowns.put(caster.getUniqueId(),
                System.currentTimeMillis() + cfg.getLong("ultimate.cooldown-seconds", 180) * 1000L);
        d.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(d), 20L, 20L);
    }

    // ---------------------------------------------------------------- Running

    private void tick(Domain d) {
        long left = d.endsAt - System.currentTimeMillis();
        if (left <= 0 || !stillInside(d.caster) || !stillInside(d.target)) {
            end(d);
            return;
        }

        float progress = (float) left / (d.endsAt - d.startedAt);
        d.bar.progress(Math.max(0f, Math.min(1f, progress)));
        d.bar.name(barTitle(left));

        FileConfiguration cfg = plugin.getConfig();
        double damage = cfg.getDouble("ultimate.water-damage-per-second", 4.0);
        boolean casterImmune = cfg.getBoolean("ultimate.caster-immune-to-water", true);

        for (LivingEntity e : d.participants()) {
            if (e == d.caster && casterImmune) continue;
            if (!e.isInWater()) continue;
            applyingWater = true;
            try {
                plugin.dealInternalDamage(e, damage, e == d.caster ? null : d.caster);
            } finally {
                applyingWater = false;
            }
            Location at = e.getLocation().add(0, 1, 0);
            world.spawnParticle(Particle.SPLASH, at, 25, 0.3, 0.3, 0.3, 0.2);
            world.spawnParticle(Particle.DUST, at, 10, 0.3, 0.4, 0.3, 0,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(20, 60, 170), 1.3f));
            world.playSound(at, Sound.ENTITY_PLAYER_HURT_DROWN, 1f, 0.7f);
        }
    }

    private boolean stillInside(LivingEntity e) {
        if (e instanceof Player p && !p.isOnline()) return false;
        return e.isValid() && !e.isDead() && e.getWorld().equals(world);
    }

    private static Component barTitle(long msLeft) {
        long s = Math.max(0, msLeft / 1000);
        return Component.text("The True Triangle  ", ABYSS).decorate(TextDecoration.BOLD)
                .append(Component.text(String.format("%d:%02d", s / 60, s % 60), NamedTextColor.WHITE)
                        .decoration(TextDecoration.BOLD, false));
    }

    // ---------------------------------------------------------------- Ending

    private void end(Domain d) {
        if (d.ending) return;
        d.ending = true;
        if (d.task != null) d.task.cancel();

        for (LivingEntity e : d.participants()) {
            if (e instanceof Player p) p.hideBossBar(d.bar);
            byEntity.remove(e.getUniqueId());
            if (e.isValid() && !e.isDead() && e.getWorld().equals(world)) {
                e.teleport(safeReturn(d.returnTo.get(e.getUniqueId())));
                e.setFallDistance(0);
            }
        }

        // Anything dropped inside (loot, XP) goes back with the caster.
        Location loot = safeReturn(d.returnTo.get(d.caster.getUniqueId()));
        for (Entity e : world.getNearbyEntities(d.center, CIRCUMRADIUS + 4, 40, CIRCUMRADIUS + 4)) {
            if (e instanceof Item || e instanceof ExperienceOrb) {
                e.teleport(loot);
            } else if (!(e instanceof Player)) {
                e.remove();
            }
        }

        clear(d.center);
        domains.remove(d.slot);
    }

    private static Location safeReturn(Location loc) {
        if (loc != null && loc.getWorld() != null) return loc;
        return Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    // ---------------------------------------------------------------- Arena

    /** How far a point is inside the triangle (negative means outside). */
    private static double insideDistance(double dx, double dz) {
        double inradius = CIRCUMRADIUS / 2;
        double min = Double.MAX_VALUE;
        for (double deg : new double[]{90, 210, 330}) {   // outward edge normals; corner points north
            double a = Math.toRadians(deg);
            min = Math.min(min, inradius - (dx * Math.cos(a) + dz * Math.sin(a)));
        }
        return min;
    }

    private void build(Location c) {
        int cx = c.getBlockX(), cz = c.getBlockZ();
        int r = (int) Math.ceil(CIRCUMRADIUS) + 2;
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                double dx = x + 0.5 - c.getX(), dz = z + 0.5 - c.getZ();
                double inside = insideDistance(dx, dz);
                if (inside < 0) continue;
                boolean wall = inside < WALL_THICKNESS;
                double dist = Math.hypot(dx, dz);

                for (int y = Y_FLOOR - 1; y <= Y_CEILING; y++) {
                    Material m;
                    if (y == Y_CEILING) {
                        m = Material.BARRIER;
                    } else if (y <= Y_FLOOR) {
                        m = Material.DARK_PRISMARINE;
                    } else if (wall) {
                        boolean lantern = (y == Y_ISLAND + 1 || y == Y_ISLAND + 7) && Math.floorMod(x + z, 4) == 0;
                        m = lantern ? Material.SEA_LANTERN : Material.PRISMARINE_BRICKS;
                    } else if (dist <= ISLAND_RADIUS) {
                        if (y < Y_ISLAND) m = Material.SAND;
                        else if (y == Y_ISLAND) m = dist < 1 ? Material.SEA_LANTERN
                                : dist <= 4 ? Material.GRASS_BLOCK : Material.SAND;
                        else m = Material.AIR;
                    } else if (y < Y_ISLAND) {
                        m = Material.WATER;
                    } else {
                        m = Material.AIR;
                    }
                    if (m != Material.AIR) world.getBlockAt(x, y, z).setType(m, false);
                }
            }
        }
    }

    private void clear(Location c) {
        int cx = c.getBlockX(), cz = c.getBlockZ();
        int r = (int) Math.ceil(CIRCUMRADIUS) + 2;
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                if (insideDistance(x + 0.5 - c.getX(), z + 0.5 - c.getZ()) < 0) continue;
                for (int y = Y_FLOOR - 1; y <= Y_CEILING; y++) {
                    world.getBlockAt(x, y, z).setType(Material.AIR, false);
                }
            }
        }
    }

    // ---------------------------------------------------------------- Protection

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Domain d = byEntity.get(event.getPlayer().getUniqueId());
        if (d != null) end(d);
        combos.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (p.getWorld().equals(world) && !byEntity.containsKey(p.getUniqueId())) {
            p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (event.getBlock().getWorld().equals(world)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event.getBlock().getWorld().equals(world)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (event.getBlock().getWorld().equals(world)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (event.getBlock().getWorld().equals(world)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (event.getEntity().getWorld().equals(world)) event.blockList().clear();
    }
}
