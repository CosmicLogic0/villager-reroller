// Villager Reroller Helper - a Bedrock add-on by CosmicLogic0.
//
// One-tap librarian rerolling: use the Villager Reroller on a lectern to link it (and the villager next to it),
// then use it in the air to reroll. It breaks the lectern (returning anything on it to you), waits until the
// villager has actually lost its job, puts the lectern back exactly as it was, and tells you when the villager
// has its job again so you can open its trades and look.
//
// Bedrock's Script API can't read a villager's trades, so YOU check the book - this add-on does all the busywork.

import { world, system, GameMode, BlockPermutation, ItemStack, CommandPermissionLevel, CustomCommandStatus } from "@minecraft/server";
import { ActionFormData, ModalFormData } from "@minecraft/server-ui";

const ITEM = "vr:reroller";
const LECTERN = "minecraft:lectern";
const VILLAGER = "minecraft:villager_v2";
const REACH = 12; // how far from the lectern you can be
const LOSE_JOB_TIMEOUT = 200; // ticks to wait for the villager to drop its job
const TAKE_JOB_TIMEOUT = 300; // ticks to wait for it to take the lectern again
const POLL = 4;

const busy = new Set();

// ---------------------------------------------------------------- storage (per player)

function prop(p, key, fallback) {
  const v = p.getDynamicProperty("vr:" + key);
  return v === undefined ? fallback : v;
}
function setProp(p, key, v) {
  p.setDynamicProperty("vr:" + key, v);
}
function getLink(p) {
  try {
    const s = prop(p, "link", undefined);
    return s ? JSON.parse(s) : undefined;
  } catch {
    return undefined;
  }
}
function setLink(p, link) {
  setProp(p, "link", link ? JSON.stringify(link) : undefined);
}
function settings(p) {
  return {
    wanted: prop(p, "wanted", ""),
    extra: prop(p, "extra", 10),
    sound: prop(p, "sound", true),
    smart: prop(p, "smart", true),
  };
}
function history(p) {
  try {
    return JSON.parse(prop(p, "history", "[]"));
  } catch {
    return [];
  }
}

// ---------------------------------------------------------------- helpers

const center = (pos) => ({ x: pos.x + 0.5, y: pos.y + 0.5, z: pos.z + 0.5 });
function dist(a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z);
}
function bar(p, text) {
  try {
    p.onScreenDisplay.setActionBar(text);
  } catch {}
}
function ding(p, sound, pitch = 1) {
  if (p && settings(p).sound) {
    try {
      p.playSound(sound, { pitch });
    } catch {}
  }
}
function survival(p) {
  return p.getGameMode() !== GameMode.Creative;
}
/** Takes one item of this type from the player's inventory; false if they have none. */
function takeOne(p, typeId) {
  const inv = p.getComponent("minecraft:inventory")?.container;
  if (!inv) return false;
  for (let i = 0; i < inv.size; i++) {
    const it = inv.getItem(i);
    if (it && it.typeId === typeId) {
      if (it.amount > 1) {
        it.amount -= 1;
        inv.setItem(i, it);
      } else {
        inv.setItem(i, undefined);
      }
      return true;
    }
  }
  return false;
}
function profession(v) {
  try {
    return v?.getComponent("minecraft:variant")?.value;
  } catch {
    return undefined;
  }
}
function nearestVillager(dim, pos, max = 6) {
  const list = dim.getEntities({ type: VILLAGER, location: center(pos), maxDistance: max, closest: 1 });
  return list.length ? list[0] : undefined;
}
function villagerOf(dim, link) {
  let v;
  try {
    v = link.villager ? world.getEntity(link.villager) : undefined;
  } catch {
    v = undefined;
  }
  if (!v || !v.isValid) v = nearestVillager(dim, link);
  return v;
}

// ---------------------------------------------------------------- the lectern swap (shared with the self-test)

/** Breaks the lectern like a player would (so a book on it drops), returning how it was placed. */
function breakLectern(dim, pos) {
  const perm = dim.getBlock(pos).permutation;
  dim.runCommand(`setblock ${pos.x} ${pos.y} ${pos.z} air destroy`);
  return perm;
}

