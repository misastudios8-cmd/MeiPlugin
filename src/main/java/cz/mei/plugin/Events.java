package cz.mei.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Chest;
import org.bukkit.block.BlockState;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.loot.LootTables;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class Events implements Listener {
    private final Main plugin;
    private final NamespacedKey horn, pearl, totem, drop;
    private final Set<Entity> displays = new HashSet<>();

    Events(Main plugin) {
        this.plugin = plugin;
        horn = new NamespacedKey(plugin, "horn");
        pearl = new NamespacedKey(plugin, "pearl");
        totem = new NamespacedKey(plugin, "totem");
        drop = new NamespacedKey(plugin, "drop");
    }

    void cleanup() {
        displays.forEach(Entity::remove);
        displays.clear();
    }

    // ---------- predmety ----------
    private ItemStack item(Material m, String name, NamespacedKey key, String data) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.LIGHT_PURPLE));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, data);
        if (key.equals(pearl) && meta instanceof Damageable d) d.setMaxDamage(1);
        it.setItemMeta(meta);
        return it;
    }

    void giveHorn(Player p, Bots.Type type, String kit, int count) {
        p.getInventory().addItem(item(Material.GOAT_HORN, "Call Horn", horn, type + ";" + kit + ";" + count));
    }

    void givePearlRod(Player p, Bots.Type type, String kit, int count) {
        p.getInventory().addItem(item(Material.FISHING_ROD, "Pearl Orbital", pearl, type + ";" + kit + ";" + count));
    }

    void giveTotem(Player p, String world, int x, int y, int z) {
        p.getInventory().addItem(item(Material.TOTEM_OF_UNDYING, "Totem Stasis", totem, world + ";" + x + ";" + y + ";" + z));
    }

    private String data(ItemStack it, NamespacedKey key) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    // ---------- call horn ----------
    @EventHandler
    public void useHorn(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String d = data(e.getItem(), horn);
        if (d == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.isOp() || p.hasCooldown(Material.GOAT_HORN)) return;
        p.setCooldown(Material.GOAT_HORN, 200);
        String[] s = d.split(";");
        Bots.Type type = Bots.Type.valueOf(s[0]);
        Kits.Kit kit = plugin.kits.get(s[1]);
        if (kit == null) { Main.msg(p, "Kit už neexistuje."); return; }
        int count = Integer.parseInt(s[2]);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 4f, 1f);

        Vector dir = p.getLocation().getDirection().setY(0).normalize();
        Location gate = p.getLocation().add(dir.multiply(6));
        gate.setYaw(p.getLocation().getYaw());
        gate.setPitch(0);
        portal(gate, 220);

        new BukkitRunnable() {
            int t = 0, spawned = 0;
            Bots.Bot leader;
            @Override
            public void run() {
                t++;
                if (t == 20) {
                    String name = plugin.getConfig().getString("leader", "_________");
                    leader = plugin.bots.spawn(p.getUniqueId(), gate.clone(), Bots.Type.NORMAL, kit, name);
                }
                if (t == 40) {
                    gate.getWorld().spawn(gate.clone().add(0, 2, 0), Firework.class, f -> {
                        var meta = f.getFireworkMeta();
                        meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE)
                                .withColor(Color.PURPLE, Color.BLACK).withTrail().build());
                        meta.setPower(2);
                        f.setFireworkMeta(meta);
                    });
                }
                if (t == 80 && leader != null) {
                    leader.entity.getWorld().spawnParticle(Particle.REVERSE_PORTAL, leader.entity.getLocation().add(0, 1, 0), 80);
                    plugin.bots.remove(leader.name);
                }
                if (t >= 100 && t % 3 == 0 && spawned < count) {
                    ThreadLocalRandom r = ThreadLocalRandom.current();
                    double a = r.nextDouble(Math.PI * 2), dist = r.nextDouble(7, 18);
                    Location l = p.getLocation().add(Math.cos(a) * dist, r.nextDouble(2, 7), Math.sin(a) * dist);
                    if (l.getBlock().isPassable()) {
                        l.setDirection(p.getLocation().toVector().subtract(l.toVector()).setY(0));
                        portal(l.clone(), 60);
                        plugin.bots.spawn(p.getUniqueId(), l, type, kit, null);
                    }
                    spawned++;
                }
                if (spawned >= count || t > 2000 || !p.isOnline()) cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void portal(Location base, int life) {
        List<BlockDisplay> parts = List.of(
                part(base, Material.OBSIDIAN, -1.3f, 0, 0.4f, 3f),
                part(base, Material.OBSIDIAN, 0.9f, 0, 0.4f, 3f),
                part(base, Material.OBSIDIAN, -0.9f, 0, 1.8f, 0.4f),
                part(base, Material.OBSIDIAN, -0.9f, 2.6f, 1.8f, 0.4f),
                part(base, Material.PURPLE_STAINED_GLASS, -0.9f, 0.4f, 1.8f, 2.2f));
        base.getWorld().playSound(base, Sound.BLOCK_PORTAL_TRIGGER, 0.3f, 1.6f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> parts.forEach(x -> {
            x.remove();
            displays.remove(x);
        }), life);
    }

    private BlockDisplay part(Location base, Material m, float x, float y, float w, float h) {
        Location l = base.clone();
        l.setPitch(0);
        BlockDisplay bd = base.getWorld().spawn(l, BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(m.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(x, y, -0.1f), new Quaternionf(),
                    new Vector3f(w, h, 0.2f), new Quaternionf()));
        });
        displays.add(bd);
        return bd;
    }

    // ---------- pearl orbital ----------
    @EventHandler
    public void reel(PlayerFishEvent e) {
        if (e.getHand() == null) return;
        ItemStack rod = e.getPlayer().getInventory().getItem(e.getHand());
        String d = data(rod, pearl);
        if (d == null) return;
        var st = e.getState();
        if (st != PlayerFishEvent.State.REEL_IN && st != PlayerFishEvent.State.IN_GROUND
                && st != PlayerFishEvent.State.CAUGHT_ENTITY && st != PlayerFishEvent.State.CAUGHT_FISH) return;
        Player p = e.getPlayer();
        e.setCancelled(true);
        Location center = e.getHook().getLocation();
        e.getHook().remove();
        if (!p.isOp()) return;
        p.getInventory().setItem(e.getHand(), null);
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 1f);

        int count = Integer.parseInt(d.split(";")[2]);
        String payload = p.getUniqueId() + ";" + d;
        for (int i = 0; i < count; i++) {
            int ring = i / 16;
            double a = Math.PI * 2 * (i % 16) / 16.0 + ring * 0.2, radius = 4 + ring * 3;
            Location l = center.clone().add(Math.cos(a) * radius, 30, Math.sin(a) * radius);
            center.getWorld().spawn(l, EnderPearl.class, pe -> {
                pe.getPersistentDataContainer().set(drop, PersistentDataType.STRING, payload);
                pe.setVelocity(new Vector(0, -0.4, 0));
            });
        }
    }

    @EventHandler
    public void pearlLand(ProjectileHitEvent e) {
        String jumper = e.getEntity().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "clutch"), PersistentDataType.STRING);
        if (jumper != null) {
            e.setCancelled(true);
            Entity bot = Bukkit.getEntity(UUID.fromString(jumper));
            if (bot != null) {
                Location to = e.getEntity().getLocation().add(0, 0.5, 0);
                to.setDirection(bot.getLocation().getDirection());
                bot.teleport(to);
                bot.getWorld().playSound(to, Sound.ENTITY_PLAYER_TELEPORT, 1f, 1f);
            }
            e.getEntity().remove();
            return;
        }
        String d = e.getEntity().getPersistentDataContainer().get(drop, PersistentDataType.STRING);
        if (d == null) return;
        e.setCancelled(true);
        Location l = e.getEntity().getLocation().add(0, 0.3, 0);
        if (e.getHitBlock() != null && e.getHitBlockFace() != null) {
            l = e.getHitBlock().getRelative(e.getHitBlockFace()).getLocation().add(0.5, 0, 0.5);
        }
        e.getEntity().remove();
        String[] s = d.split(";");
        Player owner = Bukkit.getPlayer(UUID.fromString(s[0]));
        Kits.Kit kit = plugin.kits.get(s[2]);
        if (owner == null || kit == null) return;
        l.getWorld().spawnParticle(Particle.PORTAL, l, 30);
        l.getWorld().playSound(l, Sound.ENTITY_PLAYER_TELEPORT, 0.6f, 1f);
        plugin.bots.spawn(owner.getUniqueId(), l, Bots.Type.valueOf(s[1]), kit, null);
    }

    // ---------- stasis totem ----------
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void pop(EntityResurrectEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getHand() == null) return;
        String d = data(p.getInventory().getItem(e.getHand()), totem);
        if (d == null || !p.isOp()) return;
        String[] s = d.split(";");
        World w = Bukkit.getWorld(s[0]);
        if (w == null) return;
        Location l = new Location(w, Integer.parseInt(s[1]) + 0.5, Integer.parseInt(s[2]), Integer.parseInt(s[3]) + 0.5);
        Bukkit.getScheduler().runTask(plugin, () -> {
            p.setFallDistance(0);
            p.teleportAsync(l);
        });
    }

    // ---------- boti ----------
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void damage(EntityDamageByEntityEvent e) {
        Entity damager = e.getDamager();
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) damager = shooter;
        Bots.Bot victim = plugin.bots.bots.get(e.getEntity().getUniqueId());
        Bots.Bot attacker = plugin.bots.bots.get(damager.getUniqueId());
        if (victim != null && attacker != null && victim.owner.equals(attacker.owner)) {
            e.setCancelled(true);
            return;
        }
        if (victim != null) {
            if (victim.brain != null && damager instanceof Player hitter) {
                plugin.keepers.provoke(victim);
                if (hitter.getGameMode() != GameMode.CREATIVE && victim.brain.team.state == 2
                        && victim.entity.getEquipment().getItemInOffHand().getType() == Material.SHIELD
                        && ThreadLocalRandom.current().nextInt(4) == 0) {
                    e.setCancelled(true);
                    victim.entity.getWorld().playSound(victim.entity.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 1f);
                    return;
                }
            }
            victim.stun = 7;
            victim.lastAttacker = attacker != null ? attacker.name : damager.getName();
        }
        if (damager instanceof Player p && p.isOp() && !p.equals(e.getEntity())
                && (e.getEntity() instanceof Player || (victim != null && !victim.owner.equals(p.getUniqueId())))) {
            plugin.bots.setTarget(p, (LivingEntity) e.getEntity());
        }
    }

    @EventHandler
    public void death(EntityDeathEvent e) {
        Bots.Bot b = plugin.bots.bots.remove(e.getEntity().getUniqueId());
        if (b == null) return;
        plugin.keepers.died(b);
        e.getDrops().clear();
        e.setDroppedExp(0);
        String by = b.lastAttacker == null ? " died" : " was slain by " + b.lastAttacker;
        Bukkit.broadcast(Component.text(b.name + by));
        if (plugin.getConfig().getBoolean("join-messages", true)) {
            String name = b.name;
            Bukkit.getScheduler().runTaskLater(plugin,
                    () -> Bukkit.broadcast(Component.text(name + " left the game", NamedTextColor.YELLOW)), 30L);
        }
    }

    // ---------- bedrock ----------
    @EventHandler(ignoreCancelled = true)
    public void breakBedrock(BlockBreakEvent e) {
        if (e.getBlock().getType() == Material.BEDROCK && e.getPlayer().getGameMode() != GameMode.CREATIVE) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void explodeE(EntityExplodeEvent e) { e.blockList().removeIf(b -> b.getType() == Material.BEDROCK); }

    @EventHandler
    public void explodeB(BlockExplodeEvent e) { e.blockList().removeIf(b -> b.getType() == Material.BEDROCK); }

    // ---------- loot v ruinach ----------
    @EventHandler
    public void loot(ChunkLoadEvent e) {
        if (!e.isNewChunk() || e.getWorld().getEnvironment() != World.Environment.NETHER) return;
        for (BlockState state : e.getChunk().getTileEntities()) {
            if (state instanceof Chest chest && chest.getY() < 0) {
                chest.setLootTable(LootTables.SIMPLE_DUNGEON.getLootTable());
                chest.update();
            }
        }
    }
}
