package me.windrise.gear;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class GuiHolder implements InventoryHolder {
    public enum MenuType {
        ARMOR_SHOP,
        CENTRAL_HUB,
        GUIDE,
        RANKINGS,
        DAILY
    }

    private final MenuType type;
    private final String subId;
    private Inventory inventory;

    public GuiHolder(MenuType type) {
        this(type, "");
    }

    public GuiHolder(MenuType type, String subId) {
        this.type = type;
        this.subId = subId == null ? "" : subId;
    }

    public MenuType getType() {
        return type;
    }

    public String getSubId() {
        return subId;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
