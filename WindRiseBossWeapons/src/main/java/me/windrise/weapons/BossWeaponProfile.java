package me.windrise.weapons;

import org.bukkit.Material;

import java.util.Set;

public record BossWeaponProfile(
        String bossId,
        String bossDisplayName,
        String canonicalName,
        Material defaultMaterial,
        String defaultModelSlug,
        double attackDamage,
        double attackSpeed,
        double bonusMaxHealth,
        double bonusArmor,
        double moveSpeedBonus,
        String passiveName,
        String passiveDesc,
        String useName,
        String useDesc,
        int useCooldownSec,
        String ultName,
        String ultDesc,
        int ultCooldownSec,
        String accentHex,
        String secondaryHex,
        Set<String> matchedSlugs
) {
    public String speedLabel() {
        if (attackSpeed >= -1.95) return "Very Fast";
        if (attackSpeed >= -2.25) return "Fast";
        if (attackSpeed >= -2.45) return "Balanced";
        return "Heavy";
    }
}