/** The tick after breaking: the dropped lectern is kept for putting back; anything else (a book) goes to the player. */
function collectDrops(dim, pos, player) {
  let tookLectern = false;
  for (const e of dim.getEntities({ type: "minecraft:item", location: center(pos), maxDistance: 2.5 })) {
    const it = e.getComponent("minecraft:item")?.itemStack;
    if (!it) continue;
    if (!tookLectern && it.typeId === LECTERN && it.amount === 1) {
      tookLectern = true;
      e.remove();
    } else if (player) {
      e.teleport(player.location, { dimension: player.dimension });
    }
  }
  return tookLectern;
}

function placeLectern(dim, pos, perm) {
  const block = dim.getBlock(pos);
  if (!block || !block.isAir) return false;
  block.setPermutation(perm ?? BlockPermutation.resolve(LECTERN));
  return true;
}

// ---------------------------------------------------------------- linking

function link(p, block) {
  const pos = { x: block.location.x, y: block.location.y, z: block.location.z };
  const v = nearestVillager(block.dimension, pos);
  setLink(p, { dim: block.dimension.id, x: pos.x, y: pos.y, z: pos.z, villager: v?.id });
  setProp(p, "count", 0);
  ding(p, "random.levelup", 1.4);
  if (v) {
    const job = profession(v);
    p.sendMessage(
      "§a[Reroller]§r Lectern linked" +
        (job === 0 ? " with the unemployed villager next to it." : " with the villager next to it.") +
        " Now use the Reroller in the air to reroll. §7(Sneak + use for the menu.)"
    );
  } else {
    p.sendMessage(
      "§a[Reroller]§r Lectern linked. §eNo villager is next to it yet§r - bring one within a few blocks, then use the Reroller in the air."
    );
  }
}

// ---------------------------------------------------------------- rerolling

function reroll(p) {
  const link = getLink(p);
  if (!link) {
    p.sendMessage("§e[Reroller]§r First link a lectern: hold the Reroller and use it on the lectern next to your villager.");
    return;
  }
  if (busy.has(p.id)) {
    bar(p, "§7Rerolling... hang on");
    return;
  }
  if (p.dimension.id !== link.dim || dist(p.location, center(link)) > REACH) {
    p.sendMessage("§e[Reroller]§r You're too far from your linked lectern. Go back to it (or link a new one).");
    return;
  }
  const dim = p.dimension;
  let block;
  try {
    block = dim.getBlock(link);
  } catch {
    block = undefined;
  }
  if (!block) {
    p.sendMessage("§e[Reroller]§r That spot isn't loaded.");
    return;
  }
  const cfg = settings(p);
  const v = villagerOf(dim, link);
  if (v && v.id !== link.villager) {
    link.villager = v.id;
    setLink(p, link);
  }

  if (block.typeId !== LECTERN) {
    if (!block.isAir) {
      p.sendMessage("§c[Reroller]§r Something else is where your lectern was. Clear it or link a new lectern.");
      return;
    }
    // the lectern is gone: put one back from your inventory and wait for the job
    if (survival(p) && !takeOne(p, LECTERN)) {
      p.sendMessage("§c[Reroller]§r Your lectern is gone and you have none to place. Bring a lectern.");
      return;
    }
    busy.add(p.id);
    placeLectern(dim, link, link.perm ? safePerm(link.perm) : undefined);
    waitForJob(p, dim, link, v, cfg, 0);
    return;
  }

  link.perm = permToJson(block.permutation);
  setLink(p, link);
  busy.add(p.id);
  const perm = breakLectern(dim, link);
  bar(p, "§7Lectern broken - waiting for the villager to drop its job...");
  system.runTimeout(() => {
    try {
      collectDrops(dim, link, p);
    } catch {}
  }, 1);

  // wait until the villager has really lost its job (smart), or a fixed time
  let waited = 0;
  const startJob = profession(v);
  const tick = () => {
    if (!p.isValid) {
      // left the game: put the lectern back so nothing is lost
      placeLectern(dim, link, perm);
      busy.delete(p.id);
      return;
    }
    waited += POLL;
    const job = profession(v);
    const smart = cfg.smart && v && v.isValid && job !== undefined;
    const lost = smart ? job === 0 : waited >= 20;
    if (lost || waited >= LOSE_JOB_TIMEOUT) {
      system.runTimeout(() => {
        if (!placeLectern(dim, link, perm)) {
          busy.delete(p.id);
          p.sendMessage("§c[Reroller]§r Something is in the lectern's spot now - I couldn't put it back. You have to place it yourself.");
          giveLecternBack(p, dim);
          return;
        }
        if (smart && !lost) {
          busy.delete(p.id);
          ding(p, "note.bass", 0.8);
          p.sendMessage(
            "§c[Reroller]§r The villager kept its job. That means someone already traded with it (its trades are locked for good), " +
              "or it's using another job block nearby. Use a fresh villager, or remove the other job block."
          );
          bar(p, "§cVillager kept its job - it can't be rerolled");
          return;
        }
        waitForJob(p, dim, link, v, cfg, startJob);
      }, Math.max(1, cfg.extra));
      return;
    }
    system.runTimeout(tick, POLL);
  };
  system.runTimeout(tick, POLL);
}

