package pl.firestar.portfel;

import org.bukkit.configuration.ConfigurationSection;

public final class ShopItem {
    public final String id;
    public final String category;
    public final int slot;
    public final long price;
    public final ConfigurationSection section;

    public ShopItem(String id, String category, int slot, long price, ConfigurationSection section) {
        this.id = id;
        this.category = category;
        this.slot = slot;
        this.price = price;
        this.section = section;
    }

    public String key() {
        return category + "/" + id;
    }

    public String permission() {
        String p = section.getString("permission");
        return (p == null || p.isBlank()) ? null : p;
    }

    /** LPM kup 1, PPM wpisz ilosc na czacie. */
    public boolean quantity() {
        return section.getBoolean("quantity", false);
    }

    /** deliver: odbierz  -> produkt trafia do /odbierz zamiast byc nadany od razu. */
    public boolean deliverToClaim() {
        return "odbierz".equalsIgnoreCase(section.getString("deliver", ""));
    }

    /** Wartosc zestawu (grosze) do pokazania promocji w pakietach; 0 = brak. */
    public long value() {
        return Math.round(section.getDouble("value", 0) * 100.0);
    }
}
