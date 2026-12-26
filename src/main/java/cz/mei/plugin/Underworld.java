package cz.mei.plugin;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.noise.SimplexOctaveGenerator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Underworld primo v Netheru (y -512 az 0) se 100 temnymi biomy a vlastnimi strukturami. */
final class Underworld extends BlockPopulator implements Listener {
    private static final int FLOOR = -512;
    private static final int HEIGHT = 768;
    private static final int LOGICAL_HEIGHT = 640;

    private final Main plugin;
    private final NamespacedKey forced;

    Underworld(Main plugin) {
        this.plugin = plugin;
        this.forced = new NamespacedKey(plugin, "forced_adventure");
    }

    void start() {
        World nether = Bukkit.getWorlds().stream()
                .filter(w -> w.getEnvironment() == World.Environment.NETHER)
                .findFirst()
                .orElse(null);
        if (nether == null) {
            plugin.getLogger().warning("Nether neni povoleny, Underworld nepojede.");
            return;
        }
        if (nether.getMinHeight() > FLOOR) {
            installDatapack();
            return;
        }
        nether.getPopulators().add(this);
        Bukkit.getScheduler().runTaskTimer(plugin, this::modes, 10L, 10L);
        plugin.getLogger().info("Underworld aktivni (100 bioma, minHeight=" + nether.getMinHeight() + ").");
    }

    private void installDatapack() {
        String relDim = "data/minecraft/dimension_type/the_nether.json";
        try {
            JsonObject json = new JsonObject();
            json.addProperty("ultrawarm", true);
            json.addProperty("natural", false);
            json.addProperty("coordinate_scale", 8.0);
            json.addProperty("has_skylight", false);
            json.addProperty("has_ceiling", true);
            json.addProperty("ambient_light", 0.08);
            json.addProperty("fixed_time", 18000);
            json.addProperty("monster_spawn_light_level", 7);
            json.addProperty("monster_spawn_block_light_limit", 15);
            json.addProperty("piglin_safe", true);
            json.addProperty("respawn_anchor_works", true);
            json.addProperty("bed_works", false);
            json.addProperty("has_raids", false);
            json.addProperty("min_y", FLOOR);
            json.addProperty("height", HEIGHT);
            json.addProperty("logical_height", LOGICAL_HEIGHT);
            json.addProperty("infiniburn", "#minecraft:infiniburn_nether");
            json.addProperty("effects", "minecraft:the_nether");

            Path pack = Bukkit.getWorlds().get(0).getWorldFolder().toPath()
                    .resolve("datapacks/meiplugin_underworld");
            Files.createDirectories(pack.resolve(relDim).getParent());
            Files.writeString(
                    pack.resolve(relDim),
                    new GsonBuilder().setPrettyPrinting().create().toJson(json),
                    StandardCharsets.UTF_8
            );
            Files.writeString(
                    pack.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":48,\"description\":\"MeiPlugin Underworld 100 Biomes\"}}",
                    StandardCharsets.UTF_8
            );
            plugin.getLogger().warning("UNDERWORLD: datapack nainstalovan. RESTARTUJ server.");
        } catch (IOException e) {
            plugin.getLogger().severe("Datapack se nepodarilo vytvorit: " + e.getMessage());
        }
    }

    boolean canBuild(UUID id) {
        return plugin.getConfig().getStringList("underworld-builders").contains(id.toString());
    }

    void toggleBuilder(UUID id) {
        List<String> list = new ArrayList<>(plugin.getConfig().getStringList("underworld-builders"));
        if (!list.remove(id.toString())) list.add(id.toString());
        plugin.getConfig().set("underworld-builders", list);
        plugin.saveConfig();
    }

