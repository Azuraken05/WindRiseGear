package me.windrise.gear;

import me.windrise.gear.ItemFactory.ArmorTier;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ArmorShop implements CommandExecutor, TabCompleter, Listener {
    private static final String ACTION_BACK_HUB = "open_hub";
    private static final String ACTION_BUY_PREFIX = "buy_";
    private static final String ACTION_BUY_FULLSET_PREFIX = "buy_fullset_";
    private static final NamespacedKey DUNGEON_MOB_KEY = NamespacedKey.fromString("windrisedungeons:dungeon_mob");

    private final GearPlugin plugin;
    private final ItemFactory items;

    public ArmorShop(GearPlugin plugin, ItemFactory items) {
        this.plugin = plugin;
        this.items = items;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("windrisegear.admin")) {
                sender.sendMessage(plugin.color("&cYou do not have permission to do that."));
                return true;
            }
            plugin.reloadPluginConfig(sender);
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give") && sender.hasPermission("windrisegear.admin")) {
            Player target = Bukkit.getPlayerExact(args[1]);
            String id = args[2].toLowerCase(Locale.ROOT);
            if (target == null || !(items.isArmorPiece(id) || ItemFactory.ID_CORE.equals(id))) {
                sender.sendMessage(plugin.color("&cUnknown player or item."));
                return true;
            }
            plugin.giveOrDrop(target, items.createGearOrCore(id));
            sender.sendMessage(plugin.color("&aGave &f" + id + " &ato &f" + target.getName() + "&a."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game. Use /wgear give <player> <item> or /wgear reload.");
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("buy")) {
            String id = args[1].toLowerCase(Locale.ROOT);
            if ("fullset".equals(id) || "set".equals(id) || "windrise_fullset".equals(id)) {
                buyFullSet(player, ArmorTier.WINDRISE, false);
            } else if ("windwalker_fullset".equals(id)) {
                buyFullSet(player, ArmorTier.WINDWALKER, false);
            } else if ("stormguard_fullset".equals(id)) {
                buyFullSet(player, ArmorTier.STORMGUARD, false);
            } else {
                buyPiece(player, id, false);
            }
            return true;
        }
        if (args.length == 0) {
            open(player);
            return true;
        }
        player.sendMessage(plugin.color("&eUsage: /wgear [buy <piece> | give <player> <item> | reload]"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            addMatch(out, prefix, "buy");
            if (sender.hasPermission("windrisegear.admin")) {
                addMatch(out, prefix, "give");
                addMatch(out, prefix, "reload");
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("buy")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (String id : items.allArmorItemIds()) addMatch(out, prefix, id);
            addMatch(out, prefix, "fullset");
            addMatch(out, prefix, "windwalker_fullset");
            addMatch(out, prefix, "stormguard_fullset");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give") && sender.hasPermission("windrisegear.admin")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) addMatch(out, prefix, p.getName());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give") && sender.hasPermission("windrisegear.admin")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            for (String id : items.allArmorItemIds()) addMatch(out, prefix, id);
            addMatch(out, prefix, ItemFactory.ID_CORE);
        }
        return out;
    }

    public void open(Player player) {
        if (!player.isOnline()) return;

        GuiHolder holder = new GuiHolder(GuiHolder.MenuType.ARMOR_SHOP);
        Inventory inv = Bukkit.createInventory(holder, 45, plugin.guiComponent("&bWindRise Armor Shop"));
        holder.setInventory(inv);

        ItemStack filler = items.fillerPane();
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        Economy econ = plugin.getEconomy();
        double balance = econ != null ? econ.getBalance(player) : 0.0;
        int coresHave = countBossCores(player);

        inv.setItem(4, items.guiItem(Material.EMERALD, "&6&lYour Wallet", List.of(
                "&eMoney: &f$" + plugin.formatMoney(balance),
                "&bBoss Cores: &f" + coresHave,
                "",
                "&7Tier 1: &aWindWalker &7(Iron)",
                "&7Tier 2: &9StormGuard &7(Diamond)",
                "&7Tier 3: &bWindRise &7(Netherite)"
        ), null));

        populateTierRow(inv, ArmorTier.WINDWALKER, 10, 15, econ, balance, coresHave, "&aTier 1 - Early Game");
        populateTierRow(inv, ArmorTier.STORMGUARD, 19, 24, econ, balance, coresHave, "&9Tier 2 - Mid Game");
        populateTierRow(inv, ArmorTier.WINDRISE, 28, 33, econ, balance, coresHave, "&bTier 3 - Endgame");

        inv.setItem(40, items.guiItem(Material.ARROW, "&7Back to Main Menu", List.of("&8Return to WindRise Hub"), ACTION_BACK_HUB));
        player.openInventory(inv);
    }

    private void populateTierRow(Inventory inv, ArmorTier tier, int startSlot, int fullSetSlot,
                                 Economy econ, double balance, int coresHave, String tierLabel) {
        int coresPerPiece = items.coresFor(tier);
        double hearts = items.extraHealthFor(tier) / 2.0;
        double dr = items.damageReductionFor(tier);
        double totalPrice = 0.0;

        for (int i = 0; i < ItemFactory.ARMOR_ITEMS.size(); i++) {
            String piece = ItemFactory.ARMOR_ITEMS.get(i);
            String itemId = tier.itemId(piece);
            double price = items.priceFor(tier, piece);
            totalPrice += price;

            String title = tier.getColorCode() + tier.getDisplayName() + " " + capitalize(piece);
            List<String> lore = new ArrayList<>();
            lore.add(tierLabel);
            lore.add("&7+" + ItemFactory.formatStat(hearts) + " hearts, " + ItemFactory.formatStat(dr) + "% less damage");
            lore.add("");
            lore.add("&ePrice: &f$" + plugin.formatMoney(price));
            if (coresPerPiece > 0) {
                lore.add("&eBoss Cores needed: &f" + coresPerPiece);
            } else {
                lore.add("&eBoss Cores needed: &aNone");
            }
            lore.add("");
            lore.add((balance >= price ? "&a" : "&c") + "Your Money: $" + plugin.formatMoney(balance));
            if (coresPerPiece > 0) {
                lore.add((coresHave >= coresPerPiece ? "&a" : "&c") + "Your Boss Cores: " + coresHave + "/" + coresPerPiece);
            }
            lore.add("");
            lore.add(econ == null ? "&cEconomy unavailable" : "&aClick to purchase!");

            inv.setItem(startSlot + i, items.guiItem(tier.materialFor(piece), title, lore, ACTION_BUY_PREFIX + itemId));
        }

        int totalCores = coresPerPiece * ItemFactory.ARMOR_ITEMS.size();
        double totalHearts = hearts * ItemFactory.ARMOR_ITEMS.size();
        double totalDr = dr * ItemFactory.ARMOR_ITEMS.size();

        List<String> setLore = new ArrayList<>();
        setLore.add(tierLabel);
        setLore.add("&7Buy all 4 " + tier.getDisplayName() + " pieces");
        setLore.add("&7Total: &c+" + ItemFactory.formatStat(totalHearts) + " hearts&7, &a"
                + ItemFactory.formatStat(totalDr) + "% less damage");
        setLore.add("");
        setLore.add("&eTotal Price: &f$" + plugin.formatMoney(totalPrice));
        if (totalCores > 0) {
            setLore.add("&eBoss Cores needed: &f" + totalCores);
        } else {
            setLore.add("&eBoss Cores needed: &aNone");
        }
        setLore.add("");
        setLore.add((balance >= totalPrice ? "&a" : "&c") + "Your Money: $" + plugin.formatMoney(balance));
        if (totalCores > 0) {
            setLore.add((coresHave >= totalCores ? "&a" : "&c") + "Your Boss Cores: " + coresHave + "/" + totalCores);
        }
        setLore.add("");
        setLore.add(econ == null ? "&cEconomy unavailable" : "&aClick to buy Full Set!");

        inv.setItem(fullSetSlot, items.guiItem(
                tier.getFullSetIcon(),
                tier.getColorCode() + "&l" + tier.getDisplayName() + " Full Set",
                setLore,
                ACTION_BUY_FULLSET_PREFIX + tier.getKey()
        ));
    }

    public void handleClick(Player player, String action) {
        if (ACTION_BACK_HUB.equals(action)) {
            plugin.getCentralMenu().openHub(player);
            return;
        }
        if (action.startsWith(ACTION_BUY_FULLSET_PREFIX)) {
            String tierKey = action.substring(ACTION_BUY_FULLSET_PREFIX.length());
            ArmorTier tier = ArmorTier.fromKey(tierKey);
            if (tier != null) {
                buyFullSet(player, tier, true);
            }
            return;
        }
        if (action.startsWith(ACTION_BUY_PREFIX)) {
            String id = action.substring(ACTION_BUY_PREFIX.length());
            buyPiece(player, id, true);
        }
    }

    public void buyPiece(Player player, String id, boolean refreshGui) {
        ArmorTier tier = items.tierOf(id);
        String piece = items.slotNameOf(id);
        if (tier == null || piece == null) {
            player.sendMessage(plugin.color("&cUnknown item. Type /wgear to open the shop."));
            return;
        }
        if (countEmptySlots(player) < 1) {
            player.sendMessage(plugin.color("&cYour inventory is full."));
            return;
        }
        Economy econ = plugin.getEconomy();
        if (econ == null) {
            player.sendMessage(plugin.color("&cThe economy is unavailable."));
            return;
        }
        int need = items.coresFor(tier);
        if (need > 0) {
            int have = countBossCores(player);
            if (have < need) {
                player.sendMessage(plugin.color("&cYou need " + need + " Boss Core(s). You have " + have + "."));
                return;
            }
        }
        double price = items.priceFor(tier, piece);
        if (!econ.withdrawPlayer(player, price).transactionSuccess()) {
            player.sendMessage(plugin.color("&cNot enough money. Need $" + plugin.formatMoney(price) + "."));
            return;
        }
        if (need > 0) {
            consumeBossCores(player, need);
        }
        plugin.giveOrDrop(player, items.createGearOrCore(id));
        player.sendMessage(plugin.color("&aPurchased " + tier.getColorCode() + tier.getDisplayName() + " " + capitalize(piece) + "&a!"));
        if (refreshGui) {
            refreshIfOpen(player);
        }
    }

    public void buyFullSet(Player player, ArmorTier tier, boolean refreshGui) {
        if (countEmptySlots(player) < ItemFactory.ARMOR_ITEMS.size()) {
            player.sendMessage(plugin.color("&cYou need at least 4 empty inventory slots to buy the Full Set."));
            return;
        }
        Economy econ = plugin.getEconomy();
        if (econ == null) {
            player.sendMessage(plugin.color("&cThe economy is unavailable."));
            return;
        }
        int need = items.coresFor(tier) * ItemFactory.ARMOR_ITEMS.size();
        if (need > 0) {
            int have = countBossCores(player);
            if (have < need) {
                player.sendMessage(plugin.color("&cYou need " + need + " Boss Core(s) for the Full Set. You have " + have + "."));
                return;
            }
        }
        double totalPrice = 0.0;
        for (String piece : ItemFactory.ARMOR_ITEMS) {
            totalPrice += items.priceFor(tier, piece);
        }
        if (!econ.withdrawPlayer(player, totalPrice).transactionSuccess()) {
            player.sendMessage(plugin.color("&cNot enough money. Need $" + plugin.formatMoney(totalPrice) + "."));
            return;
        }
        if (need > 0) {
            consumeBossCores(player, need);
        }
        for (String piece : ItemFactory.ARMOR_ITEMS) {
            plugin.giveOrDrop(player, items.createGearOrCore(tier.itemId(piece)));
        }
        player.sendMessage(plugin.color("&aPurchased the full " + tier.getColorCode() + "&l" + tier.getDisplayName() + " Armor Set&a!"));
        if (refreshGui) {
            refreshIfOpen(player);
        }
    }

    private void refreshIfOpen(Player player) {
        if (!player.isOnline()) return;
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof GuiHolder holder
                && holder.getType() == GuiHolder.MenuType.ARMOR_SHOP) {
            open(player);
        }
    }

    private int countBossCores(Player player) {
        int have = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (items.isBossCore(item)) {
                have += item.getAmount();
            }
        }
        return have;
    }

    private void consumeBossCores(Player player, int amount) {
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (items.isBossCore(item)) {
                int take = Math.min(remaining, item.getAmount());
                int left = item.getAmount() - take;
                if (left <= 0) {
                    contents[i] = null;
                } else {
                    item.setAmount(left);
                }
                remaining -= take;
            }
        }
        player.getInventory().setStorageContents(contents);
    }

    private int countEmptySlots(Player player) {
        int empty = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) {
                empty++;
            }
        }
        return empty;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID
                || event.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        double reductionPct = 0.0;
        for (ItemStack item : player.getInventory().getArmorContents()) {
            ArmorTier tier = items.tierOf(items.idOf(item));
            if (tier != null) {
                reductionPct += items.damageReductionFor(tier);
            }
        }
        if (reductionPct > 0.0) {
            double clamped = Math.min(80.0, reductionPct);
            event.setDamage(event.getDamage() * (1.0 - clamped / 100.0));
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        LivingEntity mob = event.getEntity();
        if (mob instanceof Player || plugin.getWaveManager().isWaveMob(mob)) return;

        boolean isDungeonMob = DUNGEON_MOB_KEY != null
                && mob.getPersistentDataContainer().has(DUNGEON_MOB_KEY, PersistentDataType.BYTE);
        if (!isDungeonMob && mob.getKiller() != null) {
            AttributeInstance health = mob.getAttribute(Attribute.MAX_HEALTH);
            if (health != null && health.getValue() >= plugin.getConfig().getDouble("boss-min-health", 500)) {
                event.getDrops().add(items.createGearOrCore(ItemFactory.ID_CORE));
            }
        }
        plugin.getRankingsManager().handleMobKill(mob, mob.getKiller());
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (items.isBossCore(item) || items.isServerMenu(item)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static void addMatch(List<String> out, String prefix, String candidate) {
        if (candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
            out.add(candidate);
        }
    }
}
