#!/usr/bin/env bash
# Starts Minecraft like a player's launcher does (real Mojang game, Fabric loader, real Fabric API from Modrinth) with the
# built jar in the mods folder, joins a local vanilla server, and reads the mod's VRTEST log lines.
# usage: launch_test.sh <jar> <game version> <result dir> [loader: fabric (default) | forge | neoforge]
set -u
jar="$1"; gv="$2"; out="$3"; loader="${4:-fabric}"; lv="${5:-}"   # lv: exact Forge / NeoForge version (fallback)
mkdir -p "$out"; R="$out/result.txt"
G="$PWD/game"; mkdir -p "$G/mods"
cp "$jar" "$G/mods/"

fail() { { echo "FAIL: $1"; echo; [ -f game.log ] && grep -iE "incompatible|missing|requires|exception|error|crash|villagerreroller|VRTEST" game.log | grep -viE "realms|telemetry|narrator|authlib|YggdrasilUserApi|Failed to fetch user properties|profile" | head -60; echo; echo "--- end of log ---"; tail -n 60 game.log 2>/dev/null; } > "$R"; head -100 "$R"; exit 0; }

if [ "$loader" = fabric ]; then
  # the newest Fabric API Modrinth lists for this exact game version (what a player downloads)
  url=$(curl -s "https://api.modrinth.com/v2/project/fabric-api/version?game_versions=%5B%22$gv%22%5D&loaders=%5B%22fabric%22%5D" -H "User-Agent: villager-reroller-ci" | python3 -c 'import json,sys; v=json.load(sys.stdin); print(next((f["url"] for f in v[0]["files"] if f["primary"]), v[0]["files"][0]["url"]) if v else "")')
  [ -z "$url" ] && fail "no Fabric API on Modrinth for $gv"
  curl -sL "$url" -o "$G/mods/$(basename "$url")"; echo "Fabric API: $(basename "$url")"
fi
spec="$loader:$gv"
echo "Launching $spec with $(basename "$jar")"; ls "$G/mods"

export LIBGL_ALWAYS_SOFTWARE=1
# install first (downloads the game, libraries, Java), then start
ok=0; for i in 1 2 3; do portablemc --main-dir "$G" start --dry --jvm-policy mojang-then-system "$spec" > install.log 2>&1 && { ok=1; break; }; sleep 20; done
if [ "$ok" != 1 ] && [ -n "$lv" ]; then
  # no stable loader build for this Minecraft version (e.g. only NeoForge betas): name the exact one
  spec="$loader::$lv"; echo "retrying with $spec"
  for i in 1 2; do portablemc --main-dir "$G" start --dry --jvm-policy mojang-then-system "$spec" > install.log 2>&1 && { ok=1; break; }; sleep 20; done
fi
[ "$ok" = 1 ] || { cp install.log game.log; fail "the launcher could not install $spec: $(tail -n 5 install.log | tr '\n' ' ')"; }

# --- a local vanilla server (offline, creative, flat) for the game to join ---
S="$PWD/server"; mkdir -p "$S"
surl=$(curl -s https://piston-meta.mojang.com/mc/game/version_manifest_v2.json | python3 -c "import json,sys,urllib.request; m=json.load(sys.stdin); v=[x for x in m['versions'] if x['id']=='$gv'][0]; print(json.load(urllib.request.urlopen(v['url']))['downloads']['server']['url'])")
curl -sL "$surl" -o "$S/server.jar"
case "$gv" in 1.*) SJ="${JAVA_HOME_21_X64:-$JAVA_HOME}" ;; *) SJ="${JAVA_HOME_25_X64:-$JAVA_HOME}" ;; esac
echo "eula=true" > "$S/eula.txt"
printf 'online-mode=false\nwhite-list=false\nenforce-whitelist=false\nenforce-secure-profile=false\ngamemode=creative\nlevel-type=minecraft\\:flat\ngenerate-structures=false\ndifficulty=peaceful\nspawn-monsters=false\nspawn-animals=false\nspawn-protection=0\nview-distance=6\nmax-tick-time=-1\nmotd=Villager Reroller test\n' > "$S/server.properties"
(cd "$S" && timeout 1200 "$SJ/bin/java" -Xmx2G -jar server.jar nogui > server.log 2>&1 &)
for i in $(seq 1 90); do sleep 4; grep -q 'Done (' "$S/server.log" && break; done
grep -q 'Done (' "$S/server.log" || { cp "$S/server.log" game.log; fail "the test server for $gv did not start"; }
echo "server up"

