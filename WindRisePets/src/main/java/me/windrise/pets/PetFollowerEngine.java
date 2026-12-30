package me.windrise.pets;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;

public final class PetFollowerEngine implements Listener {
    private final WindRisePetsPlugin plugin;
    private final NamespacedKey petEntityKey;
    private final NamespacedKey hpModKey;
    private final Map<UUID, ItemDisplay> followers = new HashMap<>();

    public PetFollowerEngine(WindRisePetsPlugin plugin) {
        this.plugin = plugin;
        this.petEntityKey = new NamespacedKey(plugin, "pet_owner");
        this.hpModKey = new NamespacedKey(plugin, "pet_hp_bonus");
    }

    public ItemStack createPetModelItem(PetDefinition def) {
        // Material.PAPER (non-block item) renders 100% reliably on BOTH Java (3D voxel) & Bedrock/Geyser!
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(def.rarity().color + def.displayName()));
            try {
                meta.setItemModel(new NamespacedKey("windrise", "pet_" + def.id()));
            } catch (Throwable ignored) {
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public void summon(Player p, PetDefinition def) {
        dismiss(p);
        if (def == null || !p.isOnline() || p.isDead()) return;
        int lvl = Math.max(1, plugin.data().getPetLevel(p.getUniqueId(), def.id()));
        Location spawn = desiredPos(p, def, 0L);

        ItemDisplay display = spawn.getWorld().spawn(spawn, ItemDisplay.class, d -> {
            d.setItemStack(createPetModelItem(def));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setInterpolationDuration(2);
            d.setTeleportDuration(2);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.customName(Component.text(def.rarity().color + "✦ " + def.displayName() + " §7Lv." + lvl));
            d.setCustomNameVisible(true);
            d.getPersistentDataContainer().set(petEntityKey, PersistentDataType.STRING, p.getUniqueId().toString());
        });
        followers.put(p.getUniqueId(), display);
        updateHealthBonus(p, def, lvl);
    }

    public void dismiss(Player p) {
        ItemDisplay old = followers.remove(p.getUniqueId());
        if (old != null && old.isValid()) old.remove();
        clearHealthBonus(p);
    }

    public void refreshFor(Player p) {
        String id = plugin.data().getActivePetId(p.getUniqueId());
        if (id == null) {
            dismiss(p);
            return;
        }
        PetDefinition def = plugin.registry().get(id);
        if (def == null || plugin.data().getPetLevel(p.getUniqueId(), id) <= 0) {
            dismiss(p);
            return;
        }
        summon(p, def);
    }

    public void startTasks() {
        // 2-tick smooth companion follow & bobbing loop
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long tick = System.currentTimeMillis() / 50L;
            var it = followers.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                Player p = Bukkit.getPlayer(e.getKey());
                ItemDisplay disp = e.getValue();
                if (p == null || !p.isOnline() || p.isDead()) {
                    if (disp != null && disp.isValid()) disp.remove();
                    it.remove();
                    continue;
                }
                String activeId = plugin.data().getActivePetId(p.getUniqueId());
                PetDefinition def = plugin.registry().get(activeId);
                if (def == null || disp == null || !disp.isValid()) {
                    if (disp != null && disp.isValid()) disp.remove();
                    it.remove();
                    continue;
                }
                Location target = desiredPos(p, def, tick);
                if (!disp.getWorld().equals(target.getWorld()) || disp.getLocation().distanceSquared(target) > 196.0) {
                    disp.teleport(target);
                } else {
                    Vector cur = disp.getLocation().toVector();
                    Vector nxt = cur.add(target.toVector().subtract(cur).multiply(0.32));
                    Location lerp = new Location(target.getWorld(), nxt.getX(), nxt.getY(), nxt.getZ(), target.getYaw(), 0f);
                    disp.teleport(lerp);
                }

                if (def.flying() && tick % 10 == 0) {
                    Particle pt = def.rarity() == PetRarity.MYTHIC ? Particle.END_ROD : Particle.ENCHANT;
                    disp.getWorld().spawnParticle(pt, disp.getLocation().add(0, 0.25, 0), 1, 0.15, 0.15, 0.15, 0.01);
                }
            }
        }, 2L, 2L);

        // 40-tick buff perk loop
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.isOnline() || p.isDead()) continue;
                String activeId = plugin.data().getActivePetId(p.getUniqueId());
                if (activeId == null) {
                    clearHealthBonus(p);
                    continue;
                }
                PetDefinition def = plugin.registry().get(activeId);
                int lvl = plugin.data().getPetLevel(p.getUniqueId(), activeId);
                if (def == null || lvl <= 0) {
                    clearHealthBonus(p);
                    continue;
                }
                if (!followers.containsKey(p.getUniqueId())) summon(p, def);
                updateHealthBonus(p, def, lvl);
                for (PetDefinition.EffectBuff buff : def.buffs()) {
                    int dur = buff.type().equals(PotionEffectType.NIGHT_VISION) ? 260 : 80;
                    p.addPotionEffect(new PotionEffect(buff.type(), dur, buff.amplifier(), true, false, true));
                }
            }
        }, 40L, 40L);
    }

    private Location desiredPos(Player p, PetDefinition def, long tick) {
        Location base = p.getLocation();
        float yawRad = (float) Math.toRadians(base.getYaw());
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double backX = Math.sin(yawRad);
        double backZ = -Math.cos(yawRad);
        double bob = def.flying() ? (1.45 + Math.sin(tick * 0.18) * 0.22) : (0.55 + Math.abs(Math.sin(tick * 0.22)) * 0.16);
        return new Location(
                base.getWorld(),
                base.getX() + rightX * 1.15 + backX * 0.85,
                base.getY() + bob,
                base.getZ() + rightZ * 1.15 + backZ * 0.85,
                base.getYaw(),
                0f
        );
    }

    private void updateHealthBonus(Player p, PetDefinition def, int lvl) {
        clearHealthBonus(p);
        double perLv = def.rarity() == PetRarity.MYTHIC ? 2.0 : 1.0;
        double totalHp = def.bonusHealth() + Math.max(0, lvl - 1) * perLv;
        if (totalHp <= 0.0) return;
        AttributeInstance inst = p.getAttribute(Attribute.MAX_HEALTH);
        if (inst != null) {
            inst.addModifier(new AttributeModifier(hpModKey, totalHp, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    public void clearHealthBonus(Player p) {
        AttributeInstance inst = p.getAttribute(Attribute.MAX_HEALTH);
        if (inst == null) return;
        for (AttributeModifier mod : new ArrayList<>(inst.getModifiers())) {
            if (mod.getKey().equals(hpModKey)) inst.removeModifier(mod);
        }
    }

    public void cleanupAll() {
        for (ItemDisplay d : followers.values()) {
            if (d != null && d.isValid()) d.remove();
        }
        followers.clear();
        for (Player p : Bukkit.getOnlinePlayers()) clearHealthBonus(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshFor(event.getPlayer()), 25L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        dismiss(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        ItemDisplay old = followers.remove(event.getEntity().getUniqueId());
        if (old != null && old.isValid()) old.remove();
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        for (Entity e : event.getChunk().getEntities()) {
            if (e instanceof ItemDisplay || e instanceof ArmorStand) {
                String ownerStr = e.getPersistentDataContainer().get(petEntityKey, PersistentDataType.STRING);
                if (ownerStr != null) {
                    try {
                        Player p = Bukkit.getPlayer(UUID.fromString(ownerStr));
                        if (p == null || !e.equals(followers.get(p.getUniqueId()))) {
                            e.remove();
                        }
                    } catch (IllegalArgumentException ignored) {
                        e.remove();
                    }
                }
            }
        }
    }
}
