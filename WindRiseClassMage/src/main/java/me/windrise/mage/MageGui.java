package me.windrise.mage;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class MageGui implements Listener {

    private final ClassMagePlugin plugin;
    private static final int[] CLASS_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };

    public MageGui(ClassMagePlugin plugin) {
        this.plugin = plugin;
    }

    private enum ViewType { MAIN, SPELLS, PERKS, PREVIEW, RECIPE }

    private static final class Holder implements InventoryHolder {
        final ViewType type;
        final MageClass previewClass;
        Inventory inv;

        Holder(ViewType type, MageClass previewClass) {
            this.type = type;
            this.previewClass = previewClass;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private ItemStack item(Material mat, String name, List<String> lore, boolean glint) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> comps = new ArrayList<>();
                for (String line : lore) comps.add(Component.text(line));
                meta.lore(comps);
            }
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void fillBorder(Inventory inv, Material pane) {
        ItemStack filler = item(pane, " ", null, false);
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }
    }

    public void openMain(Player p) {
        Holder holder = new Holder(ViewType.MAIN, null);
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text("§5§lClassMage §7— Choose Your Class"));
        holder.inv = inv;
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        MageClass current = plugin.data().getClass(p.getUniqueId());
        int lvl = plugin.data().getLevel(p.getUniqueId());
        MageClass[] all = MageClass.values();

        for (int i = 0; i < all.length && i < CLASS_SLOTS.length; i++) {
            MageClass mc = all[i];
            boolean isCurrent = mc == current;
            List<String> lore = new ArrayList<>();
            lore.add("§7" + mc.tagline);
            lore.add("");
            lore.add("§fSpells: §e" + mc.spells.size() + " §7(Lv 1 → 42)");
            lore.add("§fPerks: §b" + mc.perks.size() + " passive tiers");
            lore.add("§7• Lv 1: §f" + mc.perks.get(0).name());
            lore.add("§7• Lv 45: §d" + mc.perks.get(3).name());
            lore.add("");
            if (isCurrent) {
                lore.add("§a✔ CURRENT CLASS");
                lore.add("§7Right-Click: View spells & perks");
            } else if (current == null) {
                lore.add("§aLeft-Click: Select (FREE)");
                lore.add("§7Right-Click: Inspect spells & perks");
            } else {
                lore.add("§eLeft-Click: Switch (Costs 1 Mage Orb)");
                lore.add("§7Right-Click: Inspect spells & perks");
            }
            String title = mc.color + "§l" + mc.displayName + (isCurrent ? " §a✔" : "");
            inv.setItem(CLASS_SLOTS[i], item(mc.icon, title, lore, isCurrent));
        }

        // Utility Row (slots 38, 40, 41, 42, 44)
        List<String> profileLore = new ArrayList<>();
        profileLore.add("§7Class: " + (current == null ? "§cNone" : current.color + current.displayName));
        profileLore.add("§7Level: §e" + lvl + "§7/§f" + plugin.data().maxLevel());
        profileLore.add("§7XP: §f" + plugin.data().getXp(p.getUniqueId()));
        profileLore.add("§7Progress: " + plugin.data().progressBar(p.getUniqueId()));
        profileLore.add("§7Mana: §b" + (int) plugin.mana().getMana(p) + "§7/§f" + (int) plugin.mana().getMaxMana(p));
        inv.setItem(38, item(Material.NETHER_STAR, "§e§lYour Mage Profile", profileLore, false));

        inv.setItem(40, item(Material.ENCHANTED_BOOK, "§d§lSpell Book",
                List.of("§7Browse and equip your unlocked", "§7spells (click any spell to equip)."), true));

        inv.setItem(41, item(Material.BEACON, "§b§lClass Perks",
                List.of("§7View your passive class perks", "§7and next level milestones."), false));

        inv.setItem(42, item(Material.BLAZE_ROD, "§6§lGet Mage Wand",
                List.of("§7Receive a Mage Wand bound", "§7to your current class.", "",
                        "§eRight-Click: §fCast Spell",
                        "§eShift+Right / F: §fNext Spell"), true));

        inv.setItem(44, item(Material.HEART_OF_THE_SEA, "§b§lMage Orb Recipe",
                List.of("§7View the crafting recipe used", "§7to switch Mage classes."), false));

        p.openInventory(inv);
    }

    public void openSpells(Player p) {
        MageClass mc = plugin.data().getClass(p.getUniqueId());
        if (mc == null) {
            p.sendMessage("§cPick a Mage class first!");
            openMain(p);
            return;
        }
        int lvl = plugin.data().getLevel(p.getUniqueId());
        int activeIdx = plugin.data().getSpellIndex(p.getUniqueId());
        Holder holder = new Holder(ViewType.SPELLS, mc);
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text(mc.color + "§l" + mc.displayName + " §7— Spell Book"));
        holder.inv = inv;
        fillBorder(inv, Material.BLACK_STAINED_GLASS_PANE);

        int[] spellSlots = {10, 12, 14, 16, 28, 30, 32, 34};
        for (int i = 0; i < mc.spells.size() && i < spellSlots.length; i++) {
            MageSpell s = mc.spells.get(i);
            boolean unlocked = lvl >= s.unlockLevel();
            boolean equipped = unlocked && i == activeIdx;
            double effCost = plugin.caster().effectiveManaCost(mc, lvl, s);
            double effCd = plugin.caster().effectiveCooldown(mc, lvl, s);
            List<String> lore = new ArrayList<>();
            lore.add("§7" + s.description());
            lore.add("");
            lore.add("§7Type: §f" + s.type());
            lore.add("§7Unlock Level: " + (unlocked ? "§a" : "§c") + "Lv " + s.unlockLevel());
            lore.add("§7Mana Cost: §b" + String.format("%.0f", effCost));
            lore.add("§7Cooldown: §e" + String.format("%.1fs", effCd));
            lore.add("§7Base Power: §c" + String.format("%.0f", s.power()));
            lore.add("");
            lore.add(equipped ? "§a✔ EQUIPPED" : unlocked ? "§eClick to Equip!" : "§cLocked — Reach Lv " + s.unlockLevel());

            Material mat = !unlocked ? Material.GRAY_DYE : (equipped ? Material.NETHER_STAR : mc.icon);
            inv.setItem(spellSlots[i], item(mat, (unlocked ? mc.color : "§8") + "§l" + s.name(), lore, equipped));
        }
        inv.setItem(49, item(Material.ARROW, "§e← Back to Classes", null, false));
        p.openInventory(inv);
    }

    public void openPerks(Player p, MageClass mc, boolean isPreview) {
        if (mc == null) {
            openMain(p);
            return;
        }
        int lvl = isPreview && mc != plugin.data().getClass(p.getUniqueId()) ? 0 : plugin.data().getLevel(p.getUniqueId());
        Holder holder = new Holder(isPreview ? ViewType.PREVIEW : ViewType.PERKS, mc);
        String title = mc.color + "§l" + mc.displayName + (isPreview ? " §7— Preview" : " §7— Class Perks");
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text(title));
        holder.inv = inv;
        fillBorder(inv, Material.BLACK_STAINED_GLASS_PANE);

        // Top row: 4 Perks
        int[] perkSlots = {10, 12, 14, 16};
        for (int i = 0; i < mc.perks.size() && i < perkSlots.length; i++) {
            MagePerk perk = mc.perks.get(i);
            boolean unlocked = lvl >= perk.unlockLevel();
            inv.setItem(perkSlots[i], item(
                    unlocked ? Material.EMERALD : Material.COAL,
                    (unlocked ? "§b§l" : "§8§l") + perk.name() + " §7(Lv " + perk.unlockLevel() + ")",
                    List.of("§f" + perk.description(), "",
                            isPreview && lvl == 0 ? "§ePassive Class Perk" : (unlocked ? "§a✔ ACTIVE" : "§cLocked — Reach Lv " + perk.unlockLevel())),
                    unlocked));
        }

        // Bottom rows: 8 Spells preview
        int[] spellSlots = {28, 29, 30, 31, 32, 33, 34, 39};
        for (int i = 0; i < mc.spells.size() && i < spellSlots.length; i++) {
            MageSpell s = mc.spells.get(i);
            inv.setItem(spellSlots[i], item(
                    mc.icon,
                    mc.color + "§l" + s.name() + " §7(Lv " + s.unlockLevel() + ")",
                    List.of("§7" + s.description(),
                            "§7Type: §f" + s.type() + " §7| Mana: §b" + (int) s.manaCost() + " §7| CD: §e" + s.cooldownSeconds() + "s"),
                    false));
        }

        inv.setItem(49, item(Material.ARROW, "§e← Back to Classes", null, false));
        p.openInventory(inv);
    }

    public void openRecipe(Player p) {
        Holder holder = new Holder(ViewType.RECIPE, null);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("§b§lMage Orb Recipe"));
        holder.inv = inv;
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(3, item(Material.ECHO_SHARD, "§3Echo Shard", null, false));
        inv.setItem(4, item(Material.DRAGON_BREATH, "§dDragon's Breath", null, false));
        inv.setItem(5, item(Material.ECHO_SHARD, "§3Echo Shard", null, false));

        inv.setItem(12, item(Material.NETHERITE_BLOCK, "§8Netherite Block", null, false));
        inv.setItem(13, item(Material.NETHER_STAR, "§eNether Star", null, true));
        inv.setItem(14, item(Material.NETHERITE_BLOCK, "§8Netherite Block", null, false));

        inv.setItem(21, item(Material.ECHO_SHARD, "§3Echo Shard", null, false));
        inv.setItem(22, item(Material.DRAGON_BREATH, "§dDragon's Breath", null, false));
        inv.setItem(23, item(Material.ECHO_SHARD, "§3Echo Shard", null, false));

        inv.setItem(16, plugin.createMageOrb(1));
        inv.setItem(18, item(Material.ARROW, "§e← Back to Classes", null, false));
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getInventory().getSize()) return;

        switch (holder.type) {
            case MAIN -> handleMainClick(p, slot, e.isRightClick());
            case SPELLS -> handleSpellClick(p, slot, holder.previewClass);
            case PERKS, PREVIEW -> {
                if (slot == 49) openMain(p);
            }
            case RECIPE -> {
                if (slot == 18) openMain(p);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }

    private void handleMainClick(Player p, int slot, boolean rightClick) {
        MageClass[] all = MageClass.values();
        for (int i = 0; i < all.length && i < CLASS_SLOTS.length; i++) {
            if (CLASS_SLOTS[i] == slot) {
                MageClass chosen = all[i];
                if (rightClick) {
                    openPerks(p, chosen, true);
                    return;
                }
                selectOrSwitchClass(p, chosen);
                return;
            }
        }
        if (slot == 40) openSpells(p);
        else if (slot == 41) openPerks(p, plugin.data().getClass(p.getUniqueId()), false);
        else if (slot == 42) {
            plugin.giveWand(p);
            p.closeInventory();
        } else if (slot == 44) {
            openRecipe(p);
        }
    }

    private void handleSpellClick(Player p, int slot, MageClass mc) {
        if (slot == 49) {
            openMain(p);
            return;
        }
        if (mc == null) return;
        int[] spellSlots = {10, 12, 14, 16, 28, 30, 32, 34};
        int lvl = plugin.data().getLevel(p.getUniqueId());
        for (int i = 0; i < mc.spells.size() && i < spellSlots.length; i++) {
            if (spellSlots[i] == slot) {
                MageSpell s = mc.spells.get(i);
                if (lvl < s.unlockLevel()) {
                    p.sendMessage("§cReach Mage Level " + s.unlockLevel() + " to unlock §e" + s.name() + "§c!");
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    return;
                }
                plugin.data().setSpellIndex(p.getUniqueId(), i);
                p.sendMessage("§aEquipped spell: " + mc.color + "§l" + s.name());
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                openSpells(p);
                return;
            }
        }
    }

    private void selectOrSwitchClass(Player p, MageClass chosen) {
        MageClass current = plugin.data().getClass(p.getUniqueId());
        if (current == chosen) {
            p.sendMessage("§eYou are already a " + chosen.color + chosen.displayName + "§e!");
            openSpells(p);
            return;
        }
        if (current != null && !plugin.consumeMageOrb(p)) {
            p.sendMessage("§cYou need a §bMage Orb §cto switch classes! View the recipe inside §e/mage§c.");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f);
            return;
        }
        plugin.data().setClass(p.getUniqueId(), chosen);
        plugin.perks().updateMaxHealthBonus(p, chosen, plugin.data().getLevel(p.getUniqueId()));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.15f);
        p.sendMessage("§aYou are now a " + chosen.color + "§l" + chosen.displayName + "§a!");
        p.sendMessage("§7Use your §dMage Wand §7to cast spells, or §e/mage spells §7to inspect them.");
        if (!plugin.hasWand(p)) {
            plugin.giveWand(p);
        }
        p.closeInventory();
    }
}
