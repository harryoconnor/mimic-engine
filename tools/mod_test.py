"""tools/mod_test.py [JAR] [--args "FLAGS"] [--os NAME/ARCH] [--mc DIR] [--forge] : the mod's whole path, headless - the
loaded JVM, the pre-launch entry point, the program written out, the exe's title screen drawn hidden, the JVM's exit.

The launcher's own command line, composed as it composes it from the version jsons (the game's libraries and arguments, the
loader profile's libraries and main class), run with the JDK's java on a test game directory of our own (build/modtest/game,
only our jar in its mods folder) and -Dmimic.engine.test=title-shot=PATH, which makes the mod pass --title-shot to the exe and
end the JVM whatever happens - so no vanilla window can open. Passes when the JVM exits 0 and the PNG is there. --args FLAGS
starts the exe with its own flags instead. --os NAME/ARCH (Linux/amd64, "Mac OS X/aarch64") pretends that system: passes when
the mod says it runs on 64-bit Windows only, starts no program and ends the JVM (the test shows no window: the message is the
log's). The first run remaps the game jar for Fabric (10-20 s, kept under the game directory's .fabric).

--mc DIR: the folder laid out as the launcher's .minecraft that the version, its loader profiles, the libraries and the assets
are read from (read only) - by default the launcher's own; a release candidate the launcher has never run lives in such a
folder of its own (tools/env_setup.js stands one up under build/mc1211).

--forge: launch the Forge profile (1.21.1-forge-<ver>) instead of Fabric's. The classpath is Forge's own libraries - which
include the BINPATCHed :client classifier jar that REPLACES the vanilla client jar - deduped against the inherited vanilla
libraries, the main class is the profile's (net.minecraftforge.bootstrap.ForgeBootstrap), and the profile's game arguments
(--launchTarget forge_client) and JVM arguments are appended. There is no jar under the Forge version dir: the classes come
from the :client jar, so nothing is added for the version itself.
"""
import glob
import json
import os
import shutil
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HOME = "C:/Users/Desktop/Desktop"
MC = os.path.join(os.environ["APPDATA"], ".minecraft")   # (the launcher's - --mc names another)
GAME = "1.21.1"   # the game the backport is for (fabric.mod.json's minecraft dependency: 1.21 and its hotfixes, no 1.21.4+)
FORGE = "1.21.1-52.1.22"
FORGE_ID = GAME + "-forge-" + FORGE[len(GAME) + 1:]   # "1.21.1-forge-52.1.22" (the installer's own id, no doubled game prefix)


def java():
    """The JDK's java: JAVA_HOME, the portable toolchain, the Program Files roots, PATH."""
    cands = []
    if os.environ.get("JAVA_HOME"):
        cands.append(os.path.join(os.environ["JAVA_HOME"], "bin", "java.exe"))
    bases = [os.path.join(HOME, "portable", "re_tools"), "E:/JusticianAI/portable/re_tools"]
    for base in bases:
        if not os.path.isdir(base):
            continue
        for d in sorted(os.listdir(base)):
            cands.append(os.path.join(base, d, "bin", "java.exe"))
            sub = os.path.join(base, d)
            if os.path.isdir(sub):
                for d2 in sorted(os.listdir(sub)):
                    cands.append(os.path.join(sub, d2, "bin", "java.exe"))
    for pf in filter(None, [os.environ.get("ProgramFiles"), os.environ.get("ProgramFiles(x86)")]):
        for pat in ("Eclipse Adoptium", "Java", "Zulu", "Microsoft Openjdk", "BellSoft", "Amazon Corretto"):
            top = os.path.join(pf, pat)
            if os.path.isdir(top):
                for d in sorted(os.listdir(top)):
                    cands.append(os.path.join(top, d, "bin", "java.exe"))
                    sub = os.path.join(top, d)
                    if os.path.isdir(sub):
                        for d2 in sorted(os.listdir(sub)):
                            cands.append(os.path.join(sub, d2, "bin", "java.exe"))
    for entry in filter(None, os.environ.get("PATH", "").split(os.pathsep)):
        cands.append(os.path.join(entry.strip(), "java.exe"))
    found = [c for c in cands if os.path.isfile(c)]
    if not found:
        sys.exit("no java.exe found (JAVA_HOME, portable re_tools, Program Files, PATH all searched)")
    return found[-1]


