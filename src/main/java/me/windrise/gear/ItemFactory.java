package me.windrise.gear;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

public final class ItemFactory {
    public static final List<String> ARMOR_ITEMS = List.of("helmet", "chestplate", "leggings", "boots");
    public static final String ID_CORE = "core";
    public static final String ID_SERVER_MENU = "server_menu";
    private static final DecimalFormat STAT_FMT = new DecimalFormat("0.#");

    public enum ArmorTier {
        WINDWALKER("windwalker", "WindWalker", "&a", "windwalker_",
                Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.IRON_BLOCK),
        STORMGUARD("stormguard", "StormGuard", "&9", "stormguard_",
                Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS, Material.DIAMOND_BLOCK),
        WINDRISE("windrise", "WindRise", "&b", "",
                Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS, Material.NETHERITE_BLOCK);

        private final String key;
        private final String displayName;
        private final String colorCode;
        private final String idPrefix;
        private final Material helmet;
        private final Material chestplate;
        private final Material leggings;
        private final Material boots;
        private final Material fullSetIcon;

        ArmorTier(String key, String displayName, String colorCode, String idPrefix,
                  Material helmet, Material chestplate, Material leggings, Material boots, Material fullSetIcon) {
            this.key = key;
            this.displayName = displayName;
            this.colorCode = colorCode;
            this.idPrefix = idPrefix;
            this.helmet = helmet;
            this.chestplate = chestplate;
            this.leggings = leggings;
            this.boots = boots;
            this.fullSetIcon = fullSetIcon;
        }

        public String getKey() {
            return key;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getColorCode() {
            return colorCode;
        }

        public Material getFullSetIcon() {
            return fullSetIcon;
        }

        public String itemId(String piece) {
            return idPrefix + piece;
        }

        public Material materialFor(String piece) {
            return switch (piece) {
                case "helmet" -> helmet;
                case "chestplate" -> chestplate;
                case "leggings" -> leggings;
                default -> boots;
            };
        }

        public static ArmorTier fromKey(String raw) {
            if (raw == null) return null;
            for (ArmorTier t : values()) {
                if (t.key.equalsIgnoreCase(raw)) return t;
            }
            return null;
        }
    }

    private final GearPlugin plugin;
    private final NamespacedKey itemKey;
    private final NamespacedKey actionKey;

    public ItemFactory(GearPlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "item");
        this.actionKey = new NamespacedKey(plugin, "gui_action");
    }

    public NamespacedKey getItemKey() {
        return itemKey;
    }

    public String idOf(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
    }

