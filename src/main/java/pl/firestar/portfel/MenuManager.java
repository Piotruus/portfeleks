package pl.firestar.portfel;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public final class MenuManager implements Listener {
    private final FirestarPortfel plugin;
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private final Map<UUID, Awaiting> awaiting = new ConcurrentHashMap<>();

    private record Awaiting(ShopItem item, Category back, long expires) {}

    private static final int[] DEFAULT_CLAIM_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34};

    public MenuManager(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    public enum Kind { SHOP, CONFIRM, CLAIM }

    public static final class PortfelHolder implements InventoryHolder {
        public final Kind kind;
        public Category category;
        public Inventory inv;
        public final Map<Integer, BiConsumer<Player, ClickType>> actions = new HashMap<>();
        public BukkitTask anim;

        public PortfelHolder(Kind kind) {
            this.kind = kind;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    private int rows(String path) {
        return ShopManager.rows(cfg(), path);
    }

    private static void set(Inventory inv, int slot, ItemStack it) {
        if (slot >= 0 && slot < inv.getSize()) inv.setItem(slot, it);
    }

    // ---------------------------------------------------------------
    //  SKLEP
    // ---------------------------------------------------------------

    public void open(Player p) {
        Category c = plugin.shop().defaultCategory();
        if (c == null) {
            plugin.send(p, "unknown-category");
            return;
        }
        openCategory(p, c, true);
    }

    public void openCategory(Player p, Category cat, boolean animate) {
        if (cat == null) cat = plugin.shop().defaultCategory();
        if (cat == null) return;
        PortfelHolder h = new PortfelHolder(Kind.SHOP);
        h.category = cat;
        String title = cfg().getString("gui.title", "&8Portfel » %category%")
                .replace("%category%", cat.section.getString("title", cat.id));
        h.inv = Bukkit.createInventory(h, rows("gui.layout") * 9, Text.c(title));

        applyLayout(h.inv, "gui.layout");
        renderBars(p, h);

        boolean anim = animate && cfg().getBoolean("gui.animation.enabled", true);
        if (!anim) {
            for (ShopItem it : cat.items) placeItem(p, h, it);
        }
        p.openInventory(h.inv);
        plugin.sound(p, "open");
        if (anim) startAnimation(p, h);
    }

    private void startAnimation(Player p, PortfelHolder h) {
        long delay = Math.max(1, cfg().getLong("gui.animation.delay-ticks", 2));
        final int total = h.inv.getSize() / 9;
        h.anim = new BukkitRunnable() {
            int row = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != h) {
                    cancel();
                    return;
                }
                for (ShopItem it : h.category.items) {
                    if (it.slot / 9 == row) placeItem(p, h, it);
                }
                if (++row >= total) cancel();
            }
        }.runTaskTimer(plugin, 1L, delay);
    }

    /** Ramka wg wzoru: kazdy znak = wpis z gui.legend (znak bez wpisu = puste miejsce). */
    private void applyLayout(Inventory inv, String path) {
        List<String> layout = cfg().getStringList(path + ".layout");
        ConfigurationSection legend = cfg().getConfigurationSection("gui.legend");
        if (legend == null) return;
        Map<Character, ItemStack> cache = new HashMap<>();
        for (int row = 0; row < inv.getSize() / 9 && row < layout.size(); row++) {
            String line = layout.get(row);
            for (int col = 0; col < 9 && col < line.length(); col++) {
                char ch = line.charAt(col);
                if (!cache.containsKey(ch)) {
                    ConfigurationSection def = legend.getConfigurationSection(String.valueOf(ch));
                    cache.put(ch, def == null ? null : ItemBuilder.build(def, Map.of(), null, null));
                }
                ItemStack it = cache.get(ch);
                if (it != null) inv.setItem(row * 9 + col, it.clone());
            }
        }
    }

    private Map<String, String> base(UUID id) {
        Map<String, String> ph = new HashMap<>();
        ph.put("%balance%", Money.fmt(plugin.wallet().get(id)));
        ph.put("%spent%", Money.fmt(plugin.wallet().getSpent(id)));
        ph.put("%discount%", String.valueOf(plugin.wallet().discount()));
        ph.put("%pending%", String.valueOf(plugin.wallet().pendingTotal(id)));
        ph.put("%currency%", plugin.currency());
        return ph;
    }

    private Map<String, String> priceMap(Player p, ShopItem it, int qty) {
        Map<String, String> ph = base(p.getUniqueId());
        long bal = plugin.wallet().get(p.getUniqueId());
        long unit = plugin.price(it);
        long total = unit * qty;
        ph.put("%price%", Money.fmt(total));
        ph.put("%unit_price%", Money.fmt(unit));
        ph.put("%old_price%", Money.fmt(it.price * qty));
        ph.put("%after%", Money.fmt(bal - total));
        ph.put("%missing%", Money.fmt(Math.max(0, total - bal)));
        ph.put("%afford%", bal >= total ? "&a✔" : "&c✘");
        ph.put("%amount%", String.valueOf(qty));
        ph.put("%item%", Text.strip(it.section.getString("name", it.id)));
        long value = it.value() * qty;
        long save = Math.max(0, value - total);
        ph.put("%value%", Money.fmt(value));
        ph.put("%save%", Money.fmt(save));
        ph.put("%percent%", String.valueOf(value > 0 ? Math.round(save * 100.0 / value) : 0));
        return ph;
    }

    // ---------------------------------------------------------------
    //  Elementy dodatkowe: info/saldo/nagroda, kategorie, gui.decor
    // ---------------------------------------------------------------

    private void renderBars(Player p, PortfelHolder h) {
        UUID id = p.getUniqueId();
        Map<String, String> ph = base(id);

        renderDecor(p, h, ph);

        ConfigurationSection b = cfg().getConfigurationSection("gui.bottom");
        if (b != null) {
            for (String key : new String[]{"info", "balance"}) {
                ConfigurationSection s = b.getConfigurationSection(key);
                if (s != null && s.getBoolean("enabled", true)) {
                    set(h.inv, s.getInt("slot", 40), ItemBuilder.build(s, ph, null, null));
                }
            }
            ConfigurationSection d = b.getConfigurationSection("daily");
            if (d != null && d.getBoolean("enabled", true)) {
                int slot = d.getInt("slot", 42);
                long rem = plugin.daily().remaining(id);
                boolean ready = rem <= 0;
                Map<String, String> dph = new HashMap<>(ph);
                dph.put("%time%", Text.duration(rem));
                dph.put("%min%", Money.fmt(plugin.daily().min()));
                dph.put("%max%", Money.fmt(plugin.daily().max()));
                set(h.inv, slot, ItemBuilder.build(d, dph, d.getStringList(ready ? "lore-ready" : "lore-cooldown"), ready));
                h.actions.put(slot, (pl, click) -> {
                    plugin.daily().claim(pl);
                    renderBars(pl, h);
                });
            }
        }

        for (Category c : plugin.shop().all()) {
            boolean sel = c.id.equals(h.category.id);
            List<String> lore = new ArrayList<>(c.section.getStringList("lore"));
            lore.add("");
            if (sel) lore.addAll(cfg().getStringList("gui.lore-selected"));
            else lore.add(c.section.getString("cta", "&aKliknij, aby zobaczyć."));
            set(h.inv, c.slot, ItemBuilder.build(c.section, ph, lore, sel));
            h.actions.put(c.slot, (pl, click) -> {
                if (sel) return;
                plugin.sound(pl, "category");
                later(() -> openCategory(pl, c, true));
            });
        }
    }

    /**
     * gui.decor.<id>: dowolne dodatkowe itemy w menu sklepu.
     * Pola: slot, material, name, lore, glow, custom-model-data, enabled,
     * oraz akcja po kliknieciu: command (komenda gracza), category (otworz kategorie), close: true.
     */
    private void renderDecor(Player p, PortfelHolder h, Map<String, String> ph) {
        ConfigurationSection decor = cfg().getConfigurationSection("gui.decor");
        if (decor == null) return;
        for (String key : decor.getKeys(false)) {
            ConfigurationSection s = decor.getConfigurationSection(key);
            if (s == null || !s.getBoolean("enabled", true)) continue;
            int slot = s.getInt("slot", -1);
            if (slot < 0 || slot >= h.inv.getSize()) continue;
            set(h.inv, slot, ItemBuilder.build(s, ph, null, null));

            final String command = s.getString("command");
            final String catId = s.getString("category");
            final boolean close = s.getBoolean("close", false);
            if (command == null && catId == null && !close) continue;
            h.actions.put(slot, (pl, click) -> {
                plugin.sound(pl, "click");
                if (catId != null) {
                    Category c = plugin.shop().get(catId);
                    if (c != null) later(() -> openCategory(pl, c, true));
                    return;
                }
                if (command != null) {
                    later(() -> pl.performCommand(command.replace("%player%", pl.getName())));
                }
                if (close) later(pl::closeInventory);
            });
        }
    }

    // ---------------------------------------------------------------
    //  Produkty
    // ---------------------------------------------------------------

    private void placeItem(Player p, PortfelHolder h, ShopItem it) {
        Map<String, String> ph = priceMap(p, it, 1);
        List<String> lore = new ArrayList<>(it.section.getStringList("lore"));
        if (plugin.wallet().discount() > 0 && it.value() <= 0) lore.addAll(cfg().getStringList("gui.lore-discount"));
        boolean perm = it.permission() == null || p.hasPermission(it.permission());
        String key = !perm ? "gui.lore-no-permission" : (it.quantity() ? "gui.lore-qty" : "gui.lore-buy");
        lore.addAll(cfg().getStringList(key));

        set(h.inv, it.slot, ItemBuilder.build(it.section, ph, lore, null));
        h.actions.put(it.slot, (pl, click) -> onShopClick(pl, h, it, click));
    }

    private int freeSlots(Player p) {
        int n = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) {
            if (s == null || s.getType().isAir()) n++;
        }
        return n;
    }

    private boolean notEnoughSpace(Player p, ShopItem it) {
        if (it.deliverToClaim()) return false;
        int need = it.section.getInt("required-slots", 0);
        if (need > 0 && freeSlots(p) < need) {
            plugin.send(p, "no-space", "%slots%", String.valueOf(need));
            plugin.sound(p, "error");
            return true;
        }
        return false;
    }

    private void onShopClick(Player p, PortfelHolder h, ShopItem it, ClickType click) {
        if (it.permission() != null && !p.hasPermission(it.permission())) {
            plugin.send(p, "no-permission");
            plugin.sound(p, "error");
            return;
        }
        if (it.quantity() && click.isRightClick()) {
            plugin.sound(p, "click");
            promptQuantity(p, h.category, it);
            return;
        }
        startPurchase(p, h.category, it, 1, false);
    }

    private void startPurchase(Player p, Category back, ShopItem it, int qty, boolean reopenOnFail) {
        long total = plugin.price(it) * qty;
        long bal = plugin.wallet().get(p.getUniqueId());
        if (bal < total) {
            plugin.send(p, "not-enough", "%price%", Money.fmt(total), "%missing%", Money.fmt(total - bal),
                    "%balance%", Money.fmt(bal));
            plugin.sound(p, "error");
            if (reopenOnFail) later(() -> openCategory(p, back, false));
            return;
        }
        if (notEnoughSpace(p, it)) {
            if (reopenOnFail) later(() -> openCategory(p, back, false));
            return;
        }
        plugin.sound(p, "click");
        if (cfg().getBoolean("settings.confirm-purchase", true)) {
            later(() -> openConfirm(p, back, it, qty));
        } else {
            finishPurchase(p, back, purchase(p, it, qty));
        }
    }

    /** Po zakupie: zamyka portfel (settings.close-after-purchase) albo wraca do sklepu. */
    private void finishPurchase(Player p, Category back, boolean ok) {
        if (ok && cfg().getBoolean("settings.close-after-purchase", true)) {
            later(p::closeInventory);
        } else {
            later(() -> openCategory(p, back, false));
        }
    }

    // ---------------------------------------------------------------
    //  Ilosc kluczy wpisywana na czacie (PPM)
    // ---------------------------------------------------------------

    private void promptQuantity(Player p, Category back, ShopItem it) {
        int max = Math.max(1, cfg().getInt("settings.max-quantity", 100));
        long expires = System.currentTimeMillis() + 60_000L;
        awaiting.put(p.getUniqueId(), new Awaiting(it, back, expires));
        plugin.send(p, "qty-prompt", "%item%", Text.strip(it.section.getString("name", it.id)),
                "%max%", String.valueOf(max));
        later(p::closeInventory);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Awaiting a = awaiting.get(id);
        if (a == null) return;
        if (System.currentTimeMillis() > a.expires()) {
            awaiting.remove(id);
            return;
        }
        e.setCancelled(true);
        awaiting.remove(id);
        String msg = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> handleQuantity(p, a, msg));
    }

    private void handleQuantity(Player p, Awaiting a, String msg) {
        if (!p.isOnline()) return;
        if (msg.equalsIgnoreCase("anuluj") || msg.equalsIgnoreCase("cancel")) {
            plugin.send(p, "qty-cancelled");
            openCategory(p, a.back(), false);
            return;
        }
        int max = Math.max(1, cfg().getInt("settings.max-quantity", 100));
        int n;
        try {
            n = Integer.parseInt(msg);
        } catch (NumberFormatException ex) {
            n = -1;
        }
        if (n < 1 || n > max) {
            plugin.send(p, "qty-invalid", "%max%", String.valueOf(max));
            openCategory(p, a.back(), false);
            return;
        }
        startPurchase(p, a.back(), a.item(), n, true);
    }

    // ---------------------------------------------------------------
    //  Potwierdzenie
    // ---------------------------------------------------------------

    private void openConfirm(Player p, Category back, ShopItem it, int qty) {
        PortfelHolder h = new PortfelHolder(Kind.CONFIRM);
        h.category = back;
        h.inv = Bukkit.createInventory(h, rows("gui.simple") * 9,
                Text.c(cfg().getString("gui.confirm-title", "&8Potwierdzenie")));
        applyLayout(h.inv, "gui.simple");

        Map<String, String> ph = priceMap(p, it, qty);
        ConfigurationSection prod = cfg().getConfigurationSection("gui.confirm.product");
        ConfigurationSection acc = cfg().getConfigurationSection("gui.confirm.accept");
        ConfigurationSection can = cfg().getConfigurationSection("gui.confirm.cancel");

        if (prod != null) {
            set(h.inv, prod.getInt("slot", 22), ItemBuilder.build(prod, ph, null, null));
        }
        if (acc != null) {
            int slot = acc.getInt("slot", 20);
            set(h.inv, slot, ItemBuilder.build(acc, ph, null, null));
            h.actions.put(slot, (pl, click) -> finishPurchase(pl, back, purchase(pl, it, qty)));
        }
        if (can != null) {
            int slot = can.getInt("slot", 24);
            set(h.inv, slot, ItemBuilder.build(can, ph, null, null));
            h.actions.put(slot, (pl, click) -> {
                plugin.sound(pl, "click");
                later(() -> openCategory(pl, back, false));
            });
        }
        p.openInventory(h.inv);
    }

    // ---------------------------------------------------------------
    //  /odbierz
    // ---------------------------------------------------------------

    public void openClaim(Player p, Category back) {
        PortfelHolder h = new PortfelHolder(Kind.CLAIM);
        h.category = back;
        h.inv = Bukkit.createInventory(h, rows("gui.simple") * 9,
                Text.c(cfg().getString("gui.claim-title", "&8Odbierz")));
        renderClaim(p, h);
        p.openInventory(h.inv);
        plugin.sound(p, "open");
    }

    private int[] claimSlots() {
        List<Integer> l = cfg().getIntegerList("gui.claim.slots");
        if (l.isEmpty()) return DEFAULT_CLAIM_SLOTS;
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    private void renderClaim(Player p, PortfelHolder h) {
        UUID id = p.getUniqueId();
        h.inv.clear();
        h.actions.clear();
        applyLayout(h.inv, "gui.simple");

        ConfigurationSection back = cfg().getConfigurationSection("gui.claim.back");
        if (back != null && back.getBoolean("enabled", true)) {
            int slot = back.getInt("slot", 4);
            set(h.inv, slot, ItemBuilder.build(back, base(id), null, null));
            h.actions.put(slot, (pl, click) -> {
                plugin.sound(pl, "category");
                Category c = h.category != null ? h.category : plugin.shop().defaultCategory();
                later(() -> openCategory(pl, c, true));
            });
        }

        int[] slots = claimSlots();
        Map<String, Integer> pend = plugin.wallet().getPending(id);
        int i = 0;
        for (Map.Entry<String, Integer> e : pend.entrySet()) {
            ShopItem it = plugin.shop().findByKey(e.getKey());
            if (it == null || i >= slots.length) continue;
            int slot = slots[i++];
            Map<String, String> ph = priceMap(p, it, 1);
            ph.put("%amount%", String.valueOf(e.getValue()));
            ItemStack st = ItemBuilder.build(it.section, ph, new ArrayList<>(cfg().getStringList("gui.claim.item-lore")), null);
            st.setAmount(Math.max(1, Math.min(64, e.getValue())));
            set(h.inv, slot, st);
            final String key = e.getKey();
            h.actions.put(slot, (pl, click) -> {
                int n = (click.isRightClick() || click.isShiftClick()) ? Integer.MAX_VALUE : 1;
                claim(pl, key, n);
                renderClaim(pl, h);
            });
        }

        if (i == 0) {
            ConfigurationSection empty = cfg().getConfigurationSection("gui.claim.empty");
            if (empty != null) set(h.inv, empty.getInt("slot", 22), ItemBuilder.build(empty, base(id), null, null));
        }
    }

    public void claim(Player p, String key, int amount) {
        ShopItem it = plugin.shop().findByKey(key);
        if (it == null) return;
        int taken = plugin.wallet().takePending(p.getUniqueId(), key, amount);
        if (taken <= 0) return;
        for (int i = 0; i < taken; i++) runCommands(p, it);
        plugin.send(p, "claimed", "%item%", Text.strip(it.section.getString("name", it.id)),
                "%amount%", String.valueOf(taken));
        plugin.sound(p, "buy");
    }

    public void claimAll(Player p) {
        Map<String, Integer> pend = plugin.wallet().getPending(p.getUniqueId());
        if (pend.isEmpty()) {
            plugin.send(p, "claim-empty");
            return;
        }
        for (String key : pend.keySet()) claim(p, key, Integer.MAX_VALUE);
    }

    // ---------------------------------------------------------------
    //  Zakup
    // ---------------------------------------------------------------

    public boolean purchase(Player p, ShopItem it, int qty) {
        UUID id = p.getUniqueId();
        long total = plugin.price(it) * qty;
        if (notEnoughSpace(p, it)) return false;
        if (!plugin.wallet().take(id, total)) {
            long bal = plugin.wallet().get(id);
            plugin.send(p, "not-enough", "%price%", Money.fmt(total), "%missing%", Money.fmt(total - bal),
                    "%balance%", Money.fmt(bal));
            plugin.sound(p, "error");
            return false;
        }
        plugin.wallet().addSpent(id, total);

        String name = Text.strip(it.section.getString("name", it.id));
        String amount = String.valueOf(qty);
        String price = Money.fmt(total);
        if (it.deliverToClaim()) {
            plugin.wallet().addPending(id, it.key(), qty);
            plugin.send(p, "bought-odbierz", "%item%", name, "%amount%", amount, "%price%", price);
        } else {
            for (int i = 0; i < qty; i++) runCommands(p, it);
            plugin.send(p, "bought", "%item%", name, "%amount%", amount, "%price%", price);
        }
        plugin.sound(p, "buy");

        // bossbar tylko dla kupujacego (np. "Odbierz swoje zakupy /odbierz")
        plugin.bossBars().show(List.of(p),
                Text.c(plugin.m(it.deliverToClaim() ? "bossbar-personal" : "bossbar-personal-instant",
                        "%player%", p.getName(), "%item%", name, "%amount%", amount, "%price%", price)),
                "settings.bossbar.personal");
        // bossbar widoczny dla wszystkich graczy
        if (it.section.getBoolean("announce", true)) {
            plugin.bossBars().show(new ArrayList<>(Bukkit.getOnlinePlayers()),
                    Text.c(plugin.m("bossbar-global", "%player%", p.getName(), "%item%", name,
                            "%amount%", amount, "%price%", price)),
                    "settings.bossbar.global");
        }
        if (it.section.getBoolean("broadcast", false)) {
            plugin.broadcast("bought-broadcast", "%player%", p.getName(), "%item%", name);
        }
        plugin.getLogger().info("[Zakup] " + p.getName() + " kupil " + qty + "x " + it.key()
                + " za " + price + " " + plugin.currency());
        return true;
    }

    public void runCommands(Player p, ShopItem it) {
        for (String c : it.section.getStringList("commands")) {
            String cmd = c.replace("%player%", p.getName());
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            if (cmd.isBlank()) continue;
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }
    }

    // ---------------------------------------------------------------
    //  Eventy
    // ---------------------------------------------------------------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof PortfelHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) return;

        BiConsumer<Player, ClickType> action = h.actions.get(e.getSlot());
        if (action == null) return;

        long now = System.currentTimeMillis();
        long cd = cfg().getLong("settings.click-cooldown-ms", 250);
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < cd) return;
        lastClick.put(p.getUniqueId(), now);

        action.accept(p, e.getClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof PortfelHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof PortfelHolder h && h.anim != null) h.anim.cancel();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.wallet().touch(p);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            if (cfg().getBoolean("settings.join-daily-reminder", true) && plugin.daily().isReady(p.getUniqueId())) {
                plugin.send(p, "daily-ready-join");
            }
            int pend = plugin.wallet().pendingTotal(p.getUniqueId());
            if (pend > 0) plugin.send(p, "pending-join", "%count%", String.valueOf(pend));
        }, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastClick.remove(e.getPlayer().getUniqueId());
        awaiting.remove(e.getPlayer().getUniqueId());
    }
}
