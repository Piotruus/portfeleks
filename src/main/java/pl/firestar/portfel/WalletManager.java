package pl.firestar.portfel;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Przechowuje salda vPLN (w groszach), czasy dziennej nagrody i nicki. */
public final class WalletManager {
    private final FirestarPortfel plugin;
    private final Map<UUID, Long> balances = new ConcurrentHashMap<>();
    private final Map<UUID, Long> nextDaily = new ConcurrentHashMap<>();
    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    private final Map<UUID, Long> spent = new ConcurrentHashMap<>();
    private volatile int discount = 0;
    private final Map<UUID, Map<String, Integer>> pending = new ConcurrentHashMap<>();
    private final File file;
    private final Object ioLock = new Object();
    private volatile boolean dirty;
    private boolean backedUp = false;

    private List<Map.Entry<UUID, Long>> topCache = new ArrayList<>();
    private long topCacheTime = 0;

    public WalletManager(FirestarPortfel plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load() {
        balances.clear();
        nextDaily.clear();
        names.clear();
        spent.clear();
        pending.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        discount = Math.max(0, Math.min(100, y.getInt("discount", 0)));
        ConfigurationSection s = y.getConfigurationSection("players");
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            try {
                UUID id = UUID.fromString(k);
                balances.put(id, s.getLong(k + ".balance"));
                long nd = s.getLong(k + ".next-daily");
                if (nd > 0) nextDaily.put(id, nd);
                long sp = s.getLong(k + ".spent");
                if (sp > 0) spent.put(id, sp);
                for (String line : s.getStringList(k + ".pending")) {
                    int eq = line.lastIndexOf('=');
                    if (eq <= 0) continue;
                    try {
                        int amt = Integer.parseInt(line.substring(eq + 1));
                        if (amt > 0) addPendingRaw(id, line.substring(0, eq), amt);
                    } catch (NumberFormatException ignored) {
                    }
                }
                String n = s.getString(k + ".name");
                if (n != null) names.put(id, n);
            } catch (IllegalArgumentException ignored) {
            }
        }
        plugin.getLogger().info("Wczytano portfeli: " + balances.size());
    }

    public void saveIfDirty() {
        if (dirty) saveNow();
    }

    public void saveNow() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        y.set("discount", discount);
        Set<UUID> ids = new HashSet<>(balances.keySet());
        ids.addAll(nextDaily.keySet());
        ids.addAll(pending.keySet());
        for (UUID id : ids) {
            String p = "players." + id;
            y.set(p + ".name", names.get(id));
            y.set(p + ".balance", balances.getOrDefault(id, 0L));
            Long nd = nextDaily.get(id);
            if (nd != null) y.set(p + ".next-daily", nd);
            Long sp = spent.get(id);
            if (sp != null) y.set(p + ".spent", sp);
            Map<String, Integer> pm = pending.get(id);
            if (pm != null) {
                List<String> lines = new ArrayList<>();
                synchronized (pm) {
                    for (Map.Entry<String, Integer> e : pm.entrySet()) lines.add(e.getKey() + "=" + e.getValue());
                }
                if (!lines.isEmpty()) y.set(p + ".pending", lines);
            }
        }
        String data = y.saveToString();
        synchronized (ioLock) {
            try {
                file.getParentFile().mkdirs();
                if (!backedUp && file.exists()) {
                    Files.copy(file.toPath(), new File(plugin.getDataFolder(), "data.yml.bak").toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                    backedUp = true;
                }
                Path tmp = new File(plugin.getDataFolder(), "data.yml.tmp").toPath();
                Files.writeString(tmp, data, StandardCharsets.UTF_8);
                Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                plugin.getLogger().severe("Nie udalo sie zapisac data.yml: " + e.getMessage());
            }
        }
    }

    // ---------------- API ----------------

    public long get(UUID id) {
        return balances.getOrDefault(id, 0L);
    }

    public boolean has(UUID id, long amount) {
        return get(id) >= amount;
    }

    public long add(UUID id, long amount) {
        long v = balances.merge(id, amount, Long::sum);
        dirty = true;
        return v;
    }

