package me.windrise.weapons;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.util.*;

public final class BowCrosshairHandler implements Listener {
    private static final Key CROSSHAIR_FONT = Key.key("windrise", "crosshair");
    private static final Title.Times RETICLE_TIMES = Title.Times.times(
            Duration.ZERO, Duration.ofMillis(450), Duration.ZERO
    );

    private final BossWeaponsPlugin plugin;
    private final WeaponRegistry registry;
    private final Map<UUID, Long> drawStartMs = new HashMap<>();
    private final Set<UUID> playedLockChime = new HashSet<>();
    private final Set<UUID> showingReticle = new HashSet<>();

    public BowCrosshairHandler(BossWeaponsPlugin plugin, WeaponRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
    }

    private static boolean isBedrock(Player p) {
        return p.getUniqueId().toString().startsWith("00000000-0000-0000-");
    }

    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("bow-crosshair.enabled", true)) return;
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.isOnline() || p.isDead()) continue;
                ItemStack held = p.getInventory().getItemInMainHand();
                if (held.getType() != Material.BOW && held.getType() != Material.CROSSBOW) {
                    clear(p);
                    continue;
                }
                BossWeaponProfile prof = registry.match(held);
                if (prof == null) {
                    clear(p);
                    continue;
                }

                Long start = drawStartMs.get(p.getUniqueId());
                if (start == null) {
                    if (showingReticle.remove(p.getUniqueId())) {
                        p.clearTitle();
                    }
                    continue;
                }

                // Auto-clear stuck draw state after 6s or if player released draw
                if (now - start > 6000L || !p.isHandRaised()) {
                    if (now - start > 350L) {
                        clear(p);
                        continue;
                    }
                }

                double pct = Math.min(1.0, (now - start) / 1000.0);
                boolean locked = pct >= 0.90;
                String col = colorFor(prof.bossId());
                String bars = chargeBar(pct, col);
                String label = locked ? col + "&lLOCKED" : "&7" + Math.round(pct * 100) + "%";

                // Java gets the pixel-aligned open-center bitmap reticle directly centered around '+'!
                // Bedrock CANNOT apply Java font ascent offsets, so keep Bedrock's '+' completely clean!
                if (!isBedrock(p)) {
                    String glyph = crosshairChar(prof.bossId(), locked);
                    Component reticle = Component.text(glyph)
                            .font(CROSSHAIR_FONT)
                            .color(NamedTextColor.WHITE);
                    p.showTitle(Title.title(Component.empty(), reticle, RETICLE_TIMES));
                    showingReticle.add(p.getUniqueId());
                }

                // Both Java & Bedrock get the clean bottom charge/lock bar
                p.sendActionBar(plugin.color(bars + " &8| " + label));

                if (locked && playedLockChime.add(p.getUniqueId())) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.35f, 1.8f);
                }
            }
        }, 2L, 2L);
    }

    @EventHandler
    public void onDraw(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action a = event.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack held = event.getPlayer().getInventory().getItemInMainHand();
        if (held.getType() != Material.BOW && held.getType() != Material.CROSSBOW) return;
        if (registry.match(held) == null) return;
        drawStartMs.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());
        playedLockChime.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player p) {
            clear(p);
        }
    }

    @EventHandler
    public void onSwitch(PlayerItemHeldEvent event) {
        clear(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer());
    }

    private void clear(Player p) {
        UUID u = p.getUniqueId();
        drawStartMs.remove(u);
        playedLockChime.remove(u);
        if (showingReticle.remove(u)) {
            p.clearTitle();
        }
    }

    private static String chargeBar(double pct, String col) {
        int total = 5;
        int filled = (int) Math.round(pct * total);
        StringBuilder sb = new StringBuilder(col);
        for (int i = 0; i < filled; i++) sb.append("▰");
        sb.append("&8");
        for (int i = filled; i < total; i++) sb.append("▱");
        return sb.toString();
    }

    private static String colorFor(String bossId) {
        return switch (bossId) {
            case "apollo", "phainon", "theworld", "wally", "kestrel", "kingpompom", "mahoraga", "gerequiem" -> "&e";
            case "gojo", "narwhal", "mih", "d4c", "aizen", "gokuui", "dvalin", "boreas", "zeus", "poseidon", "hades", "paragon", "meta" -> "&b";
            case "raiden", "shouki", "aha", "eskarion", "childe" -> "&d";
            case "knave", "sukuna", "madara", "yabuli", "hoolay", "lucifero", "korrath", "ronova", "argenti", "veyra", "seren" -> "&c";
            case "eroded", "jogo", "signora", "luffy", "killerqueen", "azhdaha" -> "&6";
            case "apep", "aventurine", "hakari", "vaelor" -> "&a";
            default -> "&f";
        };
    }

    // Matches assets/windrise/font/crosshair.json (\uE900..\uE90C aim, \uE910..\uE91C locked)
    private static String crosshairChar(String bossId, boolean locked) {
        int offset = switch (bossId) {
            case "apollo" -> 0;                                        // solar
            case "gojo" -> 1;                                          // infinity
            case "sukuna" -> 2;                                        // shrine
            case "zeus", "shouki", "wally", "raiden" -> 3;             // volt
            case "dvalin", "kestrel" -> 4;                             // gale
            case "apep", "veyra", "argenti" -> 5;                      // floral
            case "eskarion", "narwhal", "meta" -> 6;                   // cosmic
            case "childe", "poseidon" -> 7;                            // hydro
            case "madara", "ronova", "seren" -> 8;                     // crimson
            case "killerqueen", "eroded", "jogo", "signora" -> 9;      // magma
            case "athena", "paragon" -> 10;                            // aegis
            case "aventurine", "hakari", "aha" -> 11;                  // lucky
            default -> 12;                                             // classic
        };
        return String.valueOf((char) ((locked ? 0xE910 : 0xE900) + offset));
    }
}