function giveLecternBack(p, dim) {
  try {
    const inv = p.getComponent("minecraft:inventory")?.container;
    const left = inv?.addItem(new ItemStack(LECTERN, 1));
    if (left) dim.spawnItem(left, p.location);
  } catch {}
}

/** After placing the lectern: tells you when the villager has a job again (then its new trades are ready). */
function waitForJob(p, dim, link, v, cfg, _before) {
  const n = prop(p, "count", 0) + 1;
  setProp(p, "count", n);
  setProp(p, "total", prop(p, "total", 0) + 1);
  const wanted = cfg.wanted ? " §7Looking for: §f" + cfg.wanted : "";
  if (!(cfg.smart && v && v.isValid && profession(v) !== undefined)) {
    busy.delete(p.id);
    ding(p, "random.orb", 1.2);
    bar(p, `§aReroll #${n} done§r - open the villager's trades to check.${wanted}`);
    return;
  }
  bar(p, `§7Reroll #${n}: lectern back, waiting for the villager to take the job...`);
  let waited = 0;
  const tick = () => {
    waited += POLL;
    if (!p.isValid) {
      busy.delete(p.id);
      return;
    }
    const job = profession(v);
    if (job !== undefined && job !== 0) {
      busy.delete(p.id);
      ding(p, "random.orb", 1.2);
      bar(p, `§aReroll #${n}: ready!§r Open the villager's trades to check.${wanted}`);
      return;
    }
    if (!v.isValid || waited >= TAKE_JOB_TIMEOUT) {
      busy.delete(p.id);
      bar(p, `§eReroll #${n}:§r the villager hasn't taken the lectern yet. Make sure it can walk to it.`);
      return;
    }
    system.runTimeout(tick, POLL);
  };
  system.runTimeout(tick, POLL);
}

// permutations as plain data, so they survive in a dynamic property
function permToJson(perm) {
  try {
    return JSON.stringify({ id: perm.type.id, states: perm.getAllStates() });
  } catch {
    return undefined;
  }
}
function safePerm(s) {
  try {
    const o = JSON.parse(s);
    return BlockPermutation.resolve(o.id, o.states);
  } catch {
    return undefined;
  }
}

// ---------------------------------------------------------------- menus

async function show(p, form) {
  for (let i = 0; i < 20; i++) {
    const r = await form.show(p);
    if (r.canceled && r.cancelationReason === "UserBusy") {
      await new Promise((res) => system.runTimeout(() => res(undefined), 10));
      continue;
    }
    return r;
  }
  return { canceled: true };
}

