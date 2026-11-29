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

public final class VplnCommand implements TabExecutor {
    private final FirestarPortfel plugin;

    private enum Mode { ADD, TAKE, SET }

    public VplnCommand(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!s.hasPermission("portfel.admin")) {
            plugin.send(s, "no-permission");
            return true;
        }
        if (a.length == 0) {
            plugin.sendList(s, "admin-help");
            return true;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "dodaj", "give", "add" -> modify(s, a, Mode.ADD);
            case "zabierz", "take", "remove" -> modify(s, a, Mode.TAKE);
            case "ustaw", "set" -> modify(s, a, Mode.SET);
            case "sprawdz", "check", "stan" -> check(s, a);
            case "reset" -> reset(s, a);
            case "dodajwszystkim", "giveall" -> giveAll(s, a);
            case "top" -> plugin.sendTop(s);
            case "promocja", "promo", "discount" -> promo(s, a);
            case "nagroda", "daily" -> dailyReset(s, a);
            case "sklep", "shop" -> shopList(s);
            case "kup", "grant" -> grant(s, a);
            case "reload", "przeladuj" -> {
                plugin.reloadAll();
                plugin.send(s, "admin-reloaded");
            }
            default -> plugin.sendList(s, "admin-help");
        }
        return true;
    }

    private UUID target(CommandSender s, String name) {
        UUID id = plugin.wallet().find(name);
        if (id == null) plugin.send(s, "player-not-found", "%name%", name);
        return id;
    }

    private void notifyPlayer(UUID id, String key, long amount) {
        if (!plugin.getConfig().getBoolean("settings.notify-player-on-admin-change", true)) return;
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            plugin.send(p, key, "%amount%", Money.fmt(amount), "%balance%", Money.fmt(plugin.wallet().get(id)));
        }
    }

    private void modify(CommandSender s, String[] a, Mode mode) {
        if (a.length < 3) {
            plugin.sendList(s, "admin-help");
            return;
        }
        UUID id = target(s, a[1]);
        if (id == null) return;
        Long amt = Money.parse(a[2]);
        if (amt == null || (mode != Mode.SET && amt <= 0)) {
            plugin.send(s, "invalid-amount");
            return;
        }
        String name = plugin.wallet().nameOf(id);
        switch (mode) {
            case ADD -> {
                long bal = plugin.wallet().add(id, amt);
                plugin.send(s, "admin-given", "%player%", name, "%amount%", Money.fmt(amt), "%balance%", Money.fmt(bal));
                notifyPlayer(id, "money-received", amt);
                if (a.length >= 4 && a[3].equalsIgnoreCase("-g")) {
                    plugin.broadcast("deposit-announcement", "%player%", name, "%amount%", Money.fmt(amt));
                }
            }
            case TAKE -> {
                if (!plugin.wallet().take(id, amt)) {
                    plugin.send(s, "admin-take-not-enough", "%player%", name, "%balance%", Money.fmt(plugin.wallet().get(id)));
                    return;
                }
                plugin.send(s, "admin-taken", "%player%", name, "%amount%", Money.fmt(amt),
                        "%balance%", Money.fmt(plugin.wallet().get(id)));
                notifyPlayer(id, "money-taken", amt);
            }
            case SET -> {
                plugin.wallet().set(id, amt);
                plugin.send(s, "admin-set", "%player%", name, "%balance%", Money.fmt(amt));
            }
        }
    }

    private void check(CommandSender s, String[] a) {
        if (a.length < 2) {
            plugin.sendList(s, "admin-help");
            return;
        }
        UUID id = target(s, a[1]);
        if (id == null) return;
        plugin.send(s, "admin-check", "%player%", plugin.wallet().nameOf(id),
                "%balance%", Money.fmt(plugin.wallet().get(id)), "%spent%", Money.fmt(plugin.wallet().getSpent(id)));
    }

    private void reset(CommandSender s, String[] a) {
        if (a.length < 2) {
            plugin.sendList(s, "admin-help");
            return;
        }
        UUID id = target(s, a[1]);
        if (id == null) return;
        plugin.wallet().set(id, 0);
        plugin.send(s, "admin-reset", "%player%", plugin.wallet().nameOf(id));
    }

    private void giveAll(CommandSender s, String[] a) {
        if (a.length < 2) {
            plugin.sendList(s, "admin-help");
            return;
        }
        Long amt = Money.parse(a[1]);
        if (amt == null || amt <= 0) {
            plugin.send(s, "invalid-amount");
            return;
        }
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            plugin.wallet().add(p.getUniqueId(), amt);
            notifyPlayer(p.getUniqueId(), "money-received", amt);
            n++;
        }
        plugin.send(s, "admin-giveall", "%amount%", Money.fmt(amt), "%count%", String.valueOf(n));
    }

    private void promo(CommandSender s, String[] a) {
        if (a.length < 2) {
            plugin.sendList(s, "admin-help");
            return;
        }
        int pct;
        try {
            pct = Integer.parseInt(a[1]);
        } catch (NumberFormatException e) {
            plugin.send(s, "invalid-amount");
            return;
        }
        if (pct < 0 || pct > 100) {
            plugin.send(s, "invalid-amount");
            return;
        }
        plugin.wallet().setDiscount(pct);
        plugin.send(s, "admin-promo-set", "%percent%", String.valueOf(pct));
        if (pct > 0) plugin.broadcast("promo-announcement", "%percent%", String.valueOf(pct));
    }

    private void dailyReset(CommandSender s, String[] a) {
        if (a.length < 2) {
            plugin.sendList(s, "admin-help");
            return;
        }
        UUID id = target(s, a[1]);
        if (id == null) return;
        plugin.daily().reset(id);
        plugin.send(s, "admin-daily-reset", "%player%", plugin.wallet().nameOf(id));
    }

    private void shopList(CommandSender s) {
        for (Category c : plugin.shop().all()) {
            for (ShopItem it : c.items) {
                s.sendMessage(Text.c(plugin.m("admin-shop-line", "%category%", c.id, "%id%", it.id,
                        "%price%", Money.fmt(it.price))));
            }
        }
    }

    private void grant(CommandSender s, String[] a) {
        if (a.length < 4) {
            plugin.sendList(s, "admin-help");
            return;
        }
        Player p = Bukkit.getPlayerExact(a[1]);
        if (p == null) {
            plugin.send(s, "player-not-found", "%name%", a[1]);
            return;
        }
        ShopItem it = plugin.shop().findItem(a[2], a[3]);
        if (it == null) {
            plugin.send(s, "unknown-item");
            return;
        }
        plugin.menus().runCommands(p, it);
        plugin.send(s, "admin-grant", "%item%", Text.strip(it.section.getString("name", it.id)), "%player%", p.getName());
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (!s.hasPermission("portfel.admin")) return out;

        if (a.length == 1) {
            out.addAll(List.of("dodaj", "zabierz", "ustaw", "sprawdz", "reset", "dodajwszystkim",
                    "nagroda", "kup", "sklep", "promocja", "top", "reload"));
        } else {
            String sub = a[0].toLowerCase(Locale.ROOT);
            boolean needsPlayer = List.of("dodaj", "give", "add", "zabierz", "take", "remove", "ustaw", "set",
                    "sprawdz", "check", "stan", "reset", "nagroda", "daily", "kup", "grant").contains(sub);
            if (a.length == 4 && (sub.equals("dodaj") || sub.equals("give") || sub.equals("add"))) {
                out.add("-g");
            } else if (a.length == 2 && needsPlayer) {
                out.addAll(plugin.wallet().knownNames());
                for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
            } else if ((sub.equals("kup") || sub.equals("grant")) && a.length == 3) {
                for (Category c : plugin.shop().all()) out.add(c.id);
            } else if ((sub.equals("kup") || sub.equals("grant")) && a.length == 4) {
                Category c = plugin.shop().get(a[2]);
                if (c != null) for (ShopItem it : c.items) out.add(it.id);
            }
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
