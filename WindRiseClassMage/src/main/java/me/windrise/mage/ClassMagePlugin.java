package me.windrise.mage;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ClassMagePlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    private NamespacedKey itemKey;
    private MageDataStore dataStore;
    private AuraManaBridge manaBridge;
    private MagePerkEngine perkEngine;
    private SpellCaster spellCaster;
    private MageGui gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.itemKey = new NamespacedKey(this, "item");
        this.dataStore = new MageDataStore(this);
        this.manaBridge = new AuraManaBridge(this);
        this.perkEngine = new MagePerkEngine(this);
        this.spellCaster = new SpellCaster(this);
        this.gui = new MageGui(this);

        registerMageOrbRecipe();

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(perkEngine, this);
        Bukkit.getPluginManager().registerEvents(gui, this);

        for (String cmd : new String[]{"mage", "mageorb"}) {
            if (getCommand(cmd) != null) {
                getCommand(cmd).setExecutor(this);
                getCommand(cmd).setTabCompleter(this);
            }
        }

        // Passive perks task (every 40 ticks)
        Bukkit.getScheduler().runTaskTimer(this, () -> perkEngine.tickPassives(), 40L, 40L);
        // Fallback mana regen (every 20 ticks)
        Bukkit.getScheduler().runTaskTimer(this, () -> manaBridge.tickFallbackRegen(), 20L, 20L);
        // ActionBar HUD (every 10 ticks)
        Bukkit.getScheduler().runTaskTimer(this, this::tickActionBarHud, 20L, 10L);

        getLogger().info("ClassMage 2.0.0 enabled! 14 classes, 112 spells, 56 perks loaded.");
    }

    @Override
    public void onDisable() {
        if (dataStore != null) dataStore.save();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (perkEngine != null) perkEngine.clearHealthBonus(p);
        }
    }

    public MageDataStore data() { return dataStore; }
    public AuraManaBridge mana() { return manaBridge; }
    public MagePerkEngine perks() { return perkEngine; }
    public SpellCaster caster() { return spellCaster; }

    private void registerMageOrbRecipe() {
        NamespacedKey recipeKey = new NamespacedKey(this, "mage_orb");
        Bukkit.removeRecipe(recipeKey);
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createMageOrb(1));
        recipe.shape("EBE", "NSN", "EBE");
        recipe.setIngredient('E', Material.ECHO_SHARD);
        recipe.setIngredient('B', Material.DRAGON_BREATH);
        recipe.setIngredient('N', Material.NETHERITE_BLOCK);
        recipe.setIngredient('S', Material.NETHER_STAR);
        Bukkit.addRecipe(recipe);
    }

    public ItemStack createWand(MageClass mc) {
        ItemStack stack = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String name = mc == null ? "§dMage Wand" : mc.color + "§l" + mc.displayName + " Wand";
            meta.displayName(Component.text(name));
            meta.lore(List.of(
                    Component.text("§7Right-Click: §fCast active spell"),
                    Component.text("§7Shift+Right / F: §fCycle spell"),
                    Component.text("§7Menu: §e/mage")
            ));
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, "wand");
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public ItemStack createMageOrb(int amount) {
        ItemStack stack = new ItemStack(Material.HEART_OF_THE_SEA, Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("§bMage Orb"));
            meta.lore(List.of(
                    Component.text("§7Allows switching your Mage class"),
                    Component.text("§7inside §e/mage§7.")
            ));
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, "orb");
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public boolean isWand(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && "wand".equals(meta.getPersistentDataContainer().get(itemKey, PersistentDataType.STRING));
    }

    public boolean isOrb(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && "orb".equals(meta.getPersistentDataContainer().get(itemKey, PersistentDataType.STRING));
    }

    public boolean hasWand(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (isWand(it)) return true;
        }
        return false;
    }

    public void giveWand(Player p) {
        MageClass mc = dataStore.getClass(p.getUniqueId());
        p.getInventory().addItem(createWand(mc));
        p.sendMessage("§aReceived a " + (mc == null ? "§dMage Wand" : mc.color + mc.displayName + " Wand") + "§a!");
    }

    public boolean consumeMageOrb(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (isOrb(it)) {
                if (it.getAmount() > 1) {
                    it.setAmount(it.getAmount() - 1);
                } else {
                    p.getInventory().setItem(i, null);
                }
                return true;
            }
        }
        return false;
    }

    private void tickActionBarHud() {
        if (!getConfig().getBoolean("actionbar-hud", true)) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isWand(p.getInventory().getItemInMainHand())) continue;
            MageClass mc = dataStore.getClass(p.getUniqueId());
            if (mc == null) {
                p.sendActionBar(Component.text("§eUse /mage to choose your class!"));
                continue;
            }
            int lvl = dataStore.getLevel(p.getUniqueId());
            MageSpell s = dataStore.getActiveSpell(p.getUniqueId());
            if (s == null) continue;
            int idx = dataStore.getSpellIndex(p.getUniqueId());
            double cd = spellCaster.remainingCooldown(p.getUniqueId(), idx);
            double cost = spellCaster.effectiveManaCost(mc, lvl, s);
            double curMana = manaBridge.getMana(p);
            String state = cd > 0 ? "§c" + String.format("%.1fs", cd) : (curMana >= cost ? "§aREADY" : "§9LOW MANA");
            p.sendActionBar(Component.text(
                    mc.color + "[" + mc.displayName + " Lv." + lvl + "] §f" + s.name()
                            + " §7| §b" + (int) Math.ceil(cost) + " MP §7| " + state));
        }
    }

    @EventHandler
    public void onWandInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        ItemStack held = e.getPlayer().getInventory().getItemInMainHand();
        if (!isWand(held)) return;
        Action a = e.getAction();
        Player p = e.getPlayer();
        if (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) {
            e.setCancelled(true);
            if (p.isSneaking()) {
                cycleAndNotify(p);
            } else {
                spellCaster.castActiveSpell(p);
            }
        } else if (a == Action.LEFT_CLICK_AIR) {
            cycleAndNotify(p);
        }
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent e) {
        if (!isWand(e.getOffHandItem())) return; // item moving from main hand to off hand
        e.setCancelled(true);
        cycleAndNotify(e.getPlayer());
    }

    private void cycleAndNotify(Player p) {
        MageSpell next = dataStore.cycleSpell(p);
        if (next == null) {
            p.sendMessage("§cPick a Mage class first with §e/mage§c!");
            return;
        }
        MageClass mc = dataStore.getClass(p.getUniqueId());
        int lvl = dataStore.getLevel(p.getUniqueId());
        double cost = spellCaster.effectiveManaCost(mc, lvl, next);
        double cd = spellCaster.effectiveCooldown(mc, lvl, next);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
        p.sendMessage("§5[ClassMage] §7Active Spell: " + (mc != null ? mc.color : "§f") + "§l" + next.name()
                + " §7(§b" + (int) Math.ceil(cost) + " MP §7| §e" + String.format("%.1fs", cd) + "§7)");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("mageorb")) {
            if (!sender.hasPermission("classmage.admin")) {
                sender.sendMessage("§cNo permission.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage("§eUsage: /mageorb <player> [amount]");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cPlayer not found.");
                return true;
            }
            int amt = 1;
            if (args.length >= 2) {
                try {
                    amt = Math.max(1, Math.min(64, Integer.parseInt(args[1])));
                } catch (NumberFormatException ignored) {
                }
            }
            target.getInventory().addItem(createMageOrb(amt));
            sender.sendMessage("§aGave §b" + amt + "x Mage Orb §ato §e" + target.getName() + "§a.");
            target.sendMessage("§aYou received §b" + amt + "x Mage Orb§a!");
            return true;
        }

        // /mage (or /class, /spells, /perks)
        if (label.equalsIgnoreCase("spells") && sender instanceof Player p) {
            gui.openSpells(p);
            return true;
        }
        if (label.equalsIgnoreCase("perks") && sender instanceof Player p) {
            gui.openPerks(p, dataStore.getClass(p.getUniqueId()), false);
            return true;
        }

        if (args.length == 0) {
            if (sender instanceof Player p) {
                gui.openMain(p);
            } else {
                sender.sendMessage("ClassMage 2.0.0 — Use /mage reload|xp|setclass or /mageorb <player> [amt]");
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "spells" -> {
                if (sender instanceof Player p) gui.openSpells(p);
            }
            case "perks" -> {
                if (sender instanceof Player p) gui.openPerks(p, dataStore.getClass(p.getUniqueId()), false);
            }
            case "wand" -> {
                if (sender instanceof Player p) giveWand(p);
            }
            case "orb", "recipe" -> {
                if (sender instanceof Player p) gui.openRecipe(p);
            }
            case "reload" -> {
                if (!sender.hasPermission("classmage.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                reloadConfig();
                dataStore.reload();
                sender.sendMessage("§aClassMage 2.0.0 config and data reloaded.");
            }
            case "xp" -> {
                if (!sender.hasPermission("classmage.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage("§eUsage: /mage xp <player> <amount>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer not found.");
                    return true;
                }
                try {
                    int amt = Integer.parseInt(args[2]);
                    dataStore.addXp(target, amt);
                    sender.sendMessage("§aAdded §e" + amt + " XP §ato §f" + target.getName() + "§a.");
                } catch (NumberFormatException ex) {
                    sender.sendMessage("§cInvalid number.");
                }
            }
            case "setclass" -> {
                if (!sender.hasPermission("classmage.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage("§eUsage: /mage setclass <player> <class>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer not found.");
                    return true;
                }
                MageClass mc = MageClass.fromName(args[2]);
                if (mc == null) {
                    sender.sendMessage("§cUnknown class: " + args[2]);
                    return true;
                }
                dataStore.setClass(target.getUniqueId(), mc);
                perkEngine.updateMaxHealthBonus(target, mc, dataStore.getLevel(target.getUniqueId()));
                sender.sendMessage("§aSet §f" + target.getName() + "§a's class to " + mc.color + mc.displayName + "§a.");
                target.sendMessage("§aYour class has been set to " + mc.color + "§l" + mc.displayName + "§a!");
            }
            default -> {
                if (sender instanceof Player p) gui.openMain(p);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("mageorb")) {
            if (args.length == 1) {
                for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            } else if (args.length == 2) {
                out.addAll(List.of("1", "3", "5"));
            }
            return filter(out, args[args.length - 1]);
        }
        if (args.length == 1) {
            out.addAll(List.of("spells", "perks", "wand", "orb"));
            if (sender.hasPermission("classmage.admin")) {
                out.addAll(List.of("xp", "setclass", "reload"));
            }
            return filter(out, args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("xp") || args[0].equalsIgnoreCase("setclass"))) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            return filter(out, args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("setclass")) {
            for (MageClass mc : MageClass.values()) out.add(mc.name());
            return filter(out, args[2]);
        }
        return out;
    }

    private List<String> filter(List<String> items, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> res = new ArrayList<>();
        for (String s : items) {
            if (s.toLowerCase(Locale.ROOT).startsWith(p)) res.add(s);
        }
        return res;
    }
}
