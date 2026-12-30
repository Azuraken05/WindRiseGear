package me.windrise.worldevents;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class FishingManager implements Listener {
    private static final DecimalFormat W_FMT = new DecimalFormat("0.00");
    private static final DecimalFormat M_FMT = new DecimalFormat("#,##0");

    private final WorldEventsPlugin plugin;
    private final NamespacedKey fishWeightKey;
    private final NamespacedKey fishValueKey;

    private record FishSpecies(String name, String rarityColor, String rarity, Material mat, double minKg, double maxKg, double baseVal) {}

    private static final List<FishSpecies> SPECIES = List.of(
            // Common (6)
            new FishSpecies("WindRise Carp", "§f", "Common", Material.COD, 0.5, 3.2, 150),
            new FishSpecies("Meadow Perch", "§f", "Common", Material.COD, 0.4, 2.8, 140),
            new FishSpecies("River Trout", "§f", "Common", Material.SALMON, 0.8, 4.0, 180),
            new FishSpecies("Sunlit Bluegill", "§f", "Common", Material.TROPICAL_FISH, 0.3, 1.9, 130),
            new FishSpecies("Pebble Catfish", "§f", "Common", Material.COD, 1.2, 5.0, 200),
            new FishSpecies("Moss Minnow", "§f", "Common", Material.SALMON, 0.3, 2.2, 140),
            // Uncommon (4)
            new FishSpecies("Sakura Carp", "§a", "Uncommon", Material.TROPICAL_FISH, 1.8, 6.5, 420),
            new FishSpecies("Lantern Koi", "§a", "Uncommon", Material.SALMON, 2.0, 7.2, 460),
            new FishSpecies("Emerald Bass", "§a", "Uncommon", Material.COD, 2.5, 8.5, 500),
            new FishSpecies("Mist Snapper", "§a", "Uncommon", Material.SALMON, 1.9, 6.8, 440),
            // Rare (4)
            new FishSpecies("WindRise Koi", "§b", "Rare", Material.TROPICAL_FISH, 4.0, 14.0, 1100),
            new FishSpecies("Glacier Sturgeon", "§b", "Rare", Material.SALMON, 6.0, 18.0, 1350),
            new FishSpecies("Jade Tuna", "§b", "Rare", Material.COD, 5.5, 16.5, 1250),
            new FishSpecies("Coral Ray", "§b", "Rare", Material.TROPICAL_FISH, 4.5, 15.0, 1200),
            // Epic (2)
            new FishSpecies("Stormterror Eel", "§5", "Epic", Material.SALMON, 10.0, 28.0, 3200),
            new FishSpecies("Golden Arowana", "§5", "Epic", Material.TROPICAL_FISH, 12.0, 30.0, 3800),
            // Mythic (2)
            new FishSpecies("Abyssal Coelacanth", "§6§l", "Mythic", Material.COD, 22.0, 44.0, 9500),
            new FishSpecies("Celestial Whale Fry", "§6§l", "Mythic", Material.TROPICAL_FISH, 26.0, 48.0, 14000)
    );

    private boolean tourneyActive = false;
    private long tourneyEndsMs = 0L;
    private long nextTourneyMs = 0L;
    private BossBar tourneyBar;
    private final Map<UUID, Double> bestWeight = new HashMap<>();
    private final Map<UUID, String> bestName = new HashMap<>();
    private final Map<UUID, String> playerNames = new HashMap<>();

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    public FishingManager(WorldEventsPlugin plugin) {
        this.plugin = plugin;
        this.fishWeightKey = new NamespacedKey(plugin, "fish_weight");
        this.fishValueKey = new NamespacedKey(plugin, "fish_value");
    }

    public void startTasks() {
        nextTourneyMs = System.currentTimeMillis() + plugin.getConfig().getLong("fishing.tournament-interval-minutes", 60L) * 60_000L;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("fishing.tournament-enabled", true)) return;
            long now = System.currentTimeMillis();
            if (tourneyActive) {
                if (now >= tourneyEndsMs) {
                    endTournament();
                } else {
                    updateBossBar(now);
                }
            } else if (now >= nextTourneyMs) {
                nextTourneyMs = now + plugin.getConfig().getLong("fishing.tournament-interval-minutes", 60L) * 60_000L;
                if (!Bukkit.getOnlinePlayers().isEmpty()) {
                    startTournament();
                }
            }
        }, 20L, 20L);
    }

    public void startTournament() {
        if (tourneyActive) endTournament();
        tourneyActive = true;
        bestWeight.clear();
        bestName.clear();
        int mins = Math.max(1, plugin.getConfig().getInt("fishing.tournament-duration-minutes", 15));
        tourneyEndsMs = System.currentTimeMillis() + mins * 60_000L;
        tourneyBar = BossBar.bossBar(plugin.color("&b&l🎣 FISHING TOURNAMENT &7— " + mins + "m left!"),
                1.0f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
        Bukkit.broadcast(plugin.color("&b&l[Fishing Tournament] &fA &e" + mins + "-minute &fheaviest-catch tournament has started! Catch custom fish to win &6$"
                + M_FMT.format(plugin.getConfig().getDouble("fishing.rewards.first", 50000.0)) + "&f!"));
        plugin.discord().sendMessage("🎣 **FISHING TOURNAMENT STARTED!** A **" + mins + "-minute** heaviest-catch tournament is live! Jump in-game and fish anywhere to win **$"
                + M_FMT.format(plugin.getConfig().getDouble("fishing.rewards.first", 50000.0)) + "**!");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(tourneyBar);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.4f);
        }
    }

    public void endTournament() {
        if (!tourneyActive) return;
        tourneyActive = false;
        if (tourneyBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(tourneyBar);
            tourneyBar = null;
        }
        List<Map.Entry<UUID, Double>> ranked = rankedEntries();
        if (ranked.isEmpty()) {
            Bukkit.broadcast(plugin.color("&b[Fishing Tournament] &7Ended with no catches this round."));
            return;
        }
        double[] prizes = {
                plugin.getConfig().getDouble("fishing.rewards.first", 50000.0),
                plugin.getConfig().getDouble("fishing.rewards.second", 25000.0),
                plugin.getConfig().getDouble("fishing.rewards.third", 10000.0)
        };
        double partPrize = plugin.getConfig().getDouble("fishing.rewards.participation", 2000.0);

        Bukkit.broadcast(plugin.color("&b&l[Fishing Tournament] &eRESULTS:"));
        StringBuilder dc = new StringBuilder("🏆 **FISHING TOURNAMENT RESULTS:**\n");
        for (int i = 0; i < ranked.size(); i++) {
            UUID id = ranked.get(i).getKey();
            double w = ranked.get(i).getValue();
            String pName = playerNames.getOrDefault(id, "Angler");
            String fName = bestName.getOrDefault(id, "Fish");
            double pay = i < 3 ? prizes[i] : partPrize;
            plugin.eco().pay(Bukkit.getOfflinePlayer(id), pay);
            if (i < 3) {
                Bukkit.broadcast(plugin.color("  &e#" + (i + 1) + " &f" + pName + " &7— " + fName
                        + " &b(" + W_FMT.format(w) + " kg) &a+$" + M_FMT.format(pay)));
                dc.append("**#").append(i + 1).append(" ").append(pName).append("** — ")
                        .append(W_FMT.format(w)).append(" kg (`+$").append(M_FMT.format(pay)).append("`)\n");
            }
            Player online = Bukkit.getPlayer(id);
            if (online != null && online.isOnline()) {
                online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.3f);
                if (i == 0) online.getInventory().addItem(new ItemStack(Material.DIAMOND, 8));
            }
        }
        plugin.discord().sendMessage(dc.toString());
    }

    private void updateBossBar(long now) {
        if (tourneyBar == null) return;
        int totalSec = Math.max(60, plugin.getConfig().getInt("fishing.tournament-duration-minutes", 15) * 60);
        long leftSec = Math.max(0, (tourneyEndsMs - now) / 1000L);
        tourneyBar.progress((float) Math.max(0.0, Math.min(1.0, (double) leftSec / totalSec)));

        List<Map.Entry<UUID, Double>> ranked = rankedEntries();
        String leader = ranked.isEmpty() ? "No catches yet"
                : "#1 " + playerNames.getOrDefault(ranked.get(0).getKey(), "?") + " (" + W_FMT.format(ranked.get(0).getValue()) + "kg)";
        tourneyBar.name(plugin.color("&b&l🎣 TOURNEY &e" + (leftSec / 60) + "m" + String.format("%02d", leftSec % 60)
                + "s &8| &f" + leader));
        for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(tourneyBar);
    }

    @EventHandler
    public void onFish(PlayerFishEvent event) {
        if (!plugin.getConfig().getBoolean("fishing.custom-fish-enabled", true)) return;
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(event.getCaught() instanceof Item itemEntity)) return;

        Player p = event.getPlayer();
        FishSpecies sp = rollSpecies();
        double weight = Math.round(ThreadLocalRandom.current().nextDouble(sp.minKg, sp.maxKg) * 100.0) / 100.0;
        double value = Math.round(sp.baseVal * (0.7 + (weight / sp.maxKg) * 0.9));

        ItemStack stack = new ItemStack(sp.mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(sp.rarityColor + sp.name + " §7(" + W_FMT.format(weight) + " kg)"));
            meta.lore(List.of(
                    Component.text("§7Rarity: " + sp.rarityColor + sp.rarity),
                    Component.text("§7Weight: §b" + W_FMT.format(weight) + " kg"),
                    Component.text("§7Value: §6$" + M_FMT.format(value)),
                    Component.text("§8Sell with /fish sell")
            ));
            if (sp.rarity.equals("Epic") || sp.rarity.equals("Mythic")) meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(fishWeightKey, PersistentDataType.DOUBLE, weight);
            meta.getPersistentDataContainer().set(fishValueKey, PersistentDataType.DOUBLE, value);
            stack.setItemMeta(meta);
        }
        itemEntity.setItemStack(stack);

        p.sendActionBar(plugin.color("&bCaught " + sp.rarityColor + sp.name + " &7(" + W_FMT.format(weight) + " kg — &6$" + M_FMT.format(value) + "&7)"));
        if (sp.rarity.equals("Mythic")) {
            Bukkit.broadcast(plugin.color("&6&l★ MYTHIC CATCH! &e" + p.getName() + " &fhooked a &6&l" + sp.name
                    + " &b(" + W_FMT.format(weight) + " kg)&f!"));
            plugin.discord().sendMessage("🐟 **MYTHIC FISH CATCH!** **" + p.getName() + "** just hooked a **"
                    + sp.name + "** (`" + W_FMT.format(weight) + " kg`, worth **$" + M_FMT.format(value) + "**)!");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.4f);
        }

        if (tourneyActive) {
            UUID u = p.getUniqueId();
            playerNames.put(u, p.getName());
            if (weight > bestWeight.getOrDefault(u, 0.0)) {
                bestWeight.put(u, weight);
                bestName.put(u, sp.rarityColor + sp.name);
                p.sendMessage(plugin.color("&b[Fishing Tourney] &aNew Personal Best: &f" + sp.name + " &b(" + W_FMT.format(weight) + " kg)&a!"));
            }
        }
    }

    private FishSpecies rollSpecies() {
        double r = ThreadLocalRandom.current().nextDouble() * 100.0;
        String target = r < 2.0 ? "Mythic" : r < 10.0 ? "Epic" : r < 26.0 ? "Rare" : r < 54.0 ? "Uncommon" : "Common";
        List<FishSpecies> pool = new ArrayList<>();
        for (FishSpecies sp : SPECIES) {
            if (sp.rarity.equals(target)) pool.add(sp);
        }
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    public int sellAllFish(Player p) {
        int sold = 0;
        double total = 0.0;
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (it == null || !it.hasItemMeta()) continue;
            Double val = it.getItemMeta().getPersistentDataContainer().get(fishValueKey, PersistentDataType.DOUBLE);
            if (val != null && val > 0) {
                sold += it.getAmount();
                total += val * it.getAmount();
                p.getInventory().setItem(i, null);
            }
        }
        if (sold == 0) {
            p.sendMessage(plugin.color("&cYou have no custom WindRise fish to sell!"));
            return 0;
        }
        plugin.eco().pay(p, total);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
        p.sendMessage(plugin.color("&aSold &e" + sold + " &acustom fish for &6$" + M_FMT.format(total) + "&a!"));
        return sold;
    }

    public void sendTop(org.bukkit.command.CommandSender sender) {
        List<Map.Entry<UUID, Double>> ranked = rankedEntries();
        sender.sendMessage(plugin.color("&b&l=== Fishing Tournament Top ==="));
        if (ranked.isEmpty()) {
            sender.sendMessage(plugin.color("&7No tournament catches recorded yet."));
            return;
        }
        for (int i = 0; i < Math.min(10, ranked.size()); i++) {
            UUID id = ranked.get(i).getKey();
            sender.sendMessage(plugin.color("&e#" + (i + 1) + " &f" + playerNames.getOrDefault(id, "Angler")
                    + " &7— " + bestName.getOrDefault(id, "Fish") + " &b(" + W_FMT.format(ranked.get(i).getValue()) + " kg)"));
        }
    }

    public void openGui(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("§b§l🎣 WindRise Fishing"));
        h.inv = inv;

        ItemStack bg = btn(Material.CYAN_STAINED_GLASS_PANE, " ", null, false);
        for (int i = 0; i < 27; i++) inv.setItem(i, bg);

        List<Map.Entry<UUID, Double>> ranked = rankedEntries();
        String leader = ranked.isEmpty() ? "None yet" : playerNames.getOrDefault(ranked.get(0).getKey(), "?")
                + " (" + W_FMT.format(ranked.get(0).getValue()) + " kg)";
        inv.setItem(11, btn(Material.FISHING_ROD, "§b§lTournament Status",
                List.of("§7Active: " + (tourneyActive ? "§aYES" : "§cNO"),
                        "§7#1 Leader: §e" + leader,
                        "§7Your Best: §b" + W_FMT.format(bestWeight.getOrDefault(p.getUniqueId(), 0.0)) + " kg",
                        "", "§71st: §6$" + M_FMT.format(plugin.getConfig().getDouble("fishing.rewards.first", 50000.0)),
                        "§72nd: §6$" + M_FMT.format(plugin.getConfig().getDouble("fishing.rewards.second", 25000.0)),
                        "§73rd: §6$" + M_FMT.format(plugin.getConfig().getDouble("fishing.rewards.third", 10000.0))), true));

        inv.setItem(13, btn(Material.GOLD_INGOT, "§a§lSell All Custom Fish",
                List.of("§7Instantly sell every custom", "§7WindRise fish in your inventory."), false));

        inv.setItem(15, btn(Material.NETHER_STAR, "§6§l18 Custom Species",
                List.of("§fCommon (6) • §aUncommon (4)", "§bRare (4) • §5Epic (2) • §6Mythic (2)",
                        "", "§eHeavier catches sell for more!"), false));

        p.openInventory(inv);
    }

    private ItemStack btn(Material mat, String name, List<String> lore, boolean glint) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name));
            if (lore != null) {
                List<Component> ls = new ArrayList<>();
                for (String s : lore) ls.add(Component.text(s));
                meta.lore(ls);
            }
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private List<Map.Entry<UUID, Double>> rankedEntries() {
        List<Map.Entry<UUID, Double>> list = new ArrayList<>(bestWeight.entrySet());
        list.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        return list;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getRawSlot() == 13) {
            sellAllFish(p);
            p.closeInventory();
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    public void cleanupAll() {
        if (tourneyBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(tourneyBar);
            tourneyBar = null;
        }
    }
}
