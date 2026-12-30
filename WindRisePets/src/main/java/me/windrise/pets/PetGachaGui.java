package me.windrise.pets;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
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

import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class PetGachaGui implements Listener {
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0");
    private final WindRisePetsPlugin plugin;

    public PetGachaGui(WindRisePetsPlugin plugin) {
        this.plugin = plugin;
    }

    private enum View { AZURARA, COLLECTION, SHOWCASE, RESULTS }

    private static final class Holder implements InventoryHolder {
        final View view;
        final int page;
        final List<String> slotPetIds = new ArrayList<>();
        Inventory inv;

        Holder(View view, int page) {
            this.view = view;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private ItemStack button(Material mat, String name, List<String> lore, boolean glint) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> comps = new ArrayList<>();
                for (String s : lore) comps.add(Component.text(s));
                meta.lore(comps);
            }
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack petIcon(PetDefinition def, List<String> extraLore, boolean glint) {
        ItemStack stack = plugin.followers().createPetModelItem(def);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(def.rarity().color + def.displayName() + " §7[" + def.rarity().label + "]"));
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text("§7Series: §f" + def.series()));
            lore.add(Component.text("§ePerks: §f" + def.summary()));
            if (def.flying()) lore.add(Component.text("§b✦ Floating Companion"));
            if (extraLore != null && !extraLore.isEmpty()) {
                lore.add(Component.empty());
                for (String s : extraLore) lore.add(Component.text(s));
            }
            meta.lore(lore);
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public double currentMythicChance(int pity) {
        double base = plugin.getConfig().getDouble("gacha.base-mythic-percent", 1.5);
        int soft = plugin.getConfig().getInt("gacha.soft-pity-start", 60);
        int hard = plugin.getConfig().getInt("gacha.hard-pity", 75);
        double step = plugin.getConfig().getDouble("gacha.soft-pity-step-percent", 6.0);
        if (pity + 1 >= hard) return 100.0;
        if (pity + 1 >= soft) {
            return Math.min(100.0, base + ((pity + 1 - soft) + 1) * step);
        }
        return base;
    }

    public void openAzuraraGacha(Player p) {
        Holder h = new Holder(View.AZURARA, 0);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("§d§l✦ Azurara's Pet Gacha"));
        h.inv = inv;

        ItemStack bg = button(Material.MAGENTA_STAINED_GLASS_PANE, " ", null, false);
        for (int i = 0; i < 54; i++) inv.setItem(i, bg);

        int pity = plugin.data().getPity(p.getUniqueId());
        int totalRolls = plugin.data().getTotalRolls(p.getUniqueId());
        int soft = plugin.getConfig().getInt("gacha.soft-pity-start", 60);
        int hard = plugin.getConfig().getInt("gacha.hard-pity", 75);
        double oneCost = plugin.getConfig().getDouble("gacha.single-roll-cost", 25000.0);
        double tenCost = plugin.getConfig().getDouble("gacha.ten-roll-cost", 225000.0);
        double mythicPct = currentMythicChance(pity);
        double bal = plugin.vault().balance(p);

        // Featured Mythic Banner row (top row)
        String[] featured = {"chiikawa", "totoro", "doraemon", "paimon", "kirby", "pikachu", "sylveon"};
        for (int i = 0; i < featured.length; i++) {
            PetDefinition d = plugin.registry().get(featured[i]);
            if (d != null) inv.setItem(10 + i, petIcon(d, List.of("§6★ Featured MYTHIC Pet!"), true));
        }

        // Roll 1x
        inv.setItem(29, button(Material.EMERALD, "§a§lRoll 1x Pet",
                List.of("§7Cost: §6$" + MONEY.format(oneCost),
                        "§7Your Balance: §e$" + MONEY.format(bal),
                        "§7Mythic Chance: §d" + String.format("%.1f%%", mythicPct),
                        "", "§eClick to summon 1 companion!"), true));

        // Pity Info
        inv.setItem(31, button(Material.NETHER_STAR, "§6§lPity Counter & Rates",
                List.of("§7Pity Progress: §e" + pity + " §7/ §d" + soft + " Soft §7/ §c" + hard + " Hard",
                        "§7Current Mythic Rate: §6" + String.format("%.1f%%", mythicPct),
                        "§7Total Rolls: §f" + totalRolls,
                        "",
                        "§6Mythic (" + plugin.registry().byRarity(PetRarity.MYTHIC).size() + "): §f" + plugin.getConfig().getDouble("gacha.base-mythic-percent", 1.5) + "% §7(60+ Soft Pity!)",
                        "§5Epic (" + plugin.registry().byRarity(PetRarity.EPIC).size() + "): §f" + plugin.getConfig().getDouble("gacha.base-epic-percent", 7.5) + "%",
                        "§bRare (" + plugin.registry().byRarity(PetRarity.RARE).size() + "): §f" + plugin.getConfig().getDouble("gacha.base-rare-percent", 15.0) + "%",
                        "§aUncommon (" + plugin.registry().byRarity(PetRarity.UNCOMMON).size() + "): §f" + plugin.getConfig().getDouble("gacha.base-uncommon-percent", 28.0) + "%",
                        "§fCommon (" + plugin.registry().byRarity(PetRarity.COMMON).size() + "): §f48.0%",
                        "§7Duplicates upgrade Pet Level (max Lv.5) + 25% refund!"), false));

        // Roll 10x
        inv.setItem(33, button(Material.DIAMOND, "§b§lRoll 10x Pets (Save 10%!)",
                List.of("§7Cost: §6$" + MONEY.format(tenCost),
                        "§7Your Balance: §e$" + MONEY.format(bal),
                        "§a✔ Guaranteed Rare+ on 10th pull!",
                        "", "§eClick to summon 10 companions!"), true));

        // Bottom nav
        inv.setItem(47, button(Material.CHEST, "§e§lMy Pet Collection",
                List.of("§7Equip, summon, or dismiss your owned pets."), false));
        inv.setItem(51, button(Material.BOOK, "§d§lAll " + plugin.registry().all().size() + " Pets Showcase",
                List.of("§7Chiikawa, Sanrio, Paimon, Ghibli,", "§7Doraemon, Anpanman, Kirby, Pokemon & Eeveelutions!"), false));

        p.openInventory(inv);
    }

    public void openCollection(Player p) {
        openCollection(p, 0);
    }

    public void openCollection(Player p, int page) {
        Map<String, Integer> owned = plugin.data().getOwnedPets(p.getUniqueId());
        List<PetDefinition> list = new ArrayList<>();
        for (PetDefinition def : plugin.registry().all()) {
            if (owned.getOrDefault(def.id(), 0) > 0) list.add(def);
        }
        int perPage = 45;
        int maxPage = Math.max(0, (list.size() - 1) / perPage);
        int curPage = Math.max(0, Math.min(page, maxPage));

        Holder h = new Holder(View.COLLECTION, curPage);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("§e§lMy Pets §7(" + (curPage + 1) + "/" + (maxPage + 1) + ")"));
        h.inv = inv;

        ItemStack bg = button(Material.GRAY_STAINED_GLASS_PANE, " ", null, false);
        for (int i = 0; i < 54; i++) inv.setItem(i, bg);

        String activeId = plugin.data().getActivePetId(p.getUniqueId());
        int start = curPage * perPage;
        for (int i = 0; i < perPage && start + i < list.size(); i++) {
            PetDefinition def = list.get(start + i);
            int lvl = owned.getOrDefault(def.id(), 1);
            boolean active = def.id().equals(activeId);
            List<String> extra = new ArrayList<>();
            double perLv = def.rarity() == PetRarity.MYTHIC ? 2.0 : 1.0;
            int bonusHp = (int) Math.round(def.bonusHealth() + Math.max(0, lvl - 1) * perLv);
            extra.add("§7Level: §eLv." + lvl + "/5 §7(Total: §a+" + bonusHp + " HP§7)");
            extra.add(active ? "§a✔ CURRENTLY FOLLOWING (Click to dismiss)" : "§eClick to summon & follow!");
            inv.setItem(i, petIcon(def, extra, active));
            h.slotPetIds.add(def.id());
        }

        if (list.isEmpty()) {
            inv.setItem(22, button(Material.BARRIER, "§cNo Pets Owned Yet!",
                    List.of("§7Visit §dAzurara §7in Central to roll", "§7or trade with §e/pets trade <player>§7!"), false));
        }

        inv.setItem(45, button(Material.BARRIER, "§cDismiss Active Pet",
                List.of("§7Hide your currently following pet."), false));
        if (curPage > 0) inv.setItem(46, button(Material.ARROW, "§e◀ Prev Page", null, false));

        Location tl = plugin.trader().getTraderLocation();
        String coords = tl == null ? "Central" : tl.getBlockX() + ", " + tl.getBlockY() + ", " + tl.getBlockZ();
        inv.setItem(49, button(Material.COMPASS, "§d§lAzurara & Pet Trading",
                List.of("§7Visit Azurara at: §e" + coords,
                        "§7Trade Pets: §a/pets trade <player>"), false));
        if (curPage < maxPage) inv.setItem(52, button(Material.ARROW, "§eNext Page ▶", null, false));
        inv.setItem(53, button(Material.NETHER_STAR, "§6Pity: §e" + plugin.data().getPity(p.getUniqueId()) + "/60",
                List.of("§7Mythic Rate: §6" + String.format("%.1f%%", currentMythicChance(plugin.data().getPity(p.getUniqueId()))),
                        "§7Total Rolls: §f" + plugin.data().getTotalRolls(p.getUniqueId())), false));

        p.openInventory(inv);
    }

    public void openShowcase(Player p) {
        openShowcase(p, 0);
    }

    public void openShowcase(Player p, int page) {
        List<PetDefinition> ordered = new ArrayList<>();
        for (PetRarity r : new PetRarity[]{PetRarity.MYTHIC, PetRarity.EPIC, PetRarity.RARE, PetRarity.UNCOMMON, PetRarity.COMMON}) {
            ordered.addAll(plugin.registry().byRarity(r));
        }
        int perPage = 45;
        int maxPage = Math.max(0, (ordered.size() - 1) / perPage);
        int curPage = Math.max(0, Math.min(page, maxPage));

        Holder h = new Holder(View.SHOWCASE, curPage);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("§d§lAll " + ordered.size() + " Pets §7(" + (curPage + 1) + "/" + (maxPage + 1) + ")"));
        h.inv = inv;

        int start = curPage * perPage;
        for (int i = 0; i < perPage && start + i < ordered.size(); i++) {
            PetDefinition d = ordered.get(start + i);
            int lvl = plugin.data().getPetLevel(p.getUniqueId(), d.id());
            inv.setItem(i, petIcon(d, List.of(lvl > 0 ? "§a✔ Owned (Lv." + lvl + ")" : "§cNot owned yet"), d.rarity() == PetRarity.MYTHIC));
        }
        if (curPage > 0) inv.setItem(46, button(Material.ARROW, "§e◀ Prev Page", null, false));
        inv.setItem(49, button(Material.ARROW, "§e← Back", null, false));
        if (curPage < maxPage) inv.setItem(52, button(Material.ARROW, "§eNext Page ▶", null, false));
        p.openInventory(inv);
    }

    private void performRoll(Player p, int count) {
        if (!plugin.vault().isAvailable()) {
            p.sendMessage("§cVault economy is not available — cannot roll right now!");
            return;
        }
        double cost = count == 10
                ? plugin.getConfig().getDouble("gacha.ten-roll-cost", 225000.0)
                : plugin.getConfig().getDouble("gacha.single-roll-cost", 25000.0);
        if (!plugin.vault().has(p, cost) || !plugin.vault().withdraw(p, cost)) {
            p.sendMessage("§cYou need §6$" + MONEY.format(cost) + " §cto roll! (Balance: §e$" + MONEY.format(plugin.vault().balance(p)) + "§c)");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f);
            return;
        }

        double singleBase = plugin.getConfig().getDouble("gacha.single-roll-cost", 25000.0);
        double refundRate = plugin.getConfig().getDouble("gacha.duplicate-refund-percent", 0.25);

        List<PetDefinition> pulled = new ArrayList<>();
        List<String> tags = new ArrayList<>();
        double totalRefund = 0.0;

        for (int i = 0; i < count; i++) {
            int pity = plugin.data().getPity(p.getUniqueId());
            boolean forceRarePlus = (count == 10 && i == 9);
            PetRarity rarity = rollRarity(pity, forceRarePlus);
            List<PetDefinition> pool = plugin.registry().byRarity(rarity);
            PetDefinition def = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));

            plugin.data().addRoll(p.getUniqueId());
            if (rarity == PetRarity.MYTHIC) {
                plugin.data().setPity(p.getUniqueId(), 0);
            } else {
                plugin.data().setPity(p.getUniqueId(), pity + 1);
            }

            boolean isNew = plugin.data().grantPet(p.getUniqueId(), def.id());
            if (isNew) {
                tags.add("§a§lNEW!");
            } else {
                double ref = Math.round(singleBase * refundRate);
                totalRefund += ref;
                tags.add("§eDUP +Lv (Refund $" + MONEY.format(ref) + ")");
            }
            pulled.add(def);

            if (rarity == PetRarity.MYTHIC) {
                Bukkit.broadcast(plugin.color("&6&l★ MYTHIC PET PULL! &e" + p.getName()
                        + " &fsummoned &6&l" + def.displayName() + " &7(" + def.series() + ") &ffrom Azurara!"));
                plugin.discord().sendMessage("🌟 **MYTHIC PET PULL!** **" + p.getName()
                        + "** just summoned **" + def.displayName() + "** (*" + def.series()
                        + "*) from **Azurara**! (Total Rolls: " + plugin.data().getTotalRolls(p.getUniqueId()) + ")");
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
                p.getWorld().spawnParticle(Particle.FIREWORK, p.getLocation().add(0, 1.8, 0), 35, 0.8, 0.8, 0.8, 0.12);
            }
        }
        if (totalRefund > 0) plugin.vault().deposit(p, totalRefund);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.25f);

        // Open results chest GUI
        Holder h = new Holder(View.RESULTS, 0);
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("§6§l✦ Summon Results!"));
        h.inv = inv;
        ItemStack bg = button(Material.BLACK_STAINED_GLASS_PANE, " ", null, false);
        for (int i = 0; i < 27; i++) inv.setItem(i, bg);

        if (pulled.size() == 1) {
            inv.setItem(13, petIcon(pulled.get(0), List.of(tags.get(0)), pulled.get(0).rarity() == PetRarity.MYTHIC));
        } else {
            int[] slots = {2, 3, 4, 5, 6, 11, 12, 13, 14, 15};
            for (int i = 0; i < pulled.size() && i < slots.length; i++) {
                inv.setItem(slots[i], petIcon(pulled.get(i), List.of(tags.get(i)), pulled.get(i).rarity() == PetRarity.MYTHIC));
            }
        }
        inv.setItem(22, button(Material.ARROW, "§e← Back to Azurara", null, false));
        p.openInventory(inv);
    }

    private PetRarity rollRarity(int pity, boolean forceRarePlus) {
        double mythicPct = currentMythicChance(pity);
        double epicPct = plugin.getConfig().getDouble("gacha.base-epic-percent", 7.5);
        double rarePct = plugin.getConfig().getDouble("gacha.base-rare-percent", 15.0);
        double uncPct = plugin.getConfig().getDouble("gacha.base-uncommon-percent", 28.0);

        double roll = ThreadLocalRandom.current().nextDouble() * 100.0;
        if (roll < mythicPct) return PetRarity.MYTHIC;
        if (roll < mythicPct + epicPct) return PetRarity.EPIC;
        if (roll < mythicPct + epicPct + rarePct) return PetRarity.RARE;
        if (forceRarePlus) return PetRarity.RARE;
        if (roll < mythicPct + epicPct + rarePct + uncPct) return PetRarity.UNCOMMON;
        return PetRarity.COMMON;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getInventory().getSize()) return;

        switch (h.view) {
            case AZURARA -> {
                if (slot == 29) performRoll(p, 1);
                else if (slot == 33) performRoll(p, 10);
                else if (slot == 47) openCollection(p);
                else if (slot == 51) openShowcase(p);
            }
            case COLLECTION -> {
                if (slot == 45) {
                    plugin.data().setActivePetId(p.getUniqueId(), null);
                    plugin.followers().dismiss(p);
                    p.sendMessage("§eDismissed your active pet.");
                    openCollection(p, h.page);
                } else if (slot == 46 && h.page > 0) {
                    openCollection(p, h.page - 1);
                } else if (slot == 52) {
                    openCollection(p, h.page + 1);
                } else if (slot < h.slotPetIds.size()) {
                    String clicked = h.slotPetIds.get(slot);
                    String cur = plugin.data().getActivePetId(p.getUniqueId());
                    if (clicked.equals(cur)) {
                        plugin.data().setActivePetId(p.getUniqueId(), null);
                        plugin.followers().dismiss(p);
                        p.sendMessage("§eDismissed your pet.");
                    } else {
                        plugin.data().setActivePetId(p.getUniqueId(), clicked);
                        PetDefinition d = plugin.registry().get(clicked);
                        if (d != null) {
                            plugin.followers().summon(p, d);
                            p.sendMessage("§aSummoned " + d.rarity().color + d.displayName() + "§a! §7(" + d.summary() + ")");
                            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.4f);
                        }
                    }
                    openCollection(p, h.page);
                }
            }
            case SHOWCASE -> {
                if (slot == 46 && h.page > 0) openShowcase(p, h.page - 1);
                else if (slot == 52) openShowcase(p, h.page + 1);
                else if (slot == 49) openAzuraraGacha(p);
            }
            case RESULTS -> {
                if (slot == 22) openAzuraraGacha(p);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
