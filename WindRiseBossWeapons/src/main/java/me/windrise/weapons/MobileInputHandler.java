package me.windrise.weapons;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class MobileInputHandler implements Listener {
    private final BossWeaponsPlugin plugin;
    private final WeaponRegistry registry;
    private final SkillExecutor skills;
    private final Set<UUID> mobileMode = new HashSet<>();
    private final Map<UUID, Long> lastUseTapMs = new HashMap<>();
    private final File dataFile;

    public MobileInputHandler(BossWeaponsPlugin plugin, WeaponRegistry registry, SkillExecutor skills) {
        this.plugin = plugin;
        this.registry = registry;
        this.skills = skills;
        this.dataFile = new File(plugin.getDataFolder(), "players.yml");
        load();
    }

    public boolean isMobile(Player p) {
        if (mobileMode.contains(p.getUniqueId())) return true;
        return plugin.getConfig().getBoolean("mobile.auto-detect-bedrock", true)
                && p.getUniqueId().toString().startsWith("00000000-0000-0000-");
    }

    public boolean toggleMobile(Player p) {
        UUID u = p.getUniqueId();
        boolean now;
        if (mobileMode.contains(u)) {
            mobileMode.remove(u);
            now = false;
        } else {
            mobileMode.add(u);
            now = true;
        }
        save();
        return now;
    }

    public void startHudTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("mobile.actionbar-hud", true)) return;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.isOnline() || p.isDead()) continue;
                BossWeaponProfile prof = registry.match(p.getInventory().getItemInMainHand());
                if (prof == null) continue;
                long uCd = skills.getRemainingSec(p.getUniqueId(), prof.bossId() + ":use");
                long ultCd = skills.getRemainingSec(p.getUniqueId(), prof.bossId() + ":ult");
                String uTxt = uCd == 0 ? "&a[Use] READY" : "&e[Use] " + uCd + "s";
                String ultTxt = ultCd == 0 ? "&d[Ult] READY" : "&7[Ult] " + ultCd + "s";
                String hint = isMobile(p) ? " &8(2x-Tap / /skill)" : "";
                p.sendActionBar(plugin.color(uTxt + " &8| " + ultTxt + hint));
            }
        }, 12L, 12L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player p = event.getPlayer();
        ItemStack held = p.getInventory().getItemInMainHand();
        BossWeaponProfile prof = registry.match(held);
        if (prof == null) return;

        // Avoid interfering with opening chests/doors/buttons/signs when clicking a block directly
        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null && event.getClickedBlock().getType().isInteractable()) {
            return;
        }

        // Bows shoot natively; Ultimate still works via Shift+Use, Offhand(F), or /skill
        if (held.getType() == org.bukkit.Material.BOW || held.getType() == org.bukkit.Material.CROSSBOW) {
            if (p.isSneaking()) {
                event.setCancelled(true);
                skills.castUltimate(p, prof);
            }
            return;
        }

        event.setCancelled(true);
        if (p.isSneaking()) {
            skills.castUltimate(p, prof);
            return;
        }

        long now = System.currentTimeMillis();
        long window = plugin.getConfig().getLong("mobile.double-tap-window-ms", 400L);
        long prev = lastUseTapMs.getOrDefault(p.getUniqueId(), 0L);
        if (isMobile(p) && (now - prev) <= window) {
            lastUseTapMs.remove(p.getUniqueId());
            skills.castUltimate(p, prof);
            return;
        }
        lastUseTapMs.put(p.getUniqueId(), now);
        skills.castPrimary(p, prof);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (!plugin.getConfig().getBoolean("mobile.offhand-swap-ult", true)) return;
        Player p = event.getPlayer();
        BossWeaponProfile prof = registry.match(p.getInventory().getItemInMainHand());
        if (prof == null) return;
        event.setCancelled(true);
        skills.castUltimate(p, prof);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastUseTapMs.remove(event.getPlayer().getUniqueId());
    }

    private void load() {
        if (!dataFile.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        for (String s : yml.getStringList("mobile-mode")) {
            try { mobileMode.add(UUID.fromString(s)); } catch (IllegalArgumentException ignored) {}
        }
    }

    private void save() {
        plugin.getDataFolder().mkdirs();
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("mobile-mode", mobileMode.stream().map(UUID::toString).toList());
        try { yml.save(dataFile); } catch (IOException ignored) {}
    }
}
