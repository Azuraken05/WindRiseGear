package me.windrise.horror;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class HorrorEncounterManager implements Listener {
    public static final List<String> ALL_TYPES = List.of(
            "white_lady", "kapre", "tiktik", "silbon_whistle", "corrupted_mimic",
            "psst_whisper", "cursed_night_music", "fake_player_chat", "hallucination_flash"
    );

    private static final class ActiveEncounter {
        final UUID victimId;
        final String type;
        final List<Entity> privateEntities = new ArrayList<>();
        final List<BukkitTask> tasks = new ArrayList<>();
        final List<Block> spoofedBlocks = new ArrayList<>();

        ActiveEncounter(UUID victimId, String type) {
            this.victimId = victimId;
            this.type = type;
        }
    }

    private final WindRiseHorrorPlugin plugin;
    private final NamespacedKey ambushKey;
    private final Map<UUID, ActiveEncounter> active = new HashMap<>();
    private final Map<UUID, UUID> privateEntityOwner = new HashMap<>();
    private final Map<UUID, Long> sleepScareCd = new HashMap<>();

    public HorrorEncounterManager(WindRiseHorrorPlugin plugin) {
        this.plugin = plugin;
        this.ambushKey = new NamespacedKey(plugin, "silbon_ambush_minion");
    }

    public boolean hasActiveEncounter(UUID uuid) {
        return active.containsKey(uuid);
    }

    public String getActiveType(UUID uuid) {
        ActiveEncounter e = active.get(uuid);
        return e != null ? e.type : null;
    }

    public String pickWeightedType() {
        int total = 0;
        Map<String, Integer> weights = new LinkedHashMap<>();
        for (String t : ALL_TYPES) {
            int w = Math.max(0, plugin.getConfig().getInt("weights." + t, 15));
            if (w > 0) {
                weights.put(t, w);
                total += w;
            }
        }
        if (total <= 0) return "white_lady";
        int roll = ThreadLocalRandom.current().nextInt(total);
        int acc = 0;
        for (var e : weights.entrySet()) {
            acc += e.getValue();
            if (roll < acc) return e.getKey();
        }
        return "white_lady";
    }

    public void triggerRandom(Player p) {
        trigger(p, pickWeightedType());
    }

    public boolean trigger(Player p, String type) {
        if (p == null || !p.isOnline()) return false;
        String key = type.toLowerCase(Locale.ROOT);
        if (!ALL_TYPES.contains(key)) return false;

        stopEncounter(p.getUniqueId());
        ActiveEncounter enc = new ActiveEncounter(p.getUniqueId(), key);
        active.put(p.getUniqueId(), enc);

        switch (key) {
            case "white_lady" -> runWhiteLady(p, enc);
            case "kapre" -> runKapre(p, enc);
            case "tiktik" -> runTiktik(p, enc);
            case "silbon_whistle" -> runSilbonWhistle(p, enc);
            case "corrupted_mimic" -> runCorruptedMimic(p, enc);
            case "psst_whisper" -> runPsstWhisper(p, enc);
            case "cursed_night_music" -> runCursedNightMusic(p, enc);
            case "fake_player_chat" -> runFakePlayerChat(p, enc);
            case "hallucination_flash" -> runHallucinationFlash(p, enc);
        }
        return true;
    }

    public void stopEncounter(UUID victimId) {
        ActiveEncounter enc = active.remove(victimId);
        if (enc == null) return;
        for (BukkitTask t : enc.tasks) t.cancel();
        Player victim = Bukkit.getPlayer(victimId);
        if (victim != null && victim.isOnline() && !enc.spoofedBlocks.isEmpty()) {
            for (Block b : enc.spoofedBlocks) {
                victim.sendBlockChange(b.getLocation(), b.getBlockData());
            }
        }
        enc.spoofedBlocks.clear();
        for (Entity e : enc.privateEntities) {
            privateEntityOwner.remove(e.getUniqueId());
            if (e.isValid()) e.remove();
        }
    }

    public void cleanupAll() {
        for (UUID u : new ArrayList<>(active.keySet())) {
            stopEncounter(u);
        }
    }

    // ==================== 1. WHITE LADY ====================
    private void runWhiteLady(Player p, ActiveEncounter enc) {
        Location spot = findSpawnSpot(p, 13.0, 0.0, false);
        Skeleton fig = spawnPrivateApparition(p, enc, spot, "horror_whitelady", 1.05);
        playHorrorSound(p, p.getLocation(), "windrise:horror.humming", 0.85f, 1.0f, Sound.AMBIENT_SOUL_SAND_VALLEY_MOOD, 0.55f);
        p.sendMessage(plugin.color(HorrorDialogues.whiteLady()));

        final int[] ticks = {0};
        enc.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || !fig.isValid()) {
                stopEncounter(p.getUniqueId());
                return;
            }
            ticks[0] += 4;
            Location fl = fig.getLocation();
            Location pl = p.getLocation();
            faceEntityToward(fig, pl);

            // Eerie pale mist trailing
            p.spawnParticle(Particle.CLOUD, fl.clone().add(0, 1.0, 0), 3, 0.3, 0.6, 0.3, 0.01);
            p.spawnParticle(Particle.SOUL, fl.clone().add(0, 0.4, 0), 1, 0.2, 0.3, 0.2, 0.01);

            // Gently drift toward player
            Vector toPlayer = pl.toVector().subtract(fl.toVector()).setY(0);
            double dist = toPlayer.length();
            if (dist > 3.5) {
                Location next = fl.clone().add(toPlayer.normalize().multiply(0.32));
                fig.teleport(next);
            }

            if (ticks[0] == 100) {
                p.sendMessage(plugin.color(HorrorDialogues.whiteLady()));
            }

            // Vanish in darkness + psst when approached or after 12s
            if (dist <= 4.2 || ticks[0] >= 240) {
                p.spawnParticle(Particle.LARGE_SMOKE, fl.clone().add(0, 1.1, 0), 18, 0.5, 0.8, 0.5, 0.04);
                playHorrorSound(p, behindPlayer(p, 1.5), "windrise:horror.psst", 0.9f, 1.0f, Sound.ENTITY_ENDERMAN_STARE, 0.35f);
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 65, 0, false, false));
                p.sendMessage(plugin.color("&8[&f??? &8-> &fYou&8] &7&o*she's gone... or behind you?*"));
                stopEncounter(p.getUniqueId());
            }
        }, 4L, 4L));
    }

    // ==================== 2. KAPRE ====================
    private void runKapre(Player p, ActiveEncounter enc) {
        Location spot = findSpawnSpot(p, 15.0, 2.5, true);
        Skeleton fig = spawnPrivateApparition(p, enc, spot, "horror_kapre", 1.55);
        playHorrorSound(p, p.getLocation(), "windrise:horror.ambient", 0.75f, 0.95f, Sound.ENTITY_WARDEN_HEARTBEAT, 0.8f);
        p.sendMessage(plugin.color(HorrorDialogues.kapre()));

        final int[] ticks = {0};
        final boolean[] stared = {false};
        enc.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || !fig.isValid()) {
                stopEncounter(p.getUniqueId());
                return;
            }
            ticks[0] += 5;
            Location fl = fig.getLocation();
            faceEntityToward(fig, p.getLocation());

            // Thick Kapre cigar smoke + glowing red eyes
            p.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, fl.clone().add(0, 2.4, 0), 3, 0.45, 0.3, 0.45, 0.015);
            Location eyePos = fl.clone().add(0, 2.55, 0);
            Vector side = fl.getDirection().crossProduct(new Vector(0, 1, 0)).normalize().multiply(0.18);
            var red = new Particle.DustOptions(Color.fromRGB(255, 24, 24), 1.3f);
            p.spawnParticle(Particle.DUST, eyePos.clone().add(side), 1, 0.02, 0.02, 0.02, 0.0, red);
            p.spawnParticle(Particle.DUST, eyePos.clone().subtract(side), 1, 0.02, 0.02, 0.02, 0.0, red);

            if (ticks[0] == 90) {
                p.sendMessage(plugin.color(HorrorDialogues.kapre()));
            }

            if (!stared[0] && ticks[0] >= 30 && isLookingAt(p, eyePos, 0.94)) {
                stared[0] = true;
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 70, 0, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 90, 0, false, false));
                playVanillaFallback(p, Sound.ENTITY_RAVAGER_ROAR, 0.45f, 0.5f);
                p.sendMessage(plugin.color("&8[&cKapre &8-> &fYou&8] &c&oNakita mo na ako..."));
                scheduleLater(p, enc, () -> {
                    if (fig.isValid()) {
                        p.spawnParticle(Particle.CAMPFIRE_SIGNAL_SMOKE, fl.clone().add(0, 1.5, 0), 16, 0.6, 1.0, 0.6, 0.03);
                    }
                    stopEncounter(p.getUniqueId());
                }, 25L);
            } else if (ticks[0] >= 260) {
                stopEncounter(p.getUniqueId());
            }
        }, 5L, 5L));
    }

    // ==================== 3. TIKTIK / ASWANG ====================
    private void runTiktik(Player p, ActiveEncounter enc) {
        Location overhead = p.getLocation().add(0, 6.5, 0);
        Skeleton fig = spawnPrivateApparition(p, enc, overhead, "horror_aswang", 1.15);
        p.sendMessage(plugin.color(HorrorDialogues.tiktik()));

        final int[] step = {0};
        enc.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || !fig.isValid()) {
                stopEncounter(p.getUniqueId());
                return;
            }
            step[0]++;
            double angle = step[0] * 0.45;
            double radius = Math.max(2.0, 9.0 - step[0] * 0.25);
            double height = Math.max(3.0, 7.5 - step[0] * 0.14);
            Location orbit = p.getLocation().add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
            fig.teleport(orbit);
            faceEntityToward(fig, p.getLocation());

            p.spawnParticle(Particle.DUST, orbit.clone().add(0, 0.8, 0), 3, 0.35, 0.25, 0.35, 0.0,
                    new Particle.DustOptions(Color.fromRGB(160, 15, 25), 1.1f));

            // Inverted clicking volume: loud far away, eerily quiet right overhead!
            if (step[0] % 4 == 0) {
                float vol = (float) Math.max(0.08, Math.min(0.95, radius / 9.5));
                p.playSound(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, SoundCategory.HOSTILE, vol, 0.65f);
                p.playSound(p.getLocation(), Sound.BLOCK_WOODEN_TRAPDOOR_OPEN, SoundCategory.HOSTILE, vol * 0.6f, 1.85f);
            }

            if (step[0] == 14) {
                p.sendMessage(plugin.color(HorrorDialogues.tiktik()));
            }

            if (step[0] >= 28) {
                // Swoop close + darkness flash + Pssttt!
                playHorrorSound(p, behindPlayer(p, 1.2), "windrise:horror.psst", 0.95f, 0.95f, Sound.ENTITY_PHANTOM_SWOOP, 0.7f);
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 65, 0, false, false));
                p.spawnParticle(Particle.LARGE_SMOKE, orbit.clone().add(0, 0.8, 0), 16, 0.5, 0.5, 0.5, 0.05);
                stopEncounter(p.getUniqueId());
            }
        }, 5L, 5L));
    }

    // ==================== 4. EL SILBÓN WHISTLE (INVERTED) ====================
    private void runSilbonWhistle(Player p, ActiveEncounter enc) {
        // First whistle: LOUD (sounds far away!)
        p.sendMessage(plugin.color(HorrorDialogues.silbon()));
        playHorrorSound(p, p.getLocation(), "windrise:horror.silbon_whistle", 1.1f, 1.0f, Sound.BLOCK_NOTE_BLOCK_FLUTE, 0.9f);

        // 4.5s later: QUIET whisper-close whistle behind ear!
        scheduleLater(p, enc, () -> {
            if (!p.isOnline()) { stopEncounter(p.getUniqueId()); return; }
            p.sendMessage(plugin.color("&8[&7Whistler &8-> &fYou&8] &7&o...it just got quieter."));
            playHorrorSound(p, behindPlayer(p, 1.0), "windrise:horror.silbon_whistle", 0.18f, 0.92f, Sound.ENTITY_WARDEN_HEARTBEAT, 0.9f);
        }, 90L);

        // 8s later: 85% behind-you fakeout OR 15% Restless Bones mini-ambush
        scheduleLater(p, enc, () -> {
            if (!p.isOnline()) { stopEncounter(p.getUniqueId()); return; }
            double ambushChance = plugin.getConfig().getDouble("settings.silbon-ambush-chance-percent", 15.0);
            Location behind = behindPlayer(p, 2.2);
            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 65, 0, false, false));
            p.spawnParticle(Particle.SOUL, behind.clone().add(0, 1.0, 0), 18, 0.4, 0.6, 0.4, 0.04);

            if (ThreadLocalRandom.current().nextDouble(100.0) < ambushChance) {
                p.sendMessage(plugin.color("&8[&4El Silbón &8-> &fYou&8] &c&oThe Restless Bones found you..."));
                playHorrorSound(p, behind, "windrise:horror.psst", 0.9f, 0.85f, Sound.ENTITY_SKELETON_HURT, 0.9f);
                for (int i = 0; i < 2; i++) {
                    Location mLoc = behind.clone().add(i == 0 ? -1.0 : 1.0, 0, 0);
                    mLoc.getWorld().spawn(mLoc, Skeleton.class, sk -> {
                        sk.customName(plugin.color("&7&lRestless Bones"));
                        sk.setCustomNameVisible(true);
                        var hp = sk.getAttribute(Attribute.MAX_HEALTH);
                        if (hp != null) { hp.setBaseValue(36.0); sk.setHealth(36.0); }
                        sk.getPersistentDataContainer().set(ambushKey, PersistentDataType.BYTE, (byte) 1);
                    });
                }
            } else {
                playHorrorSound(p, behind, "windrise:horror.psst", 0.95f, 1.0f, Sound.ENTITY_ENDERMAN_STARE, 0.4f);
                p.sendMessage(plugin.color("&8[&7Whistler &8-> &fYou&8] &7&oHe spared you tonight."));
            }
            stopEncounter(p.getUniqueId());
        }, 160L);
    }

    // ==================== 5. CORRUPTED MIMIC (WEEPING ANGEL + DOPPELGÄNGER) ====================
    private void runCorruptedMimic(Player p, ActiveEncounter enc) {
        Location spot = findSpawnSpot(p, 16.0, 0.0, false);
        Skeleton fig = spawnPrivateApparition(p, enc, spot, "horror_mimic", 1.05);
        String friend = plugin.getConfig().getBoolean("settings.allow-fake-friend-chat", true)
                ? pickOtherOnlineName(p) : null;
        boolean disguised = friend != null && ThreadLocalRandom.current().nextBoolean();
        if (disguised) {
            fig.customName(plugin.color("&f" + friend));
            fig.setCustomNameVisible(true);
            p.sendMessage(plugin.color(HorrorDialogues.fakeFriendWhisper(friend, p.getName())));
        } else {
            p.sendMessage(plugin.color(HorrorDialogues.mimic(p.getName())));
        }
        playHorrorSound(p, p.getLocation(), "windrise:horror.dialogue", 0.85f, 1.0f, Sound.AMBIENT_CAVE, 0.7f);

        final int[] ticks = {0};
        final int[] stepCount = {0};
        final boolean[] glitched = {false};
        enc.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || !fig.isValid()) {
                stopEncounter(p.getUniqueId());
                return;
            }
            ticks[0] += 5;
            Location fl = fig.getLocation();
            Location pl = p.getLocation();
            faceEntityToward(fig, pl);

            // Drip dark blood particles
            p.spawnParticle(Particle.DUST, fl.clone().add(0, 1.35, 0), 2, 0.25, 0.35, 0.25, 0.0,
                    new Particle.DustOptions(Color.fromRGB(130, 0, 15), 1.0f));

            boolean looking = isLookingAt(p, fl.clone().add(0, 1.4, 0), 0.72);
            // Weeping Angel: advances whenever player looks away!
            if (!looking && ticks[0] % 15 == 0) {
                Vector dir = pl.toVector().subtract(fl.toVector()).setY(0);
                double d = dir.length();
                if (d > 2.5) {
                    double hop = Math.min(3.8, d - 2.0);
                    Location next = fl.clone().add(dir.normalize().multiply(hop));
                    fig.teleport(next);
                    stepCount[0]++;
                    playVanillaFallback(p, Sound.BLOCK_STONE_STEP, 0.65f, 0.6f);
                    if (stepCount[0] == 2) {
                        p.sendMessage(plugin.color(disguised
                                ? HorrorDialogues.fakeFriendWhisper(friend, p.getName())
                                : HorrorDialogues.mimic(p.getName())));
                    }
                }
            }

            double dist = fig.getLocation().distance(pl);
            if (disguised && !glitched[0] && (dist <= 5.5 || ticks[0] >= 180)) {
                glitched[0] = true;
                fig.customName(plugin.color("&4&k||||||"));
                p.sendMessage(plugin.color(HorrorDialogues.fakeFriendWhisper(friend, p.getName())));
            }

            if (dist <= 2.9 || ticks[0] >= 280) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 80, 0, false, false));
                playHorrorSound(p, behindPlayer(p, 0.8), "windrise:horror.psst", 1.0f, 0.9f, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.55f);
                p.spawnParticle(Particle.LARGE_SMOKE, fig.getLocation().add(0, 1.0, 0), 20, 0.5, 0.8, 0.5, 0.04);
                p.sendMessage(plugin.color("&8[&4" + (disguised ? friend : p.getName()) + " &8-> &fYou&8] &c&oI'm right here."));
                stopEncounter(p.getUniqueId());
            }
        }, 5L, 5L));
    }

    // ==================== 6. PSST WHISPER + FOOTSTEPS ====================
    private void runPsstWhisper(Player p, ActiveEncounter enc) {
        playHorrorSound(p, behindPlayer(p, 1.0), "windrise:horror.psst", 0.95f, 1.0f, Sound.ENTITY_WARDEN_HEARTBEAT, 0.7f);
        p.sendMessage(plugin.color(HorrorDialogues.psst(p.getName())));

        // 4 delayed ghostly footsteps walking right up behind the player
        for (int i = 1; i <= 4; i++) {
            final int step = i;
            scheduleLater(p, enc, () -> {
                if (!p.isOnline()) return;
                Location behind = behindPlayer(p, 5.5 - step * 1.1);
                p.playSound(behind, Sound.BLOCK_WOOD_STEP, SoundCategory.HOSTILE, 0.55f + step * 0.1f, 0.75f);
            }, i * 16L);
        }

        // Fake wooden door creak + finish
        scheduleLater(p, enc, () -> {
            if (!p.isOnline()) { stopEncounter(p.getUniqueId()); return; }
            p.playSound(behindPlayer(p, 2.0), Sound.BLOCK_WOODEN_DOOR_OPEN, SoundCategory.HOSTILE, 0.7f, 0.55f);
            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 45, 0, false, false));
            stopEncounter(p.getUniqueId());
        }, 85L);
    }

    // ==================== 7. CURSED NIGHT MUSIC + MONOLOGUE ====================
    private void runCursedNightMusic(Player p, ActiveEncounter enc) {
        List<String> bgm = List.of("windrise:horror.ambient", "windrise:horror.dialogue", "windrise:horror.humming");
        String track = bgm.get(ThreadLocalRandom.current().nextInt(bgm.size()));
        playHorrorSound(p, p.getLocation(), track, 0.8f, 1.0f, Sound.MUSIC_DISC_13, 0.5f);
        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, false, false));
        p.spawnParticle(Particle.ASH, p.getLocation().add(0, 1.5, 0), 30, 3.5, 1.5, 3.5, 0.02);

        List<String> lines = HorrorDialogues.monologue(p.getName());
        for (int i = 0; i < lines.size(); i++) {
            final String line = lines.get(i);
            scheduleLater(p, enc, () -> {
                if (p.isOnline()) p.sendMessage(plugin.color(line));
            }, i * 70L);
        }
        scheduleLater(p, enc, () -> stopEncounter(p.getUniqueId()), lines.size() * 70L + 40L);
    }

    // ==================== 8. FAKE FRIEND CHAT / DOPPELGÄNGER ====================
    private void runFakePlayerChat(Player p, ActiveEncounter enc) {
        String friend = plugin.getConfig().getBoolean("settings.allow-fake-friend-chat", true)
                ? pickOtherOnlineName(p) : null;

        if (friend != null) {
            boolean usePublicStyle = ThreadLocalRandom.current().nextBoolean();
            String msg = usePublicStyle
                    ? HorrorDialogues.fakeFriendChat(friend, p.getName())
                    : HorrorDialogues.fakeFriendWhisper(friend, p.getName());
            p.sendMessage(plugin.color(msg));

            scheduleLater(p, enc, () -> {
                if (!p.isOnline()) { stopEncounter(p.getUniqueId()); return; }
                playHorrorSound(p, behindPlayer(p, 1.5), "windrise:horror.psst", 0.85f, 0.95f, Sound.ENTITY_WARDEN_HEARTBEAT, 0.65f);
                Location spot = findSpawnSpot(p, 14.0, 0.0, false);
                Skeleton doppel = spawnPrivateApparition(p, enc, spot, "horror_mimic", 1.05);
                doppel.customName(plugin.color("&f" + friend));
                doppel.setCustomNameVisible(true);

                final int[] ticks = {0};
                final boolean[] triggered = {false};
                enc.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                    if (!p.isOnline() || !doppel.isValid()) {
                        stopEncounter(p.getUniqueId());
                        return;
                    }
                    ticks[0] += 4;
                    faceEntityToward(doppel, p.getLocation());
                    boolean looking = isLookingAt(p, doppel.getLocation().add(0, 1.5, 0), 0.80);
                    if (!triggered[0] && (looking || ticks[0] >= 80)) {
                        triggered[0] = true;
                        doppel.customName(plugin.color("&4&k||||||"));
                        p.sendMessage(plugin.color(HorrorDialogues.fakeFriendWhisper(friend, p.getName())));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 45, 0, false, false));
                        scheduleLater(p, enc, () -> {
                            if (doppel.isValid()) {
                                p.spawnParticle(Particle.LARGE_SMOKE, doppel.getLocation().add(0, 1.1, 0), 18, 0.45, 0.8, 0.45, 0.04);
                            }
                            stopEncounter(p.getUniqueId());
                        }, 10L);
                    }
                }, 4L, 4L));
            }, 70L);
        } else {
            // Solo online fallback — player's own name talks to them!
            p.sendMessage(plugin.color(HorrorDialogues.soloSelfChat(p.getName())));
            playHorrorSound(p, behindPlayer(p, 1.2), "windrise:horror.psst", 0.9f, 0.95f, Sound.AMBIENT_CAVE, 0.7f);
            Location spot = findSpawnSpot(p, 16.0, 0.0, false);
            Skeleton glimpse = spawnPrivateApparition(p, enc, spot, "horror_mimic", 1.05);
            final int[] ticks = {0};
            enc.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (!p.isOnline() || !glimpse.isValid()) {
                    stopEncounter(p.getUniqueId());
                    return;
                }
                ticks[0] += 4;
                faceEntityToward(glimpse, p.getLocation());
                if (isLookingAt(p, glimpse.getLocation().add(0, 1.5, 0), 0.80) || ticks[0] >= 80) {
                    p.spawnParticle(Particle.LARGE_SMOKE, glimpse.getLocation().add(0, 1.1, 0), 14, 0.4, 0.7, 0.4, 0.03);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 45, 0, false, false));
                    stopEncounter(p.getUniqueId());
                }
            }, 4L, 4L));
        }
    }

    // ==================== 9. PURE SANITY HALLUCINATION FLASH ====================
    private void runHallucinationFlash(Player p, ActiveEncounter enc) {
        int mode = ThreadLocalRandom.current().nextInt(3);
        if (mode == 0) {
            // A. Client-Side Torch Blackout (ONLY victim sees their lights vanish!)
            Location c = p.getLocation();
            World w = c.getWorld();
            for (int dx = -7; dx <= 7 && enc.spoofedBlocks.size() < 6; dx++) {
                for (int dy = -3; dy <= 4 && enc.spoofedBlocks.size() < 6; dy++) {
                    for (int dz = -7; dz <= 7 && enc.spoofedBlocks.size() < 6; dz++) {
                        Block b = w.getBlockAt(c.getBlockX() + dx, c.getBlockY() + dy, c.getBlockZ() + dz);
                        Material m = b.getType();
                        if (m == Material.TORCH || m == Material.WALL_TORCH || m == Material.LANTERN
                                || m == Material.SOUL_TORCH || m == Material.SOUL_WALL_TORCH || m == Material.SOUL_LANTERN) {
                            enc.spoofedBlocks.add(b);
                            p.sendBlockChange(b.getLocation(), Material.AIR.createBlockData());
                        }
                    }
                }
            }
            p.playSound(p.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.AMBIENT, 0.9f, 0.65f);
            playHorrorSound(p, behindPlayer(p, 1.2), "windrise:horror.psst", 0.9f, 0.95f, Sound.ENTITY_WARDEN_HEARTBEAT, 0.7f);
            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 50, 0, false, false));
            p.sendMessage(plugin.color("&8&o...did the lights just go out?"));
            scheduleLater(p, enc, () -> stopEncounter(p.getUniqueId()), 55L);
        } else if (mode == 1) {
            // B. Blink-and-It's-Gone directly behind the player!
            String skin = ThreadLocalRandom.current().nextBoolean() ? "horror_mimic" : "horror_whitelady";
            Location behind = behindPlayer(p, 5.5);
            Skeleton fig = spawnPrivateApparition(p, enc, behind, skin, 1.05);
            playHorrorSound(p, behindPlayer(p, 1.0), "windrise:horror.psst", 0.95f, 1.0f, Sound.ENTITY_WARDEN_HEARTBEAT, 0.75f);

            final int[] ticks = {0};
            final boolean[] seen = {false};
            enc.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (!p.isOnline() || !fig.isValid()) {
                    stopEncounter(p.getUniqueId());
                    return;
                }
                ticks[0] += 2;
                faceEntityToward(fig, p.getLocation());
                if (!seen[0] && isLookingAt(p, fig.getLocation().add(0, 1.5, 0), 0.78)) {
                    seen[0] = true;
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_STARE, SoundCategory.HOSTILE, 0.45f, 0.6f);
                    p.playSound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, SoundCategory.HOSTILE, 0.85f, 1.1f);
                    scheduleLater(p, enc, () -> {
                        if (fig.isValid()) {
                            p.spawnParticle(Particle.LARGE_SMOKE, fig.getLocation().add(0, 1.1, 0), 16, 0.4, 0.8, 0.4, 0.04);
                        }
                        p.sendMessage(plugin.color("&8&o...nothing is there."));
                        stopEncounter(p.getUniqueId());
                    }, 8L);
                } else if (!seen[0] && ticks[0] >= 120) {
                    stopEncounter(p.getUniqueId());
                }
            }, 2L, 2L));
        } else {
            // C. Phantom Wall Mining + Footsteps
            Vector side = p.getLocation().getDirection().setY(0).normalize().crossProduct(new Vector(0, 1, 0)).normalize()
                    .multiply(ThreadLocalRandom.current().nextBoolean() ? 4.0 : -4.0);
            for (int i = 0; i < 5; i++) {
                final int step = i;
                scheduleLater(p, enc, () -> {
                    if (!p.isOnline()) return;
                    Location src = p.getLocation().add(side.clone().multiply(1.0 - step * 0.14));
                    p.playSound(src, Sound.BLOCK_STONE_BREAK, SoundCategory.HOSTILE, 0.45f + step * 0.12f, 0.7f);
                }, i * 11L);
            }
            scheduleLater(p, enc, () -> {
                if (!p.isOnline()) { stopEncounter(p.getUniqueId()); return; }
                p.playSound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, SoundCategory.HOSTILE, 0.9f, 0.9f);
                String friend = plugin.getConfig().getBoolean("settings.allow-fake-friend-chat", true)
                        ? pickOtherOnlineName(p) : null;
                p.sendMessage(plugin.color(friend != null
                        ? "&7&o" + friend + " whispers to you: I'm right through this wall."
                        : HorrorDialogues.hallucinationLine()));
                stopEncounter(p.getUniqueId());
            }, 70L);
        }
    }

    // ==================== HAUNTED SLEEP SCARE ====================
    @EventHandler
    public void onBedEnter(PlayerBedEnterEvent event) {
        if (!plugin.getConfig().getBoolean("settings.enabled", true)) return;
        if (event.getBedEnterResult() != PlayerBedEnterEvent.BedEnterResult.OK) return;
        Player p = event.getPlayer();
        if (plugin.isOptedOut(p.getUniqueId()) || plugin.isInSafeZone(p.getLocation())) return;
        if (!plugin.isNight(p.getWorld())) return;

        long now = System.currentTimeMillis();
        if (now - sleepScareCd.getOrDefault(p.getUniqueId(), 0L) < 120_000L) return;

        double chance = plugin.getConfig().getDouble("settings.sleep-scare-chance-percent", 12.0);
        if (ThreadLocalRandom.current().nextDouble(100.0) < chance) {
            sleepScareCd.put(p.getUniqueId(), now);
            event.setCancelled(true);
            playHorrorSound(p, p.getLocation(), "windrise:horror.psst", 0.9f, 0.95f, Sound.AMBIENT_CAVE, 0.8f);
            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, false, false));
            p.sendMessage(plugin.color(HorrorDialogues.sleep(p.getName())));
        }
    }

    // Drop reward diamonds for optional El Silbón mini-ambush minions
    @EventHandler
    public void onAmbushDeath(EntityDeathEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(ambushKey, PersistentDataType.BYTE)) {
            int diamonds = ThreadLocalRandom.current().nextInt(2, 5);
            event.getDrops().add(new ItemStack(Material.DIAMOND, diamonds));
            event.setDroppedExp(Math.max(event.getDroppedExp(), 100));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joiner = event.getPlayer();
        for (UUID entId : privateEntityOwner.keySet()) {
            Entity e = Bukkit.getEntity(entId);
            if (e != null && e.isValid()) {
                joiner.hideEntity(plugin, e);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID u = event.getPlayer().getUniqueId();
        stopEncounter(u);
        sleepScareCd.remove(u);
    }

    // ==================== HELPERS ====================
    private Skeleton spawnPrivateApparition(Player victim, ActiveEncounter enc, Location loc, String equipId, double scale) {
        Skeleton sk = loc.getWorld().spawn(loc, Skeleton.class, mob -> {
            mob.setInvisible(true);
            mob.setSilent(true);
            mob.setInvulnerable(true);
            mob.setAI(false);
            mob.setGravity(false);
            mob.setCollidable(false);
            mob.setPersistent(false);
            mob.setRemoveWhenFarAway(false);
            mob.setShouldBurnInDay(false);
            var sc = mob.getAttribute(Attribute.SCALE);
            if (sc != null) sc.setBaseValue(scale);

            EntityEquipment eq = mob.getEquipment();
            if (eq != null) {
                eq.setHelmet(horrorPiece(Material.LEATHER_HELMET, EquipmentSlot.HEAD, equipId));
                eq.setChestplate(horrorPiece(Material.LEATHER_CHESTPLATE, EquipmentSlot.CHEST, equipId));
                eq.setLeggings(horrorPiece(Material.LEATHER_LEGGINGS, EquipmentSlot.LEGS, equipId));
                eq.setBoots(horrorPiece(Material.LEATHER_BOOTS, EquipmentSlot.FEET, equipId));
                eq.setHelmetDropChance(0f);
                eq.setChestplateDropChance(0f);
                eq.setLeggingsDropChance(0f);
                eq.setBootsDropChance(0f);
            }
        });

        // Hide apparition from every player except the haunted victim
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.getUniqueId().equals(victim.getUniqueId())) {
                other.hideEntity(plugin, sk);
            }
        }
        enc.privateEntities.add(sk);
        privateEntityOwner.put(sk.getUniqueId(), victim.getUniqueId());
        return sk;
    }

    private static ItemStack horrorPiece(Material mat, EquipmentSlot slot, String equipId) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            try {
                EquippableComponent eq = meta.getEquippable();
                eq.setSlot(slot);
                eq.setModel(new NamespacedKey("windrise", equipId));
                meta.setEquippable(eq);
            } catch (Throwable ignored) {
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private Location findSpawnSpot(Player p, double dist, double yOffset, boolean elevated) {
        Location base = p.getLocation();
        Vector dir = base.getDirection().setY(0).normalize();
        // Slightly off-center so it's creepily framed in peripheral view
        Vector side = dir.clone().crossProduct(new Vector(0, 1, 0)).normalize()
                .multiply(ThreadLocalRandom.current().nextBoolean() ? 2.5 : -2.5);
        Location raw = base.clone().add(dir.multiply(dist)).add(side);
        if (elevated) {
            raw.setY(Math.max(base.getY() + yOffset, p.getWorld().getHighestBlockYAt(raw) + 0.5));
        } else {
            int hy = p.getWorld().getHighestBlockYAt(raw);
            if (Math.abs(hy - base.getY()) <= 5) {
                raw.setY(hy + 1.0);
            } else {
                raw.setY(base.getY() + yOffset);
            }
        }
        faceLocation(raw, base);
        return raw;
    }

    private Location behindPlayer(Player p, double dist) {
        Vector back = p.getLocation().getDirection().setY(0).normalize().multiply(-dist);
        return p.getLocation().clone().add(back);
    }

    private void faceEntityToward(Entity e, Location target) {
        Location l = e.getLocation().clone();
        faceLocation(l, target);
        e.setRotation(l.getYaw(), l.getPitch());
    }

    private static void faceLocation(Location from, Location target) {
        Vector diff = target.toVector().subtract(from.toVector());
        if (diff.lengthSquared() > 0.001) {
            from.setDirection(diff);
        }
    }

    private static boolean isLookingAt(Player p, Location target, double minDot) {
        Vector look = p.getEyeLocation().getDirection().normalize();
        Vector to = target.toVector().subtract(p.getEyeLocation().toVector()).normalize();
        return look.dot(to) >= minDot;
    }

    private void scheduleLater(Player p, ActiveEncounter enc, Runnable task, long delayTicks) {
        enc.tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !active.containsKey(p.getUniqueId())) return;
            task.run();
        }, delayTicks));
    }

    private void playHorrorSound(Player p, Location loc, String customKey, float customVol, float customPitch,
                                 Sound fallback, float fallbackVol) {
        p.playSound(loc, customKey, SoundCategory.HOSTILE, customVol, customPitch);
        if (plugin.getConfig().getBoolean("settings.use-vanilla-fallback-sounds", true) && fallback != null) {
            p.playSound(loc, fallback, SoundCategory.AMBIENT, fallbackVol, 0.8f);
        }
    }

    private void playVanillaFallback(Player p, Sound snd, float vol, float pitch) {
        p.playSound(p.getLocation(), snd, SoundCategory.HOSTILE, vol, pitch);
    }

    private String pickOtherOnlineName(Player victim) {
        List<String> others = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getUniqueId().equals(victim.getUniqueId())) {
                others.add(p.getName());
            }
        }
        if (others.isEmpty()) return null;
        return others.get(ThreadLocalRandom.current().nextInt(others.size()));
    }
}
