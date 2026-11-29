package pl.firestar.portfel;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;

public final class Category {
    public final String id;
    public final int slot;
    public final ConfigurationSection section;
    public final List<ShopItem> items = new ArrayList<>();

    public Category(String id, int slot, ConfigurationSection section) {
        this.id = id;
        this.slot = slot;
        this.section = section;
    }
}
