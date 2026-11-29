package pl.firestar.portfel;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;

public final class DailyCommand implements TabExecutor {
    private final FirestarPortfel plugin;

    public DailyCommand(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            plugin.send(s, "only-player");
            return true;
        }
        plugin.daily().claim(p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        return List.of();
    }
}
