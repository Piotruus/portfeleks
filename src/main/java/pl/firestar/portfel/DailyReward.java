package pl.firestar.portfel;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class DailyReward {
    private final FirestarPortfel plugin;

    public DailyReward(FirestarPortfel plugin) {
        this.plugin = plugin;
    }

    /** Lista par {grosze, waga}. */
    private List<long[]> tiers() {
        List<long[]> out = new ArrayList<>();
        for (String s : plugin.getConfig().getStringList("daily.rewards")) {
            String[] a = s.split(":");
            if (a.length != 2) continue;
            Long cents = Money.parse(a[0]);
            try {
                long w = Long.parseLong(a[1].trim());
                if (cents != null && cents > 0 && w > 0) out.add(new long[]{cents, w});
            } catch (NumberFormatException ignored) {
            }
        }
        if (out.isEmpty()) out.add(new long[]{10, 1});
        return out;
    }

    public long min() {
        long m = Long.MAX_VALUE;
        for (long[] t : tiers()) m = Math.min(m, t[0]);
        return m;
    }

    public long max() {
        long m = 0;
        for (long[] t : tiers()) m = Math.max(m, t[0]);
        return m;
    }

    public long roll() {
        List<long[]> t = tiers();
        long total = 0;
        for (long[] x : t) total += x[1];
        long r = ThreadLocalRandom.current().nextLong(total);
        for (long[] x : t) {
            if (r < x[1]) return x[0];
            r -= x[1];
        }
        return t.get(0)[0];
    }

    public long remaining(UUID id) {
        return Math.max(0, plugin.wallet().getNextDaily(id) - System.currentTimeMillis());
    }

    public boolean isReady(UUID id) {
        return remaining(id) <= 0;
    }

    public void reset(UUID id) {
        plugin.wallet().setNextDaily(id, 0);
    }

    public boolean claim(Player p) {
        UUID id = p.getUniqueId();
        long rem = remaining(id);
        if (rem > 0) {
            plugin.send(p, "daily-wait", "%time%", Text.duration(rem));
            plugin.sound(p, "error");
            return false;
        }
        long reward = roll();
        plugin.wallet().add(id, reward);
        long cd = Math.max(1, plugin.getConfig().getLong("daily.cooldown-hours", 24)) * 3600_000L;
        plugin.wallet().setNextDaily(id, System.currentTimeMillis() + cd);

        String amount = Money.fmt(reward);
        plugin.send(p, "daily-claimed", "%amount%", amount);
        plugin.sound(p, "daily");
        return true;
    }
}