    private void modes() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean under = p.getWorld().getEnvironment() == World.Environment.NETHER && p.getLocation().getY() < 0;
            boolean block = under && !p.isOp() && !canBuild(p.getUniqueId());
            var data = p.getPersistentDataContainer();
            if (block && p.getGameMode() == GameMode.SURVIVAL) {
                data.set(forced, PersistentDataType.BYTE, (byte) 1);
                p.setGameMode(GameMode.ADVENTURE);
            } else if (!block && data.has(forced)) {
                data.remove(forced);
                if (p.getGameMode() == GameMode.ADVENTURE) p.setGameMode(GameMode.SURVIVAL);
            }
        }
    }

    @EventHandler
    public void fall(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (p.getWorld().getEnvironment() != World.Environment.NETHER) return;
        if (p.getLocation().getY() >= 0) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && p.getFallDistance() > 80f) {
            e.setCancelled(true);
            p.setFallDistance(0f);
        }
    }

    // ---------- 100 tmavych biomu ----------
    private enum Prop { PILLAR, SPIRE, RIBS, CRYSTAL, LANTERN_ARCH, CRYPT, BRAZIER }

    private record DarkBiome(
            String id,
            Material top,
            Material alt,
            Material accent,
            Prop prop
    ) {}

    private static final List<DarkBiome> BIOMES = buildBiomes();

    private static List<DarkBiome> buildBiomes() {
        Material[] tops = {
                Material.DEEPSLATE_TILES, Material.BLACKSTONE, Material.BASALT, Material.SOUL_SOIL,
                Material.SOUL_SAND, Material.TUFF, Material.SMOOTH_BASALT, Material.COBBLED_DEEPSLATE,
                Material.POLISHED_BLACKSTONE_BRICKS, Material.CRACKED_DEEPSLATE_TILES
        };
        Material[] alts = {
                Material.DEEPSLATE, Material.GRAVEL, Material.MAGMA_BLOCK, Material.OBSIDIAN,
                Material.CRYING_OBSIDIAN, Material.POLISHED_BASALT, Material.CHISELED_DEEPSLATE, Material.CALCITE
        };
        Material[] accents = {
                Material.SOUL_LANTERN, Material.SCULK, Material.AMETHYST_CLUSTER, Material.REDSTONE_LAMP,
                Material.LIME_STAINED_GLASS, Material.PURPLE_STAINED_GLASS, Material.CHAIN, Material.BONE_BLOCK
        };
        String[] prefixes = {
                "Ashen", "Hollow", "Sunken", "Dread", "Obsidian", "Cinder", "Gloom", "Wraith", "Crypt", "Abyssal"
        };
        String[] suffixes = {
                "Mire", "Spire", "Catacombs", "Vault", "Reach", "Fissure", "Choir", "Trench", "Bastion", "Shrine"
        };
        Prop[] props = Prop.values();

        List<DarkBiome> list = new ArrayList<>(100);
        for (int i = 0; i < 100; i++) {
            String name = prefixes[i / 10] + " " + suffixes[i % 10];
            list.add(new DarkBiome(
                    name,
                    tops[i % tops.length],
                    alts[(i * 3) % alts.length],
                    accents[(i * 7) % accents.length],
                    props[(i * 5) % props.length]
            ));
        }
        return List.copyOf(list);
    }

    static DarkBiome biomeAt(long seed, int x, int z) {
        int gx = Math.floorDiv(x, 192);
        int gz = Math.floorDiv(z, 192);
        long h = mix(seed ^ (gx * 341873128712L) ^ (gz * 132897987541L));
        int idx = (int) Math.floorMod(h, BIOMES.size());
        return BIOMES.get(idx);
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    @Override
    public void populate(WorldInfo info, Random r, int cx, int cz, LimitedRegion g) {
        long seed = info.getSeed();
        SimplexOctaveGenerator heightNoise = new SimplexOctaveGenerator(seed, 3);
        heightNoise.setScale(0.012);
        SimplexOctaveGenerator detailNoise = new SimplexOctaveGenerator(seed + 77, 2);
        detailNoise.setScale(0.045);

        int bx = cx * 16;
        int bz = cz * 16;

        for (int x = bx; x < bx + 16; x++) {
            for (int z = bz; z < bz + 16; z++) {
                Landmarks.Site site = Landmarks.at(seed, x, z);
                DarkBiome biome = biomeAt(seed, x, z);
                int h = site != null
                        ? Landmarks.Y
                        : -492 + (int) Math.round(heightNoise.noise(x, z, 0.5, 0.5, true) * 16);
                double d = detailNoise.noise(x, z, 0.5, 0.5, true);

                set(g, x, FLOOR, z, Material.BEDROCK);
                for (int y = FLOOR + 1; y < h; y++) {
                    set(g, x, y, z, y < h - 5 ? Material.DEEPSLATE : biome.alt());
                }
                Material surface = d > 0.25 ? biome.alt() : (d < -0.35 ? Material.BLACKSTONE : biome.top());
                set(g, x, h, z, site != null ? Landmarks.ground(site.type(), x, z) : surface);
            }
        }

        Landmarks.Site site = Landmarks.cell(seed, Math.floorDiv(bx, Landmarks.CELL), Math.floorDiv(bz, Landmarks.CELL));
        if (site != null && Math.hypot(bx + 8 - site.x(), bz + 8 - site.z()) < Landmarks.RADIUS + 24) {
            Landmarks.build(new Landmarks.Brush(g, cx, cz, site), site.type());
            return;
        }

        int x = bx + 4 + r.nextInt(8);
        int z = bz + 4 + r.nextInt(8);
        int y = -492 + (int) Math.round(heightNoise.noise(x, z, 0.5, 0.5, true) * 16) + 1;
        DarkBiome biome = biomeAt(seed, x, z);

        int roll = r.nextInt(100);
        if (roll < 12) {
            customStructure(g, r, biome, x, y, z);
        } else if (roll < 42) {
            prop(g, r, biome, x, y, z);
        }
    }

    private static void prop(LimitedRegion g, Random r, DarkBiome b, int x, int y, int z) {
        switch (b.prop()) {
            case PILLAR -> box(g, x, y - 2, z, x, y + 6 + r.nextInt(8), z, b.alt());
            case SPIRE -> {
                int h = 8 + r.nextInt(12);
                for (int i = 0; i < h; i++) {
                    int w = i < 3 ? 1 : 0;
                    box(g, x - w, y + i, z - w, x + w, y + i, z + w, i % 4 == 0 ? b.accent() : Material.BLACKSTONE);
                }
            }
            case RIBS -> {
                for (int k = -4; k <= 4; k += 4) {
                    box(g, x - 3, y, z + k, x - 3, y + 4, z + k, Material.BONE_BLOCK);
                    box(g, x + 3, y, z + k, x + 3, y + 4, z + k, Material.BONE_BLOCK);
                    box(g, x - 2, y + 5, z + k, x + 2, y + 5, z + k, Material.BONE_BLOCK);
                }
            }
            case CRYSTAL -> {
                box(g, x, y - 1, z, x, y + 5 + r.nextInt(6), z, b.accent());
                set(g, x, y + 1, z, Material.VERDANT_FROGLIGHT);
            }
            case LANTERN_ARCH -> {
                box(g, x - 3, y, z, x - 3, y + 5, z, b.top());
                box(g, x + 3, y, z, x + 3, y + 5, z, b.top());
                box(g, x - 2, y + 6, z, x + 2, y + 6, z, b.top());
                set(g, x, y + 5, z, Material.SOUL_LANTERN);
            }
            case CRYPT -> {
                box(g, x - 2, y - 2, z - 2, x + 2, y, z + 2, b.top());
                set(g, x, y + 1, z, Material.CHEST);
            }
            case BRAZIER -> {
                box(g, x - 1, y, z - 1, x + 1, y, z + 1, Material.POLISHED_BLACKSTONE_BRICKS);
                set(g, x, y + 1, z, Material.SOUL_FIRE);
            }
        }
    }

    /** Vlastni proceduralni struktury vázané na biom. */
    private static void customStructure(LimitedRegion g, Random r, DarkBiome b, int x, int y, int z) {
        int variant = r.nextInt(3);
        if (variant == 0) {
            // Monoliticka brana
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    boolean edge = Math.abs(dx) == 4 || Math.abs(dz) == 4;
                    set(g, x + dx, y - 1, z + dz, b.top());
                    if (edge && (Math.abs(dx) == 4 && Math.abs(dz) == 4 || (dx + dz) % 2 == 0)) {
                        box(g, x + dx, y, z + dz, x + dx, y + 7, z + dz, b.alt());
                        set(g, x + dx, y + 8, z + dz, Material.SOUL_LANTERN);
                    }
                }
            }
        } else if (variant == 1) {
            // Kruhovy oltar s krystalem
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (dx * dx + dz * dz <= 10) set(g, x + dx, y - 1, z + dz, Material.DEEPSLATE_TILES);
                }
            }
            box(g, x, y, z, x, y + 4, z, Material.OBSIDIAN);
            set(g, x, y + 5, z, b.accent());
        } else {
            // Zřícená chodba s řetězy
            box(g, x - 3, y - 1, z - 5, x + 3, y - 1, z + 5, b.top());
            for (int dz = -4; dz <= 4; dz += 4) {
                box(g, x - 3, y, z + dz, x - 3, y + 5, z + dz, b.alt());
                box(g, x + 3, y, z + dz, x + 3, y + 5, z + dz, b.alt());
                box(g, x - 2, y + 6, z + dz, x + 2, y + 6, z + dz, b.top());
                set(g, x, y + 5, z + dz, Material.CHAIN);
            }
        }
    }

    private static void set(LimitedRegion g, int x, int y, int z, Material m) {
        if (g.isInRegion(x, y, z)) g.setType(x, y, z, m);
    }

    private static void box(LimitedRegion g, int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) set(g, x, y, z, m);
    }
}
