package me.windrise.pets;

import org.bukkit.potion.PotionEffectType;

import java.util.List;

public record PetDefinition(
        String id,
        String displayName,
        String series,
        PetRarity rarity,
        boolean flying,
        double bonusHealth,
        List<EffectBuff> buffs,
        String summary
) {
    public record EffectBuff(PotionEffectType type, int amplifier) {}
}
