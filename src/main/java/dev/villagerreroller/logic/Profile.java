package dev.villagerreroller.logic;

import java.util.LinkedHashMap;
import java.util.Map;

/** A saved set of enchant choices ("Armor", "Tools"...): the Want / Avoid / level / price of every enchant. */
public final class Profile {

    public String name = "Profile";
    public Map<String, EnchantRule> rules = new LinkedHashMap<>();
    public boolean acceptAnyNotAvoided = false;

    public Profile() {
    }

    /** A snapshot of the current choices in {@code cfg}. */
    public static Profile of(String name, RerollerConfig cfg) {
        Profile p = new Profile();
        p.name = name;
        p.rules = copy(cfg.rules);
        p.acceptAnyNotAvoided = cfg.acceptAnyNotAvoided;
        return p;
    }

    /** Puts this profile's choices into {@code cfg} (replacing the current ones). */
    public void applyTo(RerollerConfig cfg) {
        cfg.rules = copy(rules);
        cfg.acceptAnyNotAvoided = acceptAnyNotAvoided;
    }

    /** True when {@code cfg} has the same choices as this profile (rules left on Ignore with default limits don't count). */
    public boolean sameAs(RerollerConfig cfg) {
        return acceptAnyNotAvoided == cfg.acceptAnyNotAvoided && meaningful(rules).equals(meaningful(cfg.rules));
    }

    /** How many enchants are Want / Avoid. */
    public int count(EnchantRule.Mode mode) {
        int n = 0;
        for (EnchantRule r : rules.values()) {
            if (r != null && r.mode == mode) {
                n++;
            }
        }
        return n;
    }

    static Map<String, EnchantRule> copy(Map<String, EnchantRule> src) {
        Map<String, EnchantRule> out = new LinkedHashMap<>();
        if (src != null) {
            for (Map.Entry<String, EnchantRule> e : src.entrySet()) {
                if (e.getValue() == null) {
                    continue;
                }
                EnchantRule r = new EnchantRule();
                r.mode = e.getValue().mode;
                r.minLevel = e.getValue().minLevel;
                r.maxPercent = e.getValue().maxPercent;
                out.put(e.getKey(), r);
            }
        }
        return out;
    }

    /** Rules as comparable strings, leaving out ones that change nothing. */
    static Map<String, String> meaningful(Map<String, EnchantRule> src) {
        Map<String, String> out = new java.util.TreeMap<>();
        if (src != null) {
            for (Map.Entry<String, EnchantRule> e : src.entrySet()) {
                EnchantRule r = e.getValue();
                if (r == null) {
                    continue;
                }
                boolean dflt = r.mode == EnchantRule.Mode.IGNORE && r.minLevel == 0 && r.maxPercent == EnchantRule.DEFAULT_MAX_PERCENT;
                if (!dflt) {
                    out.put(e.getKey(), r.mode + "/" + r.minLevel + "/" + r.maxPercent);
                }
            }
        }
        return out;
    }
}
