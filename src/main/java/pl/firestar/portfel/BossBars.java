package pl.firestar.portfel;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Paski bossbar z odliczaniem; wszystkie aktywne sa sprzatane przy wylaczeniu pluginu. */
public final class BossBars {
    private final FirestarPortfel plugin;
    private final Set<Active> active = new HashSet<>();

    private static final class Active {
        final BossBar bar;
        final List<Player> viewers;
        BukkitTask task;

        Active(BossBar bar, List<Player> viewers) {
            this.bar = bar;
            this.viewers = viewers;
        }
    }

    public BossBars(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    /** path = sekcja w configu, np. settings.bossbar.global (enabled/color/overlay/seconds). */
    public void show(Collection<? extends Player> viewers, Component text, String path) {
        ConfigurationSection c = plugin.getConfig().getConfigurationSection(path);
        if (c == null || !c.getBoolean("enabled", true) || viewers.isEmpty()) return;

        BossBar.Color color;
        BossBar.Overlay overlay;
        try {
            color = BossBar.Color.valueOf(c.getString("color", "YELLOW").toUpperCase());
        } catch (IllegalArgumentException ex) {
            color = BossBar.Color.YELLOW;
        }
        try {
            overlay = BossBar.Overlay.valueOf(c.getString("overlay", "PROGRESS").toUpperCase());
        } catch (IllegalArgumentException ex) {
            overlay = BossBar.Overlay.PROGRESS;
        }

        final BossBar bar = BossBar.bossBar(text, 1f, color, overlay);
        final List<Player> list = new ArrayList<>(viewers);
        for (Player p : list) p.showBossBar(bar);

        final int total = Math.max(1, c.getInt("seconds", 5)) * 20;
        final Active a = new Active(bar, list);
        active.add(a);
        a.task = new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t += 2;
                if (t >= total) {
                    finish(a);
                    return;
                }
                bar.progress(Math.max(0f, 1f - (float) t / total));
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    private void finish(Active a) {
        if (a.task != null) a.task.cancel();
        for (Player p : a.viewers) {
            if (p.isOnline()) p.hideBossBar(a.bar);
        }
        active.remove(a);
    }

    public void shutdown() {
        for (Active a : new ArrayList<>(active)) finish(a);
    }
}
