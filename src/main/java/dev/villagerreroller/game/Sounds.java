package dev.villagerreroller.game;

import dev.villagerreroller.VillagerRerollerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** The mod's feedback sounds. Only you hear them (they are played on your client, not in the world). */
public final class Sounds {

    private Sounds() {
    }

    private static boolean enabled() {
        return VillagerRerollerClient.config == null || VillagerRerollerClient.config.sounds;
    }

    /** Rerolling started: a short, bright pling. */
    public static void started(Minecraft mc) {
        if (!enabled()) {
            return;
        }
        play(mc, () -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.6F));
    }

    /** Rerolling stopped without finding anything: a low bass note. */
    public static void stopped(Minecraft mc) {
        if (!enabled()) {
            return;
        }
        play(mc, () -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, 0.7F));
    }

    /** A wanted book was found: the advancement "challenge complete" fanfare. */
    public static void found(Minecraft mc) {
        if (!enabled()) {
            return;
        }
        play(mc, () -> SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 0.7F));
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
            alertX = mc.player.getX();
            alertZ = mc.player.getZ();
        }
    }

    /** Every client tick: the next chime, until you move or close the trade screen. */
    public static void tick(Minecraft mc) {
        if (chimesLeft <= 0) {
            return;
        }
        if (mc.player == null || !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.MerchantScreen)
                || Math.abs(mc.player.getX() - alertX) + Math.abs(mc.player.getZ() - alertZ) > 0.6) {
            chimesLeft = 0;
            return;
        }
        if (--chimeTimer <= 0) {
            chimeTimer = 60;
            chimesLeft--;
            play(mc, () -> SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.0F, 0.9F));
        }
    }

    private interface Maker {
        SimpleSoundInstance make();
    }

    private static void play(Minecraft mc, Maker maker) {
        try {
            mc.getSoundManager().play(maker.make());
        } catch (RuntimeException ignored) {
            // a sound must never break rerolling
        }
    }
}