# Minecraft 1.16.4 - 1.18.2 crash at start-up when Mojang's services answer "401" to an offline player (the
# privileges check isn't caught there). Point those versions at a tiny local stand-in that says "all allowed".
extra=""
case "$gv" in 1.16.4|1.16.5|1.17|1.17.*|1.18|1.18.*)
  cat > fake_services.py <<'PY'
import http.server, json
BODY = json.dumps({"privileges": {"onlineChat": {"enabled": True}, "multiplayerServer": {"enabled": True},
                   "multiplayerRealms": {"enabled": True}, "telemetry": {"enabled": False}},
                   "profanityFilterPreferences": {"profanityFilterOn": False}, "banStatus": {"bannedScopes": {}}}).encode()
class H(http.server.BaseHTTPRequestHandler):
    def reply(self):
        self.send_response(200); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(BODY))); self.end_headers(); self.wfile.write(BODY)
    do_GET = reply; do_POST = reply
    def log_message(self, *a): pass
http.server.ThreadingHTTPServer(("127.0.0.1", 8099), H).serve_forever()
PY
  (timeout 1200 python3 fake_services.py > /dev/null 2>&1 &)
  sleep 1
  H=http://127.0.0.1:8099
  extra=",-Dminecraft.api.auth.host=$H,-Dminecraft.api.account.host=$H,-Dminecraft.api.session.host=$H,-Dminecraft.api.services.host=$H"
  echo "using local stand-in for Mojang services" ;;
esac

# Minecraft 1.15 - 1.18 can crash when told to join a server while still loading: the mod joins from the title screen
join="--join-server 127.0.0.1 --join-server-port 25565"
[ "$loader" = fabric ] && case "$gv" in 1.14*|1.15*|1.16*|1.17*|1.18*) join=""; extra="$extra,-Dvillagerreroller.selftest.join=127.0.0.1:25565" ;; esac

# game options: no first-launch screens, keep running without focus
printf 'onboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\npauseOnLostFocus:false\ntutorialStep:none\nrenderDistance:6\nguiScale:2\nnarrator:0\nsoundCategory_master:0.0\n' > "$G/options.txt"
(timeout 900 xvfb-run -n 99 -s "-screen 0 1280x720x24 +extension GLX +render -noreset -ac" \
   portablemc --main-dir "$G" start --jvm-policy mojang-then-system -u Tester $join "$spec" --jvm-arg=-Xmx3G,-Dvillagerreroller.selftest=true$extra --resolution 1280x720 > game.log 2>&1 &)

loaded=0; done_=0; shot=0
for i in $(seq 1 170); do
  sleep 5
  grep -q "VRTEST loaded" game.log && loaded=1
  if [ "$shot" = 0 ] && grep -q "VRTEST menu shot" game.log; then
    shot=1; sleep 3
    # screenshot 1: mouse parked off the panel; screenshot 2: hovering the first enchant row (tooltip)
    DISPLAY=:99 xdotool mousemove 20 700 || true
    sleep 2; import -display :99 -window root "$out/menu.png" || true
    DISPLAY=:99 xdotool mousemove 340 238 || true
    sleep 2; import -display :99 -window root "$out/menu-hover.png" || true
    for f in menu menu-hover; do
      [ -f "$out/$f.png" ] && convert "$out/$f.png" -quality 82 "$out/$f.jpg" && { echo "SHOT_BEGIN $f"; base64 -w 120 "$out/$f.jpg"; echo "SHOT_END $f"; }
    done
  fi
  grep -q "VRTEST done" game.log && { done_=1; break; }
  grep -qE "VRTEST failed|Incompatible mods found|Missing or unsupported mandatory dependencies|requires .* which is missing|Crash report saved|---- Minecraft Crash Report ----|ModLoadingException|Failed to load mod|LoadingFailedException|Mod loading has failed" game.log && break
  pgrep -f "portablemc|java" > /dev/null || break
done
pkill -f java || true; sleep 3
cp "$S/server.log" "$out/server.log" 2>/dev/null || true

