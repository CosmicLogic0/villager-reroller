package dev.villagerreroller.game;

import dev.villagerreroller.logic.WalkMath;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Every call that makes the player DO something goes through this class (checked against the real
 * Minecraft 26.3 signatures with the CI "API probe" workflow).
 *
 * Nothing in here turns the camera: blocks and entities are used directly from their recorded positions,
 * and walking holds movement keys relative to wherever the player is facing.
 */
public final class GameActions {

    private GameActions() {
    }

    public static int selectedSlot(Player p) {
        return p.getInventory().getSelectedSlot();
    }

    public static void selectSlot(LocalPlayer p, int slot) {
        if (slot >= 0 && slot <= 8 && p.getInventory().getSelectedSlot() != slot) {
            p.getInventory().setSelectedSlot(slot);
        }
    }

    /** Hotbar slot (0-8) holding {@code item}, or -1. Prefers the slot already selected. */
    public static int findHotbarSlot(LocalPlayer p, Item item) {
        Inventory inv = p.getInventory();
        int sel = inv.getSelectedSlot();
        if (sel >= 0 && sel < 9 && inv.getItem(sel).is(item)) {
            return sel;
        }
        for (int i = 0; i < 9; i++) {
            if (inv.getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }

    /** Total number of {@code item} in the hotbar. */
    public static int countHotbar(LocalPlayer p, Item item) {
        Inventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < 9; i++) {
            if (inv.getItem(i).is(item)) {
                n += inv.getItem(i).getCount();
            }
        }
        return n;
    }

    /** Uses left on a tool before it breaks, or -1 if it can't break. */
    public static int usesLeft(ItemStack st) {
        if (st.isEmpty() || !st.isDamageableItem()) {
            return -1;
        }
        return st.getMaxDamage() - st.getDamageValue();
    }

    /**
     * Tool guard: the hotbar slot to break with. The given slot if its tool has more than {@code reserve} uses left
     * (or can't break at all); else another hotbar slot with the same tool and enough uses; else -1.
     */
    public static int safeToolSlot(LocalPlayer p, int slot, int reserve) {
        ItemStack st = hotbarItem(p, slot);
        int left = usesLeft(st);
        if (left < 0 || left > reserve) {
            return slot;
        }
        for (int i = 0; i < 9; i++) {
            ItemStack o = hotbarItem(p, i);
            if (i != slot && !o.isEmpty() && o.getItem() == st.getItem() && usesLeft(o) > reserve) {
                return i;
            }
        }
        return -1;
    }

    /** True when no inventory slot (hotbar or backpack) is empty, so a broken lectern can't be picked up. */
    public static boolean inventoryFull(LocalPlayer p) {
        for (int i = 0; i < 36; i++) {
            if (hotbarItem(p, i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Any inventory slot's stack (0-8 hotbar, 9-35 backpack). */
    public static ItemStack hotbarItem(LocalPlayer p, int slot) {
        return p.getInventory().getItem(slot);
    }

    /** How many of {@code item} are anywhere in the inventory (hotbar and backpack). */
    public static int countInventory(LocalPlayer p, Item item) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = hotbarItem(p, i);
            if (!st.isEmpty() && st.getItem() == item) {
                n += st.getCount();
            }
        }
        return n;
    }

    /** Picks trade {@code index} in the open villager screen, like clicking it: the game moves the payment in. */
    public static boolean selectTrade(Minecraft mc, int index) {
        if (!(mc.gui.screen() instanceof MerchantScreen) || mc.getConnection() == null) {
            return false;
        }
        MerchantMenu menu = ((MerchantScreen) mc.gui.screen()).getMenu();
        menu.setSelectionHint(index);
        menu.tryMoveItems(index);
        mc.getConnection().send(new ServerboundSelectTradePacket(index));
        return true;
    }

    /**
     * Buys the selected trade exactly once: picks the result up and puts it in an empty inventory slot. (A shift-click
     * would repeat the trade for as long as there are emeralds and books in the payment slots.) False = no empty slot.
     */
    public static boolean takeTradeResult(Minecraft mc) {
        if (!(mc.gui.screen() instanceof MerchantScreen) || mc.gameMode == null || mc.player == null) {
            return false;
        }
        MerchantMenu menu = ((MerchantScreen) mc.gui.screen()).getMenu();
        for (int i = 0; i < 36; i++) {
            if (hotbarItem(mc.player, i).isEmpty()) {
                // villager screen slots: 0-1 payment, 2 result, 3-29 backpack, 30-38 hotbar
                int target = i < 9 ? 30 + i : i - 6;
                mc.gameMode.handleContainerInput(menu.containerId, 2, 0, ContainerInput.PICKUP, mc.player);
                mc.gameMode.handleContainerInput(menu.containerId, target, 0, ContainerInput.PICKUP, mc.player);
                return true;
            }
        }
        return false;
    }

    public static boolean inBlockReach(LocalPlayer p, Vec3 target) {
        return p.getEyePosition().distanceTo(target) <= p.blockInteractionRange() + 0.25;
    }

    public static boolean inEntityReach(LocalPlayer p, Entity e) {
        return p.getEyePosition().distanceTo(e.getBoundingBox().getCenter()) <= p.entityInteractionRange() + 0.25;
    }

    // ------------------------------------------------------------------ breaking (a real held break)

    private static void sendAction(Minecraft mc, ServerboundPlayerActionPacket.Action action, BlockPos pos, Direction face) {
        ClientPacketListener c = mc.getConnection();
        if (c != null) {
            c.send(new ServerboundPlayerActionPacket(action, pos, face));
        }
    }

    /** Starts breaking (like pressing the attack button on the block). */
    public static void startBreak(Minecraft mc, BlockPos pos, Direction face) {
        sendAction(mc, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, face);
    }

    /** Finishes breaking (like the break completing while the button is held). */
    public static void finishBreak(Minecraft mc, BlockPos pos, Direction face) {
        sendAction(mc, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, face);
    }

    public static void abortBreak(Minecraft mc, BlockPos pos, Direction face) {
        sendAction(mc, ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, pos, face);
    }

    /** How much of the block one tick of mining removes with what's in hand (1.0 = instant). */
    public static float destroyProgress(Minecraft mc, LocalPlayer p, BlockPos pos) {
        return mc.level.getBlockState(pos).getDestroyProgress(p, mc.level, pos);
    }

    /** Arm swing is only cosmetic; 26.3 has no plain swing packet, so this does nothing for now. */
    public static void swing(Minecraft mc) {
    }

    // ------------------------------------------------------------------ using things

    /** Right-click a block face using the recorded hit (placing the lectern, using the bed). */
    public static void useBlock(Minecraft mc, BlockHitResult hit) {
        if (mc.gameMode == null || mc.player == null) {
            return;
        }
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
    }

    /** Right-click a villager (opens its trade screen). */
    public static void useEntity(Minecraft mc, Entity entity) {
        if (mc.gameMode == null || mc.player == null) {
            return;
        }
        mc.gameMode.interact(mc.player, entity, new EntityHitResult(entity, entity.getBoundingBox().getCenter()), InteractionHand.MAIN_HAND);
    }

    public static void closeScreenAndContainer(Minecraft mc) {
        if (mc.player != null) {
            mc.player.closeContainer();
        }
    }

    // ------------------------------------------------------------------ time & sleep

    /** Overworld time of day in ticks (26.x replaced getDayTime with world clocks). */
    public static long dayTime(Minecraft mc) {
        return mc.level == null ? 0 : mc.level.getOverworldClockTime();
    }

    public static boolean thundering(Minecraft mc) {
        return mc.level != null && mc.level.isThundering();
    }

    public static boolean isSleeping(LocalPlayer p) {
        return p.isSleeping();
    }

    // ------------------------------------------------------------------ walking without turning

    /** Holds the movement keys that move the player towards {@code target}, keeping the current facing. */
    public static void walkTowards(Minecraft mc, LocalPlayer p, Vec3 target) {
        WalkMath.Keys k = WalkMath.keysTowards(p.getX(), p.getZ(), target.x, target.z, p.getYRot(), 0.12, 0.9);
        mc.options.keyUp.setDown(k.forward());
        mc.options.keyDown.setDown(k.back());
        mc.options.keyLeft.setDown(k.left());
        mc.options.keyRight.setDown(k.right());
    }

    public static void releaseMovement(Minecraft mc) {
        if (mc.options == null) {
            return;
        }
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
    }
}
