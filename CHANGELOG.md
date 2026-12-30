## 1.8.0 - Smarter rerolling
- **Odds**: the menu's footer shows your chance per reroll of a book you'd take ("odds 1 in 38"), worked out from how the game actually rolls librarian trades and checked against your exact rules (levels, price limits, the emerald cap, "accept any"). Hover it for the average number of rerolls, the half-the-time and 9-in-10 numbers, and your likeliest enchants. `/vr odds` prints the same.
- **Impossible settings are caught before you start**: if nothing you picked can ever show up (say a price limit under 100%), rerolling won't start and tells you what to loosen, instead of running forever.
- **Panel**: while rerolling it shows the odds and the average time per find, and tells you when you're on an unlucky streak.
- **Speed presets** (Settings, or `/vr speed careful|normal|quick`): sets the pause, job wait and timeout in one go - Careful for laggy servers, Quick for singleplayer.
- **Wrong job spotted at once**: a villager that took a different job block (composter, barrel...) is noticed the first time its trades open, instead of after three job timeouts. In a trading hall it's skipped.
- Starting rerolling shows the odds in chat.

## 1.7.0 - Remembered setups
- **Your setup is remembered.** Calibration (every villager, its lectern spot, the breaking tool, the bed) is saved for each world and each server, and restored when you join again - even after restarting the game. No more redoing the routine every time.
- Villagers are found again by their UUID after rejoining, so it works even though Minecraft gives them new ids each time.
- **Setup check** (`/vr check`, or Check in Settings): looks over your setup before you start - each villager loaded and in reach, lectern spots clear, a lectern in your hotbar, the bed still there, and whether you're standing where you calibrated. It runs by itself when a setup is restored.
- **Remove one villager** from a trading-hall setup without recalibrating the rest: `/vr removevillager <number>`.
- New commands: `/vr setups` (every saved world/server), `/vr restore` (load this one's again), `/vr forget` (drop it).
- Settings: **Remember setups** (on by default) and **Saved setup here** with a Forget button. Saved in `config/villagerreroller-setups.json`; up to 64 worlds/servers.

## 1.6.0 - Alerts & panel
- **Found banner**: when a book is found or locked in, a banner shows in the middle of the screen with the enchant, its price and (in a trading hall) which villager it was. If rerolling stops for any other reason, a red banner says why.
- **Loud found alert** (Settings, off by default): after the fanfare it keeps chiming every few seconds until you move or close the trade screen - handy when you've tabbed out. Up to 30 seconds.
- **Panel position**: put the on-screen panel in any corner (top left, top right, bottom left, bottom right).
- **Compact panel**: only the status and counts, without the book lists.
- **Panel background**: choose how see-through it is (20-100%).

## 1.5.0 - History & stats
- **History page** (the **History** button in the menu): every book the mod finds is saved - date, enchant, price (and % of the cheapest possible), how many rerolls and how long it took, which villager, and whether it was locked in. Hover a row for the details.
- **Lifetime stats**: books found, total rerolls, runs and time spent rerolling, average rerolls per book, your most-found enchant, your luckiest find and your longest hunt.
- **Copy as table**: puts your whole history on the clipboard as CSV, ready to paste into a spreadsheet. **Clear** (click twice) starts over.
- `/vr history` shows your latest finds in chat.
- Saved in `config/villagerreroller-history.json`, separate from your settings.
- The Logic Survival button moved to the Settings page.

## 1.4.0 - Lock in & trading halls
- **Lock in found books** (Settings, or `/vr lockin`): when a wanted book shows up, the mod buys it right away. A villager you've traded with keeps its trades forever, so nothing can re-roll it by accident. It needs the book's emeralds and one book in your inventory; if you don't have them, it tells you and leaves the lectern in place as before.
- **Never throws away a good villager**: when a calibrated lectern is already placed (from an earlier run, or a villager you skipped), the mod opens the trades first. If it already offers a wanted book, it's kept - no breaking.
- **Already-traded villagers are spotted straight away**: instead of rerolling a locked villager until the trades "stop changing", the mod sees it has been traded with, says so, and moves on to the next villager (or stops if it's the only one).
- **Trading halls**: the on-screen panel and the final summary show which villagers were locked in, kept or skipped.

## 1.3.0 - Profiles
- **Profiles page** (the **Profiles** button in the menu): save your enchant choices under a name ("Armor", "Tools", "Trading hall #2"...) and switch between them with one click. **Load**, **Save** (overwrite) and **Delete** (click twice) on every profile; the active one is marked, with "(changed)" when you've edited it since.
- **Presets**: ready-made lists you can start from - Mending & Unbreaking, Tools, Weapons, Armor, Bow & Crossbow, Trident & Mace, Fishing. Curses are always set to Avoid.
- **Share codes**: **Copy my code** puts a short text like `VR1|mending=W|unbreaking=W3@120|binding_curse=A` on your clipboard to paste in chat or Discord; **Paste a code** loads one someone shared (it works even with other text around it).
- `/vr profile <name>` loads a saved profile without opening the menu.
- Night handling moved to the Settings page (it's still on by default).

## 1.2.0 - Safety & Settings
- **New Settings page** (the **Settings** button in the menu): every option in one place, with a tooltip on each row - tool guard, emerald cap, alt-tab, night handling, sounds, the on-screen panel, and the timing options (pause between actions, time to take the job, job timeout). **Reset** puts them back to the defaults without touching your enchant choices.
- **Tool guard** (on by default): the mod never uses up the tool that breaks the lectern. When it's almost broken (10 uses left, adjustable), it switches to another copy of the same tool in your hotbar, or stops and tells you. `/vr toolguard` turns it off or on.
- **Alt-tab friendly**: the pause menu that opens when you alt-tab no longer stops rerolling. On a server it keeps going behind the menu; in single-player it waits with the paused game and carries on when you come back.
- **Emerald cap**: "Never pay more than N emeralds" on top of the per-enchant % limits.
- **Full inventory**: if the broken lectern can't be picked up because your inventory is full, the mod now says so instead of "out of lecterns".
- The Sounds switch moved to the Settings page.

## 1.1.0
- **Keeps going when there's no book.** Librarians often offer only paper, bookshelves or glass. That used to stop the mod after a few tries; now it's just another reroll and it carries on until it finds your book.
- **On-screen panel while rerolling** (top-left): rerolls so far, time spent, which villager it's on, the books it found, and the last few books it saw with their prices. It stays up for a few seconds after stopping. `/vr hud` turns it off or on.
- **Several villagers in a row.** After calibrating, press **+ Villager** in the menu (or `/vr addvillager`) to add more librarians that are in reach from your spot. Rerolling works through them in order: when one offers a wanted book, its lectern is left in place so it keeps that trade, and the mod moves on to the next. Keep a spare lectern per villager in your hotbar.

## 1.0.1
- **Logic Survival:** the mod adds Logic Survival (`play.logicsurvival.fyi`), the survival server run by the maker of this mod, to the end of your Multiplayer server list once, the first time it starts. If you don't want it, delete it there - it won't come back by itself. The new **Server** button in the menu (V) adds it again.
- Your other servers and their settings are kept exactly as they were (the old list is saved as `servers.dat_old`, like the game does).

## 1.0.0
- **Every version.** Villager Reroller now runs on Fabric (Minecraft 1.15.2 and 1.16.1 - 26.3), Forge (1.15.2 - 26.3) and NeoForge (1.20.2 - 26.3). Pick the file for your loader and Minecraft version.
- **Full release.** Each version is started in CI like a player would: the real game and loader, joining a world, opening the menu and starting calibration.
- On Minecraft 1.15 the `/vr` commands aren't available (that version has no client commands); everything works from the menu (V) and the start/stop key (B). On Forge, `/vr` needs 1.18.2 or newer.

## 0.3.0-beta.1
- **New look for the menu.** One clean dark panel with the status at the top, a toolbar (Calibrate, Bed, Night, Sounds, Accept any) and a big Start / Stop button.
- **Drop-down sections.** Enchantments are sorted into sections (Swords & Axes, Tools, Armor, Boots, Bow...) that open and close with a click. Each section has its own icon and shows how many enchants you want or avoid. "Expand all" and "Collapse all" are at the bottom, and the list scrolls with the mouse wheel.
- **Icons and hover details.** Every enchantment has an icon. Hover over it to see what it does, what it works on, its max level and the cheapest possible price.
- **Emerald price display.** Prices show an emerald icon with the number instead of "(<=34)".
- **Want all / Avoid all / Clear only at the top.** They apply to everything listed (they follow the search and Show filter).
- **Sounds.** A chime when rerolling starts, a low note when it stops, and a fanfare when your book is found. Turn them off with "Sounds" in the menu.
- **Removed:** the "Max rerolls" limit and the separate "Max %" for Accept any. Accept any now uses each enchant's own price limit (150% unless you change it).
- Right-click the Ignore/Want/Avoid and level buttons to go back a step.

## 0.2.0-beta.1
- **Fixed: the lectern never broke.** Breaking is now a real held break (it used to restart every tick, like spam-clicking).
- **Fixed: rerolling stopped after ~14 seconds** when the villager was slow to take the job. It now keeps waiting (60 s by default, `claimTimeoutSeconds` in the config), and if the villager still hasn't taken the job it breaks and re-places the lectern instead of stopping.
- **Your camera never moves.** The lectern spot, the villager and the bed are remembered, so the mod places, breaks and clicks without turning your view. You can look around and shuffle a little while it works.
- **Night handling.** Villagers go to bed at night instead of taking jobs. The mod now pauses, sleeps in your bed (new optional calibration step 4, or "Set bed" in the menu / `/vr setbed`), then walks you back to the spot you were standing on and carries on. No bed, or can't sleep? It waits for morning and resumes by itself. Toggle with "Night" in the menu.
- **Spare lecterns.** If the broken lectern gets stuck and can't be picked up, the mod just carries on with the other lecterns in your hotbar.
- **New menu.** Enchantments are grouped by type (Swords & Axes, Tools, Armor, Helmet, Boots, Bow, Crossbow, Trident, Mace, Fishing Rod, Universal, Curses...), each group has Want all / Avoid all / Clear, plus a search box, a Wanted/Avoided filter and Want all / Avoid all / Clear for everything listed.
- New commands: `/vr setbed`, `/vr skipbed`.

## 0.1.0-beta.1
- First beta for Minecraft 26.3 (Fabric).
- **Calibration:** place the lectern, click the villager, break the lectern once by hand and the mod repeats it.
- **Menu** (V, or /vr): pick the enchants you Want or Avoid, a minimum level for each, and the highest price you accept as a percentage of the best possible price (100% = cheapest possible roll, 150% = up to 1.5x).
- **Accept any non-avoided enchant** with its own price limit.
- Stops with the trade screen open and the lectern left in place. Stops by itself after a reroll limit, when you take damage, when you open another screen, or when the villager's trades stop changing.
- Commands: /vr, /vr calibrate, /vr start, /vr stop, /vr status. Keys: V (menu), B (start / stop).
