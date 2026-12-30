package dev.villagerreroller.reroll;

import dev.villagerreroller.port.V;
import dev.villagerreroller.VillagerRerollerClient;
import dev.villagerreroller.config.ConfigIO;
import dev.villagerreroller.game.GameActions;
import dev.villagerreroller.game.Msg;
import dev.villagerreroller.game.WorldId;
import dev.villagerreroller.logic.History;
import dev.villagerreroller.logic.Setups;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Remembers the calibration per world/server (config/villagerreroller-setups.json) and restores it when you
 * join again, then checks it: are the villagers still there, is anything in the way, do you have lecterns.
 */
public final class SetupMemory {

    /** Wait this long after joining before restoring, so the world and chat are ready. */
    private static final int JOIN_DELAY_TICKS = 60;

    private static Setups store;
    private static String key;
    private static String label;
    private static int ticks;
    private static boolean checked;

    private SetupMemory() {
    }

    public static Setups store() {
        if (store == null) {
            store = Setups.load(ConfigIO.setupsPath());
        }
        return store;
    }

    /** "world "New World"" / "server play.example.net", or null outside a world. */
    public static String label() {
        return label;
    }

    /** Whether this world/server has a saved setup. */
    public static boolean hasSaved() {
        return key != null && store().get(key) != null;
    }

