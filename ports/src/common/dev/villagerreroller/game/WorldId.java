package dev.villagerreroller.game;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.util.Locale;

/** Which world or server you're in, so a setup can be remembered for it. */
public final class WorldId {

    private WorldId() {
    }

    /** {key, label}, e.g. {"world:New World", "world \"New World\""}; null when it can't tell (Realms, a replay...). */
    public static String[] of(Minecraft mc) {
        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            //#if MC >= 1.16
            String name = mc.getSingleplayerServer().getWorldData().getLevelName();
            //#else
            String name = mc.getSingleplayerServer().getLevelIdName();
            //#endif
            return new String[] {"world:" + name, "world \"" + name + "\""};
        }
        ServerData sd = mc.getCurrentServer();
        if (sd != null && sd.ip != null && !sd.ip.isEmpty()) {
            return new String[] {"server:" + sd.ip.trim().toLowerCase(Locale.ROOT), "server " + sd.ip.trim()};
        }
        return null;
    }
}