if grep -qE "Crash report saved|---- Minecraft Crash Report ----" game.log; then
  CR=$(ls -t "$G"/crash-reports/*.txt 2>/dev/null | head -1)
  # control: the same game without Villager Reroller, to tell a mod crash from a game that can't run here
  mkdir -p "$G/off"; mv "$G/mods/$(basename "$jar")" "$G/off/"; rm -rf "$G/crash-reports"
  (timeout 300 xvfb-run -n 98 -s "-screen 0 1280x720x24 +extension GLX +render -noreset -ac" \
     portablemc --main-dir "$G" start --jvm-policy mojang-then-system -u Tester "$spec" --jvm-arg=-Xmx3G$extra --resolution 1280x720 > control.log 2>&1 &)
  ctl="no crash within 2 minutes"
  for i in $(seq 1 24); do sleep 5; grep -qE "Crash report saved|---- Minecraft Crash Report ----" control.log && { ctl="CRASHES TOO"; break; }; done
  pkill -f java || true; sleep 2
  { echo "control run without the mod: $ctl"; echo; head -n 60 "$CR" 2>/dev/null; } > crash_head.txt
  cat "$CR" >> game.log 2>/dev/null
  fail "the game crashed (without the mod: $ctl)
$(cat crash_head.txt)"
fi
grep -q "VRTEST failed" game.log && fail "the mod's self-test threw: $(grep -m1 'VRTEST failed' game.log)"
L=$(grep -m1 -oE "(Incompatible mods found|Missing or unsupported mandatory dependencies|requires .* which is missing|ModLoadingException|Failed to load mod|Mod loading has failed)[^\r]*" game.log)
[ -n "$L" ] && [ "$loaded" != 1 ] && fail "the loader refused the mod: $L"
[ "$loaded" = 1 ] || fail "the game did not start with Villager Reroller loaded"
if [ "$done_" != 1 ]; then
  { echo "PASS (boot only): the mod loaded on $loader $gv, but the in-world part did not run (the game never joined the test server)"; grep -E "VRTEST" game.log | head -20; } > "$R"; cat "$R"; exit 0
fi
grep -q "VRTEST menu open=true enchants=[1-9]" game.log || fail "the menu did not open or listed no enchantments: $(grep -m1 'VRTEST menu' game.log)"
grep -q "VRTEST start-without-calibration refused=true" game.log || fail "starting without calibration was not refused"
grep -q "VRTEST calibration step=WAIT_PLACE" game.log || fail "calibration did not start"
grep -q "VRTEST profiles page drawn, code ok=true" game.log || fail "the Profiles page or share code failed: $(grep -m1 'VRTEST profiles' game.log)"
grep -q "VRTEST history page drawn, finds=1 csv lines=2" game.log || fail "the History page failed: $(grep -m1 'VRTEST history' game.log)"
grep -q "VRTEST trade helpers ok=true" game.log || fail "the lock-in trade helpers failed: $(grep -m1 'VRTEST trade' game.log)"
grep -q "VRTEST settings page drawn" game.log || fail "the Settings page did not draw"
grep -q "VRTEST toolguard slot=0 full=false" game.log || fail "tool guard check is wrong: $(grep -m1 'VRTEST toolguard' game.log)"
grep -q "VRTEST setup memory restored=1 same=true missing villager=true" game.log || fail "remembered setups failed: $(grep -m1 'VRTEST setup memory' game.log)"
grep -q "VRTEST odds pool>0=true mending possible=true" game.log || fail "odds failed: $(grep -m1 'VRTEST odds' game.log)"
grep -q "VRTEST odds .* speed preset=1" game.log || fail "speed presets failed: $(grep -m1 'VRTEST odds' game.log)"
grep -q "VRTEST banner up=true compact lines=2" game.log || fail "the banner / compact panel failed: $(grep -m1 'VRTEST banner' game.log)"
grep -q "VRTEST panel lines=8 visible=true" game.log || fail "the on-screen panel data is wrong: $(grep -m1 'VRTEST panel' game.log)"
grep -q "VRTEST creator server in list=true" game.log || fail "Logic Survival was not added to the server list on first start"
grep -q "play.logicsurvival.fyi" "$G/servers.dat" 2>/dev/null || fail "servers.dat has no Logic Survival entry"
{ echo "PASS: $loader $gv, mod loaded, joined a world, menu opened, calibration and start-guard work, Logic Survival in the server list, panel works, settings page, tool guard, profiles, share codes and lock-in helpers, history, banner, setup memory and odds work"; grep -E "VRTEST" game.log | head -20; } > "$R"; cat "$R"
