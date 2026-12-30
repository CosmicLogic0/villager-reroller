package dev.villagerreroller.reroll;

import dev.villagerreroller.port.V;
import dev.villagerreroller.game.GameActions;
import dev.villagerreroller.game.Msg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Walks the player through doing the routine once by hand so the mod can copy it:
 *   1. place the lectern  2. right-click the villager  3. break the lectern  4. (optional) right-click a bed
 *
 * More villagers can be added afterwards ("+ Villager" in the menu, /vr addvillager): each one is a "station"
 * (its lectern spot and villager). Rerolling works through them in order. The public fields below always hold the
 * station being worked on; {@link #select} switches them.
 *
 * What's recorded is also saved per world/server ({@link SetupMemory}), so rejoining restores it.
 * A restored villager is found again by its UUID (entity ids change every time you join).
 */
public final class Calibration {

    public enum Step {
        IDLE, WAIT_PLACE, WAIT_PLACE_CONFIRM, WAIT_VILLAGER, WAIT_BREAK, WAIT_BREAK_CONFIRM, DONE
    }

    private static final int CONFIRM_TIMEOUT_TICKS = 40;
    private static final int BREAK_TIMEOUT_TICKS = 20 * 30;

    private Step step = Step.IDLE;
    private int timer;
    private BlockPos candidateA;
    private BlockPos candidateB;

    // ---- recorded data, read by RerollController ----
    public BlockPos lecternPos;
    public BlockHitResult placeHit;
    public int lecternSlot = -1;
    public int villagerId = -1;
    public UUID villagerUuid;
    public Direction breakFace = Direction.UP;
    public int breakSlot = 0;

    /** One calibrated villager and its lectern. */
    public static final class Station {
        final BlockPos lecternPos;
        final BlockHitResult placeHit;
        final int lecternSlot;
        final int villagerId;
        final UUID villagerUuid;
        final Direction breakFace;
        final int breakSlot;

        Station(BlockPos lecternPos, BlockHitResult placeHit, int lecternSlot, int villagerId, UUID villagerUuid,
                Direction breakFace, int breakSlot) {
            this.lecternPos = lecternPos;
            this.placeHit = placeHit;
            this.lecternSlot = lecternSlot;
            this.villagerId = villagerId;
            this.villagerUuid = villagerUuid;
            this.breakFace = breakFace;
            this.breakSlot = breakSlot;
        }
    }

    private final List<Station> stations = new ArrayList<>();
    private boolean adding;

    /** Where you stood when the last villager was calibrated (x, z). */
    public double standX;
    public double standZ;
    /** Called whenever what's recorded changes (a villager added or removed, a bed set): saves the setup. */
    public Runnable onChange;
    /** The setup came from a save (rejoining), rather than being done by hand this session. */
    public boolean restored;

    // ---- optional bed, used at night ----
    public BlockPos bedPos;
    public BlockHitResult bedHit;
    private boolean awaitingBed;

    public Step step() {
        return step;
    }

    public boolean isDone() {
        return step == Step.DONE;
    }

    public boolean isActive() {
        return step != Step.IDLE && step != Step.DONE;
    }

    public void reset() {
        stations.clear();
        restored = false;
        adding = false;
        clearCurrent();
        bedPos = null;
        bedHit = null;
        awaitingBed = false;
    }

    private void clearCurrent() {
        step = Step.IDLE;
        timer = 0;
        candidateA = null;
        candidateB = null;
        lecternPos = null;
        placeHit = null;
        lecternSlot = -1;
        villagerId = -1;
        villagerUuid = null;
        breakFace = Direction.UP;
        breakSlot = 0;
    }

    /** How many villagers are calibrated. */
    public int stationCount() {
        return stations.size();
    }

    /** Makes station i the one the public fields describe (the one being rerolled). */
    public void select(int i) {
        Station st = stations.get(i);
        lecternPos = st.lecternPos;
        placeHit = st.placeHit;
        lecternSlot = st.lecternSlot;
        villagerId = st.villagerId;
        villagerUuid = st.villagerUuid;
        breakFace = st.breakFace;
        breakSlot = st.breakSlot;
    }

    /** The lectern spot of station i. */
    public BlockPos stationLectern(int i) {
        return stations.get(i).lecternPos;
    }

    /** The calibrated villager of station i, found by its UUID near its lectern; null if it isn't loaded or is gone. */
    public Entity findVillager(Minecraft mc, int i) {
        if (mc.level == null) {
            return null;
        }
        Station st = stations.get(i);
        Entity known = st.villagerId < 0 ? null : mc.level.getEntity(st.villagerId);
        if (known != null && known.getUUID().equals(st.villagerUuid)) {
            return known;
        }
        BlockPos l = st.lecternPos;
        AABB box = new AABB(l.getX() - 12, l.getY() - 6, l.getZ() - 12, l.getX() + 13, l.getY() + 7, l.getZ() + 13);
        for (Entity e : mc.level.getEntitiesOfClass(Entity.class, box)) {
            if (e.getUUID().equals(st.villagerUuid)) {
                stations.set(i, new Station(st.lecternPos, st.placeHit, st.lecternSlot, e.getId(), st.villagerUuid, st.breakFace, st.breakSlot));
                if (st.villagerUuid.equals(villagerUuid)) {
                    villagerId = e.getId();
                }
                return e;
            }
        }
        return null;
    }

    /** Forgets villager i (counted from 0); the others are kept. */
    public boolean removeStation(int i) {
        if (i < 0 || i >= stations.size() || isActive()) {
            return false;
        }
        stations.remove(i);
        if (stations.isEmpty()) {
            BlockPos keepBedPos = bedPos;
            BlockHitResult keepBedHit = bedHit;
            reset();
            bedPos = keepBedPos;
            bedHit = keepBedHit;
        } else {
            select(0);
        }
        changed();
        return true;
    }

    private void changed() {
        if (onChange != null) {
            onChange.run();
        }
    }

    // ---- saving and restoring (SetupMemory)

    private static dev.villagerreroller.logic.Setups.Click click(BlockHitResult h) {
        dev.villagerreroller.logic.Setups.Click c = new dev.villagerreroller.logic.Setups.Click();
        c.x = h.getBlockPos().getX();
        c.y = h.getBlockPos().getY();
        c.z = h.getBlockPos().getZ();
        c.hx = h.getLocation().x;
        c.hy = h.getLocation().y;
        c.hz = h.getLocation().z;
        c.face = h.getDirection().name();
        c.inside = h.isInside();
        return c;
    }

    private static BlockHitResult hit(dev.villagerreroller.logic.Setups.Click c) {
        return new BlockHitResult(new Vec3(c.hx, c.hy, c.hz), Direction.valueOf(c.face), new BlockPos(c.x, c.y, c.z), c.inside);
    }

    /** What's recorded, ready to save; null if nothing is calibrated. */
    public dev.villagerreroller.logic.Setups.Setup export() {
        if (stations.isEmpty()) {
            return null;
        }
        dev.villagerreroller.logic.Setups.Setup s = new dev.villagerreroller.logic.Setups.Setup();
        s.saved = System.currentTimeMillis();
        s.standX = standX;
        s.standZ = standZ;
        for (Station st : stations) {
            dev.villagerreroller.logic.Setups.Spot sp = new dev.villagerreroller.logic.Setups.Spot();
            sp.x = st.lecternPos.getX();
            sp.y = st.lecternPos.getY();
            sp.z = st.lecternPos.getZ();
            sp.place = click(st.placeHit);
            sp.lecternSlot = st.lecternSlot;
            sp.villager = st.villagerUuid.toString();
            sp.breakFace = st.breakFace.name();
            sp.breakSlot = st.breakSlot;
            s.spots.add(sp);
        }
        if (hasBed()) {
            s.bed = click(bedHit);
        }
        return s;
    }

    /** Loads a saved setup (replacing what's recorded). Returns how many villagers it has; broken entries are skipped. */
    public int restore(dev.villagerreroller.logic.Setups.Setup s) {
        reset();
        for (dev.villagerreroller.logic.Setups.Spot sp : s.spots) {
            try {
                stations.add(new Station(new BlockPos(sp.x, sp.y, sp.z), hit(sp.place), Math.max(0, Math.min(8, sp.lecternSlot)), -1,
                        UUID.fromString(sp.villager), Direction.valueOf(sp.breakFace), Math.max(0, Math.min(8, sp.breakSlot))));
            } catch (RuntimeException ignored) {
                // a hand-edited or damaged entry: leave it out
            }
        }
        if (s.bed != null) {
            try {
                bedHit = hit(s.bed);
                bedPos = bedHit.getBlockPos();
            } catch (RuntimeException e) {
                bedHit = null;
                bedPos = null;
            }
        }
        if (stations.isEmpty()) {
            return 0;
        }
        standX = s.standX;
        standZ = s.standZ;
        select(0);
        step = Step.DONE;
        restored = true;
        return stations.size();
    }

    /** Calibrate one more villager, keeping the ones already done. */
    public void beginAnother(Minecraft mc) {
        if (!isDone() || stations.isEmpty()) {
            begin(mc);
            return;
        }
        clearCurrent();
        adding = true;
        step = Step.WAIT_PLACE;
        Msg.ok(mc, "Adding villager #" + (stations.size() + 1) + ". Do the same routine for it (stay where you are: every villager must be in reach from your spot).");
        Msg.step(mc, "Step 1/3: place a lectern next to the new villager (one that has never been traded with).");
    }

    public boolean hasBed() {
        return bedPos != null && bedHit != null;
    }

    public boolean isAwaitingBed() {
        return awaitingBed;
    }

    /** Ask the player to right-click the bed to use at night (can be done any time after calibration). */
    public void askForBed(Minecraft mc) {
        awaitingBed = true;
        Msg.step(mc, "Right-click the bed you want me to sleep in at night (keep it a few blocks from where you stand). "
                + "/vr skipbed to skip.");
    }

    public void skipBed(Minecraft mc) {
        if (awaitingBed) {
            awaitingBed = false;
            Msg.info(mc, "No bed set. At night I'll just wait for morning instead of sleeping.");
        }
    }

    public void begin(Minecraft mc) {
        BlockPos keepBedPos = bedPos;
        BlockHitResult keepBedHit = bedHit;
        reset();
        bedPos = keepBedPos; // recalibrating keeps the bed you already set
        bedHit = keepBedHit;
        step = Step.WAIT_PLACE;
        Msg.ok(mc, "Calibration started. You will do the routine once by hand and I'll copy it.");
        Msg.info(mc, "Stand roughly where you will stay. You can look around and shuffle a little later: I remember the spots, so your camera never moves.");
        Msg.step(mc, "Step 1/4: hold a lectern and place it next to the villager (the villager must not have been traded with yet).");
    }

    /** CI showcase only: sets what calibration would record, without doing the routine by hand. */
    public void preset(BlockPos lectern, BlockHitResult place, int slot, Entity villager, Direction face, int toolSlot) {
        BlockPos keepBedPos = bedPos;
        BlockHitResult keepBedHit = bedHit;
        reset();
        bedPos = keepBedPos;
        bedHit = keepBedHit;
        lecternPos = lectern;
        placeHit = place;
        lecternSlot = slot;
        villagerId = villager.getId();
        villagerUuid = villager.getUUID();
        breakFace = face;
        breakSlot = toolSlot;
        step = Step.DONE;
        stations.add(new Station(lecternPos, placeHit, lecternSlot, villagerId, villagerUuid, breakFace, breakSlot));
    }

    public void cancel(Minecraft mc) {
        if (adding && !stations.isEmpty()) {
            adding = false;
            clearCurrent();
            select(0);
            step = Step.DONE;
            Msg.info(mc, "Adding a villager cancelled. Your " + stations.size() + " calibrated villager"
                    + (stations.size() == 1 ? " is" : "s are") + " kept.");
            return;
        }
        BlockPos keepBedPos = bedPos;
        BlockHitResult keepBedHit = bedHit;
        reset();
        bedPos = keepBedPos;
        bedHit = keepBedHit;
        Msg.info(mc, "Calibration cancelled.");
    }

    // ------------------------------------------------------------------ input hooks

    /**
     * Called from Fabric's UseBlockCallback.
     *
     * @return true if the click was a bed being recorded (the caller then cancels it so you don't
     *         get "You can only sleep at night" during the day)
     */
    public boolean onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (!(player instanceof LocalPlayer)) {
            return false;
        }
        if (awaitingBed && level.getBlockState(hit.getBlockPos()).getBlock() instanceof BedBlock) {
            bedPos = hit.getBlockPos();
            bedHit = hit;
            awaitingBed = false;
            Msg.ok(Minecraft.getInstance(), "Bed recorded. At night I'll sleep there, then walk you back to your spot.");
            changed();
            return true;
        }
        if (step != Step.WAIT_PLACE) {
            return false;
        }
        if (player.getItemInHand(hand).getItem() != Items.LECTERN) {
            return false;
        }
        placeHit = hit;
        lecternSlot = GameActions.selectedSlot(player);
        candidateA = hit.getBlockPos().relative(hit.getDirection());
        candidateB = hit.getBlockPos(); // in case the clicked block (grass, snow...) got replaced
        timer = 0;
        step = Step.WAIT_PLACE_CONFIRM;
        return false;
    }

    /** Called from Fabric's UseEntityCallback. */
    public void onUseEntity(Player player, Entity entity) {
        if (!(player instanceof LocalPlayer) || step != Step.WAIT_VILLAGER) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!"villager".equals(EntityType.getKey(entity.getType()).getPath())) {
            Msg.warn(mc, "That's not a villager. Right-click the villager that should get the new job.");
            return;
        }
        for (Station st : stations) {
            if (st.villagerUuid.equals(entity.getUUID())) {
                Msg.warn(mc, "That villager is already calibrated. Right-click the new one.");
                return;
            }
        }
        villagerId = entity.getId();
        villagerUuid = entity.getUUID();
        step = Step.WAIT_BREAK;
        Msg.ok(mc, "Villager recorded.");
        Msg.step(mc, (adding ? "Step 3/3" : "Step 3/4") + ": break the lectern with whatever tool you want me to use. Then make sure the lectern item ends up in your hotbar.");
    }

    /** Called from Fabric's AttackBlockCallback. */
    public void onAttackBlock(Player player, BlockPos pos, Direction face) {
        if (!(player instanceof LocalPlayer) || step != Step.WAIT_BREAK || !pos.equals(lecternPos)) {
            return;
        }
        breakFace = face;
        breakSlot = GameActions.selectedSlot(player);
        timer = 0;
        step = Step.WAIT_BREAK_CONFIRM;
    }

    // ------------------------------------------------------------------ per tick

    public void tick(Minecraft mc) {
        if (!isActive() || mc.level == null || mc.player == null) {
            return;
        }
        switch (step) {
            case WAIT_PLACE_CONFIRM -> {
                if (mc.level.getBlockState(candidateA).getBlock() == Blocks.LECTERN) {
                    lecternPos = candidateA;
                } else if (mc.level.getBlockState(candidateB).getBlock() == Blocks.LECTERN) {
                    lecternPos = candidateB;
                }
                if (lecternPos != null) {
                    step = Step.WAIT_VILLAGER;
                    Msg.ok(mc, "Lectern recorded.");
                    Msg.step(mc, (adding ? "Step 2/3" : "Step 2/4") + ": right-click the villager so I know which one to talk to.");
                } else if (++timer > CONFIRM_TIMEOUT_TICKS) {
                    step = Step.WAIT_PLACE;
                    Msg.warn(mc, "The lectern didn't appear. Try placing it again.");
                }
            }
            case WAIT_BREAK_CONFIRM -> {
                if (mc.level.getBlockState(lecternPos).getBlock() != Blocks.LECTERN) {
                    step = Step.DONE;
                    stations.add(new Station(lecternPos, placeHit, lecternSlot, villagerId, villagerUuid, breakFace, breakSlot));
                    LocalPlayer p = mc.player;
                    standX = V.x(p);
                    standZ = V.z(p);
                    restored = false;
                    changed();
                    if (adding) {
                        adding = false;
                        select(0);
                        Msg.ok(mc, "Villager #" + stations.size() + " added! Rerolling works through all " + stations.size()
                                + " in order. Keep a spare lectern per villager in your hotbar. Press B or /vr start.");
                        return;
                    }
                    Msg.ok(mc, "Calibration complete! Pick the lectern back up (spare lecterns in your hotbar are fine too).");
                    Msg.info(mc, "Got more librarians in reach? \"+ Villager\" in the menu (or /vr addvillager) adds another one.");
                    awaitingBed = !hasBed();
                    if (hasBed()) {
                        Msg.info(mc, "Using the bed you set before (/vr setbed to change it). Press B or /vr start.");
                    } else {
                        Msg.step(mc, "Step 4/4 (optional): right-click a bed near you so I can sleep through the night. "
                                + "Or type /vr skipbed. Then press B or /vr start.");
                    }
                } else if (++timer > BREAK_TIMEOUT_TICKS) {
                    step = Step.WAIT_BREAK;
                    Msg.warn(mc, "The lectern is still there. Break it fully to finish calibration.");
                }
            }
            default -> {
            }
        }
    }
}
