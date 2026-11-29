package pl.firestar.portfel;

import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FirestarPortfel extends JavaPlugin {
    private static FirestarPortfel instance;
    private WalletManager wallet;
    private ShopManager shop;
    private DailyReward daily;
    private MenuManager menus;
    private BossBars bossBars;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        wallet = new WalletManager(this);
        wallet.load();
        shop = new ShopManager(this);
        shop.load();
        daily = new DailyReward(this);
        bossBars = new BossBars(this);
        menus = new MenuManager(this);
        getServer().getPluginManager().registerEvents(menus, this);

        bind("portfel", new PortfelCommand(this));
        bind("odbierznagrode", new DailyCommand(this));
        bind("odbierz", new OdbierzCommand(this));
        bind("vpln", new VplnCommand(this));

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new VplnExpansion(this).register();
            getLogger().info("Zarejestrowano placeholdery PlaceholderAPI (%vpln_...%).");
        }

        long period = Math.max(1, getConfig().getLong("settings.autosave-minutes", 3)) * 60L * 20L;
        getServer().getScheduler().runTaskTimerAsynchronously(this, () -> wallet.saveIfDirty(), period, period);

        for (Player p : getServer().getOnlinePlayers()) wallet.touch(p);
    }

    @Override
    public void onDisable() {
        if (bossBars != null) bossBars.shutdown();
        if (wallet != null) wallet.saveNow();
    }

    private void bind(String name, TabExecutor handler) {
        PluginCommand c = getCommand(name);
        if (c == null) return;
        c.setExecutor(handler);
        c.setTabCompleter(handler);
    }

    public void reloadAll() {
        reloadConfig();
        shop.load();
    }

    public static FirestarPortfel get() { return instance; }
    public WalletManager wallet() { return wallet; }
    public ShopManager shop() { return shop; }
    public DailyReward daily() { return daily; }
    public MenuManager menus() { return menus; }
    public BossBars bossBars() { return bossBars; }

    public String currency() {
        return getConfig().getString("currency.name", "vPLN");
    }

    /** Cena produktu z uwzglednieniem globalnej promocji. */
    public long price(ShopItem it) {
        int d = wallet.discount();
        if (d <= 0) return it.price;
        return Math.round(it.price * (100 - d) / 100.0);
    }

    // ---------------- wiadomosci ----------------

    /** Zwraca wiadomosc tekstowa (klucz typu string). */
    public String m(String key, String... kv) {
        String s = getConfig().getString("messages." + key, "&cBrak wiadomosci: " + key);
        return fill(s, kv);
    }

    private String fill(String s, String... kv) {
        s = s.replace("%prefix%", getConfig().getString("messages.prefix", ""));
        s = s.replace("%currency%", currency());
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace(kv[i], kv[i + 1]);
        return s;
    }

    /**
     * Wysyla wiadomosc. Klucz moze byc zwyklym tekstem (czat) albo sekcja:
     * chat / title / subtitle / actionbar / fade-in / stay / fade-out.
     */
    public void send(CommandSender to, String key, String... kv) {
        ConfigurationSection sec = getConfig().getConfigurationSection("messages." + key);
        if (sec == null) {
            to.sendMessage(Text.c(m(key, kv)));
            return;
        }
        String chat = sec.getString("chat", "");
        if (!chat.isBlank()) to.sendMessage(Text.c(fill(chat, kv)));
        if (!(to instanceof Player p)) return;

        String title = sec.getString("title", "");
        String sub = sec.getString("subtitle", "");
        if (!title.isBlank() || !sub.isBlank()) {
            Title.Times times = Title.Times.times(
                    Duration.ofMillis(sec.getInt("fade-in", 10) * 50L),
                    Duration.ofMillis(sec.getInt("stay", 40) * 50L),
                    Duration.ofMillis(sec.getInt("fade-out", 10) * 50L));
            p.showTitle(Title.title(Text.c(fill(title, kv)), Text.c(fill(sub, kv)), times));
        }
        String ab = sec.getString("actionbar", "");
        if (!ab.isBlank()) p.sendActionBar(Text.c(fill(ab, kv)));
    }

    public void broadcast(String key, String... kv) {
        for (Player p : getServer().getOnlinePlayers()) send(p, key, kv);
        send(getServer().getConsoleSender(), key, kv);
    }

    public void sendList(CommandSender to, String key, String... kv) {
        for (String line : getConfig().getStringList("messages." + key)) {
            to.sendMessage(Text.c(fill(line, kv)));
        }
    }

    public void sendTop(CommandSender to) {
        List<Map.Entry<UUID, Long>> top = wallet.top(getConfig().getInt("settings.top-size", 10));
        to.sendMessage(Text.c(m("top-header")));
        if (top.isEmpty()) {
            send(to, "top-empty");
            return;
        }
        int i = 1;
        for (Map.Entry<UUID, Long> e : top) {
            to.sendMessage(Text.c(m("top-line",
                    "%pos%", String.valueOf(i++),
                    "%player%", wallet.nameOf(e.getKey()),
                    "%balance%", Money.fmt(e.getValue()))));
        }
    }

    public void sound(Player p, String key) {
        String v = getConfig().getString("sounds." + key, "");
        if (v == null || v.isBlank()) return;
        String[] a = v.split(";");
        float vol = 1f, pitch = 1f;
        try {
            if (a.length > 1) vol = Float.parseFloat(a[1].trim());
            if (a.length > 2) pitch = Float.parseFloat(a[2].trim());
        } catch (NumberFormatException ignored) {
        }
        p.playSound(p.getLocation(), a[0].trim(), vol, pitch);
    }
}
