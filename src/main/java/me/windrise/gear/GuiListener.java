package me.windrise.gear;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

public final class GuiListener implements Listener {
    private final GearPlugin plugin;

    public GuiListener(GearPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof GuiHolder holder)) return;

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player) || !player.isOnline()) return;
        Inventory clicked = event.getClickedInventory();
        if (clicked == null || !clicked.equals(top)) return;

        String action = plugin.getItemFactory().actionOf(event.getCurrentItem());
        if (action == null || action.isEmpty()) return;

        switch (holder.getType()) {
            case ARMOR_SHOP -> plugin.getArmorShop().handleClick(player, action);
            case CENTRAL_HUB -> plugin.getCentralMenu().handleHubClick(player, action);
            case GUIDE -> plugin.getCentralMenu().handleGuideClick(player, action);
            case RANKINGS -> plugin.getRankingsManager().handleClick(player, action);
            case DAILY -> plugin.getDailyRewardManager().handleClick(player, action);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuiHolder) {
            event.setCancelled(true);
        }
    }
}
