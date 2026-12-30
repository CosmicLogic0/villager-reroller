package dev.villagerreroller;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.villagerreroller.config.ConfigIO;
import dev.villagerreroller.game.Msg;
import dev.villagerreroller.gui.RerollerScreen;
import dev.villagerreroller.logic.RerollerConfig;
import dev.villagerreroller.reroll.Calibration;
import dev.villagerreroller.reroll.RerollController;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-only entrypoint. Nothing here runs on a dedicated server, and nothing needs to be
 * installed on the server you join.
 */
public final class VillagerRerollerClient implements ClientModInitializer {

    public static final String MOD_ID = "villagerreroller";

    public static RerollerConfig config = new RerollerConfig();
    /** Every book found, and lifetime totals (the History page). */
    public static dev.villagerreroller.logic.History HISTORY = new dev.villagerreroller.logic.History();
    public static final Calibration CALIBRATION = new Calibration();
    public static final RerollController CONTROLLER = new RerollController(CALIBRATION, () -> config);

    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** CI only: run with -Dvillagerreroller.selftest=true to open the menu in a world and log VRTEST lines. */
    private static final boolean SELFTEST = "true".equals(System.getProperty("villagerreroller.selftest"));
    private static int selftestTicks = -1;

    /** CI only: run with -Dvillagerreroller.showcase=true to record the mod page's screenshots and video. */
    private static final boolean SHOWCASE = "true".equals(System.getProperty("villagerreroller.showcase"));

    private static boolean openMenuNextTick;