    /** Atomowo zabiera kwote; false gdy brak srodkow. */
    public boolean take(UUID id, long amount) {
        final boolean[] ok = {false};
        balances.compute(id, (k, v) -> {
            long cur = v == null ? 0L : v;
            if (cur >= amount) {
                ok[0] = true;
                return cur - amount;
            }
            return cur;
        });
        if (ok[0]) dirty = true;
        return ok[0];
    }

    public void set(UUID id, long amount) {
        balances.put(id, Math.max(0, amount));
        dirty = true;
    }

    private void addPendingRaw(UUID id, String key, int amount) {
        Map<String, Integer> m = pending.computeIfAbsent(id, k -> Collections.synchronizedMap(new LinkedHashMap<>()));
        m.merge(key, amount, Integer::sum);
    }

    /** Dodaje produkt do skrzynki /odbierz. */
    public void addPending(UUID id, String key, int amount) {
        addPendingRaw(id, key, amount);
        dirty = true;
    }

    public Map<String, Integer> getPending(UUID id) {
        Map<String, Integer> m = pending.get(id);
        if (m == null) return new LinkedHashMap<>();
        synchronized (m) {
            return new LinkedHashMap<>(m);
        }
    }

    public int pendingTotal(UUID id) {
        int sum = 0;
        for (int v : getPending(id).values()) sum += v;
        return sum;
    }

    /** Zabiera z /odbierz do amount sztuk; zwraca ile faktycznie zabrano. */
    public int takePending(UUID id, String key, int amount) {
        Map<String, Integer> m = pending.get(id);
        if (m == null) return 0;
        synchronized (m) {
            Integer have = m.get(key);
            if (have == null || amount <= 0) return 0;
            int take = Math.min(have, amount);
            if (have - take <= 0) m.remove(key);
            else m.put(key, have - take);
            dirty = true;
            return take;
        }
    }

    public long getSpent(UUID id) {
        return spent.getOrDefault(id, 0L);
    }

    public void addSpent(UUID id, long amount) {
        spent.merge(id, amount, Long::sum);
        dirty = true;
    }

    public int discount() {
        return discount;
    }

    public void setDiscount(int percent) {
        discount = Math.max(0, Math.min(100, percent));
        dirty = true;
    }

    public long getNextDaily(UUID id) {
        return nextDaily.getOrDefault(id, 0L);
    }

    public void setNextDaily(UUID id, long when) {
        if (when <= 0) nextDaily.remove(id);
        else nextDaily.put(id, when);
        dirty = true;
    }

    public void touch(Player p) {
        names.put(p.getUniqueId(), p.getName());
        if (!balances.containsKey(p.getUniqueId())) {
            long start = Math.round(plugin.getConfig().getDouble("currency.starting-balance", 0) * 100.0);
            balances.put(p.getUniqueId(), Math.max(0, start));
        }
        dirty = true;
    }

    public String nameOf(UUID id) {
        String n = names.get(id);
        if (n != null) return n;
        n = Bukkit.getOfflinePlayer(id).getName();
        return n == null ? "?" : n;
    }

    public UUID find(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        for (Map.Entry<UUID, String> e : names.entrySet()) {
            if (e.getValue() != null && e.getValue().equalsIgnoreCase(name)) return e.getKey();
        }
        return null;
    }

    public Collection<String> knownNames() {
        return new ArrayList<>(names.values());
    }

    public synchronized List<Map.Entry<UUID, Long>> top(int n) {
        long now = System.currentTimeMillis();
        if (now - topCacheTime > 15000) {
            List<Map.Entry<UUID, Long>> l = new ArrayList<>();
            for (Map.Entry<UUID, Long> e : balances.entrySet()) {
                if (e.getValue() > 0) l.add(new AbstractMap.SimpleEntry<>(e.getKey(), e.getValue()));
            }
            l.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
            topCache = l;
            topCacheTime = now;
        }
        return new ArrayList<>(topCache.subList(0, Math.min(Math.max(0, n), topCache.size())));
    }
}