async function menu(p) {
  const link = getLink(p);
  const n = prop(p, "count", 0);
  const finds = prop(p, "finds", 0);
  const total = prop(p, "total", 0);
  const cfg = settings(p);
  const f = new ActionFormData()
    .title("Villager Reroller")
    .body(
      (link ? `Linked lectern: ${link.x} ${link.y} ${link.z}\n` : "No lectern linked yet: use the Reroller on a lectern.\n") +
        `Rerolls this villager: ${n}\nLifetime: ${total} rerolls, ${finds} books found` +
        (cfg.wanted ? `\nLooking for: ${cfg.wanted}` : "")
    )
    .button("I found my book!")
    .button("Settings")
    .button("History")
    .button("Unlink lectern")
    .button("How to use");
  const r = await show(p, f);
  if (r.canceled) return;
  if (r.selection === 0) return found(p);
  if (r.selection === 1) return settingsForm(p);
  if (r.selection === 2) return historyForm(p);
  if (r.selection === 3) {
    setLink(p, undefined);
    setProp(p, "count", 0);
    p.sendMessage("§a[Reroller]§r Unlinked. Use the Reroller on a lectern to link one again.");
  }
  if (r.selection === 4) help(p);
}

async function found(p) {
  const n = prop(p, "count", 0);
  const f = new ModalFormData()
    .title("Found it!")
    .textField(`Which book did you get after ${n} reroll${n === 1 ? "" : "s"}? (optional)`, "Mending", { defaultValue: settings(p).wanted });
  const r = await show(p, f);
  if (r.canceled) return;
  const note = String(r.formValues?.[0] ?? "").slice(0, 40);
  const h = history(p);
  h.unshift({ n, note, t: Date.now() });
  setProp(p, "history", JSON.stringify(h.slice(0, 30)));
  setProp(p, "finds", prop(p, "finds", 0) + 1);
  setProp(p, "count", 0);
  ding(p, "random.levelup", 1);
  p.sendMessage(`§a[Reroller]§r Nice! ${note || "Book"} after ${n} reroll${n === 1 ? "" : "s"}. Trade with the villager once to lock it in for good.`);
}

async function settingsForm(p) {
  const c = settings(p);
  const f = new ModalFormData()
    .title("Reroller settings")
    .textField("Looking for (shown after every reroll)", "e.g. Mending, Unbreaking III", { defaultValue: c.wanted })
    .toggle("Smart wait: watch the villager (wait until it really drops and takes the job)", { defaultValue: c.smart })
    .slider("Extra wait before putting the lectern back (ticks, 20 = 1 s)", 1, 60, { valueStep: 1, defaultValue: c.extra })
    .toggle("Sounds", { defaultValue: c.sound });
  const r = await show(p, f);
  if (r.canceled || !r.formValues) return;
  const [wanted, smart, extra, sound] = r.formValues;
  setProp(p, "wanted", String(wanted ?? "").slice(0, 60));
  setProp(p, "smart", !!smart);
  setProp(p, "extra", Math.max(1, Math.min(60, Number(extra) || 10)));
  setProp(p, "sound", !!sound);
  p.sendMessage("§a[Reroller]§r Settings saved.");
}

async function historyForm(p) {
  const h = history(p);
  const finds = prop(p, "finds", 0);
  const total = prop(p, "total", 0);
  const avg = h.length ? Math.round(h.reduce((s, x) => s + x.n, 0) / h.length) : 0;
  const best = h.length ? Math.min(...h.map((x) => x.n)) : 0;
  const lines = h.slice(0, 12).map((x) => `- ${x.note || "Book"}: ${x.n} reroll${x.n === 1 ? "" : "s"}`);
  const f = new ActionFormData()
    .title("History")
    .body(
      `Lifetime: ${total} rerolls, ${finds} books found` +
        (h.length ? `\nAverage: ${avg} rerolls per book · Luckiest: ${best}\n\n${lines.join("\n")}` : "\n\nNo books marked yet. Use \"I found my book!\" in the menu when you get one.")
    )
    .button("Back");
  const r = await show(p, f);
  if (!r.canceled) menu(p);
}

