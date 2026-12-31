package dev.villagerreroller.logic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Enchant choices as a short text you can paste in chat or Discord, e.g.
 * {@code VR1|any=0|mending=W|unbreaking=W3@120|binding_curse=A}
 * <ul>
 *   <li>{@code W} = Want, {@code A} = Avoid; a number after W is the lowest level accepted (none = max level only);</li>
 *   <li>{@code @N} = price limit in % of the cheapest possible price (none = 150%);</li>
 *   <li>vanilla ids drop "minecraft:"; modded ones keep their namespace.</li>
 * </ul>
 * Plain Java, shared by every Minecraft version.
 */
public final class ShareCode {
    private ShareCode() {
    }

    public static final String PREFIX = "VR1";

    public static String encode(Map<String, EnchantRule> rules, boolean acceptAny) {
        StringBuilder sb = new StringBuilder(PREFIX);
        sb.append("|any=").append(acceptAny ? 1 : 0);
        for (Map.Entry<String, EnchantRule> e : rules.entrySet()) {
            EnchantRule r = e.getValue();
            if (r == null || r.mode == EnchantRule.Mode.IGNORE) {
                continue;
            }
            String id = e.getKey().startsWith("minecraft:") ? e.getKey().substring(10) : e.getKey();
            sb.append('|').append(id).append('=').append(r.mode == EnchantRule.Mode.WANT ? 'W' : 'A');
            if (r.mode == EnchantRule.Mode.WANT && r.minLevel > 0) {
                sb.append(r.minLevel);
            }
            if (r.maxPercent != EnchantRule.DEFAULT_MAX_PERCENT) {
                sb.append('@').append(r.maxPercent);
            }
        }
        return sb.toString();
    }

    /** The result of reading a code: the choices, or an error for the player. */
    public static final class Result {
        public final Map<String, EnchantRule> rules;
        public final boolean acceptAny;
        public final String error;
        public final List<String> skipped;

        Result(Map<String, EnchantRule> rules, boolean acceptAny, String error, List<String> skipped) {
            this.rules = rules;
            this.acceptAny = acceptAny;
            this.error = error;
            this.skipped = skipped;
        }

        public boolean ok() {
            return error == null;
        }
    }

    public static Result decode(String text) {
        if (text == null) {
            return new Result(null, false, "The clipboard is empty.", new ArrayList<>());
        }
        String t = text.trim();
        int start = t.indexOf(PREFIX + "|");
        if (start < 0) {
            return new Result(null, false, "That's not a Villager Reroller code (they start with " + PREFIX + "|).", new ArrayList<>());
        }
        t = t.substring(start);
        int end = t.indexOf(' ');
        if (end > 0) {
            t = t.substring(0, end); // pasted with other text after it
        }
        Map<String, EnchantRule> rules = new LinkedHashMap<>();
        boolean any = false;
        List<String> skipped = new ArrayList<>();
        String[] parts = t.split("\\|");
        if (parts.length > 400) {
            return new Result(null, false, "That code is too long.", skipped);
        }
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i].trim();
            if (part.isEmpty()) {
                continue;
            }
            int eq = part.indexOf('=');
            if (eq <= 0 || eq == part.length() - 1) {
                skipped.add(part);
                continue;
            }
            String key = part.substring(0, eq).toLowerCase(java.util.Locale.ROOT);
            String val = part.substring(eq + 1);
            if (key.equals("any")) {
                any = val.equals("1");
                continue;
            }
            if (!key.matches("[a-z0-9_.\\-]+(:[a-z0-9_./\\-]+)?")) {
                skipped.add(part);
                continue;
            }
            String id = key.contains(":") ? key : "minecraft:" + key;
            EnchantRule r = new EnchantRule();
            char m = Character.toUpperCase(val.charAt(0));
            if (m == 'W') {
                r.mode = EnchantRule.Mode.WANT;
            } else if (m == 'A') {
                r.mode = EnchantRule.Mode.AVOID;
            } else {
                skipped.add(part);
                continue;
            }
            String rest = val.substring(1);
            try {
                int at = rest.indexOf('@');
                String lvl = at >= 0 ? rest.substring(0, at) : rest;
                if (!lvl.isEmpty()) {
                    r.minLevel = Math.max(0, Math.min(10, Integer.parseInt(lvl)));
                }
                if (at >= 0) {
                    r.maxPercent = Math.max(100, Math.min(1000, Integer.parseInt(rest.substring(at + 1))));
                }
            } catch (NumberFormatException e) {
                skipped.add(part);
                continue;
            }
            rules.put(id, r);
        }
        if (rules.isEmpty() && !any) {
            return new Result(null, false, "That code has no enchants in it.", skipped);
        }
        return new Result(rules, any, null, skipped);
    }
}
