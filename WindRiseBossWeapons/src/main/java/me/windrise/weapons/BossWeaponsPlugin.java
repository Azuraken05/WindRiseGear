package me.windrise.weapons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public final class BossWeaponsPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private WeaponRegistry registry;
    private ItemUpgrader upgrader;
    private ProtectionBridge protection;
    private PassiveEngine passives;
    private SkillExecutor skills;
    private MobileInputHandler mobile;
    private PityManager pity;
    private ArmorPassiveEngine armorPassives;
    private BowCrosshairHandler bowCrosshair;
    private BossVisualHelper bossVisuals;
    private BossSkillEnhancer bossSkills;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.registry = new WeaponRegistry(this);
        this.upgrader = new ItemUpgrader(this);
        this.protection = new ProtectionBridge(this);
        this.passives = new PassiveEngine(this, registry, protection);
        this.skills = new SkillExecutor(this, protection, passives);
        this.passives.setSkills(skills);
        this.mobile = new MobileInputHandler(this, registry, skills);
        this.pity = new PityManager(this, registry, upgrader, protection);
        this.armorPassives = new ArmorPassiveEngine(this, registry);
        this.bowCrosshair = new BowCrosshairHandler(this, registry);
        this.bossVisuals = new BossVisualHelper(this, registry);
        this.bossSkills = new BossSkillEnhancer(this, bossVisuals);

        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(passives, this);
        pm.registerEvents(skills, this);
        pm.registerEvents(mobile, this);
        pm.registerEvents(pity, this);
        pm.registerEvents(armorPassives, this);
        pm.registerEvents(bowCrosshair, this);
        pm.registerEvents(bossVisuals, this);
        pm.registerEvents(bossSkills, this);

        passives.startAuraTask();
        mobile.startHudTask();
        pity.startCleanupTask();
        armorPassives.startPassiveAuraTask();
        bowCrosshair.startTask();
        bossVisuals.startSyncTask();
        bossSkills.startTask();

        for (String cmdName : List.of("bossweapon", "skill", "pity")) {
            var cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(this);
                cmd.setTabCompleter(this);
            }
        }

        getLogger().info("BossWeapons v" + getPluginMeta().getVersion() + " enabled with " + registry.all().size()
                + " mythic weapons, Unbreakable armor passives, bow crosshairs & Pity System!");
    }

    @Override
    public void onDisable() {
        if (pity != null) pity.save();
        if (bossVisuals != null) bossVisuals.cleanupAll();
        if (skills != null) skills.restoreFrozenMobs();
    }

    public Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    private void tryAutoUpgrade(ItemStack stack) {
        if (stack == null || !getConfig().getBoolean("settings.auto-upgrade-on-hold", true)) return;
        if (!upgrader.isUpgraded(stack)) {
            BossWeaponProfile prof = registry.match(stack);
            if (prof != null) {
                upgrader.upgradeInPlace(stack, prof);
                return;
            }
        }
        if (armorPassives != null && !armorPassives.isUpgraded(stack)) {
            BossWeaponProfile ap = armorPassives.matchUnbreakableArmor(stack);
            if (ap != null) armorPassives.upgradeArmorInPlace(stack, ap);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        for (ItemStack s : event.getPlayer().getInventory().getContents()) {
            tryAutoUpgrade(s);
        }
    }

    @EventHandler
    public void onHold(PlayerItemHeldEvent event) {
        tryAutoUpgrade(event.getPlayer().getInventory().getItem(event.getNewSlot()));
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player) {
            tryAutoUpgrade(event.getItem().getItemStack());
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        tryAutoUpgrade(event.getCurrentItem());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("skill")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("Only players can cast skills.");
                return true;
            }
            BossWeaponProfile prof = registry.match(p.getInventory().getItemInMainHand());
            if (prof == null) {
                p.sendMessage(color("&cHold a WindRise Boss Weapon to cast its Ultimate!"));
                return true;
            }
            skills.castUltimate(p, prof);
            return true;
        }

        if (command.getName().equalsIgnoreCase("pity")) {
            return handlePityCommand(sender, args, 0);
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("info")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage(color("&bBossWeapons v" + getPluginMeta().getVersion() + " &7— " + registry.all().size() + " boss weapon profiles loaded."));
                return true;
            }
            BossWeaponProfile prof = registry.match(p.getInventory().getItemInMainHand());
            if (prof == null) {
                p.sendMessage(color("&eHold any Boss Weapon and run &f/bw info&e! Total weapons: &b" + registry.all().size()));
                return true;
            }
            p.sendMessage(color("&d&l✦ " + prof.canonicalName() + " &8(" + prof.bossDisplayName() + ")"));
            p.sendMessage(color("&e[Passive] &f" + prof.passiveName() + " &7— " + prof.passiveDesc()));
            p.sendMessage(color("&b[Use] &f" + prof.useName() + " &8(" + prof.useCooldownSec() + "s) &7— " + prof.useDesc()));
            p.sendMessage(color("&d[Ult] &f" + prof.ultName() + " &8(" + prof.ultCooldownSec() + "s) &7— " + prof.ultDesc()));
            p.sendMessage(color("&8Ult Triggers: Shift+Use • 2x-Tap (Mobile) • Offhand(F) • /skill"));
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "mobilemode" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Players only.");
                    return true;
                }
                boolean on = mobile.toggleMobile(p);
                p.sendMessage(color(on
                        ? "&a&lMobile Mode ON! &7Double-tap Use, press Offhand (F), or run &f/skill &7for Ultimates!"
                        : "&e&lMobile Mode OFF. &7Use Shift+Right-Click, Offhand (F), or &f/skill &7for Ultimates."));
            }
            case "upgrade" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Players only.");
                    return true;
                }
                int count = 0;
                int armorCount = 0;
                for (ItemStack s : p.getInventory().getContents()) {
                    BossWeaponProfile prof = registry.match(s);
                    if (prof != null && upgrader.upgradeInPlace(s, prof)) count++;
                    BossWeaponProfile ap = armorPassives.matchUnbreakableArmor(s);
                    if (ap != null && armorPassives.upgradeArmorInPlace(s, ap)) armorCount++;
                }
                for (ItemStack s : p.getInventory().getArmorContents()) {
                    BossWeaponProfile ap = armorPassives.matchUnbreakableArmor(s);
                    if (ap != null && armorPassives.upgradeArmorInPlace(s, ap)) armorCount++;
                }
                p.sendMessage(color("&aUpgraded &f" + count + " &aboss weapon(s) & &f" + armorCount + " &aUnbreakable armor piece(s) to Mythic v3.0!"));
            }
            case "pity" -> handlePityCommand(sender, args, 1);
            case "setpity" -> {
                if (!sender.hasPermission("bossweapons.admin")) {
                    sender.sendMessage(color("&cNo permission."));
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(color("&eUsage: /bw setpity <player> <count>"));
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                OfflinePlayer offTarget = target != null ? target : Bukkit.getOfflinePlayer(args[1]);
                if (!offTarget.hasPlayedBefore() && target == null) {
                    sender.sendMessage(color("&cPlayer not found: &f" + args[1]));
                    return true;
                }
                int val;
                try {
                    val = Math.max(0, Integer.parseInt(args[2]));
                } catch (NumberFormatException ex) {
                    sender.sendMessage(color("&cInvalid pity number: &f" + args[2]));
                    return true;
                }
                pity.setPity(offTarget.getUniqueId(), val);
                sender.sendMessage(color("&aSet &f" + (offTarget.getName() != null ? offTarget.getName() : args[1]) + "&a's Boss Pity to &d" + val + "&a!"));
            }
            case "list" -> {
                List<String> ids = registry.all().stream().map(BossWeaponProfile::bossId).sorted().toList();
                sender.sendMessage(color("&bBoss Weapons (&f" + ids.size() + "&b): &f" + String.join(", ", ids)));
            }
            case "givearmor" -> {
                if (!sender.hasPermission("bossweapons.admin")) {
                    sender.sendMessage(color("&cNo permission."));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(color("&eUsage: /bw givearmor <bossId> [player]"));
                    return true;
                }
                BossWeaponProfile prof = registry.getByBoss(args[1]);
                if (prof == null) {
                    sender.sendMessage(color("&cUnknown boss ID: &f" + args[1] + "&c. Use &f/bw list"));
                    return true;
                }
                Player target = args.length >= 3 ? Bukkit.getPlayer(args[2]) : (sender instanceof Player p ? p : null);
                if (target == null) {
                    sender.sendMessage(color("&cPlayer not found."));
                    return true;
                }
                for (ItemStack piece : armorPassives.createFreshArmorSet(prof)) {
                    Map<Integer, ItemStack> rem = target.getInventory().addItem(piece);
                    for (ItemStack left : rem.values()) target.getWorld().dropItemNaturally(target.getLocation(), left);
                }
                sender.sendMessage(color("&aGave full Unbreakable &6" + prof.bossDisplayName() + " &aArmor Set to &f" + target.getName() + "&a!"));
            }
            case "give" -> {
                if (!sender.hasPermission("bossweapons.admin")) {
                    sender.sendMessage(color("&cNo permission."));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(color("&eUsage: /bw give <bossId> [player]"));
                    return true;
                }
                BossWeaponProfile prof = registry.getByBoss(args[1]);
                if (prof == null) {
                    sender.sendMessage(color("&cUnknown boss ID: &f" + args[1] + "&c. Use &f/bw list"));
                    return true;
                }
                Player target = args.length >= 3 ? Bukkit.getPlayer(args[2]) : (sender instanceof Player p ? p : null);
                if (target == null) {
                    sender.sendMessage(color("&cPlayer not found."));
                    return true;
                }
                target.getInventory().addItem(upgrader.createFresh(prof));
                sender.sendMessage(color("&aGave &d" + prof.canonicalName() + " &ato &f" + target.getName() + "&a!"));
            }
            case "reload" -> {
                if (!sender.hasPermission("bossweapons.admin")) {
                    sender.sendMessage(color("&cNo permission."));
                    return true;
                }
                reloadConfig();
                sender.sendMessage(color("&aBossWeapons " + getPluginMeta().getVersion() + " config reloaded!"));
            }
            default -> sender.sendMessage(color("&eUsage: /bw <info | list | pity [player] | setpity <player> <n> | give <boss> [player] | upgrade | mobilemode | reload>"));
        }
        return true;
    }

    private boolean handlePityCommand(CommandSender sender, String[] args, int offset) {
        if (args.length > offset) {
            Player online = Bukkit.getPlayer(args[offset]);
            OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(args[offset]);
            if (online == null && !target.hasPlayedBefore()) {
                sender.sendMessage(color("&cPlayer not found: &f" + args[offset]));
                return true;
            }
            pity.sendPityStatus(sender, target);
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(color("&eUsage: /pity <player>"));
            return true;
        }
        pity.sendPityStatus(sender, p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("skill")) return List.of();
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("pity")) {
            if (args.length == 1) {
                String pref = args[0].toLowerCase(Locale.ROOT);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(p.getName());
                }
            }
            return out;
        }
        if (args.length == 1) {
            String pref = args[0].toLowerCase(Locale.ROOT);
            for (String s : List.of("info", "list", "pity", "setpity", "upgrade", "mobilemode", "give", "givearmor", "reload")) {
                if (s.startsWith(pref)) out.add(s);
            }
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("givearmor"))) {
            String pref = args[1].toLowerCase(Locale.ROOT);
            for (BossWeaponProfile prof : registry.all()) {
                if (prof.bossId().startsWith(pref)) out.add(prof.bossId());
            }
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("pity") || args[0].equalsIgnoreCase("setpity"))) {
            String pref = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(p.getName());
            }
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("givearmor"))) {
            String pref = args[2].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(p.getName());
            }
        }
        return out;
    }
}
