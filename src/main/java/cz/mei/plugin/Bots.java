// Mapu si uloz u poli tridy Bots (napr. per-bot batoh/extra loot, pokud ho mas)
private final Map<UUID, List<ItemStack>> botExtraLoot = new ConcurrentHashMap<>();
private final Map<UUID, Long> windChargeCooldown = new ConcurrentHashMap<>();

@EventHandler
public void onBotDeath(EntityDeathEvent e) {
    LivingEntity entity = e.getEntity();
    if (!isBot(entity)) return; // nahrad vlastni kontrolou (PDC tag / Set UUID)

    e.getDrops().clear();
    e.setDroppedExp(Math.max(e.getDroppedExp(), 25));

    World world = entity.getWorld();
    Location loc = entity.getLocation().add(0, 0.5, 0);
    List<ItemStack> toDrop = new ArrayList<>();

    EntityEquipment eq = entity.getEquipment();
    if (eq != null) {
        addIfPresent(toDrop, eq.getHelmet());
        addIfPresent(toDrop, eq.getChestplate());
        addIfPresent(toDrop, eq.getLeggings());
        addIfPresent(toDrop, eq.getBoots());
        addIfPresent(toDrop, eq.getItemInMainHand());
        addIfPresent(toDrop, eq.getItemInOffHand());
        eq.clear();
    }

    List<ItemStack> extra = botExtraLoot.remove(entity.getUniqueId());
    if (extra != null) {
        for (ItemStack item : extra) addIfPresent(toDrop, item);
    }

    for (ItemStack stack : toDrop) {
        world.dropItemNaturally(loc, stack.clone());
    }
    windChargeCooldown.remove(entity.getUniqueId());
}

private static void addIfPresent(List<ItemStack> out, ItemStack item) {
    if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
        out.add(item);
    }
}

private void tickHumanMovementAndMace(LivingEntity bot, LivingEntity target, Plugin plugin) {
    if (!bot.isValid() || bot.isDead() || target == null || !target.isValid()) return;

    Location bLoc = bot.getLocation();
    Location tLoc = target.getLocation();
    double dist = bLoc.distance(tLoc);

    Vector toTarget = tLoc.toVector().subtract(bLoc.toVector());
    Vector flatDir = new Vector(toTarget.getX(), 0, toTarget.getZ());
    if (flatDir.lengthSquared() < 0.0001) flatDir = new Vector(0, 0, 1);
    flatDir.normalize();

    // Kolmy vektor pro strafovani (strida se podle casu)
    double strafeSign = ((Bukkit.getCurrentTick() / 25) % 2 == 0) ? 1.0 : -1.0;
    Vector strafe = new Vector(-flatDir.getZ() * strafeSign, 0, flatDir.getX() * strafeSign);

    Vector move = flatDir.clone().multiply(dist > 4.0 ? 0.34 : 0.16)
            .add(strafe.multiply(dist < 10.0 ? 0.22 : 0.06));
    move.setY(bot.getVelocity().getY());

    // Pohled na hrace (yaw + pitch)
    Location look = bLoc.clone().setDirection(toTarget.normalize());
    bot.setRotation(look.getYaw(), look.getPitch());

    if (bot.isOnGround() && (dist > 6.5 || (Bukkit.getCurrentTick() % 18 == 0 && Math.random() < 0.35))) {
        move.setY(0.44);
    }
    bot.setVelocity(move);

    // Mace + WindCharge kombo ve stredni vzdalenosti
    long now = System.currentTimeMillis();
    long cd = windChargeCooldown.getOrDefault(bot.getUniqueId(), 0L);
    if (dist >= 3.5 && dist <= 9.5 && bot.isOnGround() && now >= cd) {
        windChargeCooldown.put(bot.getUniqueId(), now + 5500L);
        performWindChargeSmash(bot, target, plugin);
    }
}

private void performWindChargeSmash(LivingEntity bot, LivingEntity target, Plugin plugin) {
    // 1. Podivat se dolu a hodit WindCharge
    Location down = bot.getLocation().clone();
    down.setPitch(88f);
    bot.teleport(down);

    bot.launchProjectile(WindCharge.class);
    bot.getWorld().playSound(down, Sound.ENTITY_WIND_CHARGE_THROW, 1.2f, 1.0f);

    // 2. Po vyneseni prepnout na Mace a udelat smash na cil
    Bukkit.getScheduler().runTaskLater(plugin, () -> {
        if (!bot.isValid() || bot.isDead() || !target.isValid()) return;

        EntityEquipment eq = bot.getEquipment();
        if (eq != null) {
            eq.setItemInMainHand(new ItemStack(Material.MACE));
        }

        double fallDist = Math.max(1.5, bot.getFallDistance());
        Vector dir = target.getLocation().toVector().subtract(bot.getLocation().toVector()).normalize();
        Location aim = bot.getLocation().clone().setDirection(dir);
        bot.teleport(aim);

        double bonus = Math.min(14.0, fallDist * 1.6);
        target.damage(7.0 + bonus, bot);
        target.setVelocity(dir.multiply(0.65).setY(0.35));

        Location hitLoc = target.getLocation().add(0, 0.2, 0);
        bot.getWorld().playSound(
                hitLoc,
                fallDist > 3.0 ? Sound.ENTITY_MACE_SMASH_GROUND_HEAVY : Sound.ENTITY_MACE_SMASH_GROUND,
                1.4f,
                1.0f
        );
        bot.getWorld().spawnParticle(Particle.CLOUD, hitLoc, 22, 0.8, 0.2, 0.8, 0.08);
        bot.setFallDistance(0f);
    }, 8L);
}