def allowed(rules):
    if not rules:
        return True
    ok = False
    for r in rules:
        os_match = "os" not in r or (r["os"].get("name") in (None, "windows") and r["os"].get("arch") in (None, "x64"))
        feature_match = "features" not in r   # (no demo, no custom resolution, no quick play)
        if os_match and feature_match:
            ok = r["action"] == "allow"
    return ok


def maven_path(name):
    """g:a:v[:classifier] -> the jar's path under libraries/. Classifier-aware: Forge's :client/:universal and
    lwjgl's :natives-windows all name different files, and a classifier-blind path silently resolves to the wrong jar."""
    parts = name.split(":")
    group, artifact, ver = parts[0], parts[1], parts[2]
    classifier = parts[3] if len(parts) > 3 else None
    fname = "%s-%s%s.jar" % (artifact, ver, "-" + classifier if classifier else "")
    return os.path.join(MC, "libraries", *group.split("."), artifact, ver, fname)


def lib_path(lib):
    """A library entry's jar: its downloads.artifact.path when it has one (the launcher's own layout), else the maven guess."""
    d = lib.get("downloads", {})
    art = d.get("artifact") or {}
    if art.get("path"):
        return os.path.join(MC, "libraries", art["path"].replace("/", os.sep))
    return maven_path(lib["name"])


def lib_path_classified(lib, classifier):
    """The SAME library with a specific classifier (e.g. Forge's :client jar): downloads.classifiers first, else maven."""
    d = lib.get("downloads", {})
    c = (d.get("classifiers") or {}).get(classifier) or {}
    if c.get("path"):
        return os.path.join(MC, "libraries", c["path"].replace("/", os.sep))
    return maven_path("%s:%s" % (lib["name"], classifier))


def read_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def profile_json(mc, vid):
    return read_json(os.path.join(mc, "versions", vid, vid + ".json"))


