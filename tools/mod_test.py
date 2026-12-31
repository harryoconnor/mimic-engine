"""tools/mod_test.py [JAR] [--args "FLAGS"] [--os NAME/ARCH] [--mc DIR] [--game V] : the mod's whole path, headless - the Fabric-loaded JVM, the
pre-launch entry point, the program written out, the exe's title screen drawn hidden, the JVM's exit.

The launcher's own command line, composed as it composes it from the two version jsons (GAME's libraries and arguments, the Fabric
profile's loader libraries and main class), run with the JDK's java on a test game directory of our own (build/modtest/game, only our jar
in its mods folder) and -Dmimic.engine.test=title-shot=PATH, which makes the mod pass --title-shot to the exe and end the JVM whatever
happens - so no vanilla window can open. Passes when the JVM exits 0 and the PNG is there. --args FLAGS starts the exe with its own flags
instead. --os NAME/ARCH ("Mac OS X/aarch64"; Linux/amd64 with a Windows jar) pretends that system: passes when the mod says this jar is not
for it, starts no program and ends the JVM (the test shows no window: the message is the log's). The first run remaps the game jar for Fabric
(10-20 s, kept under the game directory's .fabric).

--mc DIR: the folder laid out as the launcher's .minecraft that the version, its Fabric profile, the libraries and the assets are read
from (read only) - by default the launcher's own; a release candidate the launcher has never run lives in such a folder of its own.
--game V: the game started, where it is not 26.4 itself - a hotfix, as 26.4.1 (its own profile is then the one looked for).

--loader ID: the profile started, its folder under versions/ (a * allowed) - by default the newest fabric-loader-*-GAME; NeoForge's, Forge's and
Quilt's too (each one's installer makes it: java -jar INSTALLER --install-client DIR, DIR given to --mc). --no-assets: the launch names no
--assetsDir and no --assetIndex, as Lunar Client's does. --no-jar: the game's own jar left off the classpath, as some launchers start NeoForge.
--prop KEY=VALUE: a property of the JVM's (more than one allowed), as the Modrinth app's minecraft.api.discovery.host.
"""
import glob
import json
import os
import shutil
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LAUNCHERS = os.path.join(os.environ.get("APPDATA") or os.path.expanduser("~"), ".minecraft")   # (Windows' launcher's, Linux's ~/.minecraft)
MC = LAUNCHERS   # (the launcher's - --mc names another)
GAME = "26.4"   # the game the mod is for (fabric.mod.json's minecraft dependency: 26.4 and its hotfixes, no release candidate, no 26.5 snapshot)
SYSTEM = "windows" if os.name == "nt" else "linux"   # (the version files' own name for the system this runs on)


def java():
    found = sorted(glob.glob("C:/Program Files/Eclipse Adoptium/jdk-*/bin/java.exe"))
    if found:
        return found[-1]
    if shutil.which("java"):
        return shutil.which("java")
    sys.exit("no JDK's java found (under Program Files, or on the PATH)")


def allowed(rules):
    if not rules:
        return True
    ok = False
    for r in rules:
        os_match = "os" not in r or (r["os"].get("name") in (None, SYSTEM) and r["os"].get("arch") in (None, "x64"))
        feature_match = "features" not in r   # (no demo, no custom resolution, no quick play)
        if os_match and feature_match:
            ok = r["action"] == "allow"
    return ok


def maven_path(name):
    group, artifact, ver = name.split(":")[:3]
    classifier = "".join("-" + c for c in name.split(":")[3:])
    return os.path.join(MC, "libraries", *group.split("."), artifact, ver, "%s-%s%s.jar" % (artifact, ver, classifier))


def library(l):
    """a library's jar: under MC, else the launcher's own store (an installer brings the loader's alone)"""
    path = l.get("downloads", {}).get("artifact", {}).get("path")
    path = os.path.join(MC, "libraries", path.replace("/", os.sep)) if path else maven_path(l["name"])
    own = path.replace(MC, LAUNCHERS, 1)
    return own if not os.path.exists(path) and os.path.exists(own) else path


