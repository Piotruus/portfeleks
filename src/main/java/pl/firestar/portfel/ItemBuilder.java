package pl.firestar.portfel;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ItemBuilder {
    private ItemBuilder() {}

    public static String apply(String s, Map<String, String> ph) {
        if (s == null) return "";
        if (ph != null) {
            for (Map.Entry<String, String> e : ph.entrySet()) s = s.replace(e.getKey(), e.getValue());
        }
        return s;
    }

    public static ItemStack build(ConfigurationSection s, Map<String, String> ph, List<String> loreOverride, Boolean glow) {
        if (s == null) return new ItemStack(Material.BARRIER);
        Material mat = Material.matchMaterial(s.getString("material", "STONE"));
        if (mat == null || mat.isAir() || !mat.isItem()) mat = Material.BARRIER;

        ItemStack it = new ItemStack(mat, Math.max(1, Math.min(64, s.getInt("amount", 1))));
        ItemMeta m = it.getItemMeta();
        if (m == null) return it;

        m.displayName(Text.c(apply(s.getString("name", " "), ph)));

        List<String> raw = loreOverride != null ? loreOverride : s.getStringList("lore");
        List<Component> lore = new ArrayList<>();
        for (String l : raw) lore.add(Text.c(apply(l, ph)));
        if (!lore.isEmpty()) m.lore(lore);

        m.addItemFlags(ItemFlag.values());
        boolean g = glow != null ? glow : s.getBoolean("glow", false);
        if (g) m.setEnchantmentGlintOverride(true);
        if (s.getBoolean("hide-tooltip", false)) m.setHideTooltip(true);
        if (s.contains("custom-model-data")) m.setCustomModelData(s.getInt("custom-model-data"));

        it.setItemMeta(m);
        return it;
    }
}
