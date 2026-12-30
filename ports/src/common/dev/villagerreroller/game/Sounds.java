package dev.villagerreroller.game;

import dev.villagerreroller.VillagerRerollerClient;
import dev.villagerreroller.port.V;
import net.minecraft.client.Minecraft;

/** The mod's feedback sounds. Only you hear them (they are played on your client, not in the world). */
public final class Sounds {

    private Sounds() {
    }

    private static boolean enabled() {
        return VillagerRerollerClient.config == null || VillagerRerollerClient.config.sounds;
    }

    /** Rerolling started: a short, bright pling. */
    public static void started(Minecraft mc) {
        if (enabled()) {
            V.play(mc, V.Sound.START);
        }
    }

    /** Rerolling stopped without finding anything: a low bass note. */
    public static void stopped(Minecraft mc) {
        if (enabled()) {
            V.play(mc, V.Sound.STOP);
        }
    }

    /** A wanted book was found: the advancement "challenge complete" fanfare. */
    public static void found(Minecraft mc) {
        if (enabled()) {
            V.play(mc, V.Sound.FOUND);
        }
    }

    // ---- the loud found alert: keeps chiming until you're back

    private static int chimesLeft;
    private static int chimeTimer;
    private static double alertX;
    private static double alertZ;

    /** A wanted book was found and rerolling stopped: the fanfare, then (loud alert on) a chime every 3 s. */
    public static void foundAlert(Minecraft mc) {
        found(mc);
        if (enabled() && VillagerRerollerClient.config.loudAlert && mc.player != null) {
            chimesLeft = 10;
            chimeTimer = 60;
            alertX = V.x(mc.player);
            alertZ = V.z(mc.player);
        }
    }

    /** Every client tick: the next chime, until you move or close the trade screen. */
    public static void tick(Minecraft mc) {
        if (chimesLeft <= 0) {
            return;
        }
        if (mc.player == null || !(V.screen(mc) instanceof net.minecraft.client.gui.screens.inventory.MerchantScreen)
                || Math.abs(V.x(mc.player) - alertX) + Math.abs(V.z(mc.player) - alertZ) > 0.6) {
            chimesLeft = 0;
            return;
        }
        if (--chimeTimer <= 0) {
            chimeTimer = 60;
            chimesLeft--;
            V.play(mc, V.Sound.CHIME);
        }
    }
}
