package dev.villagerreroller.logic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every book the mod has found, and lifetime totals, kept in config/villagerreroller-history.json.
 * Plain Java (plus Gson, which every Minecraft version ships), so all versions share it.
 */
public final class History {

    /** One found book. */
    public static final class Find {
        public long time;
        public String enchantId = "";
        public String name = "";
        public int price;
        public int percent;
        public int rerolls;
        public long millis;
        public boolean locked;
        public int villager = 1;
    }

    public static final int MAX_FINDS = 500;

    public List<Find> finds = new ArrayList<>();
    public long totalRerolls;
    public long totalMillis;
    public int totalRuns;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static History load(Path file) {
        History h = null;
        try {
            if (Files.isRegularFile(file)) {
                h = GSON.fromJson(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), History.class);
            }
        } catch (Exception e) {
            h = null; // a broken file starts a fresh history rather than breaking the mod
        }
        if (h == null) {
            h = new History();
        }
        if (h.finds == null) {
            h.finds = new ArrayList<>();
        }
        h.finds.removeIf(f -> f == null || f.name == null);
        return h;
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // nothing worth crashing over
        }
    }

    /** Records a find (newest first). */
    public void add(Find f) {
        finds.add(0, f);
        while (finds.size() > MAX_FINDS) {
            finds.remove(finds.size() - 1);
        }
    }

    /** Records a finished run's rerolls and time. */
    public void addRun(int rerolls, long millis) {
        totalRuns++;
        totalRerolls += Math.max(0, rerolls);
        totalMillis += Math.max(0, millis);
    }

    public void clear() {
        finds.clear();
        totalRerolls = 0;
        totalMillis = 0;
        totalRuns = 0;
    }

    // ------------------------------------------------------------------ for the History page

    public double averageRerolls() {
        if (finds.isEmpty()) {
            return 0;
        }
        long n = 0;
        for (Find f : finds) {
            n += f.rerolls;
        }
        return (double) n / finds.size();
    }

    /** The find that took the fewest rerolls, or null. */
    public Find luckiest() {
        Find best = null;
        for (Find f : finds) {
            if (best == null || f.rerolls < best.rerolls) {
                best = f;
            }
        }
        return best;
    }

    /** The find that took the most rerolls, or null. */
    public Find longest() {
        Find worst = null;
        for (Find f : finds) {
            if (worst == null || f.rerolls > worst.rerolls) {
                worst = f;
            }
        }
        return worst;
    }

    /** The enchant found most often ("" if none), with its count after a tab. */
    public String favourite() {
        Map<String, Integer> n = new HashMap<>();
        String best = "";
        int bestN = 0;
        for (Find f : finds) {
            String key = f.name.replaceAll(" [IVX]+$", "");
            int c = n.merge(key, 1, Integer::sum);
            if (c > bestN) {
                bestN = c;
                best = key;
            }
        }
        return best.isEmpty() ? "" : best + "\t" + bestN;
    }

    public static String date(long time) {
        return new SimpleDateFormat("MMM d HH:mm", Locale.ROOT).format(new Date(time));
    }

    /** One line per find, for pasting into a spreadsheet: date,enchant,price,percent,rerolls,seconds,locked. */
    public String csv() {
        StringBuilder sb = new StringBuilder("date,enchant,emeralds,percent_of_best,rerolls,seconds,locked_in\n");
        for (Find f : finds) {
            sb.append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date(f.time))).append(',')
                    .append(f.name.replace(',', ' ')).append(',').append(f.price).append(',').append(f.percent).append(',')
                    .append(f.rerolls).append(',').append(f.millis / 1000).append(',').append(f.locked ? "yes" : "no").append('\n');
        }
        return sb.toString();
    }
}
