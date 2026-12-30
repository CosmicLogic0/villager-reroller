package dev.villagerreroller.logic;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * All user settings. Serialised to config/villagerreroller.json by ConfigIO.
 * Keys of {@link #rules} are registry names such as "minecraft:mending".
 */
public final class RerollerConfig {

    /**
     * How a librarian prices an enchanted book (in emeralds). Vanilla: 2 + random(5 + 10*level) + 3*level,
     * doubled for "double trade price" enchants (mending, frost walker...), capped at 64.
     * The cheapest possible roll therefore is base + perLevel*level. Editable in case a game update changes it.
     */
    public static final class PriceModel {
        public int base = 2;
        public int perLevel = 3;
        public int doublePriceMultiplier = 2;
        public int cap = 64;
    }

    public Map<String, EnchantRule> rules = new LinkedHashMap<>();

    /**
     * If true, any enchant that is not marked AVOID is accepted when its price is within that enchant's own
     * price limit (the % shown on its row, 150% unless you changed it).
     */
    public boolean acceptAnyNotAvoided = false;

    /** Play a sound when rerolling starts, stops, and when a wanted book is found. */
    public boolean sounds = true;

    /** Ticks to wait between actions (20 ticks = 1 second). */
    public int actionDelayTicks = 2;

    /** Ticks to give the villager to claim the freshly placed lectern before we talk to it. */
    public int claimWaitTicks = 20;

    /**
     * How long to keep waiting for the villager to take the job before the lectern is broken and placed again.
     * Villagers can take a while to notice a new lectern.
     */
    public int claimTimeoutSeconds = 60;

    /** At night villagers go to bed instead of taking jobs: pause, sleep in the calibrated bed, then carry on. */
    public boolean handleNight = true;

    /**
     * Tool guard: never use up the tool that breaks the lectern. When it has this many uses left or fewer, the mod
     * switches to another copy of the same tool in your hotbar, or stops with a message.
     */
    public boolean protectTools = true;
    public int toolReserve = 10;

    /**
     * Keep going behind the pause menu (it opens when you alt-tab). In single-player the game itself is paused, so
     * the mod waits and carries on when you come back; on a server it keeps rerolling.
     */
    public boolean keepGoingWhenPaused = true;

    /**
     * Lock in: when a wanted book is found, buy it right away (needs its emeralds and a book in your inventory).
     * A villager you've traded with keeps its trades forever, so nothing can re-roll it by accident.
     */
    public boolean lockIn = false;

    /** Never pay more than this many emeralds for a book, whatever its % limit says. 0 = no cap. */
    public int maxEmeralds = 0;

    /** Show the on-screen panel (rerolls, time, last books, found books) while rerolling. */
    public boolean showHud = true;

    /** Where the panel sits: 0 top-left, 1 top-right, 2 bottom-left (above the hotbar), 3 bottom-right. */
    public int hudCorner = 0;
    /** Compact panel: only the status and the counts, no book lists. */
    public boolean hudCompact = false;
    /** Panel background opacity, in % (20-100). */
    public int hudOpacity = 70;
    /** A big banner in the middle of the screen when a book is found (or rerolling stops). */
    /** Save the calibration per world/server and restore it when you join again. */
    public boolean rememberSetups = true;
        public boolean foundBanner = true;
    /** Found alert: keep chiming every few seconds (up to 30 s) until you open the menu or move. */
    public boolean loudAlert = false;

    /** The Logic Survival server was put in the Multiplayer list once (on first start) - never again after that. */
    public boolean serverOffered = false;

    /** Saved enchant lists (the Profiles page) and the one last loaded or saved. */
    public java.util.List<Profile> profiles = new java.util.ArrayList<>();
    public String activeProfile = "";

    public PriceModel priceModel = new PriceModel();

    /** Puts every setting on the Settings page back to its default (enchant choices are kept). */
    public void resetSettings() {
        rememberSetups = true;
        RerollerConfig d = new RerollerConfig();
        acceptAnyNotAvoided = d.acceptAnyNotAvoided;
        sounds = d.sounds;
        actionDelayTicks = d.actionDelayTicks;
        claimWaitTicks = d.claimWaitTicks;
        claimTimeoutSeconds = d.claimTimeoutSeconds;
        handleNight = d.handleNight;
        showHud = d.showHud;
        protectTools = d.protectTools;
        toolReserve = d.toolReserve;
        keepGoingWhenPaused = d.keepGoingWhenPaused;
        maxEmeralds = d.maxEmeralds;
        lockIn = d.lockIn;
        hudCorner = d.hudCorner;
        hudCompact = d.hudCompact;
        hudOpacity = d.hudOpacity;
        foundBanner = d.foundBanner;
        loudAlert = d.loudAlert;
    }

    public Profile profile(String name) {
        for (Profile p : profiles) {
            if (p.name.equalsIgnoreCase(name)) {
                return p;
            }
        }
        return null;
    }

    /** Saves the current choices under {@code name} (replacing a profile of that name) and makes it active. */
    public Profile saveProfile(String name) {
        name = name.trim();
        Profile old = profile(name);
        Profile p = Profile.of(name, this);
        if (old != null) {
            profiles.set(profiles.indexOf(old), p);
        } else {
            profiles.add(p);
        }
        activeProfile = name;
        return p;
    }

    public EnchantRule rule(String id) {
        return rules.computeIfAbsent(id, k -> new EnchantRule());
    }

    public EnchantRule ruleOrNull(String id) {
        return rules.get(id);
    }

    public boolean hasAnyTarget() {
        if (acceptAnyNotAvoided) {
            return true;
        }
        for (EnchantRule r : rules.values()) {
            if (r != null && r.mode == EnchantRule.Mode.WANT) {
                return true;
            }
        }
        return false;
    }

    /** Clamp everything into sane ranges (the file may have been hand edited). */
    public void sanitize() {
        if (rules == null) {
            rules = new LinkedHashMap<>();
        }
        rules.values().removeIf(r -> r == null);
        for (EnchantRule r : rules.values()) {
            if (r.mode == null) {
                r.mode = EnchantRule.Mode.IGNORE;
            }
            r.maxPercent = clamp(r.maxPercent, 100, 1000);
            r.minLevel = clamp(r.minLevel, 0, 10);
        }
        actionDelayTicks = clamp(actionDelayTicks, 1, 40);
        toolReserve = clamp(toolReserve, 1, 200);
        maxEmeralds = clamp(maxEmeralds, 0, 64);
        hudCorner = clamp(hudCorner, 0, 3);
        hudOpacity = clamp(hudOpacity, 20, 100);
        claimWaitTicks = clamp(claimWaitTicks, 5, 200);
        claimTimeoutSeconds = clamp(claimTimeoutSeconds, 10, 600);
        if (profiles == null) {
            profiles = new java.util.ArrayList<>();
        }
        profiles.removeIf(p -> p == null || p.name == null || p.name.trim().isEmpty());
        for (Profile p : profiles) {
            if (p.rules == null) {
                p.rules = new LinkedHashMap<>();
            }
            p.rules.values().removeIf(r -> r == null || r.mode == null);
        }
        if (activeProfile == null) {
            activeProfile = "";
        }
        if (priceModel == null) {
            priceModel = new PriceModel();
        }
        priceModel.base = clamp(priceModel.base, 0, 64);
        priceModel.perLevel = clamp(priceModel.perLevel, 0, 64);
        priceModel.doublePriceMultiplier = clamp(priceModel.doublePriceMultiplier, 1, 8);
        priceModel.cap = clamp(priceModel.cap, 1, 64);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Speed presets: {name, pause between actions, time to take the job, give-up timeout (s)}. */
    public static final String[] SPEED_NAMES = {"Careful", "Normal", "Quick"};
    private static final int[][] SPEEDS = {{6, 40, 120}, {2, 20, 60}, {1, 10, 40}};

    /** The preset the three timing settings match, or -1 (custom). */
    public int speedPreset() {
        for (int i = 0; i < SPEEDS.length; i++) {
            if (actionDelayTicks == SPEEDS[i][0] && claimWaitTicks == SPEEDS[i][1] && claimTimeoutSeconds == SPEEDS[i][2]) {
                return i;
            }
        }
        return -1;
    }

    public void applySpeed(int i) {
        int[] s = SPEEDS[Math.floorMod(i, SPEEDS.length)];
        actionDelayTicks = s[0];
        claimWaitTicks = s[1];
        claimTimeoutSeconds = s[2];
    }
}
