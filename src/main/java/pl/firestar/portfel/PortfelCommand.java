package pl.firestar.portfel;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class PortfelCommand implements TabExecutor {
    private final FirestarPortfel plugin;

    public PortfelCommand(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";

        if (sub.equals("top")) {
            plugin.sendTop(s);
            return true;
        }
        if (sub.equals("pomoc") || sub.equals("help")) {
            plugin.sendList(s, "help");
            return true;
        }
        if (!(s instanceof Player p)) {
            plugin.send(s, "only-player");
            return true;
        }

        switch (sub) {
            case "" -> plugin.menus().open(p);
            case "saldo", "stan", "balance" ->
                    plugin.send(p, "balance-self", "%balance%", Money.fmt(plugin.wallet().get(p.getUniqueId())));
            case "nagroda", "daily" -> plugin.daily().claim(p);
            case "odbierz", "claim" -> plugin.menus().openClaim(p, null);
            case "przelej", "pay" -> transfer(p, a);
            default -> {
                Category c = plugin.shop().get(sub);
                if (c == null) plugin.send(p, "unknown-category");
                else plugin.menus().openCategory(p, c, true);
            }
        }
        return true;
    }

    private void transfer(Player p, String[] a) {
        if (!plugin.getConfig().getBoolean("settings.transfer.enabled", true)) {
            plugin.send(p, "transfer-disabled");
            return;
        }
        if (a.length < 3) {
            plugin.sendList(p, "help");
            return;
        }
        UUID target = plugin.wallet().find(a[1]);
        if (target == null) {
            plugin.send(p, "player-not-found", "%name%", a[1]);
            return;
        }
        if (target.equals(p.getUniqueId())) {
            plugin.send(p, "transfer-self");
            return;
        }
        Long amt = Money.parse(a[2]);
        if (amt == null || amt <= 0) {
            plugin.send(p, "invalid-amount");
            return;
        }
        long min = Math.round(plugin.getConfig().getDouble("settings.transfer.min", 0.10) * 100.0);
        if (amt < min) {
            plugin.send(p, "transfer-min", "%min%", Money.fmt(min));
            return;
        }
        if (!plugin.wallet().take(p.getUniqueId(), amt)) {
            long miss = amt - plugin.wallet().get(p.getUniqueId());
            plugin.send(p, "not-enough", "%price%", Money.fmt(amt), "%missing%", Money.fmt(miss),
                    "%balance%", Money.fmt(plugin.wallet().get(p.getUniqueId())));
            return;
        }
        plugin.wallet().add(target, amt);
        String tName = plugin.wallet().nameOf(target);
        plugin.send(p, "transfer-sent", "%player%", tName, "%amount%", Money.fmt(amt));
        Player t = Bukkit.getPlayer(target);
        if (t != null) plugin.send(t, "transfer-received", "%player%", p.getName(), "%amount%", Money.fmt(amt));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(List.of("saldo", "nagroda", "przelej", "top", "pomoc"));
            for (Category c : plugin.shop().all()) out.add(c.id);
        } else if (a.length == 2 && (a[0].equalsIgnoreCase("przelej") || a[0].equalsIgnoreCase("pay"))) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
