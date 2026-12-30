package dev.villagerreroller;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.villagerreroller.config.ConfigIO;
import dev.villagerreroller.game.Msg;
import dev.villagerreroller.gui.RerollerScreen;
import dev.villagerreroller.logic.RerollerConfig;
import dev.villagerreroller.port.V;
import dev.villagerreroller.reroll.Calibration;
import dev.villagerreroller.reroll.RerollController;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

/**
 * The mod itself, the same for Fabric, Forge and NeoForge. Each loader's entry class (dev.villagerreroller.entry)
 * calls {@link #init}, registers {@link #keys}, and forwards ticks, clicks and the /vr command here.
 * Client-side only: nothing needs to be installed on the server you join.
 */
public final class VillagerRerollerClient {

    public static final String MOD_ID = "villagerreroller";

    public static RerollerConfig config = new RerollerConfig();
    /** Every book found, and lifetime totals (the History page). */
    public static dev.villagerreroller.logic.History HISTORY = new dev.villagerreroller.logic.History();
    public static final Calibration CALIBRATION = new Calibration();
    public static final RerollController CONTROLLER = new RerollController(CALIBRATION, () -> config);

    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    /** CI only: run with -Dvillagerreroller.selftest=true to open the menu in a world and log VRTEST lines. */
    private static final boolean SELFTEST = "true".equals(System.getProperty("villagerreroller.selftest"));
    private static int selftestTicks = -1;

    private static boolean openMenuNextTick;
    private static boolean wasInWorld;
    private static KeyMapping menuKey;
    private static KeyMapping toggleKey;

    private VillagerRerollerClient() {
    }

    public static void init() {
        config = ConfigIO.load();
        HISTORY = dev.villagerreroller.logic.History.load(ConfigIO.historyPath());
        CALIBRATION.onChange = () -> dev.villagerreroller.reroll.SetupMemory.save(Minecraft.getInstance());
        // the creator's server goes in the Multiplayer list once, on first start (the mod pages say so)
        if (dev.villagerreroller.logic.CreatorServer.firstStart(config, ConfigIO.gameDir())) {
            ConfigIO.save(config);
        }
        menuKey = V.key("key.villagerreroller.menu", GLFW.GLFW_KEY_V);
        toggleKey = V.key("key.villagerreroller.toggle", GLFW.GLFW_KEY_B);
        LOGGER.info("VRTEST loaded (Villager Reroller initialised, {} saved rules)", config.rules.size());
    }

    /** The key bindings, for the loader to register. */
    public static KeyMapping[] keys() {
        return new KeyMapping[] {menuKey, toggleKey};
    }

    /** At the end of every client tick. */
    public static void tick(Minecraft mc) {
        boolean inWorld = mc.level != null && mc.player != null;
        if (wasInWorld && !inWorld) {   // left the world or server
            CONTROLLER.stopSilently();
            CALIBRATION.reset();
        }
        wasInWorld = inWorld;
        while (menuKey.consumeClick()) {
            openMenuNextTick = true;
        }
        while (toggleKey.consumeClick()) {
            toggle(mc);
        }
        if (openMenuNextTick && mc.player != null && V.screen(mc) == null) {
            openMenuNextTick = false;
            V.setScreen(mc, new RerollerScreen());
        }
        dev.villagerreroller.reroll.SetupMemory.tick(mc);
        CALIBRATION.tick(mc);
        CONTROLLER.tick(mc);
        dev.villagerreroller.game.Sounds.tick(mc);
        if (SELFTEST) {
            selftestJoin(mc);
            selftestTick(mc);
        }
    }

    /**
     * CI only, Minecraft 1.15 - 1.17: those versions crash if told to join a server while still loading,
     * so the launch test passes -Dvillagerreroller.selftest.join=host:port and the mod joins from the title screen.
     */
    private static final String SELFTEST_JOIN = System.getProperty("villagerreroller.selftest.join");
    private static int titleTicks;

    private static void selftestJoin(Minecraft mc) {
        // wait until the title screen is up and the resource loading overlay is gone
        if (SELFTEST_JOIN == null || titleTicks < 0 || mc.getOverlay() != null
                || !(V.screen(mc) instanceof net.minecraft.client.gui.screens.TitleScreen)) {
            return;
        }
        if (++titleTicks < 60) {
            return;
        }
        titleTicks = -1;
        String host = SELFTEST_JOIN.substring(0, SELFTEST_JOIN.lastIndexOf(':'));
        int port = Integer.parseInt(SELFTEST_JOIN.substring(SELFTEST_JOIN.lastIndexOf(':') + 1));
        LOGGER.info("VRTEST joining " + host + ":" + port);
        //#if MC >= 1.17 && MC < 1.19
        net.minecraft.client.gui.screens.ConnectScreen.startConnecting(V.screen(mc), mc,
                new net.minecraft.client.multiplayer.resolver.ServerAddress(host, port), null);
        //#elif MC < 1.17
        V.setScreen(mc, new net.minecraft.client.gui.screens.ConnectScreen(V.screen(mc), mc, host, port));
        //#endif
    }

