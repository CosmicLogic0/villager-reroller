package dev.villagerreroller.gui;

import dev.villagerreroller.VillagerRerollerClient;
import dev.villagerreroller.logic.RerollStats;
import dev.villagerreroller.logic.RerollerConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * The panel while rerolling (rerolls, time, villager, found books, last books) in the corner picked in Settings,
 * and the banner in the middle of the screen when a book is found or rerolling stops.
 */
public final class RerollHud {
    private RerollHud() {
    }

    public static void init() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(VillagerRerollerClient.MOD_ID, "panel"), (g, delta) -> {
                    try {
                        draw(g);
                    } catch (RuntimeException e) {
                        // the panel must never break the game's HUD
                    }
                });
    }

    private static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        RerollStats st = VillagerRerollerClient.CONTROLLER.stats;
        long now = System.currentTimeMillis();
        RerollerConfig cfg = VillagerRerollerClient.config;
        if (mc.player == null) {
            return;
        }
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        if (cfg.showHud && st.visible(now)) {
            List<RerollStats.Line> lines = cfg.hudCompact ? st.compactLines(now) : st.lines(now);
            int w = 0;
            for (RerollStats.Line l : lines) {
                w = Math.max(w, mc.font.width(l.text));
            }
            int pw = w + 10;
            int h = lines.size() * 10 + 6;
            boolean right = cfg.hudCorner == 1 || cfg.hudCorner == 3;
            boolean bottom = cfg.hudCorner >= 2;
            int x = right ? sw - pw - 4 : 4;
            int y = bottom ? sh - h - (right ? 4 : 52) : 4;   // bottom-left sits above the chat line / hotbar
            int alpha = Math.max(20, Math.min(100, cfg.hudOpacity)) * 255 / 100;
            g.fill(x, y, x + pw, y + h, (alpha << 24) | 0x101418);
            g.fill(right ? x + pw - 2 : x, y, right ? x + pw : x + 2, y + h, 0xFFFFC94A);
            for (int i = 0; i < lines.size(); i++) {
                RerollStats.Line l = lines.get(i);
                g.text(mc.font, l.text, x + 6, y + 4 + i * 10, l.color, true);
            }
        }
        String[] banner = cfg.foundBanner ? st.banner(now) : null;
        if (banner != null) {
            float fade = st.bannerFade(now);
            int a = (int) (230 * (1F - fade));
            if (a > 8) {
                int tw = mc.font.width(banner[0]);
                int bw = Math.max(tw * 2, mc.font.width(banner[1])) + 24;
                int bx = (sw - bw) / 2;
                int by = sh / 4 - 20;
                int ta = Math.max(8, a) << 24;
                g.fill(bx, by, bx + bw, by + 38, ta | 0x101418);
                g.fill(bx, by, bx + bw, by + 2, ta | (st.bannerColor() & 0xFFFFFF));
                g.fill(bx, by + 36, bx + bw, by + 38, ta | (st.bannerColor() & 0xFFFFFF));
                // the title twice as big would need a pose scale; draw it bold-ish with a shadow instead
                g.text(mc.font, banner[0], (sw - tw) / 2, by + 8, ta | (st.bannerColor() & 0xFFFFFF), true);
                g.text(mc.font, banner[1], (sw - mc.font.width(banner[1])) / 2, by + 22, ta | 0xFFFFFF, true);
            }
        }
    }
}
