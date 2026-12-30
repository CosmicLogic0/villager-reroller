package dev.villagerreroller.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How likely one reroll is to give a book you'd accept, worked out from how the game rolls librarian trades:
 * a novice librarian gets 2 of its 3 novice trades (so a book 2 times in 3), the enchant is picked evenly from the
 * tradeable ones, the level evenly from 1 to the max, and the price is 2 + 3 x level + a random 0..(4 + 10 x level)
 * emeralds (doubled for treasure enchants such as Mending, at most 64). Every possible book is run through the real
 * {@link OfferMatcher}, so the odds always match what rerolling would accept.
 *
 * Plain Java, so all versions share it.
 */
public final class Odds {

    /** A novice librarian picks 2 of its 3 trades, one of which is the book. */
    public static final double BOOK_CHANCE = 2.0 / 3.0;

    private Odds() {
    }

    /** One tradeable enchant. */
    public static final class Book {
        public final String id;
        public final String name;
        public final int maxLevel;
        public final boolean doublePrice;

        public Book(String id, String name, int maxLevel, boolean doublePrice) {
            this.id = id;
            this.name = name;
            this.maxLevel = Math.max(1, maxLevel);
            this.doublePrice = doublePrice;
        }
    }

    /** The chance of one enchant (at an accepted level and price) per reroll. */
    public static final class Part {
        public final String id;
        public final String name;
        public final double chance;

        Part(String id, String name, double chance) {
            this.id = id;
            this.name = name;
            this.chance = chance;
        }
    }

    public static final class Result {
        /** Chance that one reroll gives an accepted book (0..1). */
        public final double perReroll;
        /** Accepted enchants, likeliest first. */
        public final List<Part> parts;
        public final int poolSize;

        Result(double perReroll, List<Part> parts, int poolSize) {
            this.perReroll = perReroll;
            this.parts = parts;
            this.poolSize = poolSize;
        }

        /** Nothing picked can ever be accepted (or nothing is picked). */
        public boolean impossible() {
            return perReroll <= 0;
        }

        /** Average rerolls per find; -1 if impossible. */
        public long expected() {
            return perReroll <= 0 ? -1 : Math.max(1, Math.round(1.0 / perReroll));
        }

        /** Rerolls needed to have found one with chance q (0.5 = half the time, 0.9 = 9 times in 10); -1 if impossible. */
        public long within(double q) {
            return Odds.within(perReroll, q);
        }

        /** "1 in 38", "1 in 2.4", or "never". */
        public String oneIn() {
            return Odds.oneIn(perReroll);
        }
    }

    public static long within(double p, double q) {
        if (p <= 0) {
            return -1;
        }
        if (p >= 1) {
            return 1;
        }
        return Math.max(1, (long) Math.ceil(Math.log(1 - q) / Math.log(1 - p)));
    }

    public static String oneIn(double p) {
        if (p <= 0) {
            return "never";
        }
        double n = 1.0 / p;
        return n < 10 ? String.format(Locale.ROOT, "1 in %.1f", n) : "1 in " + Math.round(n);
    }

    /** Chance (0..1) of having found one after n rerolls. */
    public static double chanceWithin(double p, long n) {
        if (p <= 0 || n <= 0) {
            return 0;
        }
        return 1 - Math.pow(1 - p, n);
    }

    /** The odds for these settings, over the enchants librarians can offer in this version. */
    public static Result compute(List<Book> pool, RerollerConfig cfg) {
        List<Part> parts = new ArrayList<>();
        if (pool == null || pool.isEmpty()) {
            return new Result(0, parts, 0);
        }
        double total = 0;
        for (Book b : pool) {
            double pb = 0;
            for (int level = 1; level <= b.maxLevel; level++) {
                int spread = 5 + level * 10;
                int ok = 0;
                for (int r = 0; r < spread; r++) {
                    int price = 2 + r + 3 * level;
                    if (b.doublePrice) {
                        price *= 2;
                    }
                    price = Math.min(64, price);
                    BookOffer o = new BookOffer(b.id, b.name, level, b.maxLevel, b.doublePrice, price);
                    if (OfferMatcher.evaluate(o, cfg).accepted()) {
                        ok++;
                    }
                }
                pb += (double) ok / spread / b.maxLevel;
            }
            double c = BOOK_CHANCE * pb / pool.size();
            if (c > 0) {
                parts.add(new Part(b.id, b.name, c));
                total += c;
            }
        }
        parts.sort((a, c) -> Double.compare(c.chance, a.chance));
        return new Result(total, parts, pool.size());
    }
}
