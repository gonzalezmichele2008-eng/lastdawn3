package alba;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class UltimaAlba extends JavaPlugin implements Listener {
    static final String[] NOMI = {"Zombie", "Radioattivi", "Alieni"};
    static final String[] BOSS = {"Paziente Zero", "Colosso", "Nave Madre"};
    final Set<UUID> mobs = new HashSet<>();
    final Set<UUID> caduti = new HashSet<>();
    final BossBar barra = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    NamespacedKey idKey, mobKey;
    int livello, ondata, secondi, totale, durata;
    boolean attivo, inOndata;
    UUID boss;
    Location zona, base;
    double vitaBase = 100;
    final BossBar barraBase = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_10);
    final Map<UUID, Long> scatti = new HashMap<>();
    NamespacedKey specKey;
    long orologio;
    Extra extra;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        idKey = new NamespacedKey(this, "id");
        mobKey = new NamespacedKey(this, "mob");
        specKey = new NamespacedKey(this, "spec");
        base = getConfig().getLocation("base");
        vitaBase = getConfig().getDouble("stato.generatore", 100);
        livello = getConfig().getInt("stato.livello", 1);
        ondata = getConfig().getInt("stato.ondata", 1);
        attivo = getConfig().getBoolean("stato.attivo", false);
        secondi = getConfig().getInt("stato.secondi", pausa());
        extra = new Extra(this);
        getServer().getPluginManager().registerEvents(extra, this);
        if (base != null) confine();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
    }

    @Override
    public void onDisable() {
        pulisci();
        salva();
        for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(barra);
    }

    int pausa() { return Math.max(1, getConfig().getInt("minuti-tra-ondate", 20)) * 60; }

    void salva() {
        getConfig().set("stato.livello", livello);
        getConfig().set("stato.ondata", ondata);
        getConfig().set("stato.attivo", attivo);
        getConfig().set("stato.secondi", secondi);
        getConfig().set("stato.generatore", vitaBase);
        getConfig().set("base", base);
        saveConfig();
    }

    // ---------- ciclo principale, una volta al secondo ----------
    void tick() {
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        if (!online.isEmpty()) extra.tick();
        if (!attivo || online.isEmpty()) {
            online.forEach(p -> { p.hideBossBar(barra); p.hideBossBar(barraBase); });
            return;
        }
        atmosfera(inOndata || boss != null);
        effetti();
        difendi();
        if (!attivo) return;
        if (boss != null) {
            mostra("BOSS: " + BOSS[livello - 1], 1f);
            if (++durata % 15 == 0 && mobs.size() < 24 && Bukkit.getEntity(boss) instanceof Mob capo) {
                EntityType[] scorta = {EntityType.HUSK, EntityType.BOGGED, EntityType.VEX};
                for (int i = 0; i < Bukkit.getOnlinePlayers().size(); i++)
                    mobs.add(crea(capo.getLocation(), scorta[livello - 1]).getUniqueId());
            }
            insegui();
        } else if (inOndata) {
            durata++;
            mostra("Livello " + livello + " - Ondata " + ondata + " | Nemici: " + mobs.size(),
                    totale == 0 ? 0f : (float) mobs.size() / totale);
            abilita();
            insegui();
            if (mobs.isEmpty()) fineOndata();
            else if (durata >= 600 && durata % 120 == 0) {
                for (UUID id : mobs) {
                    Entity x = Bukkit.getEntity(id);
                    if (x != null && base != null) x.teleport(fronte(ThreadLocalRandom.current().nextInt(4)));
                }
            }
        } else {
            secondi--;
            mostra(String.format("Prossima ondata (%d) tra %02d:%02d", ondata, secondi / 60, secondi % 60),
                    Math.max(0f, Math.min(1f, (float) secondi / pausa())));
            if (secondi == 60 || secondi == 30) annuncia("Preparati!", "Ondata in " + secondi + " secondi");
            else if (secondi <= 5 && secondi > 0) annuncia(String.valueOf(secondi), "");
            if (secondi <= 0) avvia();
        }
    }

    void mostra(String testo, float progresso) {
        barra.name(Component.text(testo));
        barra.progress(Math.max(0f, Math.min(1f, progresso)));
        Bukkit.getOnlinePlayers().forEach(p -> p.showBossBar(barra));
    }

    void annuncia(String titolo, String sotto) {
        Title t = Title.title(Component.text(titolo, NamedTextColor.RED), Component.text(sotto, NamedTextColor.YELLOW));
        Bukkit.getOnlinePlayers().forEach(p -> p.showTitle(t));
    }

    // ---------- ondate ----------
    void avvia() {
        inOndata = true;
        durata = 0;
        caduti.clear();
        zona = null;
        if (livello == 2) {
            Player a = Bukkit.getOnlinePlayers().iterator().next();
            zona = posizione(a);
            annuncia("Zona contaminata!", "X " + zona.getBlockX() + " Z " + zona.getBlockZ());
        }
        List<Integer> lati = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(lati);
        lati = lati.subList(0, livello + 1);
        String[] punti = {"Est", "Sud", "Ovest", "Nord"};
        Bukkit.broadcast(Component.text("Attacco da: " + String.join(", ", lati.stream().map(l -> punti[l]).toList()),
                NamedTextColor.RED));
        EntityType[][] tipi = {
            {EntityType.HUSK},
            {EntityType.CREEPER, EntityType.SPIDER, EntityType.BOGGED},
            {EntityType.ENDERMAN, EntityType.VEX, EntityType.STRAY}
        };
        for (Player p : Bukkit.getOnlinePlayers()) {
            int quanti = Math.min(18, 5 + ondata + livello * 2);
            for (int i = 0; i < quanti; i++) {
                EntityType tipo = tipi[livello - 1][ThreadLocalRandom.current().nextInt(tipi[livello - 1].length)];
                String spec = null;
                if (ondata >= 2 && (i % 6 == 2 || i % 9 == 4)) {
                    boolean primo = i % 6 == 2;
                    String[][] nomi = {{"Urlatore", "Bestione"}, {"Tossico", "Guaritore"}, {"Saltatore", "Scudato"}};
                    EntityType[][] basi = {{EntityType.HUSK, EntityType.HUSK}, {EntityType.SPIDER, EntityType.BOGGED},
                            {EntityType.ENDERMAN, EntityType.STRAY}};
                    spec = nomi[livello - 1][primo ? 0 : 1];
                    tipo = basi[livello - 1][primo ? 0 : 1];
                }
                Mob m = crea(fronte(lati.get(i % lati.size())), tipo);
                if (spec != null) m.getPersistentDataContainer().set(specKey, PersistentDataType.STRING, spec);
                if ("Bestione".equals(spec)) {
                    potenzia(m, Attribute.SCALE, 1.6);
                    potenzia(m, Attribute.MAX_HEALTH, 3);
                }
                potenzia(m, Attribute.MAX_HEALTH, 1.3 + 0.12 * (ondata - 1));
                potenzia(m, Attribute.ATTACK_DAMAGE, 1.2 + 0.08 * (ondata - 1));
                AttributeInstance vita = m.getAttribute(Attribute.MAX_HEALTH);
                if (vita != null) m.setHealth(vita.getValue());
                if (livello == 1 && i % 5 == 1) potenzia(m, Attribute.MOVEMENT_SPEED, 1.4); // corridore
                if (livello == 1 && i % 7 == 3) m.getEquipment().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
                mobs.add(m.getUniqueId());
                etichetta(m);
            }
        }
        totale = mobs.size();
        extra.inizioOndata();
        annuncia("ONDATA " + ondata, "Livello " + livello + ": " + NOMI[livello - 1]);
    }

    Mob crea(Location dove, EntityType tipo) {
        Mob m = (Mob) dove.getWorld().spawnEntity(dove, tipo);
        m.getPersistentDataContainer().set(mobKey, PersistentDataType.BYTE, (byte) 1);
        m.setPersistent(true);
        m.setRemoveWhenFarAway(false);
        if (m instanceof Zombie z) z.setAdult();
        if (tipo == EntityType.BOGGED || tipo == EntityType.STRAY)
            m.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
        return m;
    }

    Location posizione(Player p) {
        Location c = base != null && base.getWorld().equals(p.getWorld()) ? base.clone() : p.getLocation();
        World w = c.getWorld();
        if (w.getEnvironment() != World.Environment.NORMAL) return c.add(3, 0, 3);
        double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        double r = ThreadLocalRandom.current().nextDouble(14, 26);
        int x = (int) Math.floor(c.getX() + Math.cos(a) * r);
        int z = (int) Math.floor(c.getZ() + Math.sin(a) * r);
        return w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES).getLocation().add(0.5, 1, 0.5);
    }

    Location fronte(int lato) { // 0 est, 1 sud, 2 ovest, 3 nord
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double a = lato * Math.PI / 2 + r.nextDouble(-0.3, 0.3);
        double d = r.nextDouble(30, 40);
        int x = (int) Math.floor(base.getX() + Math.cos(a) * d);
        int z = (int) Math.floor(base.getZ() + Math.sin(a) * d);
        return base.getWorld().getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES).getLocation().add(0.5, 1, 0.5);
    }

    void atmosfera(boolean notte) {
        if (base == null) return;
        World w = base.getWorld();
        w.setTime(notte ? 18000 : Math.max(0, pausa() - secondi) * 12000L / pausa());
        w.setStorm(notte);
        w.setThundering(notte);
        for (Player p : w.getPlayers()) {
            p.setViewDistance(notte ? 5 : w.getViewDistance());
            if (!notte) continue;
            Location l = p.getLocation().add(0, 3, 0);
            p.spawnParticle(Particle.CRIMSON_SPORE, l, 120, 10, 5, 10);
            p.spawnParticle(Particle.WHITE_ASH, l, 120, 10, 5, 10);
            p.spawnParticle(Particle.SNOWFLAKE, l, 60, 10, 5, 10, 0.01);
            p.spawnParticle(Particle.ASH, l, 200, 16, 7, 16);
            p.spawnParticle(Particle.LARGE_SMOKE, l.clone().subtract(0, 2, 0), 12, 14, 1, 14, 0.005);
            p.spawnParticle(Particle.SMALL_FLAME, l, 5, 12, 3, 12, 0.02);
        }
    }

    void confine() { // nessun limite di mappa
        if (base != null) base.getWorld().getWorldBorder().reset();
    }

    void potenzia(Mob m, Attribute a, double per) {
        AttributeInstance i = m.getAttribute(a);
        if (i != null) i.setBaseValue(i.getBaseValue() * per);
    }

    void insegui() {
        Set<UUID> tutti = new HashSet<>(mobs);
        if (boss != null) tutti.add(boss);
        for (UUID id : tutti) {
            if (!(Bukkit.getEntity(id) instanceof Mob m)) continue;
            etichetta(m);
            if (mobs.size() <= 3) m.setGlowing(true); // così trovi gli ultimi
            if (base != null && base.getWorld().equals(m.getWorld())
                    && m.getWorld().getPlayers().stream().noneMatch(p -> p.getGameMode() != GameMode.SPECTATOR
                    && p.getLocation().distanceSquared(m.getLocation()) < 100)) {
                m.setTarget(null);
                if (m instanceof Vex)
                    m.setVelocity(base.toVector().subtract(m.getLocation().toVector()).normalize().multiply(0.3));
                else m.getPathfinder().moveTo(base);
                continue;
            }
            if (m.getTarget() instanceof Player) continue;
            m.getWorld().getPlayers().stream()
                    .filter(p -> p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)
                    .min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(m.getLocation())))
                    .ifPresent(m::setTarget);
        }
    }

    void fineOndata() {
        inOndata = false;
        annuncia("Fine ondata " + ondata, "Sei sopravvissuto!");
        rifornimento();
        ondata++;
        secondi = pausa();
        salva();
        extra.nuovaMissione(null);
    }

    void fallita(String motivo) {
        boolean eraBoss = boss != null;
        pulisci();
        secondi = pausa();
        salva();
        annuncia(motivo, eraBoss ? "Il boss se n'è andato" : "La difficoltà resta invariata");
        if (eraBoss) Bukkit.getOnlinePlayers().iterator().next().getInventory().addItem(chiave(livello));
    }

    void pulisci() {
        List<UUID> tutti = new ArrayList<>(mobs);
        if (boss != null) tutti.add(boss);
        mobs.clear();
        boss = null;
        inOndata = false;
        zona = null;
        for (UUID id : tutti) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
    }

    // ---------- eventi ----------
    @EventHandler
    public void morte(EntityDeathEvent e) {
        UUID id = e.getEntity().getUniqueId();
        if (id.equals(boss)) {
            boss = null;
            vinto();
        } else if (mobs.remove(id) && ThreadLocalRandom.current().nextDouble() < 0.2) {
            e.getDrops().add(materiale(livello));
        }
        if (!e.getEntity().getPersistentDataContainer().has(mobKey)) return;
        if (livello > 1 && ThreadLocalRandom.current().nextDouble() < 0.2) e.getDrops().add(materiale(1));
        if ("Tossico".equals(e.getEntity().getPersistentDataContainer().get(specKey, PersistentDataType.STRING))) {
            AreaEffectCloud n = e.getEntity().getWorld().spawn(e.getEntity().getLocation(), AreaEffectCloud.class);
            n.setRadius(3f);
            n.setDuration(120);
            n.addCustomEffect(new PotionEffect(PotionEffectType.POISON, 80, 0), true);
        }
        Player k = e.getEntity().getKiller();
        if (k != null) uccisione(k);
    }

    @EventHandler
    public void rimosso(EntityRemoveEvent e) {
        if (e.getCause() == EntityRemoveEvent.Cause.UNLOAD || e.getCause() == EntityRemoveEvent.Cause.DEATH) return;
        UUID id = e.getEntity().getUniqueId();
        mobs.remove(id);
        if (id.equals(boss) && isEnabled())
            getServer().getScheduler().runTask(this, () -> { if (id.equals(boss)) fallita("Boss perso"); });
    }

    @EventHandler
    public void caricati(EntitiesLoadEvent e) { // rimuove mob rimasti da ondate vecchie
        for (Entity x : e.getEntities())
            if (x.getPersistentDataContainer().has(mobKey) && !mobs.contains(x.getUniqueId())
                    && !x.getUniqueId().equals(boss)) x.remove();
    }

    @EventHandler
    public void giocatoreMorto(PlayerDeathEvent e) {
        infetta(e.getEntity(), 0);
        azzera(e.getEntity());
        if (!inOndata && boss == null) return;
        caduti.add(e.getEntity().getUniqueId());
        if (Bukkit.getOnlinePlayers().stream().allMatch(p -> caduti.contains(p.getUniqueId())))
            getServer().getScheduler().runTask(this, () -> fallita("Sconfitta"));
    }

    @EventHandler(ignoreCancelled = true)
    public void colpito(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
        if (!d.getPersistentDataContainer().has(mobKey)) return;
        if (livello == 1 && (infezione(p) > 0 || ThreadLocalRandom.current().nextDouble() < 0.25))
            infetta(p, Math.min(100, infezione(p) + 10));
        if (livello == 2 && !"tuta".equals(id(p.getInventory().getChestplate())))
            p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 80, 0));
        if (livello == 3 && !"stivali".equals(id(p.getInventory().getBoots())) && ThreadLocalRandom.current().nextDouble() < 0.2)
            p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 40, 0));
    }

    @EventHandler
    public void usa(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String id = id(e.getItem());
        if (id == null) return;
        Player p = e.getPlayer();
        if (id.equals("cura") || id.equals("medikit")) {
            e.setCancelled(true);
            if (id.equals("cura")) infetta(p, 0);
            else p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 160, 2));
            e.getItem().setAmount(e.getItem().getAmount() - 1);
            p.sendMessage(id.equals("cura") ? "Infezione curata." : "Medikit usato.");
            return;
        }
        if (id.equals("plasma")) {
            e.setCancelled(true);
            Block b = p.getTargetBlockExact(40);
            if (b == null || p.hasCooldown(Material.LIGHTNING_ROD)) return;
            p.setCooldown(Material.LIGHTNING_ROD, 100);
            b.getWorld().strikeLightningEffect(b.getLocation());
            for (Entity x : b.getWorld().getNearbyEntities(b.getLocation(), 4, 4, 4))
                if (x instanceof Mob m) m.damage(14, p);
            return;
        }
        if (!id.matches("chiave\\d")) return;
        e.setCancelled(true);
        if (!attivo || inOndata || boss != null || !id.equals("chiave" + livello)) {
            p.sendMessage("Ora non puoi evocare questo boss (serve il livello giusto, tra un'ondata e l'altra).");
            return;
        }
        int minime = getConfig().getInt("ondate-boss", 8);
        if (ondata <= minime) {
            p.sendMessage("Il boss si può evocare dopo " + minime + " ondate (superate: " + (ondata - 1) + ").");
            return;
        }
        if (livello == 3 && !p.getWorld().getName().equals("alba_pianeta")) {
            p.sendMessage("La Nave Madre è sul pianeta alieno: costruisci la Navicella.");
            return;
        }
        e.getItem().setAmount(e.getItem().getAmount() - 1);
        caduti.clear();
        EntityType[] tipi = {EntityType.HUSK, EntityType.RAVAGER, EntityType.GHAST};
        Location dove = posizione(p);
        if (livello == 3) dove.add(0, 10, 0);
        Mob m = crea(dove, tipi[livello - 1]);
        AttributeInstance vita = m.getAttribute(Attribute.MAX_HEALTH);
        if (vita != null) {
            double hp = Math.min(1024, 75 * livello * Math.max(2, Bukkit.getOnlinePlayers().size()) + 100);
            vita.setBaseValue(hp);
            m.setHealth(hp);
        }
        potenzia(m, Attribute.SCALE, livello == 2 ? 1.5 : 2.5);
        m.setCustomNameVisible(true);
        m.setGlowing(true);
        boss = m.getUniqueId();
        etichetta(m);
        annuncia(BOSS[livello - 1], "è arrivato!");
    }

    void vinto() {
        ItemStack premio = new ItemStack(livello == 1 ? Material.IRON_SWORD : Material.DIAMOND_SWORD);
        ItemMeta meta = premio.getItemMeta();
        meta.displayName(Component.text("Lama dell'Alba " + livello, NamedTextColor.GOLD));
        meta.addEnchant(Enchantment.SHARPNESS, 1 + livello, true);
        premio.setItemMeta(meta);
        Bukkit.getOnlinePlayers().forEach(p -> p.getInventory().addItem(premio.clone())
                .values().forEach(r -> p.getWorld().dropItem(p.getLocation(), r)));
        if (livello == 3) {
            attivo = false;
            atmosfera(false);
            annuncia("VITTORIA!", "Hai salvato il mondo");
            Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(barra));
        } else {
            annuncia("Livello " + livello + " superato!", "Arrivano: " + NOMI[livello]);
            livello++;
            ondata = 1;
            secondi = pausa();
        }
        salva();
    }

    // ---------- vita, infezione, zone, rifornimenti ----------
    void etichetta(Mob m) {
        AttributeInstance a = m.getAttribute(Attribute.MAX_HEALTH);
        if (a == null) return;
        boolean capo = m.getUniqueId().equals(boss);
        int lv = (livello - 1) * 10 + ondata;
        String nome = capo ? BOSS[livello - 1] : m.getPersistentDataContainer().getOrDefault(specKey,
                PersistentDataType.STRING, m.getType().name().toLowerCase(Locale.ROOT));
        m.customName(Component.text("Lv." + lv + " " + nome + " ", capo ? NamedTextColor.DARK_RED : NamedTextColor.YELLOW)
                .append(Component.text("❤ " + (int) Math.ceil(m.getHealth()) + "/" + (int) Math.ceil(a.getValue()), NamedTextColor.RED)));
        m.setCustomNameVisible(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void ferito(EntityDamageEvent e) {
        if (e.getEntity() instanceof Mob m && m.getPersistentDataContainer().has(mobKey))
            getServer().getScheduler().runTask(this, () -> { if (m.isValid()) etichetta(m); });
    }

    @EventHandler(ignoreCancelled = true)
    public void lama(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && e.getEntity() instanceof LivingEntity v
                && "lamarad".equals(id(p.getInventory().getItemInMainHand())))
            v.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
    }

    @EventHandler
    public void granata(ProjectileHitEvent e) {
        if (e.getEntity() instanceof Snowball b && "granata".equals(id(b.getItem()))) {
            Entity chi = b.getShooter() instanceof Entity x ? x : null;
            b.getWorld().createExplosion(b.getLocation(), 3f, false, false, chi);
        }
    }

    int infezione(Player p) {
        return p.getPersistentDataContainer().getOrDefault(idKey, PersistentDataType.INTEGER, 0);
    }

    void infetta(Player p, int quanto) {
        p.getPersistentDataContainer().set(idKey, PersistentDataType.INTEGER, quanto);
    }

    void effetti() {
        if (zona != null)
            zona.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, zona, 150, 5, 1.5, 5);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) continue;
            int i = infezione(p);
            if (i > 0) {
                i = Math.min(100, i + 1);
                infetta(p, i);
                p.sendActionBar(Component.text("Infezione " + i + "%", NamedTextColor.DARK_GREEN));
                if (i == 100) p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0));
            }
            if (zona != null && p.getWorld().equals(zona.getWorld()) && p.getLocation().distance(zona) < 8
                    && !"tuta".equals(id(p.getInventory().getChestplate())))
                p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0));
        }
    }

    void rifornimento() {
        Player p = Bukkit.getOnlinePlayers().iterator().next();
        Block b = posizione(p).getBlock();
        if (!b.getType().isAir()) return;
        b.setType(Material.BARREL);
        Inventory inv = ((Barrel) b.getState()).getInventory();
        inv.addItem(new ItemStack(Material.BREAD, 8), new ItemStack(Material.ARROW, 16),
                new ItemStack(Material.GUNPOWDER, 3), new ItemStack(Material.IRON_INGOT, 4));
        ItemStack[] rari = {new ItemStack(Material.GOLDEN_APPLE), new ItemStack(Material.GOLDEN_CARROT, 2),
                new ItemStack(Material.REDSTONE_BLOCK), new ItemStack(Material.LIGHTNING_ROD),
                new ItemStack(Material.DIAMOND, 2)};
        inv.addItem(rari[ThreadLocalRandom.current().nextInt(rari.length)]);
        Bukkit.broadcast(Component.text("Rifornimento in X " + b.getX() + " Y " + b.getY() + " Z " + b.getZ(), NamedTextColor.AQUA));
    }

    // ---------- generatore ----------
    void difendi() {
        orologio++;
        if (base == null) return;
        if (orologio % 2 == 0) {
            Set<UUID> tutti = new HashSet<>(mobs);
            if (boss != null) tutti.add(boss);
            for (UUID id : tutti) {
                Entity x = Bukkit.getEntity(id);
                if (x != null && x.getWorld().equals(base.getWorld()) && x.getLocation().distance(base) < 3.5)
                    danneggia(id.equals(boss) ? 4 : 0.5);
                if (!attivo) return;
            }
        }
        if (!inOndata && boss == null && orologio % 3 == 0) vitaBase = Math.min(100, vitaBase + 1);
        barraBase.name(Component.text("Generatore " + (int) Math.ceil(vitaBase) + "%"));
        barraBase.progress((float) Math.max(0, vitaBase / 100));
        barraBase.color(vitaBase > 30 ? BossBar.Color.GREEN : BossBar.Color.RED);
        Bukkit.getOnlinePlayers().forEach(p -> p.showBossBar(barraBase));
    }

    void danneggia(double quanto) {
        if (!attivo) return;
        vitaBase -= quanto;
        if (vitaBase > 0) return;
        pulisci();
        attivo = false;
        atmosfera(false);
        extra.missione = null;
        livello = 1;
        ondata = 1;
        secondi = pausa();
        vitaBase = 100;
        getConfig().set("partita", System.currentTimeMillis());
        Bukkit.getOnlinePlayers().forEach(p -> {
            p.getPersistentDataContainer().set(new NamespacedKey(this, "partita"), PersistentDataType.LONG,
                    getConfig().getLong("partita"));
            azzera(p);
            p.hideBossBar(barra);
            p.hideBossBar(barraBase);
        });
        salva();
        annuncia("GAME OVER", "Generatore distrutto: /apo start per ricominciare");
    }

    boolean isBase(Block b) { return base != null && b.getLocation().equals(base); }

    @EventHandler
    public void rotto(BlockBreakEvent e) { if (isBase(e.getBlock())) e.setCancelled(true); }

    @EventHandler
    public void cambiato(EntityChangeBlockEvent e) { if (isBase(e.getBlock())) e.setCancelled(true); }

    @EventHandler
    public void esplosione(EntityExplodeEvent e) {
        e.blockList().removeIf(this::isBase);
        if (base != null && e.getEntity() != null && e.getLocation().getWorld().equals(base.getWorld())
                && e.getLocation().distance(base) < 6
                && (e.getEntity() instanceof Creeper || e.getEntity() instanceof Fireball))
            danneggia(10);
    }

    @EventHandler
    public void ripara(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND
                || !isBase(e.getClickedBlock())) return;
        e.setCancelled(true);
        ItemStack i = e.getItem();
        if (i == null || i.getType() != Material.IRON_INGOT || vitaBase >= 100) return;
        i.setAmount(i.getAmount() - 1);
        vitaBase = Math.min(100, vitaBase + 10);
    }

    // ---------- mob speciali ----------
    void abilita() {
        if (boss != null) return;
        for (UUID id : new ArrayList<>(mobs)) {
            if (!(Bukkit.getEntity(id) instanceof Mob m)) continue;
            String spec = m.getPersistentDataContainer().get(specKey, PersistentDataType.STRING);
            if (spec == null) continue;
            if (spec.equals("Urlatore") && durata % 10 == 0 && mobs.size() < 60) {
                for (int i = 0; i < 2; i++) {
                    mobs.add(crea(m.getLocation(), EntityType.HUSK).getUniqueId());
                    totale++;
                }
            } else if (spec.equals("Guaritore") && durata % 4 == 0) {
                for (Entity x : m.getNearbyEntities(6, 4, 6))
                    if (x instanceof Mob a && mobs.contains(a.getUniqueId()))
                        a.setHealth(Math.min(a.getHealth() + 4, a.getAttribute(Attribute.MAX_HEALTH).getValue()));
            } else if (spec.equals("Saltatore") && durata % 8 == 0 && m.getTarget() instanceof Player p) {
                Location dietro = p.getLocation().subtract(p.getLocation().getDirection().setY(0).multiply(2));
                if (dietro.getBlock().isPassable()) m.teleport(dietro);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void speciali(EntityDamageByEntityEvent e) {
        if ("Scudato".equals(e.getEntity().getPersistentDataContainer().get(specKey, PersistentDataType.STRING)))
            e.setDamage(e.getDamage() * 0.5);
        if (e.getEntity().getUniqueId().equals(boss)) e.setDamage(e.getDamage() * 0.5);
        if (e.getEntity() instanceof Player p
                && "Bestione".equals(e.getDamager().getPersistentDataContainer().get(specKey, PersistentDataType.STRING)))
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
        if (e.getDamager() instanceof Player p)
            e.setDamage(e.getDamage() * (1 + 0.1 * dato(p, "forza")));
    }

    // ---------- abilità del player ----------
    int dato(Player p, String n) {
        return p.getPersistentDataContainer().getOrDefault(new NamespacedKey(this, "s_" + n), PersistentDataType.INTEGER, 0);
    }

    void dato(Player p, String n, int v) {
        p.getPersistentDataContainer().set(new NamespacedKey(this, "s_" + n), PersistentDataType.INTEGER, v);
    }

    void applica(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        if (a != null) a.setBaseValue(20 + 2 * dato(p, "vita"));
        p.setWalkSpeed(0.2f * (1 + 0.06f * dato(p, "velocita")));
    }

    void azzera(Player p) {
        for (String n : List.of("forza", "vita", "velocita", "vampiro", "scatto", "punti", "kill")) dato(p, n, 0);
        applica(p);
    }

    void uccisione(Player p) {
        dato(p, "kill", dato(p, "kill") + 1);
        if (dato(p, "kill") % 10 == 0) {
            dato(p, "punti", dato(p, "punti") + 1);
            p.sendMessage("Nuovo punto abilità! /apo skill");
        }
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        if (a != null && !p.isDead()) p.setHealth(Math.min(a.getValue(), p.getHealth() + dato(p, "vampiro")));
    }

    void skill(Player p, String n) {
        List<String> nomi = List.of("forza", "vita", "velocita", "vampiro", "scatto");
        if (n != null && nomi.contains(n) && dato(p, "punti") > 0 && dato(p, n) < 5) {
            dato(p, n, dato(p, n) + 1);
            dato(p, "punti", dato(p, "punti") - 1);
            applica(p);
        }
        p.sendMessage("Punti: " + dato(p, "punti") + " (usa /apo skill <nome>, massimo 5)");
        String[] info = {"+10% danni", "+1 cuore", "+6% velocità", "cura a ogni uccisione",
                "abbassati e premi F per scattare"};
        for (int i = 0; i < nomi.size(); i++)
            p.sendMessage("- " + nomi.get(i) + " " + dato(p, nomi.get(i)) + "/5: " + info[i]);
    }

    @EventHandler
    public void scatto(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        int lv = dato(p, "scatto");
        if (!p.isSneaking() || lv == 0) return;
        e.setCancelled(true);
        long ora = System.currentTimeMillis();
        if (ora < scatti.getOrDefault(p.getUniqueId(), 0L)) return;
        scatti.put(p.getUniqueId(), ora + (12 - 2 * lv) * 1000L);
        p.setVelocity(p.getLocation().getDirection().multiply(1.3).setY(0.35));
    }

    @EventHandler
    public void entra(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        long partita = getConfig().getLong("partita", 0);
        NamespacedKey k = new NamespacedKey(this, "partita");
        if (p.getPersistentDataContainer().getOrDefault(k, PersistentDataType.LONG, 0L) != partita) azzera(p);
        p.getPersistentDataContainer().set(k, PersistentDataType.LONG, partita);
        applica(p);
        extra.dono(p);
    }

    // ---------- menu ----------
    static final List<String> OGGETTI = List.of("tessuto", "frammento", "circuito", "antidoto", "nucleo",
            "radiofaro", "siringa", "medikit", "granata", "tuta", "lama", "stivali", "plasma");

    ItemStack nuovo(String n) {
        return switch (n) {
            case "tessuto" -> materiale(1);
            case "frammento" -> materiale(2);
            case "circuito" -> materiale(3);
            case "antidoto" -> chiave(1);
            case "nucleo" -> chiave(2);
            case "radiofaro" -> chiave(3);
            case "siringa" -> oggetto(Material.HONEY_BOTTLE, "cura", "Siringa curativa");
            case "medikit" -> oggetto(Material.PAPER, "medikit", "Medikit");
            case "granata" -> oggetto(Material.SNOWBALL, "granata", "Granata");
            case "tuta" -> oggetto(Material.LEATHER_CHESTPLATE, "tuta", "Tuta antiradiazioni");
            case "lama" -> oggetto(Material.IRON_SWORD, "lamarad", "Lama radioattiva");
            case "stivali" -> oggetto(Material.IRON_BOOTS, "stivali", "Stivali antigravità");
            case "plasma" -> oggetto(Material.LIGHTNING_ROD, "plasma", "Bastone al plasma");
            default -> extra.nuovo(n);
        };
    }

    static class Menu implements InventoryHolder {
        final String pagina;
        Inventory inv;
        Menu(String pagina) { this.pagina = pagina; }
        @Override
        public Inventory getInventory() { return inv; }
    }

    void bottone(Menu m, int slot, ItemStack icona, String nome, String azione, String... righe) {
        ItemMeta meta = icona.getItemMeta();
        meta.displayName(Component.text(nome, NamedTextColor.GOLD));
        meta.lore(Arrays.stream(righe).map(r -> Component.text(r, NamedTextColor.GRAY)).toList());
        meta.getPersistentDataContainer().set(new NamespacedKey(this, "azione"), PersistentDataType.STRING, azione);
        icona.setItemMeta(meta);
        m.inv.setItem(slot, icona);
    }

    void bottone(Menu m, int slot, Material icona, String nome, String azione, String... righe) {
        bottone(m, slot, new ItemStack(icona), nome, azione, righe);
    }

    void apri(Player p, String pagina) {
        Menu m = new Menu(pagina);
        m.inv = Bukkit.createInventory(m, 27, Component.text("Ultima Alba"));
        switch (pagina) {
            case "crafting" -> extra.ricette(m, false);
            case "skill" -> {
                String[] nomi = {"forza", "vita", "velocita", "vampiro", "scatto"};
                String[] info = {"+10% danni", "+1 cuore", "+6% velocità", "Cura a ogni uccisione", "Abbassati e premi F"};
                Material[] icone = {Material.IRON_SWORD, Material.GOLDEN_APPLE, Material.FEATHER,
                        Material.REDSTONE, Material.ENDER_PEARL};
                for (int i = 0; i < nomi.length; i++)
                    bottone(m, 11 + i, icone[i], nomi[i] + " " + dato(p, nomi[i]) + "/5", "skill " + nomi[i],
                            info[i], "Punti disponibili: " + dato(p, "punti"), "Clicca per potenziare");
            }
            case "oggetti" -> {
                for (int i = 0; i < OGGETTI.size(); i++)
                    bottone(m, i, nuovo(OGGETTI.get(i)), OGGETTI.get(i), "dai " + OGGETTI.get(i), "Clicca per riceverlo");
            }
            default -> {
                bottone(m, 10, Material.BOOK, "Come si gioca", "aiuto", "Clicca per le istruzioni");
                bottone(m, 12, Material.CLOCK, "Progresso", "stato", "Livello " + livello + "/3, ondata " + ondata,
                        "Generatore " + (int) Math.ceil(vitaBase) + "%");
                bottone(m, 14, Material.CRAFTING_TABLE, "Crafting", "apri crafting");
                bottone(m, 16, Material.NETHER_STAR, "Abilità", "apri skill");
                if (p.isOp()) {
                    bottone(m, 18, Material.LODESTONE, "Piazza generatore", "base");
                    bottone(m, 19, Material.LIME_DYE, "Avvia", "start");
                    bottone(m, 20, Material.RED_DYE, "Ferma", "stop");
                    bottone(m, 21, Material.BELL, "Ondata ora", "ora");
                    bottone(m, 22, Material.CHEST, "Oggetti (admin)", "apri oggetti");
                    bottone(m, 26, Material.TNT, "Azzera tutto", "reset", "Shift + click per confermare");
                }
            }
        }
        if (pagina.equals("home")) {
            bottone(m, 4, extra.nuovo("diario"), "Diario", "diario", "Storia e progresso");
            bottone(m, 6, Material.CHEST_MINECART, "Consegna scorte", "consegna", extra.descrizione());
            if (p.getWorld().getName().startsWith("alba_")) bottone(m, 8, Material.RED_BED, "Torna a casa", "casa");
        }
        if (!pagina.equals("home")) bottone(m, 26, Material.ARROW, "Indietro", "apri home");
        p.openInventory(m.inv);
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getRawSlot() >= 27) return;
        ItemStack i = e.getCurrentItem();
        if (i == null || !i.hasItemMeta()) return;
        String azione = i.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(this, "azione"), PersistentDataType.STRING);
        if (azione == null || azione.isEmpty()) return;
        if (azione.equals("reset") && !e.isShiftClick()) return;
        String[] a = azione.split(" ");
        getServer().getScheduler().runTask(this, () -> {
            if (a[0].equals("apri")) {
                apri(p, a[1]);
                return;
            }
            boolean resta = List.of("skill", "dai", "crea", "potenzia", "inc").contains(a[0]);
            if (!resta) p.closeInventory();
            onCommand(p, null, "apo", a);
            if (a[0].equals("skill") || a[0].equals("dai")) apri(p, m.pagina);
            else if (a[0].equals("potenzia")) extra.mostra(p, "potenzia");
        });
    }

    @EventHandler
    public void trascina(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    // ---------- oggetti e crafting ----------
    ItemStack oggetto(Material m, String id, String nome) {
        ItemStack i = new ItemStack(m);
        ItemMeta meta = i.getItemMeta();
        meta.displayName(Component.text(nome, NamedTextColor.GREEN));
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id);
        meta.setItemModel(new NamespacedKey(this, id));
        i.setItemMeta(meta);
        return i;
    }

    String id(ItemStack i) {
        if (i == null || !i.hasItemMeta()) return null;
        return i.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
    }

    ItemStack materiale(int l) {
        if (l == 1) return oggetto(Material.ROTTEN_FLESH, "mat1", "Tessuto infetto");
        if (l == 2) return oggetto(Material.GLOWSTONE_DUST, "mat2", "Frammento radioattivo");
        return oggetto(Material.PRISMARINE_CRYSTALS, "mat3", "Circuito alieno");
    }

    ItemStack chiave(int l) {
        if (l == 1) return oggetto(Material.HONEY_BOTTLE, "chiave1", "Antidoto sperimentale");
        if (l == 2) return oggetto(Material.NETHER_STAR, "chiave2", "Nucleo instabile");
        return oggetto(Material.RECOVERY_COMPASS, "chiave3", "Radiofaro");
    }

    void ricetta(String nome, ItemStack risultato, int l, int quanti, Material base) {
        ShapelessRecipe r = new ShapelessRecipe(new NamespacedKey(this, nome), risultato);
        for (int i = 0; i < quanti; i++) r.addIngredient(new RecipeChoice.ExactChoice(materiale(l)));
        r.addIngredient(base);
        Bukkit.addRecipe(r);
    }

    // ---------- comando ----------
    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (args.length == 0 && s instanceof Player p) {
            apri(p, "home");
            return true;
        }
        String sub = args.length == 0 ? "aiuto" : args[0].toLowerCase(Locale.ROOT);
        if (extra.comando(s, sub, args)) return true;
        if (List.of("start", "stop", "ora", "reset", "base", "dai").contains(sub) && !s.isOp()) {
            s.sendMessage("Solo un operatore può usare questo comando.");
            return true;
        }
        switch (sub) {
            case "base" -> {
                if (!(s instanceof Player p)) return true;
                if (base != null) base.getBlock().setType(Material.AIR);
                base = p.getLocation().getBlock().getRelative(p.getFacing(), 2).getLocation();
                base.getBlock().setType(Material.LODESTONE);
                vitaBase = 100;
                confine();
                salva();
                s.sendMessage("Generatore piazzato. Difendilo!");
            }
            case "dai" -> {
                ItemStack i = args.length > 1 ? nuovo(args[1].toLowerCase(Locale.ROOT)) : null;
                if (!(s instanceof Player p) || i == null) {
                    s.sendMessage("Uso: /apo dai <" + String.join("|", OGGETTI) + "|" + String.join("|", Extra.NUOVI) + "> [quantità]");
                    return true;
                }
                if (args.length > 2 && args[2].matches("\\d{1,2}")) i.setAmount(Math.max(1, Integer.parseInt(args[2])));
                p.getInventory().addItem(i);
            }
            case "skill" -> {
                if (s instanceof Player p) skill(p, args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : null);
            }
            case "start" -> {
                if (base == null) {
                    s.sendMessage("Prima piazza il generatore con /apo base");
                    return true;
                }
                attivo = true;
                secondi = pausa();
                salva();
                annuncia("ULTIMA ALBA", "Avete un giorno per prepararvi");
                s.sendMessage("Avviato. Controlla che la difficoltà non sia Pacifica.");
            }
            case "stop" -> {
                pulisci();
                attivo = false;
                atmosfera(false);
                salva();
                s.sendMessage("Fermato.");
            }
            case "ora" -> {
                if (attivo && !inOndata && boss == null) secondi = 6;
                s.sendMessage(attivo ? "Ondata in arrivo." : "Prima usa /apo start");
            }
            case "reset" -> {
                pulisci();
                livello = 1;
                ondata = 1;
                attivo = false;
                secondi = pausa();
                salva();
                s.sendMessage("Progresso azzerato.");
            }
            case "stato" -> s.sendMessage("Livello " + livello + "/3 (" + NOMI[livello - 1] + "), ondata " + ondata
                    + ", " + (!attivo ? "fermo" : boss != null ? "boss in corso" : inOndata
                    ? "nemici rimasti: " + mobs.size() : "prossima tra " + secondi / 60 + " min " + secondi % 60 + " s"));
            case "crafting" -> s.sendMessage("Crea il Tavolo Apocalittico (crafting table + 2 ferro + carbone): le ricette sono lì e nel menu /apo.");
            default -> s.sendMessage("""
                    ULTIMA ALBA - Sopravvivi alle ondate, raccogli i materiali lasciati dai mob,
                    crea l'oggetto del boss (tasto destro tra due ondate) e sconfiggilo per salire di livello.
                    Livelli: Zombie, Radioattivi (usa la tuta), Alieni.
                    /apo stato - progresso
                    /apo crafting - ricette
                    /apo skill - abilità (1 punto ogni 10 uccisioni; morendo si azzerano)
                    Generatore: ripara con click destro e un lingotto di ferro
                    /apo base - piazza il generatore (operatori)
                    Operatori: /apo start, stop, ora (ondata subito), reset""");
        }
        return true;
    }
}
