package me.windrise.weapons;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Vector;

import java.util.*;

public final class BossVisualHelper implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final BossWeaponsPlugin plugin;
    private final WeaponRegistry registry;
    private final NamespacedKey proxyKey;
    private final NamespacedKey wrBossKey;
    private final Map<UUID, ArmorStand> proxies = new HashMap<>();
    private final Map<String, String> nameKeywords = new LinkedHashMap<>();

    public BossVisualHelper(BossWeaponsPlugin plugin, WeaponRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
        this.proxyKey = new NamespacedKey(plugin, "visual_proxy");
        this.wrBossKey = NamespacedKey.fromString("windrisebosses:wrboss_id");
        initKeywords();
    }

    private void initKeywords() {
        // Ordered longest/most specific first so Harbinger/Meta/Mahoraga/WindRise bosses always resolve cleanly
        nameKeywords.put("matrix of eternally transcendent algorithms", "meta");
        nameKeywords.put("m.e.t.a.", "meta");
        nameKeywords.put("lord of eroded primal fire", "eroded");
        nameKeywords.put("all-devouring narwhal", "narwhal");
        nameKeywords.put("guardian of apep", "apep");
        nameKeywords.put("gold experience requiem", "gerequiem");
        nameKeywords.put("made in heaven", "mih");
        nameKeywords.put("wonder of you", "woy");
        nameKeywords.put("ultra instinct", "gokuui");
        nameKeywords.put("absolute virtue", "paragon");
        nameKeywords.put("shouki no kami", "shouki");
        nameKeywords.put("stormterror dvalin", "dvalin");
        nameKeywords.put("lupus boreas", "boreas");
        nameKeywords.put("king pom-pom", "kingpompom");
        nameKeywords.put("killer queen", "killerqueen");
        nameKeywords.put("doctor doom", "vaelor");
        nameKeywords.put("el silbón", "silbon");
        nameKeywords.put("el silbon", "silbon");
        nameKeywords.put("the world", "theworld");
        nameKeywords.put("dottore", "dottore");
        nameKeywords.put("childe", "childe");
        nameKeywords.put("tartaglia", "childe");
        nameKeywords.put("signora", "signora");
        nameKeywords.put("arlecchino", "knave");
        nameKeywords.put("the knave", "knave");
        nameKeywords.put("raiden", "raiden");
        nameKeywords.put("ronova", "ronova");
        nameKeywords.put("dvalin", "dvalin");
        nameKeywords.put("boreas", "boreas");
        nameKeywords.put("azhdaha", "azhdaha");
        nameKeywords.put("apep", "apep");
        nameKeywords.put("narwhal", "narwhal");
        nameKeywords.put("eroded", "eroded");
        nameKeywords.put("phainon", "phainon");
        nameKeywords.put("aventurine", "aventurine");
        nameKeywords.put("hoolay", "hoolay");
        nameKeywords.put("argenti", "argenti");
        nameKeywords.put("pom-pom", "kingpompom");
        nameKeywords.put("yabuli", "yabuli");
        nameKeywords.put("sukuna", "sukuna");
        nameKeywords.put("gojo", "gojo");
        nameKeywords.put("jogo", "jogo");
        nameKeywords.put("hakari", "hakari");
        nameKeywords.put("madara", "madara");
        nameKeywords.put("d4c", "d4c");
        nameKeywords.put("luffy", "luffy");
        nameKeywords.put("pain", "seren");
        nameKeywords.put("seren", "seren");
        nameKeywords.put("aizen", "aizen");
        nameKeywords.put("goku", "gokuui");
        nameKeywords.put("lucifero", "lucifero");
        nameKeywords.put("thanos", "malgrath");
        nameKeywords.put("malgrath", "malgrath");
        nameKeywords.put("invincible", "kestrel");
        nameKeywords.put("kestrel", "kestrel");
        nameKeywords.put("thragg", "korrath");
        nameKeywords.put("korrath", "korrath");
        nameKeywords.put("wally", "wally");
        nameKeywords.put("zeus", "zeus");
        nameKeywords.put("poseidon", "poseidon");
        nameKeywords.put("hades", "hades");
        nameKeywords.put("athena", "athena");
        nameKeywords.put("apollo", "apollo");
        nameKeywords.put("radahn", "eskarion");
        nameKeywords.put("eskarion", "eskarion");
        nameKeywords.put("malenia", "veyra");
        nameKeywords.put("veyra", "veyra");
        nameKeywords.put("mahoraga", "mahoraga");
        nameKeywords.put("krampus", "krampus");
        nameKeywords.put("aha", "aha");
        nameKeywords.put("paragon", "paragon");
        nameKeywords.put("vaelor", "vaelor");
    }

    public String identifyBossId(LivingEntity mob) {
        if (mob == null || mob instanceof Player || mob instanceof ArmorStand) return null;

        // 1. Equipped WindRise armor model
        EntityEquipment eq = mob.getEquipment();
        if (eq != null) {
            for (ItemStack it : new ItemStack[]{eq.getHelmet(), eq.getChestplate(), eq.getLeggings(), eq.getBoots()}) {
                String k = windRiseModelKey(it);
                if (k != null) return k;
            }
        }

        // 2. WindRiseBosses PDC
        if (wrBossKey != null) {
            String id = mob.getPersistentDataContainer().get(wrBossKey, PersistentDataType.STRING);
            if (id != null && !id.isBlank()) return id.toLowerCase(Locale.ROOT);
        }

        // 3. Plain custom name keyword match (catches Illagers/Pillagers even with zero armor!)
        if (mob.customName() != null) {
            String plain = PLAIN.serialize(mob.customName()).toLowerCase(Locale.ROOT);
            for (var e : nameKeywords.entrySet()) {
                String kw = e.getKey();
                if (kw.equals("aha") || kw.equals("pain")) {
                    if (plain.matches(".*\\b" + kw + "\\b.*")) return e.getValue();
                } else if (plain.contains(kw)) {
                    return e.getValue();
                }
            }
        }
        return null;
    }

    public void startSyncTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (proxies.isEmpty()) return;
            long tick = System.currentTimeMillis() / 50L;
            var it = proxies.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                Entity ent = Bukkit.getEntity(e.getKey());
                ArmorStand stand = e.getValue();
                if (!(ent instanceof LivingEntity mob) || !mob.isValid() || mob.isDead() || stand == null || !stand.isValid()) {
                    if (stand != null && stand.isValid()) stand.remove();
                    it.remove();
                    continue;
                }
                if (!mob.isInvisible()) mob.setInvisible(true);
                Location loc = mob.getLocation();
                stand.teleport(loc);

                // Smooth head pitch & walk cycle swing matching boss velocity
                float pitchRad = (float) Math.toRadians(Math.max(-45f, Math.min(45f, loc.getPitch())));
                stand.setHeadPose(new EulerAngle(pitchRad, 0, 0));

                Vector vel = mob.getVelocity();
                double hSpeed = Math.sqrt(vel.getX() * vel.getX() + vel.getZ() * vel.getZ());
                if (hSpeed > 0.04) {
                    double swing = Math.sin(tick * 0.45) * Math.min(0.65, hSpeed * 4.0);
                    stand.setRightArmPose(new EulerAngle(-swing, 0, 0));
                    stand.setLeftArmPose(new EulerAngle(swing, 0, 0));
                    stand.setRightLegPose(new EulerAngle(swing * 0.85, 0, 0));
                    stand.setLeftLegPose(new EulerAngle(-swing * 0.85, 0, 0));
                } else {
                    stand.setRightArmPose(new EulerAngle(-0.08, 0, 0.05));
                    stand.setLeftArmPose(new EulerAngle(0.08, 0, -0.05));
                    stand.setRightLegPose(EulerAngle.ZERO);
                    stand.setLeftLegPose(EulerAngle.ZERO);
                }

                // Mirror main-hand boss weapon on proxy
                EntityEquipment meq = mob.getEquipment();
                EntityEquipment seq = stand.getEquipment();
                if (meq != null && seq != null) {
                    seq.setItemInMainHand(meq.getItemInMainHand());
                    seq.setItemInOffHand(meq.getItemInOffHand());
                }
            }
        }, 1L, 1L);
    }

    public void cleanupAll() {
        for (ArmorStand st : proxies.values()) {
            if (st != null && st.isValid()) st.remove();
        }
        proxies.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (!plugin.getConfig().getBoolean("boss-visuals.hide-mob-body", true)) return;
        LivingEntity mob = event.getEntity();
        if (mob instanceof Player || mob instanceof ArmorStand) return;

        // Delay 3 ticks so boss plugins finish naming & equipping
        Bukkit.getScheduler().runTaskLater(plugin, () -> applyVisual(mob), 3L);
    }

    public void applyVisual(LivingEntity mob) {
        if (!mob.isValid() || mob.isDead()) return;
        String bossId = identifyBossId(mob);
        if (bossId == null) return;

        // El Silbón & Krampus keep their own custom hats/outfits
        boolean skipAutoArmor = bossId.equals("silbon") || bossId.equals("krampus");

        if (mob instanceof Illager || mob instanceof Witch) {
            // Minecraft NEVER renders armor on Pillagers/Vindicators/Evokers/Witches!
            // Hide the mob body completely and attach a full-skin ArmorStand proxy.
            mob.setInvisible(true);
            attachOrUpdateProxy(mob, bossId);
            return;
        }

        // Regular armor-rendering humanoids (Zombie, Skeleton, WitherSkeleton, PiglinBrute, etc.)
        EntityEquipment eq = mob.getEquipment();
        if (eq != null && !skipAutoArmor) {
            if (windRiseModelKey(eq.getHelmet()) == null) eq.setHelmet(skinPiece(Material.NETHERITE_HELMET, EquipmentSlot.HEAD, bossId));
            if (windRiseModelKey(eq.getChestplate()) == null) eq.setChestplate(skinPiece(Material.NETHERITE_CHESTPLATE, EquipmentSlot.CHEST, bossId));
            if (windRiseModelKey(eq.getLeggings()) == null) eq.setLeggings(skinPiece(Material.NETHERITE_LEGGINGS, EquipmentSlot.LEGS, bossId));
            if (windRiseModelKey(eq.getBoots()) == null) eq.setBoots(skinPiece(Material.NETHERITE_BOOTS, EquipmentSlot.FEET, bossId));
            eq.setHelmetDropChance(0f);
            eq.setChestplateDropChance(0f);
            eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f);
        }
        if (eq != null && windRiseModelKey(eq.getHelmet()) != null && windRiseModelKey(eq.getChestplate()) != null) {
            mob.setInvisible(true);
        }
    }

    private void attachOrUpdateProxy(LivingEntity mob, String bossId) {
        ArmorStand existing = proxies.get(mob.getUniqueId());
        if (existing != null && existing.isValid()) return;

        Location loc = mob.getLocation();
        double scale = 1.0;
        AttributeInstance mobScale = mob.getAttribute(Attribute.SCALE);
        if (mobScale != null) scale = mobScale.getValue();
        final double finalScale = scale;

        ArmorStand stand = loc.getWorld().spawn(loc, ArmorStand.class, st -> {
            st.setInvisible(true);
            st.setBasePlate(false);
            st.setArms(true);
            st.setGravity(false);
            st.setInvulnerable(true);
            st.setMarker(true);
            st.setSilent(true);
            st.setPersistent(false);
            st.setCanPickupItems(false);
            AttributeInstance stScale = st.getAttribute(Attribute.SCALE);
            if (stScale != null) stScale.setBaseValue(finalScale);

            EntityEquipment seq = st.getEquipment();
            if (seq != null) {
                seq.setHelmet(skinPiece(Material.NETHERITE_HELMET, EquipmentSlot.HEAD, bossId));
                seq.setChestplate(skinPiece(Material.NETHERITE_CHESTPLATE, EquipmentSlot.CHEST, bossId));
                seq.setLeggings(skinPiece(Material.NETHERITE_LEGGINGS, EquipmentSlot.LEGS, bossId));
                seq.setBoots(skinPiece(Material.NETHERITE_BOOTS, EquipmentSlot.FEET, bossId));
                EntityEquipment meq = mob.getEquipment();
                if (meq != null) {
                    seq.setItemInMainHand(meq.getItemInMainHand());
                    seq.setItemInOffHand(meq.getItemInOffHand());
                }
            }
            st.getPersistentDataContainer().set(proxyKey, PersistentDataType.STRING, mob.getUniqueId().toString());
        });
        proxies.put(mob.getUniqueId(), stand);
    }

    private static ItemStack skinPiece(Material mat, EquipmentSlot slot, String bossId) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            try {
                EquippableComponent eq = meta.getEquippable();
                eq.setSlot(slot);
                eq.setModel(new NamespacedKey("windrise", bossId));
                meta.setEquippable(eq);
            } catch (Throwable ignored) {
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static String windRiseModelKey(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        try {
            if (meta.hasEquippable()) {
                EquippableComponent comp = meta.getEquippable();
                if (comp.getModel() != null && "windrise".equals(comp.getModel().getNamespace())) {
                    return comp.getModel().getKey().toLowerCase(Locale.ROOT);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        ArmorStand stand = proxies.remove(event.getEntity().getUniqueId());
        if (stand != null && stand.isValid()) stand.remove();
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        for (Entity e : chunk.getEntities()) {
            if (e instanceof ArmorStand st) {
                String parentId = st.getPersistentDataContainer().get(proxyKey, PersistentDataType.STRING);
                if (parentId != null) {
                    try {
                        Entity parent = Bukkit.getEntity(UUID.fromString(parentId));
                        if (parent == null || !parent.isValid() || parent.isDead()) {
                            st.remove();
                        }
                    } catch (IllegalArgumentException ignored) {
                        st.remove();
                    }
                }
            }
        }
    }
}
