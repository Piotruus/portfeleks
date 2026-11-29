package pl.firestar.portfel;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class ShopManager {
    private final FirestarPortfel plugin;
    private final Map<String, Category> categories = new LinkedHashMap<>();

    public ShopManager(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    public void load() {
        categories.clear();
        ConfigurationSection cs = plugin.getConfig().getConfigurationSection("categories");
        if (cs == null) return;
        ConfigurationSection shop = plugin.getConfig().getConfigurationSection("shop");

        for (String id : cs.getKeys(false)) {
            ConfigurationSection c = cs.getConfigurationSection(id);
            if (c == null) continue;
            Category cat = new Category(id.toLowerCase(Locale.ROOT), c.getInt("slot", 48), c);

            ConfigurationSection items = shop == null ? null : shop.getConfigurationSection(id);
            if (items != null) {
                for (String iid : items.getKeys(false)) {
                    ConfigurationSection is = items.getConfigurationSection(iid);
                    if (is == null || !is.getBoolean("enabled", true)) continue;
                    int slot = is.getInt("slot", -1);
                    if (slot < 0 || slot > 44) {
                        plugin.getLogger().warning("Produkt " + id + "/" + iid + " ma zly slot (dozwolone 0-44) - pominieto.");
                        continue;
                    }
                    long price = Math.round(is.getDouble("price", 0) * 100.0);
                    cat.items.add(new ShopItem(iid, cat.id, slot, price, is));
                }
            }
            categories.put(cat.id, cat);
        }
        plugin.getLogger().info("Wczytano kategorii: " + categories.size());
    }

    public Category get(String id) {
        return id == null ? null : categories.get(id.toLowerCase(Locale.ROOT));
    }

    public Category defaultCategory() {
        Category c = get(plugin.getConfig().getString("settings.default-category", "rangi"));
        if (c == null && !categories.isEmpty()) c = categories.values().iterator().next();
        return c;
    }

    public Collection<Category> all() {
        return categories.values();
    }

    public ShopItem findByKey(String key) {
        if (key == null) return null;
        int i = key.indexOf('/');
        if (i < 0) return null;
        return findItem(key.substring(0, i), key.substring(i + 1));
    }

    public ShopItem findItem(String category, String id) {
        Category c = get(category);
        if (c == null) return null;
        for (ShopItem it : c.items) if (it.id.equalsIgnoreCase(id)) return it;
        return null;
    }
}