    @Override
    public void onInitializeClient() {
        config = ConfigIO.load();
        HISTORY = dev.villagerreroller.logic.History.load(ConfigIO.historyPath());
        CALIBRATION.onChange = () -> dev.villagerreroller.reroll.SetupMemory.save(Minecraft.getInstance());
        dev.villagerreroller.gui.RerollHud.init();
        // the creator's server goes in the Multiplayer list once, on first start (the mod pages say so)
        if (dev.villagerreroller.logic.CreatorServer.firstStart(config, ConfigIO.gameDir())) {
            ConfigIO.save(config);
        }

        // 26.x key binding setup: a registered category and KeyMappingHelper (checked against a mod that builds on 26.3).
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        // the keyboard input type: called KEYSYM before 26.3 and KEYBOARD after, always the first one
        InputConstants.Type keyboard = InputConstants.Type.values()[0];
        KeyMapping menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.villagerreroller.menu", keyboard, InputConstants.KEY_V, category));
        KeyMapping toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.villagerreroller.toggle", keyboard, InputConstants.KEY_B, category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menuKey.consumeClick()) {
                openMenuNextTick = true;
            }
            while (toggleKey.consumeClick()) {
                toggle(mc);
            }
            if (openMenuNextTick && mc.player != null && mc.gui.screen() == null) {
                openMenuNextTick = false;
                mc.gui.setScreen(new RerollerScreen());
            }
            dev.villagerreroller.reroll.SetupMemory.tick(mc);
            CALIBRATION.tick(mc);
            CONTROLLER.tick(mc);
            dev.villagerreroller.game.Sounds.tick(mc);
            if (SELFTEST) {
                selftestTick(mc);
            }
            if (SHOWCASE) {
                Showcase.tick(mc);
            }
        });

        // These Fabric events fire for both the client and (in singleplayer) the integrated server.
        // Calibration ignores everything that isn't the local player.
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            // FAIL = swallow the click (so recording your bed during the day doesn't try to sleep)
            return CALIBRATION.onUseBlock(player, level, hand, hit) ? InteractionResult.FAIL : InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            CALIBRATION.onUseEntity(player, entity);
            return InteractionResult.PASS;
        });
        AttackBlockCallback.EVENT.register((player, level, hand, pos, face) -> {
            CALIBRATION.onAttackBlock(player, pos, face);
            return InteractionResult.PASS;
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            CONTROLLER.stopSilently();
            CALIBRATION.reset();
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(LiteralArgumentBuilder.<FabricClientCommandSource>literal("vr")
                        .executes(ctx -> {
                            openMenuNextTick = true;
                            return 1;
                        })
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("calibrate")
                                .executes(ctx -> {
                                    CALIBRATION.begin(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("addvillager")
                                .executes(ctx -> {
                                    CALIBRATION.beginAnother(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("profile")
                                .then(com.mojang.brigadier.builder.RequiredArgumentBuilder.<FabricClientCommandSource, String>argument("name",
                                                com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            Minecraft mc = Minecraft.getInstance();
                                            String n = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "name");
                                            dev.villagerreroller.logic.Profile prof = config.profile(n);
                                            if (prof == null) {
                                                Msg.warn(mc, "No profile called \"" + n + "\". Save one on the Profiles page of the menu (V).");
                                                return 0;
                                            }
                                            prof.applyTo(config);
                                            config.activeProfile = prof.name;
                                            ConfigIO.save(config);
                                            Msg.ok(mc, "Loaded profile \"" + prof.name + "\".");
                                            return 1;
                                        })))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("lockin")
                                .executes(ctx -> {
                                    config.lockIn = !config.lockIn;
                                    ConfigIO.save(config);
                                    Msg.info(Minecraft.getInstance(), "Lock in " + (config.lockIn ? "on: found books are bought right away (needs emeralds + a book)." : "off: found books are left for you to buy."));
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("history")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (HISTORY.finds.isEmpty()) {
                                        Msg.info(mc, "No books found yet. Every find shows up on the History page of the menu (V).");
                                        return 1;
                                    }
                                    Msg.info(mc, HISTORY.finds.size() + " books found, " + HISTORY.totalRerolls + " rerolls in total. Latest:");
                                    for (int i = 0; i < Math.min(5, HISTORY.finds.size()); i++) {
                                        dev.villagerreroller.logic.History.Find f = HISTORY.finds.get(i);
                                        Msg.info(mc, "  " + dev.villagerreroller.logic.History.date(f.time) + "  " + f.name + " - " + f.price + " emeralds, "
                                                + f.rerolls + " rerolls" + (f.locked ? ", locked in" : ""));
                                    }
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("forget")
                                .executes(ctx -> {
                                    dev.villagerreroller.reroll.SetupMemory.forget(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("restore")
                                .executes(ctx -> {
                                    dev.villagerreroller.reroll.SetupMemory.restoreNow(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("setups")
                                .executes(ctx -> {
                                    dev.villagerreroller.reroll.SetupMemory.list(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("check")
                                .executes(ctx -> {
                                    dev.villagerreroller.reroll.SetupMemory.check(Minecraft.getInstance(), true);
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("removevillager")
                                .then(com.mojang.brigadier.builder.RequiredArgumentBuilder.<FabricClientCommandSource, Integer>argument("number",
                                                com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 64))
                                        .executes(ctx -> {
                                            Minecraft mc = Minecraft.getInstance();
                                            int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "number");
                                            if (CONTROLLER.isRunning()) {
                                                Msg.warn(mc, "Stop rerolling first (B).");
                                                return 0;
                                            }
                                            if (!CALIBRATION.removeStation(n - 1)) {
                                                Msg.warn(mc, "There's no villager " + n + " (" + CALIBRATION.stationCount() + " calibrated).");
                                                return 0;
                                            }
                                            Msg.ok(mc, "Removed villager " + n + ". " + (CALIBRATION.stationCount() == 0 ? "Nothing is calibrated now."
                                                    : CALIBRATION.stationCount() + " left."));
                                            return 1;
                                        })))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("odds")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    dev.villagerreroller.logic.Odds.Result o = dev.villagerreroller.game.OddsCache.fresh(mc, config);
                                    if (!config.hasAnyTarget()) {
                                        Msg.info(mc, "Nothing selected yet. Mark some enchants as Want in the menu (V).");
                                    } else if (o.poolSize == 0) {
                                        Msg.info(mc, "Can't work out the odds here.");
                                    } else if (o.impossible()) {
                                        Msg.warn(mc, "Nothing you picked can show up within your limits. Raise a price limit or lower a minimum level.");
                                    } else {
                                        Msg.info(mc, "Odds per reroll: " + o.oneIn() + ". About " + o.expected() + " rerolls on average, half the time within "
                                                + o.within(0.5) + ", 9 times in 10 within " + o.within(0.9) + ".");
                                        for (int i = 0; i < Math.min(5, o.parts.size()); i++) {
                                            Msg.info(mc, "  " + o.parts.get(i).name + " - " + dev.villagerreroller.logic.Odds.oneIn(o.parts.get(i).chance));
                                        }
                                    }
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("speed")
                                .then(com.mojang.brigadier.builder.RequiredArgumentBuilder.<FabricClientCommandSource, String>argument("preset",
                                                com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(ctx -> {
                                            Minecraft mc = Minecraft.getInstance();
                                            String n = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "preset");
                                            for (int i = 0; i < RerollerConfig.SPEED_NAMES.length; i++) {
                                                if (RerollerConfig.SPEED_NAMES[i].equalsIgnoreCase(n)) {
                                                    config.applySpeed(i);
                                                    ConfigIO.save(config);
                                                    Msg.ok(mc, "Speed: " + RerollerConfig.SPEED_NAMES[i] + ".");
                                                    return 1;
                                                }
                                            }
                                            Msg.warn(mc, "Speed presets: careful, normal, quick.");
                                            return 0;
                                        })))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("toolguard")
                                .executes(ctx -> {
                                    config.protectTools = !config.protectTools;
                                    ConfigIO.save(config);
                                    Msg.info(Minecraft.getInstance(), "Tool guard " + (config.protectTools ? "on: the breaking tool is never used up." : "off."));
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("hud")
                                .executes(ctx -> {
                                    config.showHud = !config.showHud;
                                    ConfigIO.save(config);
                                    Msg.info(Minecraft.getInstance(), "On-screen panel " + (config.showHud ? "on." : "off."));
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("setbed")
                                .executes(ctx -> {
                                    CALIBRATION.askForBed(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("skipbed")
                                .executes(ctx -> {
                                    CALIBRATION.skipBed(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("start")
                                .executes(ctx -> {
                                    CONTROLLER.start(Minecraft.getInstance());
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("stop")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (CONTROLLER.isRunning()) {
                                        CONTROLLER.stop(mc, "stopped by command.", false);
                                    } else if (CALIBRATION.isActive()) {
                                        CALIBRATION.cancel(mc);
                                    } else {
                                        Msg.info(mc, "Nothing is running.");
                                    }
                                    return 1;
                                }))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("status")
                                .executes(ctx -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    Msg.info(mc, "Calibrated: " + CALIBRATION.isDone() + " (" + CALIBRATION.stationCount() + " villager" + (CALIBRATION.stationCount() == 1 ? "" : "s") + ")"
                                            + " | bed: " + (CALIBRATION.hasBed() ? "set" : "not set")
                                            + " | running: " + CONTROLLER.isRunning()
                                            + " | rerolls: " + CONTROLLER.rerolls()
                                            + (CONTROLLER.lastSummary().isEmpty() ? "" : " | last: " + CONTROLLER.lastSummary()));
                                    return 1;
                                }))));

        LOGGER.info("VRTEST loaded (Villager Reroller initialised, {} saved rules)", config.rules.size());
    }

    /** Runs only in CI (see .github/workflows/launch-test.yml). Every step logs a VRTEST line the workflow checks for. */
    private static void selftestTick(Minecraft mc) {
        if (mc.player == null || mc.level == null || selftestTicks >= 1000) {
            return;
        }
        selftestTicks++;
        try {
            if (selftestTicks == 1) {
                LOGGER.info("VRTEST in world");
            } else if (selftestTicks == 60) {
                mc.gui.setScreen(new RerollerScreen());
            } else if (selftestTicks == 70) {
                // a realistic menu for the CI screenshots
                config.rule("minecraft:mending").mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
                config.rule("minecraft:unbreaking").mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
                config.rule("minecraft:sharpness").mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
                config.rule("minecraft:binding_curse").mode = dev.villagerreroller.logic.EnchantRule.Mode.AVOID;
                RerollerScreen.expandForTest(dev.villagerreroller.logic.EnchantGroups.Group.UNIVERSAL,
                        dev.villagerreroller.logic.EnchantGroups.Group.MELEE);
                LOGGER.info("VRTEST menu shot");
            } else if (selftestTicks == 120) {
                RerollerScreen.settingsForTest(true);   // draw the Settings page for a while
            } else if (selftestTicks == 150) {
                RerollerScreen.settingsForTest(false);
                LOGGER.info("VRTEST settings page drawn");
                config.saveProfile("CI test");
                RerollerScreen.profilesForTest(true);   // draw the Profiles page for a while
            } else if (selftestTicks == 180) {
                RerollerScreen.profilesForTest(false);
                dev.villagerreroller.logic.History.Find tf = new dev.villagerreroller.logic.History.Find();
                tf.time = System.currentTimeMillis();
                tf.enchantId = "minecraft:mending";
                tf.name = "Mending";
                tf.price = 20;
                tf.percent = 100;
                tf.rerolls = 12;
                HISTORY.add(tf);
                RerollerScreen.historyForTest(true);   // draw the History page for a while
                String code = dev.villagerreroller.logic.ShareCode.encode(config.rules, config.acceptAnyNotAvoided);
                LOGGER.info("VRTEST profiles page drawn, code ok={}", dev.villagerreroller.logic.ShareCode.decode(code).ok());
                config.profiles.clear();
                config.activeProfile = "";
            } else if (selftestTicks == 195) {
                RerollerScreen.historyForTest(false);
                LOGGER.info("VRTEST history page drawn, finds={} csv lines={}", HISTORY.finds.size(), HISTORY.csv().split("\n").length);
                HISTORY.clear();
            } else if (selftestTicks == 400) {
                boolean open = mc.gui.screen() instanceof RerollerScreen;
                int enchants = dev.villagerreroller.game.EnchantCatalog.tradeable(mc).size();
                LOGGER.info("VRTEST menu open={} enchants={}", open, enchants);
                LOGGER.info("VRTEST creator server in list={}", dev.villagerreroller.logic.CreatorServer.added(ConfigIO.gameDir()));
                CONTROLLER.stats.start(2);
                CONTROLLER.stats.reroll("Mending - 30 (150%)");
                CONTROLLER.stats.reroll(null);
                CONTROLLER.stats.found("Unbreaking III - 12 (100%)");
                CONTROLLER.stats.banner("Book found!", "Unbreaking III for 12 emeralds (100%)", 0xFFFFC94A);
                LOGGER.info("VRTEST banner up={} compact lines={}", CONTROLLER.stats.banner(System.currentTimeMillis()) != null,
                        CONTROLLER.stats.compactLines(System.currentTimeMillis()).size());
                LOGGER.info("VRTEST panel lines={} visible={}", CONTROLLER.stats.lines(System.currentTimeMillis()).size(),
                        CONTROLLER.stats.visible(System.currentTimeMillis()));
                config.rules.clear();
                long t = dev.villagerreroller.game.GameActions.dayTime(mc);
                LOGGER.info("VRTEST clock time={} resting={} sleeping={}", t,
                        dev.villagerreroller.logic.DayCycle.villagersResting(t),
                        dev.villagerreroller.game.GameActions.isSleeping(mc.player));
                dev.villagerreroller.game.GameActions.releaseMovement(mc);
                float prog = dev.villagerreroller.game.GameActions.destroyProgress(mc, mc.player, mc.player.blockPosition().below());
                LOGGER.info("VRTEST break progress/tick={}", prog);
                LOGGER.info("VRTEST trade helpers ok={}", !dev.villagerreroller.game.GameActions.selectTrade(mc, 0)
                        && dev.villagerreroller.game.GameActions.countInventory(mc.player, net.minecraft.world.item.Items.EMERALD) == 0);
                LOGGER.info("VRTEST toolguard slot={} full={}", dev.villagerreroller.game.GameActions.safeToolSlot(mc.player, 0, 10),
                        dev.villagerreroller.game.GameActions.inventoryFull(mc.player));
                {
                    dev.villagerreroller.logic.Setups.Setup st = new dev.villagerreroller.logic.Setups.Setup();
                    dev.villagerreroller.logic.Setups.Spot sp = new dev.villagerreroller.logic.Setups.Spot();
                    dev.villagerreroller.logic.Setups.Click ck = new dev.villagerreroller.logic.Setups.Click();
                    ck.x = 1; ck.y = 64; ck.z = 2; ck.hx = 1.5; ck.hy = 65; ck.hz = 2.5; ck.face = "UP";
                    sp.x = 1; sp.y = 65; sp.z = 2; sp.place = ck; sp.lecternSlot = 3; sp.villager = java.util.UUID.randomUUID().toString();
                    sp.breakFace = "NORTH"; sp.breakSlot = 1;
                    st.spots.add(sp);
                    st.bed = ck;
                    int n = CALIBRATION.restore(st);
                    dev.villagerreroller.logic.Setups.Setup back = CALIBRATION.export();
                    boolean same = back != null && back.spots.size() == 1 && back.spots.get(0).villager.equals(sp.villager)
                            && back.spots.get(0).lecternSlot == 3 && "NORTH".equals(back.spots.get(0).breakFace) && back.bed != null && CALIBRATION.isDone();
                    boolean missing = CALIBRATION.findVillager(mc, 0) == null;
                    CALIBRATION.reset();
                    LOGGER.info("VRTEST setup memory restored={} same={} missing villager={} world known={}", n, same, missing,
                            dev.villagerreroller.game.WorldId.of(mc) != null);
                }
                {
                    dev.villagerreroller.logic.RerollerConfig oc = new dev.villagerreroller.logic.RerollerConfig();
                    dev.villagerreroller.logic.EnchantRule wr = new dev.villagerreroller.logic.EnchantRule();
                    wr.mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
                    oc.rules.put("minecraft:mending", wr);
                    dev.villagerreroller.logic.Odds.Result o = dev.villagerreroller.logic.Odds.compute(dev.villagerreroller.game.OddsCache.pool(mc), oc);
                    LOGGER.info("VRTEST odds pool>0={} mending possible={} ({}) speed preset={}", o.poolSize > 0, !o.impossible(), o.oneIn(),
                            new dev.villagerreroller.logic.RerollerConfig().speedPreset());
                }
                mc.gui.setScreen(null);
            } else if (selftestTicks == 410) {
                CALIBRATION.begin(mc);
                LOGGER.info("VRTEST calibration step={}", CALIBRATION.step());
                CALIBRATION.cancel(mc);
                config.rule("minecraft:mending").mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
                boolean started = CONTROLLER.start(mc); // must refuse: not calibrated
                LOGGER.info("VRTEST start-without-calibration refused={}", !started);
                config.rules.remove("minecraft:mending");
            } else if (selftestTicks == 420) {
                CONTROLLER.stats.clear();
                LOGGER.info("VRTEST done");
                selftestTicks = 1000;
            }
        } catch (RuntimeException e) {
            LOGGER.error("VRTEST failed at tick {}", selftestTicks, e);
            selftestTicks = 1000;
        }
    }

    private static void toggle(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        if (CONTROLLER.isRunning()) {
            CONTROLLER.stop(mc, "stopped with the toggle key.", false);
        } else {
            CONTROLLER.start(mc);
        }
    }
}