    public String actionOf(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    public List<String> allArmorItemIds() {
        List<String> ids = new ArrayList<>(ArmorTier.values().length * ARMOR_ITEMS.size());
        for (ArmorTier tier : ArmorTier.values()) {
            for (String piece : ARMOR_ITEMS) {
                ids.add(tier.itemId(piece));
            }
        }
        return ids;
    }

    public ArmorTier tierOf(String id) {
        if (id == null) return null;
        if (ARMOR_ITEMS.contains(id)) return ArmorTier.WINDRISE;
        for (ArmorTier tier : ArmorTier.values()) {
            if (tier == ArmorTier.WINDRISE) continue;
            for (String piece : ARMOR_ITEMS) {
                if (tier.itemId(piece).equals(id)) return tier;
            }
        }
        return null;
    }

    public String slotNameOf(String id) {
        if (id == null) return null;
        if (ARMOR_ITEMS.contains(id)) return id;
        for (ArmorTier tier : ArmorTier.values()) {
            if (tier == ArmorTier.WINDRISE) continue;
            for (String piece : ARMOR_ITEMS) {
                if (tier.itemId(piece).equals(id)) return piece;
            }
        }
        return null;
    }

    public boolean isArmorPiece(String id) {
        return tierOf(id) != null;
    }

    public boolean isBossCore(ItemStack item) {
        return ID_CORE.equals(idOf(item));
    }

    public boolean isServerMenu(ItemStack item) {
        return ID_SERVER_MENU.equals(idOf(item));
    }

    public double extraHealthFor(ArmorTier tier) {
        if (tier == ArmorTier.WINDRISE) return 5.0;
        double def = tier == ArmorTier.WINDWALKER ? 2.0 : 3.0;
        return Math.max(0.0, plugin.getConfig().getDouble("armor-tiers." + tier.getKey() + ".extra-health", def));
    }

    public double damageReductionFor(ArmorTier tier) {
        if (tier == ArmorTier.WINDRISE) return 5.0;
        double def = tier == ArmorTier.WINDWALKER ? 2.0 : 3.5;
        return Math.max(0.0, plugin.getConfig().getDouble("armor-tiers." + tier.getKey() + ".damage-reduction-percent", def));
    }

    public double priceFor(ArmorTier tier, String piece) {
        if (tier == ArmorTier.WINDRISE) {
            return Math.max(0.0, plugin.getConfig().getDouble("prices." + piece, 250000.0));
        }
        double def = tier == ArmorTier.WINDWALKER ? 35000.0 : 100000.0;
        return Math.max(0.0, plugin.getConfig().getDouble("armor-tiers." + tier.getKey() + ".prices." + piece, def));
    }

    public int coresFor(ArmorTier tier) {
        if (tier == ArmorTier.WINDRISE) {
            return Math.max(0, plugin.getConfig().getInt("cores-per-armor-piece", 1));
        }
        return Math.max(0, plugin.getConfig().getInt("armor-tiers." + tier.getKey() + ".cores-per-piece", 0));
    }

    public static String formatStat(double val) {
        return STAT_FMT.format(val);
    }

    public ItemStack createGearOrCore(String id) {
        if (ID_CORE.equals(id)) {
            ItemStack item = new ItemStack(Material.NETHER_STAR);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(Component.text("Boss Core", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
                meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, ID_CORE);
                item.setItemMeta(meta);
            }
            return item;
        }

        ArmorTier tier = tierOf(id);
        String piece = slotNameOf(id);
        if (tier == null || piece == null) {
            return createGearOrCore(ID_CORE);
        }

        Material type = tier.materialFor(piece);
        String prettyPiece = Character.toUpperCase(piece.charAt(0)) + piece.substring(1);
        String fullName = tier.getColorCode() + tier.getDisplayName() + " " + prettyPiece;

        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.displayName(plugin.guiComponent(fullName));
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);

        EquipmentSlot slot = type.getEquipmentSlot();
        type.getDefaultAttributeModifiers(slot).forEach(meta::addAttributeModifier);

        double extraHp = extraHealthFor(tier);
        if (extraHp > 0.0) {
            meta.addAttributeModifier(Attribute.MAX_HEALTH, new AttributeModifier(
                    new NamespacedKey(plugin, "health_" + id), extraHp,
                    AttributeModifier.Operation.ADD_NUMBER, slot.getGroup()));
        }

        double hearts = extraHp / 2.0;
        double dr = damageReductionFor(tier);
        meta.lore(List.of(Component.text(
                "+" + formatStat(hearts) + " hearts, " + formatStat(dr) + "% less damage",
                NamedTextColor.GRAY
        )));
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createServerMenuItem() {
        String name = plugin.getConfig().getString("central.menu.item-name", "&bServer Menu");
        List<String> loreLines = plugin.getConfig().getStringList("central.menu.item-lore");
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.displayName(plugin.guiComponent(name));
        List<Component> lore = new ArrayList<>(loreLines.size());
        for (String line : loreLines) {
            lore.add(plugin.guiComponent(line));
        }
        if (!lore.isEmpty()) {
            meta.lore(lore);
        }
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, ID_SERVER_MENU);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack guiItem(Material material, String displayName, List<String> loreLines, String action) {
        ItemStack item = new ItemStack(material == null || material.isAir() ? Material.BOOK : material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.displayName(plugin.guiComponent(displayName));
        if (loreLines != null && !loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(plugin.guiComponent(line));
            }
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        if (action != null && !action.isEmpty()) {
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        }
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack fillerPane() {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            meta.setHideTooltip(true);
            item.setItemMeta(meta);
        }
        return item;
    }
}
