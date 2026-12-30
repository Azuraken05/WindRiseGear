package me.windrise.mage;

public enum SpellType {
    BOLT,
    BURST,
    HEAL,
    BUFF,
    DASH,
    BEAM,
    PULL,
    METEOR,
    CHAIN,
    DOMAIN;

    public boolean isOffensive() {
        return this != HEAL && this != BUFF;
    }
}
