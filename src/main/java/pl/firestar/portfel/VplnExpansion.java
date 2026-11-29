package pl.firestar.portfel;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Placeholdery:
 *  %vpln_balance%            -> 12.50
 *  %vpln_balance_formatted%  -> 12.50 vPLN
 *  %vpln_balance_commas%     -> 1,234.50
 *  %vpln_balance_cents%      -> 1250
 *  %vpln_currency%           -> vPLN
 *  %vpln_daily_ready%        -> true / false
 *  %vpln_daily_time%         -> 5h 3m 2s (lub "gotowa")
 *  %vpln_top_<N>_name%       -> nick z miejsca N
 *  %vpln_top_<N>_balance%    -> stan z miejsca N
 */
public final class VplnExpansion extends PlaceholderExpansion {
    private final FirestarPortfel plugin;

    public VplnExpansion(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "vpln";
    }

    @Override
    public String getAuthor() {
        return "Firestar";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String p = params.toLowerCase(Locale.ROOT);

        if (p.equals("currency")) return plugin.currency();
        if (p.equals("discount")) return String.valueOf(plugin.wallet().discount());

        if (p.startsWith("top_")) {
            String[] a = p.split("_");
            if (a.length == 3) {
                try {
                    int n = Integer.parseInt(a[1]);
                    List<Map.Entry<UUID, Long>> top = plugin.wallet().top(Math.max(n, 1));
                    boolean has = n >= 1 && n <= top.size();
                    if (a[2].equals("name")) return has ? plugin.wallet().nameOf(top.get(n - 1).getKey()) : "-";
                    if (a[2].equals("balance")) return has ? Money.fmt(top.get(n - 1).getValue()) : "0.00";
                } catch (NumberFormatException ignored) {
                }
            }
            return null;
        }

        if (player == null) return "";
        UUID id = player.getUniqueId();
        long bal = plugin.wallet().get(id);

        return switch (p) {
            case "balance" -> Money.fmt(bal);
            case "balance_formatted" -> Money.fmt(bal) + " " + plugin.currency();
            case "balance_commas" -> Money.commas(bal);
            case "pending" -> String.valueOf(plugin.wallet().pendingTotal(id));
            case "spent" -> Money.fmt(plugin.wallet().getSpent(id));
            case "balance_cents" -> String.valueOf(bal);
            case "daily_ready" -> String.valueOf(plugin.daily().isReady(id));
            case "daily_time" -> plugin.daily().isReady(id) ? "gotowa" : Text.duration(plugin.daily().remaining(id));
            default -> null;
        };
    }
}
