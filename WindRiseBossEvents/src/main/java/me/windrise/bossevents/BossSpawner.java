package me.windrise.bossevents;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.BiFunction;
import java.util.logging.Level;

public final class BossSpawner {
    public record BossEntry(String id, String source, String displayName) {}

    public final class ActiveBoss {
        private final BossEntry entry;
        private final Object fightHandle;
        private final LivingEntity body;
        private final long spawnTimeMs;
        private final Location spawnLocation;

        ActiveBoss(BossEntry entry, Object fightHandle, LivingEntity body, Location spawnLocation) {
            this.entry = entry;
            this.fightHandle = fightHandle;
            this.body = body;
            this.spawnTimeMs = System.currentTimeMillis();
            this.spawnLocation = spawnLocation.clone();
        }

        public BossEntry entry() {
            return entry;
        }

        public LivingEntity body() {
            return body;
        }

        public long spawnTimeMs() {
            return spawnTimeMs;
        }

        public Location spawnLocation() {
            return spawnLocation;
        }

        public boolean isAlive() {
            if (body == null || !body.isValid() || body.isDead()) return false;
            if (fightHandle != null && ("harbinger".equals(entry.source) || "meta".equals(entry.source))) {
                try {
                    Field finished = fightHandle.getClass().getDeclaredField("finished");
                    finished.setAccessible(true);
                    if (finished.getBoolean(fightHandle)) return false;
                } catch (Throwable ignored) {
                }
            }
            return true;
        }

