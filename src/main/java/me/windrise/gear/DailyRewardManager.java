package me.windrise.gear;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class DailyRewardManager implements CommandExecutor, TabCompleter, Listener {
    private static final String ACTION_CLAIM = "daily_claim";
    private static final String ACTION_BACK_HUB = "open_hub";
    private static final int MAX_DAYS = 7;

    private final GearPlugin plugin;
    private final DataStore dataStore;
    private final ItemFactory items;

    public DailyRewardManager(GearPlugin plugin, DataStore dataStore, ItemFactory items) {
        this.plugin = plugin;
        this.dataStore = dataStore;
        this.items = items;
    }

    public boolean canClaimToday(UUID uuid) {
        DataStore.DailyProgress p = dataStore.getDailyProgress(uuid);
        return p == null || p.lastClaimEpochDay() < LocalDate.now().toEpochDay();
    }

    public int getNextClaimDay(UUID uuid) {
        DataStore.DailyProgress p = dataStore.getDailyProgress(uuid);
        long today = LocalDate.now().toEpochDay();
        if (p == null || today > p.lastClaimEpochDay() + 1L) {
            return 1;
        }
        if (today == p.lastClaimEpochDay()) {
            return Math.max(1, Math.min(MAX_DAYS, p.streak()));
        }
        return (p.streak() % MAX_DAYS) + 1;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        open(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }

    public void open(Player player) {
        if (!player.isOnline()) return;

        String title = plugin.getConfig().getString("daily.title", "&6Daily Login Rewards");
        GuiHolder holder = new GuiHolder(GuiHolder.MenuType.DAILY);
        Inventory inv = Bukkit.createInventory(holder, 27, plugin.guiComponent(title));
        holder.setInventory(inv);

        ItemStack filler = items.fillerPane();
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        UUID uuid = player.getUniqueId();
        boolean claimable = canClaimToday(uuid);
        int activeDay = getNextClaimDay(uuid);
        DataStore.DailyProgress prog = dataStore.getDailyProgress(uuid);
        int displayStreak = (prog == null || (!claimable && prog.streak() == 0))
                ? 0
                : (claimable && LocalDate.now().toEpochDay() > prog.lastClaimEpochDay() + 1L ? 0 : prog.streak());

        List<String> statusLore = new ArrayList<>();
        statusLore.add("&7Current streak: &f" + displayStreak + " day(s)");
        if (claimable) {
            statusLore.add("&aDay " + activeDay + " reward is ready to claim!");
        } else {
            statusLore.add("&7Already claimed today.");
            statusLore.add("&eNext reward in: &f" + formatTimeUntilMidnight());
        }
        inv.setItem(4, items.guiItem(Material.CLOCK, "&6&lDaily Streak", statusLore, null));

        for (int day = 1; day <= MAX_DAYS; day++) {
            int slot = 9 + day; // slots 10..16
            boolean isClaimed = claimable ? (day < activeDay) : (day <= activeDay);
            boolean isClaimNow = claimable && (day == activeDay);

            List<String> lore = buildRewardLore(day);
            lore.add("");
            if (isClaimed) {
                lore.add("&a✔ Claimed");
                inv.setItem(slot, items.guiItem(Material.LIME_STAINED_GLASS_PANE, "&aDay " + day + " &7(Claimed)", lore, null));
            } else if (isClaimNow) {
                lore.add("&aClick to claim today's reward!");
                inv.setItem(slot, items.guiItem(Material.EMERALD_BLOCK, "&a&lDay " + day + " &e- CLAIM NOW!", lore, ACTION_CLAIM));
            } else {
                lore.add("&7Locked - come back daily to unlock!");
                inv.setItem(slot, items.guiItem(Material.CHEST, "&eDay " + day, lore, null));
            }
        }

        inv.setItem(22, items.guiItem(Material.ARROW, "&7Back to Main Menu", List.of("&8Return to WindRise Hub"), ACTION_BACK_HUB));
        player.openInventory(inv);
    }

    public void handleClick(Player player, String action) {
        if (ACTION_BACK_HUB.equals(action)) {
            plugin.getCentralMenu().openHub(player);
            return;
        }
        if (ACTION_CLAIM.equals(action)) {
            claim(player);
        }
    }

    public void claim(Player player) {
        if (!player.isOnline()) return;
        UUID uuid = player.getUniqueId();
        if (!canClaimToday(uuid)) {
            player.sendMessage(plugin.color("&eYou already claimed today's reward! Next reward in &f" + formatTimeUntilMidnight() + "&e."));
            return;
        }

        long today = LocalDate.now().toEpochDay();
        int day = getNextClaimDay(uuid);
        dataStore.setDailyProgress(uuid, today, day);

        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("daily.days." + day);
        double money = sec != null ? Math.max(0.0, sec.getDouble("money", 0.0)) : 0.0;
        List<ItemStack> rewardItems = parseRewardItems(sec);

        Economy econ = plugin.getEconomy();
        if (econ != null && money > 0.0) {
            econ.depositPlayer(player, money);
        }
        if (!rewardItems.isEmpty()) {
            plugin.giveOrDrop(player, rewardItems.toArray(new ItemStack[0]));
        }

        StringBuilder msg = new StringBuilder("&6&l[Daily] &aClaimed &eDay ").append(day).append("&a!");
        if (money > 0.0) {
            msg.append(" &f+$").append(plugin.formatMoney(money));
        }
        if (!rewardItems.isEmpty()) {
            msg.append(" &7(+").append(rewardItems.size()).append(" item reward(s))");
        }
        player.sendMessage(plugin.color(msg.toString()));

        if (player.getOpenInventory().getTopInventory().getHolder() instanceof GuiHolder holder
                && holder.getType() == GuiHolder.MenuType.DAILY) {
            open(player);
        }
    }

    private List<String> buildRewardLore(int day) {
        List<String> lore = new ArrayList<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("daily.days." + day);
        if (sec == null) {
            lore.add("&7No rewards configured");
            return lore;
        }
        double money = Math.max(0.0, sec.getDouble("money", 0.0));
        if (money > 0.0) {
            lore.add("&eMoney: &f$" + plugin.formatMoney(money));
        }
        for (String raw : sec.getStringList("items")) {
            if (raw == null || raw.isBlank()) continue;
            String[] parts = raw.trim().split(":");
            String itemId = parts[0].trim().toUpperCase(Locale.ROOT);
            int amt = parts.length >= 2 ? parsePositiveInt(parts[1], 1) : 1;
            String pretty = "BOSS_CORE".equals(itemId) ? "&bBoss Core" : "&f" + prettifyMaterial(itemId);
            lore.add("&7- &f" + amt + "x " + pretty);
        }
        return lore;
    }

    private List<ItemStack> parseRewardItems(ConfigurationSection sec) {
        List<ItemStack> list = new ArrayList<>();
        if (sec == null) return list;
        for (String raw : sec.getStringList("items")) {
            if (raw == null || raw.isBlank()) continue;
            String[] parts = raw.trim().split(":");
            String itemId = parts[0].trim().toUpperCase(Locale.ROOT);
            int amt = parts.length >= 2 ? parsePositiveInt(parts[1], 1) : 1;
            if ("BOSS_CORE".equals(itemId)) {
                ItemStack core = items.createGearOrCore(ItemFactory.ID_CORE);
                core.setAmount(Math.min(64, amt));
                list.add(core);
            } else {
                Material mat = Material.matchMaterial(itemId);
                if (mat != null && !mat.isAir()) {
                    list.add(new ItemStack(mat, Math.min(mat.getMaxStackSize(), amt)));
                }
            }
        }
        return list;
    }

    private static int parsePositiveInt(String raw, int fallback) {
        try {
            int v = Integer.parseInt(raw.trim());
            return Math.max(1, v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String prettifyMaterial(String name) {
        String[] words = name.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    private static String formatTimeUntilMidnight() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay();
        Duration d = Duration.between(now, nextMidnight);
        long hours = d.toHours();
        long mins = d.toMinutesPart();
        return hours + "h " + mins + "m";
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!plugin.getConfig().getBoolean("daily.join-reminder", true)) return;
        Player player = event.getPlayer();
        if (!canClaimToday(player.getUniqueId())) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && canClaimToday(player.getUniqueId())) {
                int day = getNextClaimDay(player.getUniqueId());
                player.sendMessage(plugin.color("&6&l[Daily] &eYour &fDay " + day
                        + " &ereward is ready! Run &f/daily &eor open &f/menu&e."));
            }
        }, 60L);
    }
}
