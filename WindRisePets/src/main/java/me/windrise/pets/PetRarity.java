package me.windrise.pets;

import org.bukkit.Material;

public enum PetRarity {
    COMMON("Common", "§f", Material.WHITE_STAINED_GLASS_PANE),
    UNCOMMON("Uncommon", "§a", Material.LIME_STAINED_GLASS_PANE),
    RARE("Rare", "§b", Material.LIGHT_BLUE_STAINED_GLASS_PANE),
    EPIC("Epic", "§5", Material.PURPLE_STAINED_GLASS_PANE),
    MYTHIC("Mythic", "§6§l", Material.YELLOW_STAINED_GLASS_PANE);

    public final String label;
    public final String color;
    public final Material pane;

    PetRarity(String label, String color, Material pane) {
        this.label = label;
        this.color = color;
        this.pane = pane;
    }
}