    /** Every client tick. */
    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            key = null;
            label = null;
            ticks = 0;
            checked = false;
            return;
        }
        if (checked || ++ticks < JOIN_DELAY_TICKS) {
            return;
        }
        checked = true;
        String[] id = WorldId.of(mc);
        if (id == null) {
            return;
        }
        key = id[0];
        label = id[1];
        Calibration cal = VillagerRerollerClient.CALIBRATION;
        if (!VillagerRerollerClient.config.rememberSetups || cal.isDone() || cal.isActive()) {
            return;
        }
        Setups.Setup s = store().get(key);
        if (s != null) {
            restore(mc, s, true);
        }
    }

    private static void ensureKey(Minecraft mc) {
        if (key == null && mc.level != null) {
            String[] id = WorldId.of(mc);
            if (id != null) {
                key = id[0];
                label = id[1];
            }
        }
    }

    /** Saves what calibration recorded for this world/server (called whenever it changes). */
    public static void save(Minecraft mc) {
        if (!VillagerRerollerClient.config.rememberSetups) {
            return;
        }
        ensureKey(mc);
        if (key == null) {
            return;
        }
        Setups.Setup s = VillagerRerollerClient.CALIBRATION.export();
        if (s == null) {
            if (store().remove(key)) {
                store().save(ConfigIO.setupsPath());
            }
            return;
        }
        s.key = key;
        s.label = label;
        store().put(s);
        store().save(ConfigIO.setupsPath());
    }

    /** /vr restore: loads this world's saved setup again. */
    public static boolean restoreNow(Minecraft mc) {
        ensureKey(mc);
        Setups.Setup s = key == null ? null : store().get(key);
        if (s == null) {
            Msg.warn(mc, "Nothing saved for this " + (label == null ? "world" : label) + " yet. Calibrate once (/vr calibrate) and it's remembered.");
            return false;
        }
        VillagerRerollerClient.CONTROLLER.stopSilently();
        restore(mc, s, false);
        return true;
    }

    private static void restore(Minecraft mc, Setups.Setup s, boolean joining) {
        int n = VillagerRerollerClient.CALIBRATION.restore(s);
        if (n == 0) {
            Msg.warn(mc, "Your saved setup for this " + label + " couldn't be read. Calibrate again (/vr calibrate).");
            return;
        }
        Msg.ok(mc, (joining ? "Welcome back! " : "") + "Restored your setup for this " + label + ": " + n + " villager" + (n == 1 ? "" : "s")
                + (s.bed != null ? " and a bed" : "") + ", saved " + History.date(s.saved) + ".");
        check(mc, false);
        Msg.info(mc, "Press B (or /vr start) to reroll. /vr forget drops this setup, /vr calibrate starts over.");
    }

    /** /vr forget: drops this world's saved setup (what's calibrated right now stays until you leave). */
    public static boolean forget(Minecraft mc) {
        ensureKey(mc);
        if (key == null || !store().remove(key)) {
            Msg.info(mc, "Nothing is saved for this " + (label == null ? "world" : label) + ".");
            return false;
        }
        store().save(ConfigIO.setupsPath());
        Msg.ok(mc, "Forgot the saved setup for this " + label + ". It's saved again next time you calibrate"
                + (VillagerRerollerClient.config.rememberSetups ? "." : " with Remember setups on."));
        return true;
    }

    /** /vr setups: every world and server with a saved setup. */
    public static void list(Minecraft mc) {
        ensureKey(mc);
        List<Setups.Setup> all = store().setups;
        if (all.isEmpty()) {
            Msg.info(mc, "No saved setups yet. Calibrate in a world and it's remembered there.");
            return;
        }
        Msg.info(mc, all.size() + " saved setup" + (all.size() == 1 ? "" : "s") + ":");
        for (int i = 0; i < Math.min(10, all.size()); i++) {
            Setups.Setup s = all.get(i);
            Msg.info(mc, "  " + (s.key.equals(key) ? "> " : "") + s.label + " - " + s.villagers() + " villager" + (s.villagers() == 1 ? "" : "s")
                    + (s.bed != null ? " + bed" : "") + ", " + History.date(s.saved));
        }
        if (all.size() > 10) {
            Msg.info(mc, "  ...and " + (all.size() - 10) + " more.");
        }
    }

    /**
     * /vr check: looks over the setup before you start: each villager loaded and in reach, its lectern spot clear,
     * lecterns and the breaking tool in your hotbar, and whether you're standing where you calibrated.
     * Returns the number of problems found.
     */
    public static int check(Minecraft mc, boolean verbose) {
        Calibration cal = VillagerRerollerClient.CALIBRATION;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return 0;
        }
        if (!cal.isDone() || cal.stationCount() == 0) {
            Msg.info(mc, "Nothing is calibrated yet. /vr calibrate (or Calibrate in the menu) to set up.");
            return 1;
        }
        List<String> problems = new ArrayList<>();
        double dx = V.x(p) - cal.standX;
        double dz = V.z(p) - cal.standZ;
        double away = Math.sqrt(dx * dx + dz * dz);
        if ((cal.standX != 0 || cal.standZ != 0) && away > 2.5) {
            problems.add("You're " + Math.round(away) + " blocks from where you calibrated. Stand around x " + Math.round(cal.standX)
                    + ", z " + Math.round(cal.standZ) + ".");
        }
        for (int i = 0; i < cal.stationCount(); i++) {
            String who = cal.stationCount() == 1 ? "The villager" : "Villager " + (i + 1);
            BlockPos l = cal.stationLectern(i);
            Entity v = cal.findVillager(mc, i);
            if (v == null) {
                problems.add(who + " isn't loaded nearby (it may have wandered off, died, or the chunk isn't loaded). Remove it with /vr removevillager "
                        + (i + 1) + " or recalibrate.");
            } else if (!GameActions.inEntityReach(p, v)) {
                problems.add(who + " is out of reach from where you stand.");
            }
            BlockState b = mc.level.getBlockState(l);
            if (b.getBlock() != Blocks.LECTERN && !V.replaceable(b)) {
                problems.add(who + "'s lectern spot (" + l.getX() + " " + l.getY() + " " + l.getZ() + ") is blocked by "
                        + b.getBlock().getName().getString() + ".");
            }
        }
        int placed = 0;
        for (int i = 0; i < cal.stationCount(); i++) {
            if (mc.level.getBlockState(cal.stationLectern(i)).getBlock() == Blocks.LECTERN) {
                placed++;
            }
        }
        int lecterns = GameActions.countHotbar(p, Items.LECTERN);
        if (lecterns + placed == 0) {
            problems.add("No lectern in your hotbar (and none placed). Put one in your hotbar.");
        }
        if (cal.hasBed() && !(mc.level.getBlockState(cal.bedPos).getBlock() instanceof net.minecraft.world.level.block.BedBlock)) {
            problems.add("The bed you set is gone. /vr setbed to pick another, or rerolling just waits for morning.");
        }
        if (problems.isEmpty()) {
            if (verbose) {
                Msg.ok(mc, "Setup check passed: " + cal.stationCount() + " villager" + (cal.stationCount() == 1 ? "" : "s")
                        + " found and in reach, lectern spots clear, " + lecterns + " lectern" + (lecterns == 1 ? "" : "s") + " in your hotbar.");
            }
            return 0;
        }
        Msg.warn(mc, "Setup check found " + problems.size() + " thing" + (problems.size() == 1 ? "" : "s") + " to fix:");
        for (String s : problems) {
            Msg.warn(mc, " - " + s);
        }
        return problems.size();
    }
}
