package cz.mei.plugin;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class Bots {
    enum Type {
        NORMAL, NULL, CLOWN, BANDIT;
        static Type parse(String s) {
            for (Type t : values()) if (t.name().equalsIgnoreCase(s)) return t;
            return null;
        }
    }

    static final class Bot {
        Mannequin entity;
        UUID owner;
        String name;
        Kits.Kit kit;
        int cooldown, stun, eating, apples, stuck, age;
        double peakY;
        String lastAttacker;
        Keepers.Brain brain;
        boolean clutched;
    }

    private record Target(UUID id, long until) {}

    private final Main plugin;
    final Map<UUID, Bot> bots = new LinkedHashMap<>();
    private final Map<UUID, Target> targets = new HashMap<>();

    Bots(Main plugin) { this.plugin = plugin; }

    int max() { return plugin.getConfig().getInt("max-bots", 100); }

    void setTarget(Player owner, LivingEntity target) {
        targets.put(owner.getUniqueId(), new Target(target.getUniqueId(), System.currentTimeMillis() + 300_000));
    }

    void stop(Player owner) { targets.remove(owner.getUniqueId()); }

    private String randomName(Type type) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        List<String> pool = new ArrayList<>(plugin.getConfig().getStringList("names." + type.name()));
        pool.removeAll(names());
        if (!pool.isEmpty()) return pool.get(r.nextInt(pool.size()));
        if (type == Type.NULL) {
            String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
            StringBuilder s = new StringBuilder();
            for (int i = r.nextInt(12, 17); i > 0; i--) s.append(chars.charAt(r.nextInt(chars.length())));
            return s.toString();
        }
        String[] a = {"quiet", "frost", "lucky", "amber", "night", "pixel", "river", "shadow", "maple", "rusty", "swift", "lemon"};
        String[] b = {"fox", "wolf", "stone", "leaf", "otter", "blade", "crow", "panda", "storm", "bean", "moth", "pine"};
        String n = a[r.nextInt(a.length)] + (r.nextBoolean() ? "_" : "") + b[r.nextInt(b.length)];
        if (r.nextBoolean()) n += r.nextInt(2, 99);
        return n;
    }

    private static ItemStack armor(Material m, boolean clown) {
        ItemStack it = new ItemStack(m);
        it.addUnsafeEnchantment(Enchantment.PROTECTION, 4);
        if (clown && it.getItemMeta() instanceof ArmorMeta meta) {
            meta.setTrim(new ArmorTrim(TrimMaterial.REDSTONE, TrimPattern.SILENCE));
            it.setItemMeta(meta);
        }
        return it;
    }

    Bot spawn(UUID owner, Location loc, Type type, Kits.Kit kit, String name) {
        if (bots.size() >= max()) return null;
        Bot b = new Bot();
        b.owner = owner;
        b.name = name != null ? name : randomName(type);
        b.kit = kit.copy();
        b.apples = b.kit.items[6] == null ? 0 : b.kit.items[6].getAmount();
        b.peakY = loc.getY();
        b.entity = loc.getWorld().spawn(loc, Mannequin.class, m -> {
            m.setPersistent(false);
            m.setImmovable(false);
            m.setDescription(null);
            m.customName(Component.text(b.name));
            m.setCustomNameVisible(true);
            AttributeInstance step = m.getAttribute(Attribute.STEP_HEIGHT);
            if (step != null) step.setBaseValue(0.6);
            List<String> skins = plugin.getConfig().getStringList("skins." + type.name());
            if (!skins.isEmpty()) {
                String skin = skins.get(ThreadLocalRandom.current().nextInt(skins.size()));
                skin(m, skin);
            }
            EntityEquipment e = m.getEquipment();
            ItemStack[] i = b.kit.items;
            e.setHelmet(i[0]);
            e.setChestplate(i[1]);
            e.setLeggings(i[2]);
            e.setBoots(i[3]);
            if (type == Type.CLOWN || type == Type.BANDIT) {
                String mat = type == Type.CLOWN ? "NETHERITE_" : "DIAMOND_";
                boolean c = type == Type.CLOWN;
                e.setHelmet(armor(Material.valueOf(mat + "HELMET"), c));
                e.setChestplate(armor(Material.valueOf(mat + "CHESTPLATE"), c));
                e.setLeggings(armor(Material.valueOf(mat + "LEGGINGS"), c));
                e.setBoots(armor(Material.valueOf(mat + "BOOTS"), c));
            }
            e.setItemInMainHand(i[4]);
            e.setItemInOffHand(i[5]);
            if (b.kit.style == Kits.Style.INVIS) {
                m.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false));
                m.setCustomNameVisible(false);
            }
        });
        bots.put(b.entity.getUniqueId(), b);
        return b;
    }

    void skin(Mannequin m, String name) {
        m.setProfile(ResolvableProfile.resolvableProfile().name(name).build());
    }

    List<String> names() { return bots.values().stream().map(b -> b.name).toList(); }

    private Bot byName(String n) {
        return bots.values().stream().filter(b -> b.name.equalsIgnoreCase(n)).findFirst().orElse(null);
    }

    boolean rename(String old, String neu) {
        Bot b = byName(old);
        if (b == null || neu.isBlank() || neu.length() > 32) return false;
        b.name = neu;
        b.entity.customName(Component.text(neu));
        return true;
    }

    boolean remove(String name) {
        Bot b = byName(name);
        if (b == null) return false;
        b.entity.remove();
        bots.remove(b.entity.getUniqueId());
        return true;
    }

    void removeAll() {
        bots.values().forEach(b -> b.entity.remove());
        bots.clear();
    }

    private LivingEntity targetOf(Bot b) {
        if (b.brain != null) return plugin.keepers.nearest(b.entity.getLocation(), 60);
        Target t = targets.get(b.owner);
        if (t == null || System.currentTimeMillis() > t.until) return null;
        if (!(Bukkit.getEntity(t.id) instanceof LivingEntity e) || e.isDead() || !e.isValid()) return null;
        if (e instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) return null;
        return e;
    }

    private void place(org.bukkit.block.Block block) {
        if (!block.isEmpty()) return;
        block.setType(Material.COBBLED_DEEPSLATE);
        block.getWorld().playSound(block.getLocation(), Sound.BLOCK_DEEPSLATE_PLACE, 1f, 1f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (block.getType() == Material.COBBLED_DEEPSLATE) block.setType(Material.AIR);
        }, 1200L);
    }

    void tick() {
        Iterator<Bot> it = bots.values().iterator();
        List<Bot> snapshot = new ArrayList<>();
        while (it.hasNext()) {
            Bot b = it.next();
            if (!b.entity.isValid()) it.remove();
            else snapshot.add(b);
        }
        for (Bot b : snapshot) if (!b.entity.isDead()) tick(b);
    }

    private void tick(Bot b) {
        Mannequin m = b.entity;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        b.age++;
        if (b.cooldown > 0) b.cooldown--;
        if (b.age % 10 == 0 && b.kit.style != Kits.Style.INVIS && plugin.getConfig().getBoolean("show-health", true)) {
            m.setDescription(Component.text((int) Math.ceil(m.getHealth()) + " ❤", NamedTextColor.RED));
        }
        boolean ground = m.isOnGround();
        if (ground) b.peakY = m.getLocation().getY();
        else b.peakY = Math.max(b.peakY, m.getLocation().getY());
        m.setFallDistance(0);
        if (m.isInsideVehicle()) return;
        if (ground) b.clutched = false;
        else if (!b.clutched && b.peakY - m.getLocation().getY() > 8
                && m.getWorld().rayTraceBlocks(m.getLocation(), new Vector(0, -1, 0), 20) != null) {
            b.clutched = true;
            m.swingMainHand();
            m.getWorld().spawn(m.getLocation().add(0, -0.5, 0), org.bukkit.entity.EnderPearl.class, pe -> {
                pe.getPersistentDataContainer().set(new NamespacedKey(plugin, "clutch"),
                        org.bukkit.persistence.PersistentDataType.STRING, m.getUniqueId().toString());
                pe.setVelocity(new Vector(0, -1.8, 0));
            });
        }
        if (b.stun > 0) { b.stun--; return; }

        if (b.eating > 0) {
            if (b.eating % 5 == 0) m.getWorld().playSound(m.getLocation(), Sound.ENTITY_GENERIC_EAT, 1f, 1f);
            if (--b.eating == 0) {
                m.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
                m.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 2400, 0));
                m.getEquipment().setItemInMainHand(b.kit.items[4]);
            }
        } else if (m.getHealth() < 10 && b.apples > 0) {
            b.apples--;
            b.eating = 32;
            m.getEquipment().setItemInMainHand(new ItemStack(Material.GOLDEN_APPLE));
        }

        if (b.brain != null && b.brain.team.state != 2) {
            plugin.keepers.idle(b);
            return;
        }
        LivingEntity t = targetOf(b);
        if (t == null) return;
        Location from = m.getLocation(), to = t.getLocation();
        if (!from.getWorld().equals(to.getWorld()) || from.distanceSquared(to) > 48 * 48 || b.stuck > 100) {
            b.stuck = 0;
            from.getWorld().spawnParticle(Particle.PORTAL, from, 40);
            m.teleport(to.clone().add(r.nextDouble(-4, 4), 1, r.nextDouble(-4, 4)));
            b.peakY = m.getLocation().getY();
            return;
        }

        Vector d = t.getEyeLocation().toVector().subtract(m.getEyeLocation().toVector());
        Location look = from.clone().setDirection(d);
        m.setRotation(look.getYaw(), look.getPitch());
        m.setBodyYaw(look.getYaw());

        Vector flat = new Vector(d.getX(), 0, d.getZ());
        double dist = flat.length();
        if (dist > 0.01) flat.normalize();
        Vector side = new Vector(-flat.getZ(), 0, flat.getX()).multiply((b.age / 25) % 2 == 0 ? 1 : -1);
        Vector move;
        if (b.eating > 0) move = flat.clone().multiply(b.brain != null ? -0.3 : -0.2);
        else if (dist > 2.8) move = flat.clone().multiply(0.28);
        else move = side.multiply(0.18).add(flat.clone().multiply(dist < 1.8 ? -0.12 : 0.02));

        if (m.hasPotionEffect(PotionEffectType.SPEED)) move.multiply(1.2);
        double y = m.getVelocity().getY();
        if (b.brain != null && Keepers.under(from)) {
            if (b.eating > 0 && ground && b.age % 10 == 0) { // utika a stavi pod sebe
                y = 0.5;
                org.bukkit.block.Block feet = from.getBlock();
                Bukkit.getScheduler().runTaskLater(plugin, () -> place(feet), 5L);
            }
            if (!ground && move.lengthSquared() > 0.01) { // most pres diru
                org.bukkit.block.Block ahead = from.clone().add(move.clone().normalize().multiply(0.6)).add(0, -1, 0).getBlock();
                if (b.age % 3 == 0 && b.peakY - from.getY() < 1.5 && ahead.getRelative(0, -3, 0).isEmpty()) place(ahead);
            }
        }
        if (ground && move.lengthSquared() > 0.001) {
            boolean wall = from.clone().add(move.clone().normalize().multiply(0.7)).getBlock().getType().isSolid();
            if (wall) y = 0.45;
            if (b.brain != null && Keepers.under(from) && b.stuck > 30) { // prokope se
                org.bukkit.block.Block eye = m.getEyeLocation().add(move.clone().normalize().multiply(0.8)).getBlock();
                if (eye.getType().isSolid() && eye.getType().getHardness() >= 0 && !(eye.getState() instanceof org.bukkit.block.Container)) {
                    m.swingMainHand();
                    eye.breakNaturally(true);
                    b.stuck = 0;
                }
            }
            b.stuck = wall ? b.stuck + 5 : 0;
        }
        if (ground && b.eating == 0) {
            if (b.kit.style == Kits.Style.MACE && b.cooldown == 0 && dist < 6) {
                y = 1.05;
                m.getWorld().playSound(from, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1f, 1f);
                m.getWorld().spawnParticle(Particle.GUST, from, 1);
            } else if (b.kit.style != Kits.Style.MACE && dist < 3.5 && b.cooldown == 4) {
                y = 0.42; // skok pro kriticky zasah
            }
        }
        m.setVelocity(new Vector(move.getX(), y, move.getZ()));

        if (b.eating == 0 && b.cooldown == 0 && m.getEyeLocation().distance(t.getEyeLocation()) < 3.4 && m.hasLineOfSight(t)) {
            hit(b, t, ground);
        }
    }

    private void hit(Bot b, LivingEntity t, boolean ground) {
        Mannequin m = b.entity;
        ItemStack w = m.getEquipment().getItemInMainHand();
        String type = w.getType().name();
        double dmg = 2;
        if (type.endsWith("_SWORD")) dmg = type.startsWith("NETHERITE") ? 8 : type.startsWith("DIAMOND") ? 7 : 6;
        else if (type.endsWith("_AXE")) dmg = type.startsWith("NETHERITE") ? 10 : 9;
        else if (w.getType() == Material.MACE) dmg = 6;
        int sharp = w.getEnchantmentLevel(Enchantment.SHARPNESS);
        if (sharp > 0) dmg += 0.5 * sharp + 0.5;

        double fall = b.peakY - m.getLocation().getY();
        boolean falling = !ground && m.getVelocity().getY() < -0.05;
        if (w.getType() == Material.MACE && falling && fall > 1.5) {
            dmg += 4 * Math.min(fall, 3) + 2 * Math.max(0, Math.min(fall, 8) - 3)
                    + 0.5 * fall * w.getEnchantmentLevel(Enchantment.DENSITY);
            m.getWorld().playSound(t.getLocation(), Sound.ITEM_MACE_SMASH_AIR, 1f, 1f);
            b.peakY = m.getLocation().getY();
        } else if (falling) {
            dmg *= 1.5;
            m.getWorld().spawnParticle(Particle.CRIT, t.getEyeLocation(), 12);
        }
        var strength = m.getPotionEffect(PotionEffectType.STRENGTH);
        if (strength != null) dmg += 3 * (strength.getAmplifier() + 1);
        m.swingMainHand();
        if (b.kit.style == Kits.Style.AXE && t instanceof Player p && p.isBlocking()) p.setCooldown(Material.SHIELD, 100);
        t.damage(dmg, m);
        b.cooldown = switch (b.kit.style) {
            case AXE -> 22;
            case MACE -> 30;
            default -> 12;
        };
    }
}
