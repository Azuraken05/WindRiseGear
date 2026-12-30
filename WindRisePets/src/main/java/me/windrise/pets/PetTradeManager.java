package me.windrise.pets;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public final class PetTradeManager implements Listener {
    private static final int[] LEFT_OFFER_SLOTS = {0, 1, 2, 9, 10, 11};
    private static final int[] RIGHT_OFFER_SLOTS = {6, 7, 8, 15, 16, 17};
    private static final int[] INV_SLOTS = {36, 37, 38, 39, 40, 41, 42, 43, 44};
    private static final int READY_SLOT = 31;
    private static final int PREV_SLOT = 45;
    private static final int CANCEL_SLOT = 49;
    private static final int NEXT_SLOT = 53;

    private final WindRisePetsPlugin plugin;
    private final Map<UUID, TradeRequest> pending = new HashMap<>(); // target -> request
    private final Map<UUID, TradeSession> activeSessions = new HashMap<>();
    private final Set<UUID> internalSwap = new HashSet<>();

    private record TradeRequest(UUID sender, long expiresMs) {}

    private static final class TradeSession {
        final UUID a;
        final UUID b;
        final List<String> offerA = new ArrayList<>();
        final List<String> offerB = new ArrayList<>();
        boolean readyA = false;
        boolean readyB = false;
        int pageA = 0;
        int pageB = 0;
        boolean finished = false;

        TradeSession(UUID a, UUID b) {
            this.a = a;
            this.b = b;
        }

        List<String> offerOf(UUID u) { return u.equals(a) ? offerA : offerB; }
        List<String> partnerOffer(UUID u) { return u.equals(a) ? offerB : offerA; }
        boolean readyOf(UUID u) { return u.equals(a) ? readyA : readyB; }
        boolean partnerReady(UUID u) { return u.equals(a) ? readyB : readyA; }
        int pageOf(UUID u) { return u.equals(a) ? pageA : pageB; }
        void setPage(UUID u, int p) { if (u.equals(a)) pageA = Math.max(0, p); else pageB = Math.max(0, p); }
        void toggleReady(UUID u) { if (u.equals(a)) readyA = !readyA; else readyB = !readyB; }
        void resetReady() { readyA = false; readyB = false; }
        UUID partnerOf(UUID u) { return u.equals(a) ? b : a; }
    }

    private static final class TradeHolder implements InventoryHolder {
        final TradeSession session;
        final UUID viewer;
        final List<String> shownOwned = new ArrayList<>();
        Inventory inv;

        TradeHolder(TradeSession session, UUID viewer) {
            this.session = session;
            this.viewer = viewer;
        }

        @Override
        public Inventory getInventory() { return inv; }
    }

    public PetTradeManager(WindRisePetsPlugin plugin) {
        this.plugin = plugin;
    }

    public void sendRequest(Player sender, Player target) {
        if (sender.equals(target)) {
            sender.sendMessage("§cYou cannot trade pets with yourself!");
            return;
        }
        if (activeSessions.containsKey(sender.getUniqueId()) || activeSessions.containsKey(target.getUniqueId())) {
            sender.sendMessage("§cOne of you is already in a pet trade!");
            return;
        }
        pending.put(target.getUniqueId(), new TradeRequest(sender.getUniqueId(), System.currentTimeMillis() + 60_000L));
        sender.sendMessage("§d[Pet Trade] §fSent a trade request to §e" + target.getName() + "§f! (60s)");
        target.sendMessage("§d[Pet Trade] §e" + sender.getName() + " §fwants to trade pets! Type §a/pets accept §for §c/pets decline§f.");
        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
    }

    public void acceptRequest(Player target) {
        TradeRequest req = pending.remove(target.getUniqueId());
        if (req == null || System.currentTimeMillis() > req.expiresMs()) {
            target.sendMessage("§cNo active pet trade request to accept.");
            return;
        }
        Player sender = Bukkit.getPlayer(req.sender());
        if (sender == null || !sender.isOnline()) {
            target.sendMessage("§cThe other player is no longer online.");
            return;
        }
        if (activeSessions.containsKey(sender.getUniqueId()) || activeSessions.containsKey(target.getUniqueId())) {
            target.sendMessage("§cOne of you is already in a trade.");
            return;
        }
        TradeSession session = new TradeSession(sender.getUniqueId(), target.getUniqueId());
        activeSessions.put(sender.getUniqueId(), session);
        activeSessions.put(target.getUniqueId(), session);
        render(sender, session);
        render(target, session);
    }

    public void declineRequest(Player target) {
        TradeRequest req = pending.remove(target.getUniqueId());
        if (req == null) {
            target.sendMessage("§cNo pending pet trade request.");
            return;
        }
        target.sendMessage("§eDeclined pet trade request.");
        Player sender = Bukkit.getPlayer(req.sender());
        if (sender != null && sender.isOnline()) {
            sender.sendMessage("§c" + target.getName() + " declined your pet trade request.");
        }
    }

    private void render(Player p, TradeSession s) {
        Player partner = Bukkit.getPlayer(s.partnerOf(p.getUniqueId()));
        String pName = partner == null ? "Partner" : partner.getName();

        TradeHolder h = new TradeHolder(s, p.getUniqueId());
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("§d§lPet Trade §7↔ §e" + pName));
        h.inv = inv;

        ItemStack bg = btn(Material.GRAY_STAINED_GLASS_PANE, " ", null, false);
        for (int i = 0; i < 54; i++) inv.setItem(i, bg);

        // Divider column
        ItemStack sep = btn(Material.MAGENTA_STAINED_GLASS_PANE, "§d↔", null, false);
        for (int row = 0; row < 3; row++) inv.setItem(row * 9 + 4, sep);

        // Left: Your Offer
        List<String> mine = s.offerOf(p.getUniqueId());
        for (int i = 0; i < LEFT_OFFER_SLOTS.length; i++) {
            if (i < mine.size()) {
                PetDefinition d = plugin.registry().get(mine.get(i));
                int lvl = plugin.data().getPetLevel(p.getUniqueId(), mine.get(i));
                if (d != null) {
                    inv.setItem(LEFT_OFFER_SLOTS[i], petItem(d, lvl, "§cClick to remove from offer"));
                }
            } else {
                inv.setItem(LEFT_OFFER_SLOTS[i], btn(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "§7Your Offer Slot", null, false));
            }
        }

        // Right: Partner Offer
        List<String> theirs = s.partnerOffer(p.getUniqueId());
        UUID partId = s.partnerOf(p.getUniqueId());
        for (int i = 0; i < RIGHT_OFFER_SLOTS.length; i++) {
            if (i < theirs.size()) {
                PetDefinition d = plugin.registry().get(theirs.get(i));
                int lvl = plugin.data().getPetLevel(partId, theirs.get(i));
                if (d != null) {
                    inv.setItem(RIGHT_OFFER_SLOTS[i], petItem(d, lvl, "§e" + pName + "'s offer"));
                }
            } else {
                inv.setItem(RIGHT_OFFER_SLOTS[i], btn(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "§7" + pName + "'s Offer", null, false));
            }
        }

        // Ready / Status button
        boolean myReady = s.readyOf(p.getUniqueId());
        boolean theirReady = s.partnerReady(p.getUniqueId());
        inv.setItem(READY_SLOT, btn(
                myReady ? Material.LIME_WOOL : Material.RED_WOOL,
                myReady ? "§a§l✔ YOU ARE READY!" : "§e§lClick to Lock & Ready",
                List.of("§7Your Status: " + (myReady ? "§aREADY" : "§cNot Ready"),
                        "§7" + pName + ": " + (theirReady ? "§aREADY" : "§cNot Ready"),
                        "", "§8Changing any offer resets Ready for both!"),
                myReady));

        // Bottom inventory: Your owned pets (paginated, 9 per page)
        List<String> owned = new ArrayList<>(plugin.data().getOwnedPets(p.getUniqueId()).keySet());
        owned.removeIf(mine::contains);
        int perPage = INV_SLOTS.length;
        int maxPage = Math.max(0, (owned.size() - 1) / perPage);
        int page = Math.min(s.pageOf(p.getUniqueId()), maxPage);
        s.setPage(p.getUniqueId(), page);

        int start = page * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx < owned.size()) {
                String pid = owned.get(idx);
                PetDefinition d = plugin.registry().get(pid);
                if (d != null) {
                    int lvl = plugin.data().getPetLevel(p.getUniqueId(), pid);
                    inv.setItem(INV_SLOTS[i], petItem(d, lvl, "§aClick to add to offer!"));
                    h.shownOwned.add(pid);
                }
            }
        }

        if (page > 0) inv.setItem(PREV_SLOT, btn(Material.ARROW, "§e◀ Prev Page", null, false));
        inv.setItem(CANCEL_SLOT, btn(Material.BARRIER, "§c§lCancel Trade", null, false));
        if (page < maxPage) inv.setItem(NEXT_SLOT, btn(Material.ARROW, "§eNext Page ▶", null, false));

        internalSwap.add(p.getUniqueId());
        try {
            p.openInventory(inv);
        } finally {
            internalSwap.remove(p.getUniqueId());
        }
    }

    private void refreshBoth(TradeSession s) {
        Player pa = Bukkit.getPlayer(s.a);
        Player pb = Bukkit.getPlayer(s.b);
        if (pa != null && pa.isOnline()) render(pa, s);
        if (pb != null && pb.isOnline()) render(pb, s);
    }

    private void cancelSession(TradeSession s, String reason) {
        if (s.finished) return;
        s.finished = true;
        activeSessions.remove(s.a);
        activeSessions.remove(s.b);
        Player pa = Bukkit.getPlayer(s.a);
        Player pb = Bukkit.getPlayer(s.b);
        if (pa != null && pa.isOnline()) {
            pa.sendMessage("§c[Pet Trade] " + reason);
            internalSwap.add(s.a);
            try { pa.closeInventory(); } finally { internalSwap.remove(s.a); }
        }
        if (pb != null && pb.isOnline()) {
            pb.sendMessage("§c[Pet Trade] " + reason);
            internalSwap.add(s.b);
            try { pb.closeInventory(); } finally { internalSwap.remove(s.b); }
        }
    }

    private void executeTrade(TradeSession s) {
        if (s.finished) return;
        s.finished = true;
        activeSessions.remove(s.a);
        activeSessions.remove(s.b);

        Player pa = Bukkit.getPlayer(s.a);
        Player pb = Bukkit.getPlayer(s.b);
        if (pa == null || pb == null || !pa.isOnline() || !pb.isOnline()) {
            cancelSession(s, "Trade cancelled because a player went offline.");
            return;
        }
        if (s.offerA.isEmpty() && s.offerB.isEmpty()) {
            pa.sendMessage("§e[Pet Trade] Nothing was offered — trade closed.");
            pb.sendMessage("§e[Pet Trade] Nothing was offered — trade closed.");
            pa.closeInventory();
            pb.closeInventory();
            return;
        }

        // Re-verify ownership atomically before moving a single pet!
        for (String id : s.offerA) {
            if (plugin.data().getPetLevel(s.a, id) <= 0) {
                pa.sendMessage("§c[Pet Trade] Trade failed — ownership changed.");
                pb.sendMessage("§c[Pet Trade] Trade failed — ownership changed.");
                pa.closeInventory();
                pb.closeInventory();
                return;
            }
        }
        for (String id : s.offerB) {
            if (plugin.data().getPetLevel(s.b, id) <= 0) {
                pa.sendMessage("§c[Pet Trade] Trade failed — ownership changed.");
                pb.sendMessage("§c[Pet Trade] Trade failed — ownership changed.");
                pa.closeInventory();
                pb.closeInventory();
                return;
            }
        }

        for (String id : s.offerA) plugin.data().transferPet(s.a, s.b, id);
        for (String id : s.offerB) plugin.data().transferPet(s.b, s.a, id);

        plugin.followers().refreshFor(pa);
        plugin.followers().refreshFor(pb);

        internalSwap.add(s.a);
        internalSwap.add(s.b);
        try {
            pa.closeInventory();
            pb.closeInventory();
        } finally {
            internalSwap.remove(s.a);
            internalSwap.remove(s.b);
        }

        pa.playSound(pa.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.3f);
        pb.playSound(pb.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.3f);
        pa.sendMessage("§a§l[Pet Trade] Complete! §7Sent §e" + s.offerA.size() + "§7, received §a" + s.offerB.size() + "§7 pet(s) with §f" + pb.getName() + "§7!");
        pb.sendMessage("§a§l[Pet Trade] Complete! §7Sent §e" + s.offerB.size() + "§7, received §a" + s.offerA.size() + "§7 pet(s) with §f" + pa.getName() + "§7!");
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof TradeHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        TradeSession s = h.session;
        if (s.finished) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        if (slot == CANCEL_SLOT) {
            cancelSession(s, "Cancelled by " + p.getName() + ".");
            return;
        }
        if (slot == PREV_SLOT) {
            s.setPage(p.getUniqueId(), s.pageOf(p.getUniqueId()) - 1);
            render(p, s);
            return;
        }
        if (slot == NEXT_SLOT) {
            s.setPage(p.getUniqueId(), s.pageOf(p.getUniqueId()) + 1);
            render(p, s);
            return;
        }
        if (slot == READY_SLOT) {
            s.toggleReady(p.getUniqueId());
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            if (s.readyA && s.readyB) {
                executeTrade(s);
            } else {
                refreshBoth(s);
            }
            return;
        }

        // Remove from own offer
        for (int i = 0; i < LEFT_OFFER_SLOTS.length; i++) {
            if (LEFT_OFFER_SLOTS[i] == slot) {
                List<String> mine = s.offerOf(p.getUniqueId());
                if (i < mine.size()) {
                    mine.remove(i);
                    s.resetReady();
                    p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 0.9f);
                    refreshBoth(s);
                }
                return;
            }
        }

        // Add from owned inventory row
        for (int i = 0; i < INV_SLOTS.length; i++) {
            if (INV_SLOTS[i] == slot && i < h.shownOwned.size()) {
                List<String> mine = s.offerOf(p.getUniqueId());
                if (mine.size() >= LEFT_OFFER_SLOTS.length) {
                    p.sendMessage("§cYou can only offer up to 6 pets per trade!");
                    return;
                }
                String pid = h.shownOwned.get(i);
                if (!mine.contains(pid)) {
                    mine.add(pid);
                    s.resetReady();
                    p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.3f);
                    refreshBoth(s);
                }
                return;
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof TradeHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        if (internalSwap.contains(u)) return;
        TradeSession s = activeSessions.get(u);
        if (s != null && !s.finished && e.getInventory().getHolder() instanceof TradeHolder) {
            cancelSession(s, "Cancelled because " + e.getPlayer().getName() + " closed the trade.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
        TradeSession s = activeSessions.get(e.getPlayer().getUniqueId());
        if (s != null && !s.finished) {
            cancelSession(s, "Cancelled because " + e.getPlayer().getName() + " disconnected.");
        }
    }

    private ItemStack petItem(PetDefinition def, int lvl, String actionLine) {
        ItemStack stack = plugin.followers().createPetModelItem(def);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(def.rarity().color + def.displayName() + " §7Lv." + lvl));
            meta.lore(List.of(
                    Component.text("§7Series: §f" + def.series()),
                    Component.text("§7Rarity: " + def.rarity().color + def.rarity().label),
                    Component.text("§ePerks: §f" + def.summary()),
                    Component.empty(),
                    Component.text(actionLine)
            ));
            if (def.rarity() == PetRarity.MYTHIC) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private ItemStack btn(Material mat, String name, List<String> lore, boolean glint) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> ls = new ArrayList<>();
                for (String s : lore) ls.add(Component.text(s));
                meta.lore(ls);
            }
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
