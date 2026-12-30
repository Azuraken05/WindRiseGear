package me.windrise.weapons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

public final class ItemUpgrader {
    private static final int UPGRADE_VERSION = 6;

    private final BossWeaponsPlugin plugin;
    private final NamespacedKey bossKey;
    private final NamespacedKey upgradedKey;
    private final NamespacedKey dmgModKey;
    private final NamespacedKey spdModKey;
    private final NamespacedKey hpModKey;
    private final NamespacedKey armModKey;
    private final NamespacedKey moveModKey;

    public ItemUpgrader(BossWeaponsPlugin plugin) {
        this.plugin = plugin;
        this.bossKey = new NamespacedKey(plugin, "boss_id");
        this.upgradedKey = new NamespacedKey(plugin, "upgraded_v2");
        this.dmgModKey = new NamespacedKey(plugin, "mythic_dmg");
        this.spdModKey = new NamespacedKey(plugin, "mythic_spd");
        this.hpModKey = new NamespacedKey(plugin, "mythic_hp");
        this.armModKey = new NamespacedKey(plugin, "mythic_armor");
        this.moveModKey = new NamespacedKey(plugin, "mythic_move");
    }

    public boolean isUpgraded(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        Integer v = stack.getItemMeta().getPersistentDataContainer().get(upgradedKey, PersistentDataType.INTEGER);
        return v != null && v >= UPGRADE_VERSION;
    }

    public boolean upgradeInPlace(ItemStack stack, BossWeaponProfile profile) {
        if (stack == null || profile == null || stack.getType() == Material.AIR) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return false;

        // Preserve existing displayName, item_model, CustomModelData, and enchantments!
        meta.getPersistentDataContainer().set(bossKey, PersistentDataType.STRING, profile.bossId());
        meta.getPersistentDataContainer().set(upgradedKey, PersistentDataType.INTEGER, UPGRADE_VERSION);

        // Clean prior mythic_* modifiers to avoid duplicates
        removeOurModifiers(meta);

        // Vanilla player base attack damage is 1.0, so modifier = desired - 1.0
        if (stack.getType() == Material.BOW) {
            meta.addEnchant(Enchantment.INFINITY, 1, true);
        }
        if (stack.getType() != Material.BOW && stack.getType() != Material.CROSSBOW) {
            double dmgMod = Math.max(4.0, profile.attackDamage() - 1.0);
            meta.addAttributeModifier(Attribute.ATTACK_DAMAGE,
                    new AttributeModifier(dmgModKey, dmgMod, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            // Vanilla player base attack speed is 4.0
            meta.addAttributeModifier(Attribute.ATTACK_SPEED,
                    new AttributeModifier(spdModKey, profile.attackSpeed(), AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
        if (profile.bonusMaxHealth() > 0.0) {
            meta.addAttributeModifier(Attribute.MAX_HEALTH,
                    new AttributeModifier(hpModKey, profile.bonusMaxHealth(), AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
        if (profile.bonusArmor() > 0.0) {
            meta.addAttributeModifier(Attribute.ARMOR,
                    new AttributeModifier(armModKey, profile.bonusArmor(), AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }
        if (profile.moveSpeedBonus() > 0.0) {
            meta.addAttributeModifier(Attribute.MOVEMENT_SPEED,
                    new AttributeModifier(moveModKey, profile.moveSpeedBonus(), AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        }

        // Crisp mobile-friendly MYTHIC lore
        List<Component> lore = new ArrayList<>();
        lore.add(clean("&d&l✦ MYTHIC BOSS WEAPON &8(" + profile.bossDisplayName() + ")"));
        StringBuilder stats = new StringBuilder("&c⚔ " + formatNum(profile.attackDamage()) + " DMG &8| &b⚡ " + profile.speedLabel());
        if (profile.bonusMaxHealth() > 0) stats.append(" &8| &a+").append(formatNum(profile.bonusMaxHealth())).append(" HP");
        if (profile.bonusArmor() > 0) stats.append(" &8| &9+").append(formatNum(profile.bonusArmor())).append(" ARM");
        lore.add(clean(stats.toString()));
        lore.add(Component.empty());
        lore.add(clean("&e[Passive] &f" + profile.passiveName() + " &7— " + profile.passiveDesc()));
        lore.add(clean("&b[Use] &f" + profile.useName() + " &8(" + profile.useCooldownSec() + "s)"));
        lore.add(clean("&d[Ult] &f" + profile.ultName() + " &8(" + profile.ultCooldownSec() + "s)"));
        lore.add(clean("&8Trigger Ult: Crouch+Use • 2x-Tap • Offhand(F) • /skill"));
        if (meta.isUnbreakable()) {
            lore.add(clean("&6Unbreakable"));
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        }
        meta.lore(lore);
        stack.setItemMeta(meta);
        return true;
    }

    public ItemStack createFresh(BossWeaponProfile profile) {
        ItemStack stack = new ItemStack(profile.defaultMaterial());
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(clean("&d&l" + profile.canonicalName()));
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
            try {
                meta.setItemModel(new NamespacedKey("windrise", profile.defaultModelSlug()));
            } catch (Throwable ignored) {
            }
            if (profile.defaultMaterial() == Material.BOW) {
                meta.addEnchant(Enchantment.POWER, 9, true);
                meta.addEnchant(Enchantment.UNBREAKING, 5, true);
                meta.addEnchant(Enchantment.INFINITY, 1, true);
            } else if (profile.defaultMaterial() == Material.TRIDENT) {
                meta.addEnchant(Enchantment.IMPALING, 8, true);
                meta.addEnchant(Enchantment.LOYALTY, 3, true);
                meta.addEnchant(Enchantment.UNBREAKING, 5, true);
            } else {
                meta.addEnchant(Enchantment.SHARPNESS, 9, true);
                meta.addEnchant(Enchantment.LOOTING, 5, true);
                meta.addEnchant(Enchantment.UNBREAKING, 5, true);
            }
            stack.setItemMeta(meta);
        }
        upgradeInPlace(stack, profile);
        return stack;
    }

    private void removeOurModifiers(ItemMeta meta) {
        var existing = meta.getAttributeModifiers();
        if (existing == null || existing.isEmpty()) return;
        Set<NamespacedKey> ours = Set.of(dmgModKey, spdModKey, hpModKey, armModKey, moveModKey);
        List<Map.Entry<Attribute, AttributeModifier>> toRemove = new ArrayList<>();
        for (var e : existing.entries()) {
            if (ours.contains(e.getValue().getKey())) {
                toRemove.add(e);
            }
        }
        for (var e : toRemove) {
            meta.removeAttributeModifier(e.getKey(), e.getValue());
        }
    }

    private Component clean(String s) {
        return plugin.color(s).decoration(TextDecoration.ITALIC, false);
    }

    private static String formatNum(double v) {
        return (v == Math.floor(v)) ? String.valueOf((long) v) : String.format(Locale.US, "%.1f", v);
    }
}
