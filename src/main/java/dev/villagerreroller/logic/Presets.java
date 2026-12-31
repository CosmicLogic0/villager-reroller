package dev.villagerreroller.logic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Ready-made enchant lists for the Profiles page. Each sets those enchants to Want (max level) and the rest to Ignore. */
public final class Presets {
    private Presets() {
    }

    public static final class Preset {
        public final String name;
        public final String icon;
        public final List<String> want;

        Preset(String name, String icon, String... want) {
            this.name = name;
            this.icon = icon;
            List<String> ids = new ArrayList<>();
            for (String w : want) {
                ids.add("minecraft:" + w);
            }
            this.want = Collections.unmodifiableList(ids);
        }

        /** Replaces the current choices with this preset's (curses stay avoided so they never get through). */
        public void applyTo(RerollerConfig cfg) {
            for (Map.Entry<String, EnchantRule> e : cfg.rules.entrySet()) {
                if (e.getValue() != null) {
                    e.getValue().mode = EnchantRule.Mode.IGNORE;
                }
            }
            for (String id : want) {
                EnchantRule r = cfg.rule(id);
                r.mode = EnchantRule.Mode.WANT;
                r.minLevel = 0;
            }
            cfg.rule("minecraft:binding_curse").mode = EnchantRule.Mode.AVOID;
            cfg.rule("minecraft:vanishing_curse").mode = EnchantRule.Mode.AVOID;
            cfg.acceptAnyNotAvoided = false;
        }
    }

    public static final List<Preset> ALL = Collections.unmodifiableList(Arrays.asList(
            new Preset("Mending & Unbreaking", "minecraft:experience_bottle", "mending", "unbreaking"),
            new Preset("Tools", "minecraft:diamond_pickaxe", "mending", "unbreaking", "efficiency", "fortune", "silk_touch"),
            new Preset("Weapons", "minecraft:diamond_sword", "mending", "unbreaking", "sharpness", "looting", "sweeping_edge", "fire_aspect"),
            new Preset("Armor", "minecraft:iron_chestplate", "mending", "unbreaking", "protection", "feather_falling", "respiration",
                    "aqua_affinity", "depth_strider", "thorns"),
            new Preset("Bow & Crossbow", "minecraft:bow", "mending", "unbreaking", "power", "infinity", "flame", "punch", "multishot",
                    "piercing", "quick_charge"),
            new Preset("Trident & Mace", "minecraft:trident", "mending", "unbreaking", "loyalty", "riptide", "channeling", "impaling",
                    "density", "breach", "wind_burst"),
            new Preset("Fishing", "minecraft:fishing_rod", "mending", "unbreaking", "luck_of_the_sea", "lure")));
}
