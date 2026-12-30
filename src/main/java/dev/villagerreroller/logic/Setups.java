package dev.villagerreroller.logic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Remembered setups: what calibration recorded, saved per world (singleplayer) or server (multiplayer) in
 * config/villagerreroller-setups.json, so rejoining doesn't mean doing the routine by hand again.
 *
 * Plain Java (plus Gson, which every Minecraft version ships), so all versions share it.
 */
public final class Setups {

    /** At most this many worlds/servers are remembered; the oldest go first. */
    public static final int MAX_SETUPS = 64;

    /** A block click: where it hit and on which face (what Minecraft calls a BlockHitResult). */
    public static final class Click {
        public int x;
        public int y;
        public int z;
        public double hx;
        public double hy;
        public double hz;
        public String face;
        public boolean inside;
    }

    /** One calibrated villager and its lectern. */
    public static final class Spot {
        public int x;
        public int y;
        public int z;
        public Click place;
        public int lecternSlot;
        public String villager;
        public String breakFace;
        public int breakSlot;
    }

    public static final class Setup {
        public String key;
        public String label;
        public long saved;
        /** Where you stood when calibrating (x, z). */
        public double standX;
        public double standZ;
        public List<Spot> spots = new ArrayList<>();
        public Click bed;

        public int villagers() {
            return spots == null ? 0 : spots.size();
        }
    }

    public List<Setup> setups = new ArrayList<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static Setups load(Path file) {
        Setups s = null;
        try {
            if (Files.isRegularFile(file)) {
                s = GSON.fromJson(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), Setups.class);
            }
        } catch (Exception e) {
            s = null; // a broken file just means nothing is remembered
        }
        if (s == null) {
            s = new Setups();
        }
        if (s.setups == null) {
            s.setups = new ArrayList<>();
        }
        s.setups.removeIf(x -> x == null || x.key == null || x.spots == null || x.spots.isEmpty());
        return s;
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // nothing worth crashing over
        }
    }

    public Setup get(String key) {
        for (Setup s : setups) {
            if (s.key.equals(key)) {
                return s;
            }
        }
        return null;
    }

    /** Saves (or replaces) a setup; the newest is first. */
    public void put(Setup s) {
        remove(s.key);
        setups.add(0, s);
        while (setups.size() > MAX_SETUPS) {
            setups.remove(setups.size() - 1);
        }
    }

    public boolean remove(String key) {
        return setups.removeIf(s -> s.key.equals(key));
    }
}