def main(args):
    global MC
    if "--mc" in args:
        MC = os.path.abspath(args[args.index("--mc") + 1])
    forge = "--forge" in args
    # both names: the pre-rename "mimic-engine-" jars (an install may still hold one) and the mod's own
    # "not-a-mimic-engine-" jars (the 0.1.12 rename); the newest by mtime wins either way.
    jars = sorted(glob.glob(os.path.join(ROOT, "build", "mimic-engine-*.jar"))
                  + glob.glob(os.path.join(ROOT, "build", "not-a-mimic-engine-*.jar")), key=os.path.getmtime)
    jar = args[0] if args and not args[0].startswith("--") else (jars[-1] if jars else None)
    if not jar or not os.path.exists(jar):
        sys.exit("no mod jar: tools/build.py first")

    if forge:
        profile_path = os.path.join(MC, "versions", FORGE_ID, FORGE_ID + ".json")
        if not os.path.exists(profile_path):
            sys.exit("no Forge profile at %s: run tools/env_setup.js forge first" % profile_path)
        loader = profile_json(MC, FORGE_ID)
        loader_id = FORGE_ID
    else:
        loader_versions = sorted(glob.glob(os.path.join(MC, "versions", "fabric-loader-*-" + GAME)))
        if not loader_versions:
            sys.exit("no Fabric profile for %s under %s/versions" % (GAME, MC))
        loader_id = os.path.basename(loader_versions[-1])
        loader = profile_json(MC, loader_id)
    vanilla = profile_json(MC, GAME)

    # the test game directory: only our jar
    game_dir = os.path.join(ROOT, "build", "modtest", "game")
    mods = os.path.join(game_dir, "mods")
    if os.path.exists(mods):
        shutil.rmtree(mods)
    os.makedirs(mods)
    shutil.copy2(jar, mods)
    natives = os.path.join(ROOT, "build", "modtest", "natives")
    os.makedirs(natives, exist_ok=True)
    shot = os.path.join(ROOT, "build", "modtest", "title.png")
    if os.path.exists(shot):
        os.remove(shot)

    # the classpath. Fabric: the loader's libraries, then the game's for windows, then the client jar.
    # Forge: the loader's libraries (deduped - the installer's profile repeats some) then the game's for windows,
    #        WITHOUT the vanilla client jar: Forge's :client classifier jar is the patched client and replaces it.
    classpath, seen = [], set()

    def add(p):
        if p not in seen:
            seen.add(p)
            classpath.append(p)

    for l in loader["libraries"]:
        add(lib_path(l))
    for l in vanilla["libraries"]:
        if allowed(l.get("rules")) and "artifact" in l.get("downloads", {}):
            add(lib_path(l))
    if not forge:
        add(os.path.join(MC, "versions", GAME, GAME + ".jar"))
    missing = [p for p in classpath if not os.path.exists(p)]
    if missing:
        sys.exit("libraries missing (run tools/env_setup.js libs, or the launcher's profile once):\n  " + "\n  ".join(missing[:8]))

    # the JVM arguments as the launcher expands them
    def expand(s):
        return (s.replace("${natives_directory}", natives).replace("${launcher_name}", "mimic-test").replace("${launcher_version}", "1")
                .replace("${classpath}", os.pathsep.join(classpath)))
    jvm = []
    for a in vanilla["arguments"]["jvm"] + loader.get("arguments", {}).get("jvm", []):
        if isinstance(a, dict):
            if allowed(a.get("rules")):
                jvm += [expand(v) for v in (a["value"] if isinstance(a["value"], list) else [a["value"]])]
        else:
            jvm.append(expand(a))
    passthrough = args[args.index("--args") + 1] if "--args" in args else None
    pretend = args[args.index("--os") + 1] if "--os" in args else None
    mode = "os=" + pretend if pretend else "args=" + passthrough if passthrough else "title-shot=" + shot
    jvm.append("-Dmimic.engine.test=" + mode)
    game = ["--username", "Tester", "--version", loader_id, "--gameDir", game_dir, "--assetsDir", os.path.join(MC, "assets"),
            "--assetIndex", vanilla["assetIndex"]["id"], "--uuid", "00000000000000000000000000000000", "--accessToken", "0",
            "--clientId", "0", "--xuid", "0", "--versionType", "release"]
    # the launcher's own placeholders, filled with the SAME values the launch above uses: a loader profile whose game
    # arguments are the vanilla ones (Fabric's profile copies them - env_setup.js) would otherwise append its literal
    # "--gameDir ${game_directory}" AFTER ours and win, and the loader would make a directory named "${game_directory}"
    game_map = {"${auth_player_name}": "Tester", "${version_name}": loader_id, "${game_directory}": game_dir,
                "${assets_root}": os.path.join(MC, "assets"), "${assets_index_name}": vanilla["assetIndex"]["id"],
                "${auth_uuid}": "00000000000000000000000000000000", "${auth_access_token}": "0", "${clientid}": "0",
                "${auth_xuid}": "0", "${user_type}": "mojang", "${version_type}": "release"}

    def gexpand(s):
        for k, v in game_map.items():
            s = s.replace(k, v)
        return s

    for a in loader.get("arguments", {}).get("game", []):
        if isinstance(a, dict):
            if allowed(a.get("rules")):
                game += [gexpand(v) for v in (a["value"] if isinstance(a["value"], list) else [a["value"]])]
        else:
            game.append(gexpand(a))
    cmd = [java()] + jvm + [loader["mainClass"]] + game
    print("the %s launch: %s, %d jars on the classpath, %s, test mode %s" % (
        "Forge" if forge else "Fabric", os.path.basename(java()), len(classpath), loader_id, mode.split("=", 1)[0]))
    t0 = time.time()
    r = subprocess.run(cmd, cwd=game_dir, capture_output=True, text=True, timeout=600)
    out = (r.stdout + r.stderr)
    ours = [line for line in out.splitlines() if "Not-A-Mimic-Engine" in line or "Mimic Engine" in line or "FAULT" in line or "the title screen" in line or line.startswith("shot ") or line.startswith("bench ")]
    print("\n".join(ours[-24:]))
    if pretend:
        said = any("runs on 64-bit Windows only" in line for line in ours)
        started = any("[Not-A-Mimic-Engine] starting " in line or "[Mimic Engine] starting " in line for line in ours)
        ok = r.returncode == 0 and said and not started
        verdict = "the platform said, no program started" if ok else "said %s, started %s" % (said, started)
    else:
        ok = r.returncode == 0 and (passthrough is not None or os.path.exists(shot))
        verdict = "the title screen at " + shot if os.path.exists(shot) else "no PNG"
    print("%s: exit %d in %.0f s, %s" % ("PASS" if ok else "FAIL", r.returncode, time.time() - t0, verdict))
    if not ok:
        print("--- the JVM's last lines ---")
        print("\n".join(out.splitlines()[-40:]))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))