function help(p) {
  p.sendMessage(
    "§a[Reroller] How to use§r\n" +
      "1. Put an §eunemployed villager§r (one nobody has traded with) next to a lectern.\n" +
      "2. Hold the §eVillager Reroller§r and use it §eon the lectern§r to link it.\n" +
      "3. Use it §ein the air§r to reroll: it breaks the lectern, waits for the villager to drop the job, and puts it back.\n" +
      "4. When it says §aready§r, open the villager's trades and look at the book.\n" +
      "5. Not the one? Reroll again. Got it? Trade once to lock it in, and mark it in the menu (§esneak + use§r).\n" +
      "§7Craft the Reroller from an emerald and a book. Commands: /vr:reroll, /vr:menu"
  );
}

// ---------------------------------------------------------------- self-test (for automated checks on a dedicated server)

function selftest() {
  const dim = world.getDimension("overworld");
  const pos = { x: 0, y: 200, z: 0 };
  try {
    dim.runCommand("tickingarea add circle 0 200 0 1 vrtest");
  } catch {}
  system.runTimeout(() => {
    try {
      dim.runCommand("setblock 0 200 0 air");
      dim.getBlock(pos).setPermutation(BlockPermutation.resolve(LECTERN, { "minecraft:cardinal_direction": "east" }));
      const before = permToJson(dim.getBlock(pos).permutation);
      const perm = breakLectern(dim, pos);
      const gone = dim.getBlock(pos).isAir;
      system.runTimeout(() => {
        const took = collectDrops(dim, pos, undefined);
        const placed = placeLectern(dim, pos, perm);
        const after = permToJson(dim.getBlock(pos).permutation);
        const restored = safePerm(before) !== undefined;
        console.warn(`VRBTEST reroll broke=${gone} took=${took} placed=${placed} same=${before === after} perm=${restored}`);
        dim.runCommand("setblock 0 200 0 air");
        try {
          dim.runCommand("tickingarea remove vrtest");
        } catch {}
      }, 2);
    } catch (e) {
      console.warn("VRBTEST reroll error " + e);
    }
  }, 60);
}

// ---------------------------------------------------------------- wiring

system.beforeEvents.startup.subscribe((ev) => {
  ev.itemComponentRegistry.registerCustomComponent("vr:reroller", {
    onUse(e) {
      const p = e.source;
      if (!p) return;
      if (p.isSneaking) menu(p);
      else reroll(p);
    },
  });
  const run = (fn) => (origin) => {
    const p = origin.sourceEntity;
    if (p && p.typeId === "minecraft:player") system.run(() => fn(p));
    return { status: CustomCommandStatus.Success };
  };
  ev.customCommandRegistry.registerCommand(
    { name: "vr:reroll", description: "Reroll your linked librarian", permissionLevel: CommandPermissionLevel.Any, cheatsRequired: false },
    run(reroll)
  );
  ev.customCommandRegistry.registerCommand(
    { name: "vr:menu", description: "Open the Villager Reroller menu", permissionLevel: CommandPermissionLevel.Any, cheatsRequired: false },
    run(menu)
  );
  ev.customCommandRegistry.registerCommand(
    { name: "vr:selftest", description: "Villager Reroller self-test", permissionLevel: CommandPermissionLevel.GameDirectors, cheatsRequired: false },
    () => {
      system.run(selftest);
      return { status: CustomCommandStatus.Success };
    }
  );
});

// using the Reroller on a lectern links it (and keeps the lectern's own screen from opening)
world.beforeEvents.playerInteractWithBlock.subscribe((e) => {
  if (e.itemStack?.typeId !== ITEM || e.block.typeId !== LECTERN) return;
  e.cancel = true;
  if (!e.isFirstEvent) return;
  const { player, block } = e;
  system.run(() => link(player, block));
});

// first time someone joins with the add-on: a short hint
world.afterEvents.playerSpawn.subscribe((e) => {
  if (!e.initialSpawn) return;
  const p = e.player;
  if (prop(p, "welcomed", false)) return;
  setProp(p, "welcomed", true);
  system.runTimeout(() => {
    if (p.isValid) p.sendMessage("§a[Villager Reroller]§r Craft a §eVillager Reroller§r (emerald + book), use it on a lectern next to a villager, then use it in the air to reroll. /vr:menu for help.");
  }, 60);
});

world.afterEvents.worldLoad.subscribe(() => console.warn("VRBTEST loaded"));
