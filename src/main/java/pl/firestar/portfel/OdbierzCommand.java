package pl.firestar.portfel;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;

public final class OdbierzCommand implements TabExecutor {
    private final FirestarPortfel plugin;

    public OdbierzCommand(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            plugin.send(s, "only-player");
            return true;
        }
        if (a.length > 0 && (a[0].equalsIgnoreCase("wszystko") || a[0].equalsIgnoreCase("all"))) {
            plugin.menus().claimAll(p);
        } else {
            plugin.menus().openClaim(p, null);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        return a.length == 1 ? List.of("wszystko") : List.of();
    }
}