    /** A right-click on a block. @return true to cancel it (recording your bed during the day shouldn't try to sleep). */
    public static boolean onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        return CALIBRATION.onUseBlock(player, level, hand, hit);
    }

    public static void onUseEntity(Player player, Entity entity) {
        CALIBRATION.onUseEntity(player, entity);
    }

    public static void onAttackBlock(Player player, BlockPos pos, Direction face) {
        CALIBRATION.onAttackBlock(player, pos, face == null ? Direction.UP : face);
    }

    /** The /vr command, for any command source type. */
    public static <S> LiteralArgumentBuilder<S> command() {
        return LiteralArgumentBuilder.<S>literal("vr")
                .executes(ctx -> {
                    openMenuNextTick = true;
                    return 1;
                })
                .then(LiteralArgumentBuilder.<S>literal("calibrate")
                        .executes(ctx -> {
                            CALIBRATION.begin(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("addvillager")
                        .executes(ctx -> {
                            CALIBRATION.beginAnother(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("profile")
                        .then(com.mojang.brigadier.builder.RequiredArgumentBuilder.<S, String>argument("name",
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
                .then(LiteralArgumentBuilder.<S>literal("lockin")
                        .executes(ctx -> {
                            config.lockIn = !config.lockIn;
                            ConfigIO.save(config);
                            Msg.info(Minecraft.getInstance(), "Lock in " + (config.lockIn ? "on: found books are bought right away (needs emeralds + a book)." : "off: found books are left for you to buy."));
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("history")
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
                .then(LiteralArgumentBuilder.<S>literal("forget")
                        .executes(ctx -> {
                            dev.villagerreroller.reroll.SetupMemory.forget(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("restore")
                        .executes(ctx -> {
                            dev.villagerreroller.reroll.SetupMemory.restoreNow(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("setups")
                        .executes(ctx -> {
                            dev.villagerreroller.reroll.SetupMemory.list(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("check")
                        .executes(ctx -> {
                            dev.villagerreroller.reroll.SetupMemory.check(Minecraft.getInstance(), true);
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("removevillager")
                        .then(com.mojang.brigadier.builder.RequiredArgumentBuilder.<S, Integer>argument("number",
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
                .then(LiteralArgumentBuilder.<S>literal("odds")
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
                .then(LiteralArgumentBuilder.<S>literal("speed")
                        .then(com.mojang.brigadier.builder.RequiredArgumentBuilder.<S, String>argument("preset",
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
                .then(LiteralArgumentBuilder.<S>literal("toolguard")
                        .executes(ctx -> {
                            config.protectTools = !config.protectTools;
                            ConfigIO.save(config);
                            Msg.info(Minecraft.getInstance(), "Tool guard " + (config.protectTools ? "on: the breaking tool is never used up." : "off."));
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("hud")
                        .executes(ctx -> {
                            config.showHud = !config.showHud;
                            ConfigIO.save(config);
                            Msg.info(Minecraft.getInstance(), "On-screen panel " + (config.showHud ? "on." : "off."));
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("setbed")
                        .executes(ctx -> {
                            CALIBRATION.askForBed(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("skipbed")
                        .executes(ctx -> {
                            CALIBRATION.skipBed(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("start")
                        .executes(ctx -> {
                            CONTROLLER.start(Minecraft.getInstance());
                            return 1;
                        }))
                .then(LiteralArgumentBuilder.<S>literal("stop")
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
                .then(LiteralArgumentBuilder.<S>literal("status")
                        .executes(ctx -> {
                            Minecraft mc = Minecraft.getInstance();
                            Msg.info(mc, "Calibrated: " + CALIBRATION.isDone() + " (" + CALIBRATION.stationCount() + " villager" + (CALIBRATION.stationCount() == 1 ? "" : "s") + ")"
                                    + " | bed: " + (CALIBRATION.hasBed() ? "set" : "not set")
                                    + " | running: " + CONTROLLER.isRunning()
                                    + " | rerolls: " + CONTROLLER.rerolls()
                                    + (CONTROLLER.lastSummary().isEmpty() ? "" : " | last: " + CONTROLLER.lastSummary()));
                            return 1;
                        }));
    }

    /** Runs only in CI (see .github/workflows/ports.yml). Every step logs a VRTEST line the workflow checks for. */
    private static void selftestTick(Minecraft mc) {
        if (mc.player == null || mc.level == null || selftestTicks >= 1000) {
            return;
        }
        selftestTicks++;
        try {
            if (selftestTicks == 1) {
                LOGGER.info("VRTEST in world");
            } else if (selftestTicks == 60) {
                V.setScreen(mc, new RerollerScreen());
            } else if (selftestTicks == 70) {
                config.rule("minecraft:mending").mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
                config.rule("minecraft:unbreaking").mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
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
            } else if (selftestTicks == 200) {
                boolean open = V.screen(mc) instanceof RerollerScreen;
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
                float prog = dev.villagerreroller.game.GameActions.destroyProgress(mc, mc.player, V.feet(mc.player).below());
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
                V.setScreen(mc, null);
            } else if (selftestTicks == 210) {
                CALIBRATION.begin(mc);
                LOGGER.info("VRTEST calibration step={}", CALIBRATION.step());
                CALIBRATION.cancel(mc);
                config.rule("minecraft:mending").mode = dev.villagerreroller.logic.EnchantRule.Mode.WANT;
                boolean started = CONTROLLER.start(mc); // must refuse: not calibrated
                LOGGER.info("VRTEST start-without-calibration refused={}", !started);
                config.rules.remove("minecraft:mending");
            } else if (selftestTicks == 220) {
                CONTROLLER.stats.clear();
                LOGGER.info("VRTEST done");
                selftestTicks = 1000;
            }
        } catch (Throwable e) {
            LOGGER.error("VRTEST failed at tick " + selftestTicks, e);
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
