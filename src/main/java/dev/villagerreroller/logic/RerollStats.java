package dev.villagerreroller.logic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * What the on-screen panel shows while rerolling: how many rerolls, how long, which villager of how many,
 * the last few books seen, and the books found so far. Plain Java, so every Minecraft version shares it.
 */
public final class RerollStats {

    public static final int SHOW_AFTER_STOP_MS = 15000;
    private static final int RECENT = 6;

    /** One line of the panel. */
    public static final class Line {
        public final String text;
        public final int color;

        Line(String text, int color) {
            this.text = text;
            this.color = color;
        }
    }

    public static final int WHITE = 0xFFFFFFFF;
    public static final int GOLD = 0xFFFFC94A;
    public static final int GREEN = 0xFF7CE37C;
    public static final int GRAY = 0xFFB8B8B8;
    public static final int DARK = 0xFF8A8A8A;
    public static final int RED = 0xFFFF8080;

    private boolean running;
    private long startMs;
    private long stopMs;
    private int rerolls;
    private int station;
    private int stations = 1;
    private String stopReason = "";
    private final Deque<Line> recent = new ArrayDeque<>();
    private final List<String> found = new ArrayList<>();
    /** Chance per reroll of an accepted book (0 = not known), and rerolls since the last find. */
    private double odds;
    private int sinceFind;

    public synchronized void start(int stationCount) {
        running = true;
        startMs = System.currentTimeMillis();
        stopMs = 0;
        rerolls = 0;
        station = 0;
        stations = Math.max(1, stationCount);
        stopReason = "";
        recent.clear();
        found.clear();
        sinceFind = 0;
    }

    /** The chance per reroll for this run's settings (Odds), shown on the panel. */
    public synchronized void odds(double perReroll) {
        odds = perReroll;
    }

    public synchronized void station(int index) {
        station = index;
    }

    /** One look at the trades. book = null when the villager offered no enchanted book this time. */
    public synchronized void reroll(String book) {
        sinceFind++;
        rerolls++;
        add(book == null ? new Line("#" + rerolls + "  no book", DARK) : new Line("#" + rerolls + "  " + book, GRAY));
    }

    public synchronized void found(String book) {
        sinceFind = 0;
        found.add(stations > 1 ? "Villager " + (station + 1) + ": " + book : book);
        add(new Line("#" + rerolls + "  " + book, GREEN));
    }

    public synchronized void stop(String reason, boolean success) {
        if (!running) {
            return;
        }
        running = false;
        stopMs = System.currentTimeMillis();
        stopReason = success ? "" : reason;
    }

    // ---- the banner in the middle of the screen

    public static final int BANNER_MS = 7000;
    private String bannerTitle = "";
    private String bannerText = "";
    private int bannerColor = GOLD;
    private long bannerUntil;

    public synchronized void banner(String title, String text, int color) {
        bannerTitle = title;
        bannerText = text;
        bannerColor = color;
        bannerUntil = System.currentTimeMillis() + BANNER_MS;
    }

    public synchronized void hideBanner() {
        bannerUntil = 0;
    }

    /** null when no banner is up; else {title, text}. */
    public synchronized String[] banner(long now) {
        return now < bannerUntil ? new String[] {bannerTitle, bannerText} : null;
    }

    public synchronized int bannerColor() {
        return bannerColor;
    }

    /** 0..1: how far the banner has faded (for the last half second). */
    public synchronized float bannerFade(long now) {
        long left = bannerUntil - now;
        return left >= 500 ? 0F : Math.max(0F, 1F - left / 500F);
    }

    /** The lines for the compact panel: just the status and the counts. */
    public synchronized List<Line> compactLines(long now) {
        List<Line> all = lines(now);
        return new ArrayList<>(all.subList(0, Math.min(2, all.size())));
    }

    public synchronized void clear() {
        running = false;
        stopMs = 0;
    }

    private void add(Line l) {
        recent.addFirst(l);
        while (recent.size() > RECENT) {
            recent.removeLast();
        }
    }

    public synchronized int rerolls() {
        return rerolls;
    }

    public synchronized List<String> foundList() {
        return new ArrayList<>(found);
    }

    /** Should the panel be on screen right now? (while rerolling, and for a little while after it stops) */
    public synchronized boolean visible(long now) {
        return running || (stopMs > 0 && now - stopMs < SHOW_AFTER_STOP_MS);
    }

    public static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? (s / 3600) + "h " + (s / 60 % 60) + "m" : s >= 60 ? (s / 60) + "m " + (s % 60) + "s" : s + "s";
    }

    public synchronized List<Line> lines(long now) {
        List<Line> out = new ArrayList<>();
        long elapsed = (running ? now : stopMs) - startMs;
        out.add(new Line(running ? "Rerolling" : stopReason.isEmpty() ? "Done" : "Stopped", running ? GOLD : stopReason.isEmpty() ? GREEN : RED));
        out.add(new Line(rerolls + (rerolls == 1 ? " reroll" : " rerolls") + "  ·  " + time(elapsed)
                + (stations > 1 ? "  ·  villager " + Math.min(station + 1, stations) + "/" + stations : ""), WHITE));
        if (running && odds > 0) {
            String eta = rerolls >= 3 && elapsed > 0 ? "  ·  avg find ~" + time((long) (elapsed / (double) rerolls / odds)) : "";
            out.add(new Line("Odds " + Odds.oneIn(odds) + " per reroll" + eta, GRAY));
            long ninety = Odds.within(odds, 0.9);
            if (ninety > 0 && sinceFind > ninety) {
                out.add(new Line("Unlucky streak: 9 in 10 find one by " + ninety, DARK));
            }
        }
        if (!stopReason.isEmpty()) {
            out.add(new Line(stopReason, RED));
        }
        if (!found.isEmpty()) {
            out.add(new Line("Found:", GREEN));
            for (String f : found) {
                out.add(new Line("  " + f, GREEN));
            }
        }
        if (!recent.isEmpty()) {
            out.add(new Line("Last books:", GOLD));
            for (Line l : recent) {
                out.add(new Line("  " + l.text, l.color));
            }
        }
        return out;
    }
}
