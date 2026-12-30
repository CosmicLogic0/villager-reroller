package dev.villagerreroller.game;

import dev.villagerreroller.logic.Odds;
import dev.villagerreroller.logic.RerollerConfig;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** The odds for the current settings, worked out at most a few times a second (the menu draws every frame). */
public final class OddsCache {

    private static final long REFRESH_MS = 400;

    private static List<Odds.Book> pool;
    private static Odds.Result last;
    private static long lastMs;

    private OddsCache() {
    }

    /** The enchants librarians can offer in this version (read once). */
    public static List<Odds.Book> pool(Minecraft mc) {
        if (pool == null || pool.isEmpty()) {
            List<Odds.Book> p = new ArrayList<>();
            try {
                for (EnchantCatalog.Entry e : EnchantCatalog.tradeable(mc)) {
                    p.add(new Odds.Book(e.id(), e.name().getString(), e.maxLevel(), e.doublePrice()));
                }
            } catch (RuntimeException ignored) {
                // no registry yet (title screen): no odds
            }
            pool = p;
        }
        return pool;
    }

    public static Odds.Result get(Minecraft mc, RerollerConfig cfg) {
        long now = System.currentTimeMillis();
        if (last == null || now - lastMs > REFRESH_MS) {
            last = Odds.compute(pool(mc), cfg);
            lastMs = now;
        }
        return last;
    }

    /** Recompute now, e.g. right before rerolling starts. */
    public static Odds.Result fresh(Minecraft mc, RerollerConfig cfg) {
        lastMs = 0;
        return get(mc, cfg);
    }
}
