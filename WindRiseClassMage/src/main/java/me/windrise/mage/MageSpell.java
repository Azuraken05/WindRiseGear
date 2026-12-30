package me.windrise.mage;

public record MageSpell(
        String name,
        int unlockLevel,
        double manaCost,
        double cooldownSeconds,
        SpellType type,
        double power,
        double range,
        String effectTag,
        String description
) {}