        public String getLastHitterName() {
            if (fightHandle != null) {
                try {
                    Field lh = fightHandle.getClass().getDeclaredField("lastHitter");
                    lh.setAccessible(true);
                    Object val = lh.get(fightHandle);
                    if (val instanceof UUID uuid) {
                        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
                        if (op.getName() != null && !op.getName().isBlank()) {
                            return op.getName();
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (body != null && body.isValid() && "windrisebosses".equals(entry.source)) {
                try {
                    Plugin wr = Bukkit.getPluginManager().getPlugin("WindRiseBosses");
                    if (wr != null && wr.isEnabled()) {
                        Method getMgr = wr.getClass().getMethod("getBossManager");
                        Object mgr = getMgr.invoke(wr);
                        if (mgr != null) {
                            Object name = mgr.getClass().getMethod("getLastHitterName", UUID.class)
                                    .invoke(mgr, body.getUniqueId());
                            if (name instanceof String s && !s.isBlank()) return s;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (body != null && body.getKiller() != null) {
                return body.getKiller().getName();
            }
            return null;
        }

        public void forceStop() {
            try {
                if ("harbinger".equals(entry.source) && fightHandle != null) {
                    Method finish = fightHandle.getClass().getDeclaredMethod("finish");
                    finish.setAccessible(true);
                    finish.invoke(fightHandle);
                    Plugin hb = Bukkit.getPluginManager().getPlugin("HarbingerBosses");
                    if (hb != null) {
                        Field fightsField = hb.getClass().getDeclaredField("fights");
                        fightsField.setAccessible(true);
                        if (fightsField.get(hb) instanceof List<?> list) {
                            list.remove(fightHandle);
                        }
                    }
                } else if ("meta".equals(entry.source) && fightHandle != null) {
                    Method finish = fightHandle.getClass().getDeclaredMethod("finish");
                    finish.setAccessible(true);
                    finish.invoke(fightHandle);
                    Plugin meta = Bukkit.getPluginManager().getPlugin("MetaBoss");
                    if (meta != null) {
                        Field fightField = meta.getClass().getDeclaredField("fight");
                        fightField.setAccessible(true);
                        if (fightField.get(meta) == fightHandle) {
                            fightField.set(meta, null);
                        }
                    }
                } else if ("mahoraga".equals(entry.source)) {
                    if (body != null && body.isValid()) body.remove();
                    Plugin maho = Bukkit.getPluginManager().getPlugin("MahoragaBoss");
                    if (maho != null) {
                        Field bossField = maho.getClass().getDeclaredField("boss");
                        bossField.setAccessible(true);
                        Object adaptive = bossField.get(maho);
                        if (adaptive != null) {
                            Method killAll = adaptive.getClass().getMethod("killAll");
                            killAll.invoke(adaptive);
                        }
                    }
                } else if ("windrisebosses".equals(entry.source) && body != null) {
                    Plugin wr = Bukkit.getPluginManager().getPlugin("WindRiseBosses");
                    if (wr != null && wr.isEnabled()) {
                        Method getMgr = wr.getClass().getMethod("getBossManager");
                        Object mgr = getMgr.invoke(wr);
                        if (mgr != null) {
                            mgr.getClass().getMethod("stopBoss", UUID.class).invoke(mgr, body.getUniqueId());
                        }
                    }
                    if (body.isValid()) body.remove();
                } else if (body != null && body.isValid()) {
                    body.remove();
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Error cleaning up boss " + entry.id, t);
                if (body != null && body.isValid()) body.remove();
            }
        }
    }

    private final BossEventsPlugin plugin;

    public BossSpawner(BossEventsPlugin plugin) {
        this.plugin = plugin;
    }

    public List<BossEntry> getAllInstalledBosses() {
        List<BossEntry> all = new ArrayList<>();

        if (plugin.getConfig().getBoolean("pool.include-harbingers", true)) {
            Plugin hb = Bukkit.getPluginManager().getPlugin("HarbingerBosses");
            if (hb != null && hb.isEnabled()) {
                try {
                    Field regField = hb.getClass().getDeclaredField("REG");
                    regField.setAccessible(true);
                    Object regObj = regField.get(null);
                    if (regObj instanceof Map<?, ?> regMap) {
                        for (Object keyObj : regMap.keySet()) {
                            String id = String.valueOf(keyObj);
                            String name = hb.getConfig().getString("bosses." + id + ".name", id);
                            if (name == null || name.isBlank()) name = id;
                            all.add(new BossEntry(id, "harbinger", name));
                        }
                    }
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "Failed to read HarbingerBosses registry", t);
                }
            }
        }

        if (plugin.getConfig().getBoolean("pool.include-mahoraga", true)) {
            Plugin maho = Bukkit.getPluginManager().getPlugin("MahoragaBoss");
            if (maho != null && maho.isEnabled()) {
                String name = maho.getConfig().getString("mahoraga.name", "Mahoraga");
                all.add(new BossEntry("mahoraga", "mahoraga", name == null || name.isBlank() ? "Mahoraga" : name));
            }
        }

        if (plugin.getConfig().getBoolean("pool.include-meta", true)) {
            Plugin meta = Bukkit.getPluginManager().getPlugin("MetaBoss");
            if (meta != null && meta.isEnabled()) {
                String name = meta.getConfig().getString("meta.short-name",
                        meta.getConfig().getString("meta.name", "M.E.T.A."));
                all.add(new BossEntry("meta", "meta", name == null || name.isBlank() ? "M.E.T.A." : name));
            }
        }

        if (plugin.getConfig().getBoolean("pool.include-windrisebosses", true)) {
            Plugin wr = Bukkit.getPluginManager().getPlugin("WindRiseBosses");
            if (wr != null && wr.isEnabled()) {
                all.add(new BossEntry("silbon", "windrisebosses",
                        wr.getConfig().getString("silbon.name", "El Silbón")));
                all.add(new BossEntry("krampus", "windrisebosses",
                        wr.getConfig().getString("krampus.name", "Krampus")));
            }
        }

        return all;
    }

    public List<BossEntry> getAvailablePool() {
        List<BossEntry> all = getAllInstalledBosses();
        Set<String> blacklist = new HashSet<>();
        for (String s : plugin.getConfig().getStringList("pool.blacklist")) {
            if (s != null && !s.isBlank()) blacklist.add(s.trim().toLowerCase(Locale.ROOT));
        }
        Set<String> whitelist = new HashSet<>();
        for (String s : plugin.getConfig().getStringList("pool.whitelist")) {
            if (s != null && !s.isBlank()) whitelist.add(s.trim().toLowerCase(Locale.ROOT));
        }

        List<BossEntry> filtered = new ArrayList<>();
        for (BossEntry e : all) {
            String lower = e.id().toLowerCase(Locale.ROOT);
            if (!whitelist.isEmpty() && !whitelist.contains(lower)) continue;
            if (blacklist.contains(lower)) continue;
            filtered.add(e);
        }
        return filtered;
    }

    public BossEntry findById(String rawId) {
        if (rawId == null || rawId.isBlank()) return null;
        String lower = rawId.trim().toLowerCase(Locale.ROOT);
        for (BossEntry e : getAllInstalledBosses()) {
            if (e.id().equalsIgnoreCase(lower)) return e;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public ActiveBoss spawn(BossEntry entry, Location location) {
        try {
            if ("harbinger".equals(entry.source())) {
                Plugin hb = Bukkit.getPluginManager().getPlugin("HarbingerBosses");
                if (hb == null || !hb.isEnabled()) return null;

                Field regField = hb.getClass().getDeclaredField("REG");
                regField.setAccessible(true);
                Map<String, BiFunction<Object, Location, Object>> reg =
                        (Map<String, BiFunction<Object, Location, Object>>) regField.get(null);
                BiFunction<Object, Location, Object> factory = reg.get(entry.id());
                if (factory == null) return null;

                Object boss = factory.apply(hb, location);
                Method begin = boss.getClass().getDeclaredMethod("begin");
                begin.setAccessible(true);
                begin.invoke(boss);

                Field fightsField = hb.getClass().getDeclaredField("fights");
                fightsField.setAccessible(true);
                List<Object> fights = (List<Object>) fightsField.get(hb);
                fights.add(boss);

                Field bodyField = findField(boss.getClass(), "body");
                LivingEntity body = bodyField != null ? (LivingEntity) bodyField.get(boss) : null;
                return new ActiveBoss(entry, boss, body, location);
            }

            if ("mahoraga".equals(entry.source())) {
                Plugin maho = Bukkit.getPluginManager().getPlugin("MahoragaBoss");
                if (maho == null || !maho.isEnabled()) return null;

                Field bossField = maho.getClass().getDeclaredField("boss");
                bossField.setAccessible(true);
                Object adaptive = bossField.get(maho);
                if (adaptive == null) return null;

                Method spawnMethod = adaptive.getClass().getMethod("spawn", Location.class);
                LivingEntity body = (LivingEntity) spawnMethod.invoke(adaptive, location);
                return new ActiveBoss(entry, null, body, location);
            }

            if ("meta".equals(entry.source())) {
                Plugin meta = Bukkit.getPluginManager().getPlugin("MetaBoss");
                if (meta == null || !meta.isEnabled()) return null;

                Field fightField = meta.getClass().getDeclaredField("fight");
                fightField.setAccessible(true);
                Object existing = fightField.get(meta);
                if (existing != null) {
                    try {
                        Method finish = existing.getClass().getDeclaredMethod("finish");
                        finish.setAccessible(true);
                        finish.invoke(existing);
                    } catch (Throwable ignored) {
                    }
                    fightField.set(meta, null);
                }

                Class<?> fightClass = Class.forName("com.windrise.meta.Fight", true, meta.getClass().getClassLoader());
                Constructor<?> ctor = fightClass.getDeclaredConstructor(meta.getClass(), Location.class);
                ctor.setAccessible(true);
                Object fight = ctor.newInstance(meta, location);
                fightField.set(meta, fight);

                Field bodyField = fightClass.getDeclaredField("boss");
                bodyField.setAccessible(true);
                LivingEntity body = (LivingEntity) bodyField.get(fight);
                return new ActiveBoss(entry, fight, body, location);
            }
            if ("windrisebosses".equals(entry.source())) {
                Plugin wr = Bukkit.getPluginManager().getPlugin("WindRiseBosses");
                if (wr == null || !wr.isEnabled()) return null;

                Method getMgr = wr.getClass().getMethod("getBossManager");
                Object mgr = getMgr.invoke(wr);
                if (mgr == null) return null;

                Method spawnMethod = mgr.getClass().getMethod("spawnBoss", String.class, Location.class);
                LivingEntity body = (LivingEntity) spawnMethod.invoke(mgr, entry.id(), location);
                return body != null ? new ActiveBoss(entry, null, body, location) : null;
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Failed to spawn boss " + entry.id() + " (" + entry.source() + ")", t);
        }
        return null;
    }

    public boolean isKnownBossEntity(Entity entity, ActiveBoss active) {
        if (entity == null) return false;
        if (active != null && active.body() != null && active.body().getUniqueId().equals(entity.getUniqueId())) {
            return true;
        }
        try {
            Plugin hb = Bukkit.getPluginManager().getPlugin("HarbingerBosses");
            if (hb != null && hb.isEnabled()) {
                Field indexField = hb.getClass().getDeclaredField("index");
                indexField.setAccessible(true);
                if (indexField.get(hb) instanceof Map<?, ?> map && map.containsKey(entity.getUniqueId())) {
                    return true;
                }
            }
            Plugin maho = Bukkit.getPluginManager().getPlugin("MahoragaBoss");
            if (maho != null && maho.isEnabled()) {
                Field bossField = maho.getClass().getDeclaredField("boss");
                bossField.setAccessible(true);
                Object adaptive = bossField.get(maho);
                if (adaptive != null) {
                    Method isBoss = adaptive.getClass().getMethod("isBoss", Entity.class);
                    if (Boolean.TRUE.equals(isBoss.invoke(adaptive, entity))) return true;
                }
            }
            Plugin meta = Bukkit.getPluginManager().getPlugin("MetaBoss");
            if (meta != null && meta.isEnabled()) {
                Method role = meta.getClass().getDeclaredMethod("role", Entity.class);
                role.setAccessible(true);
                if (role.invoke(meta, entity) != null) return true;
            }
            Plugin wr = Bukkit.getPluginManager().getPlugin("WindRiseBosses");
            if (wr != null && wr.isEnabled()) {
                Object mgr = wr.getClass().getMethod("getBossManager").invoke(wr);
                if (mgr != null && Boolean.TRUE.equals(
                        mgr.getClass().getMethod("isBossOrMinion", Entity.class).invoke(mgr, entity))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Field findField(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                Field f = cur.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }
}