def main(args):
    global MC, GAME
    if "--mc" in args:
        MC = os.path.abspath(args[args.index("--mc") + 1])
    if "--game" in args:
        GAME = args[args.index("--game") + 1]
    jars = sorted(glob.glob(os.path.join(ROOT, "build", "mimic-engine-*.jar")), key=os.path.getmtime)
    jar = args[0] if args and not args[0].startswith("--") else (jars[-1] if jars else None)
    if not jar or not os.path.exists(jar):
        sys.exit("no mod jar: tools/build.py first")
    wanted = args[args.index("--loader") + 1] if "--loader" in args else "fabric-loader-*-" + GAME
    fabric_versions = sorted(glob.glob(os.path.join(MC, "versions", wanted)))
    if not fabric_versions:
        sys.exit("no profile %s under %s/versions" % (wanted, MC))
    fabric_id = os.path.basename(fabric_versions[-1])
    fabric = json.load(open(os.path.join(MC, "versions", fabric_id, fabric_id + ".json")))
    vanilla = json.load(open(os.path.join(MC, "versions", GAME, GAME + ".json")))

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

    # the classpath: the loader's libraries, then the game's for this system, then the client jar
    classpath = [library(l) for l in fabric["libraries"] if allowed(l.get("rules"))]
    theirs = {":".join(l["name"].split(":")[:2] + l["name"].split(":")[3:]) for l in fabric["libraries"]}   # (a library both name: the loader's version)
    for l in vanilla["libraries"]:
        if allowed(l.get("rules")) and "artifact" in l.get("downloads", {}) and ":".join(l["name"].split(":")[:2] + l["name"].split(":")[3:]) not in theirs:
            classpath.append(library(l))
    if "--no-jar" not in args:
        classpath.append(os.path.join(MC, "versions", GAME, GAME + ".jar"))
    missing = [p for p in classpath if not os.path.exists(p)]
    if missing:
        sys.exit("libraries missing (run the profile from the launcher once):\n  " + "\n  ".join(missing[:8]))

    # the JVM arguments as the launcher expands them
    def expand(s):
        return (s.replace("${natives_directory}", natives).replace("${launcher_name}", "mimic-test").replace("${launcher_version}", "1")
                .replace("${classpath}", os.pathsep.join(classpath)).replace("${library_directory}", os.path.join(MC, "libraries"))
                .replace("${classpath_separator}", os.pathsep).replace("${version_name}", fabric_id))
    jvm = []
    for a in vanilla["arguments"]["jvm"] + fabric.get("arguments", {}).get("jvm", []):
        if isinstance(a, dict):
            if allowed(a.get("rules")):
                jvm += [expand(v) for v in (a["value"] if isinstance(a["value"], list) else [a["value"]])]
        else:
            jvm.append(expand(a))
    passthrough = args[args.index("--args") + 1] if "--args" in args else None
    pretend = args[args.index("--os") + 1] if "--os" in args else None
    mode = "os=" + pretend if pretend else "args=" + passthrough if passthrough else "title-shot=" + shot
    jvm.append("-Dmimic.engine.test=" + mode)
    jvm += ["-D" + args[i + 1] for i, a in enumerate(args) if a == "--prop"]
    assets = os.path.join(MC if os.path.isdir(os.path.join(MC, "assets")) else LAUNCHERS, "assets")
    game = ["--username", "Tester", "--version", fabric_id, "--gameDir", game_dir, "--uuid", "00000000000000000000000000000000",
            "--accessToken", "0", "--clientId", "0", "--xuid", "0", "--versionType", "release"]
    if "--no-assets" not in args:
        game += ["--assetsDir", assets, "--assetIndex", vanilla["assetIndex"]["id"]]
    game += [a for a in fabric.get("arguments", {}).get("game", []) if isinstance(a, str)]
    cmd = [java()] + jvm + [fabric["mainClass"]] + game
    print("the launch: %s, %d jars on the classpath, loader %s, test mode %s" % (os.path.basename(java()), len(classpath), fabric_id,
                                                                                       mode.split("=", 1)[0]))
    t0 = time.time()
    r = subprocess.run(cmd, cwd=game_dir, capture_output=True, text=True, timeout=600)
    out = (r.stdout + r.stderr)
    ours = [line for line in out.splitlines() if "Mimic Engine" in line or "FAULT" in line or "the title screen" in line or line.startswith("shot ") or line.startswith("bench ")]
    print("\n".join(ours[-24:]))
    if pretend:
        said = any("The normal game will start" in line for line in ours)
        started = any("[Mimic Engine] starting " in line for line in ours)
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
