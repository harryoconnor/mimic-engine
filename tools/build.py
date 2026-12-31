"""tools/build.py [--mc DIR] : the Mimic Engine mod jar - build/mimic-engine-ENGINE-minecraft-GAME-SYSTEM.jar.

The mod's Java half (src/) compiled with the JDK's javac against Fabric Loader's jar from the launcher's libraries (no Gradle, no Loom: a
pre-launch entry point touches no Minecraft class), then zipped with fabric.mod.json - its version stamped from program/files.txt's
"# version" line, the program's own - the icon it names (icon.png, the exe's own, put beside the program by its export) as
assets/mimic-engine/icon.png, and the prebuilt program under mimic-engine/bin/: program/ holds the program (MimicEngine.exe, or Linux's
MimicEngine), SDL beside it, on Windows the Visual C++ runtime's DLLs (app-local), the data folder, tables.jar, NOTICES.txt and the manifest
files.txt ("SHA256 SIZE PATH" a line), which the mod checks each file against when it writes them out under the game directory
(src/mimicengine/Launch.java). Every program file is held to the manifest first: a jar is never built from a program folder that does not
match it.

THE NAMES. The program's version says three things: Mimic Engine's version, the game's it is made for, and which of a release's four
downloads it is - "0.2+26.4-windows", "0.2+26.4-windows-older-cpus", "0.2+26.4-linux", "0.2+26.4-linux-older-cpus". That is the version every
loader's mod list shows; the file is named from it in plain words, so nobody has to guess which number is whose:
    mimic-engine-0.2-minecraft-26.4-windows.jar                 Windows
    mimic-engine-0.2-minecraft-26.4-windows-older-cpus.jar      Windows, a processor without AVX2
    mimic-engine-0.2-minecraft-26.4-linux.jar                   Linux
    mimic-engine-0.2-minecraft-26.4-linux-older-cpus.jar        Linux, a processor without AVX2
One jar holds one system's program; the Java half is the same in all four.

--mc DIR: the folder laid out as the launcher's .minecraft that Fabric Loader's jar and the game's version file are read from - by default
the launcher's own. Drop the jar into the mods folder of a profile of the game fabric.mod.json names; tools/mod_test.py runs the whole path
headless.
"""
import glob
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROGRAM = os.path.join(ROOT, "program")
MANIFEST = "files.txt"
MC = os.path.join(os.environ.get("APPDATA") or os.path.expanduser("~"), ".minecraft")   # (the launcher's - --mc names another)


def newest(paths, key=None):
    paths = list(paths)
    if not paths:
        return None
    return sorted(paths, key=key or os.path.getmtime)[-1]


def javac():
    found = glob.glob("C:/Program Files/Eclipse Adoptium/jdk-*/bin/javac.exe") + glob.glob("C:/Program Files/Java/jdk*/bin/javac.exe")
    if found:
        return newest(found, key=lambda p: p)
    if shutil.which("javac"):
        return shutil.which("javac")
    sys.exit("no javac found (a JDK 21 or later: under Program Files, or on the PATH)")


def parts(ver):
    """THE NAMES: a program's version taken apart - Mimic Engine's, the game's, which download ("windows-older-cpus") - and the jar's file name"""
    m = re.fullmatch(r"([0-9]+(?:\.[0-9]+)*)\+(.+?)-((?:windows|linux)(?:-older-cpus)?)", ver)
    if not m:
        sys.exit("the program's version is %s: not ENGINE+GAME-SYSTEM, as 0.2+26.4-windows or 0.2+26.4-linux-older-cpus" % ver)
    engine, game, download = m.groups()
    return engine, game, download, "mimic-engine-%s-minecraft-%s-%s.jar" % (engine, game, download)


def source():
    """Twelve hex digits that name the mod's own source (src/, loaders/, fabric.mod.json: each file's path and bytes, line ends read as
    Linux's), written into the jar as mimic-engine/source.txt: a release's four jars, built on two systems, are held to the same one."""
    paths = [os.path.join(ROOT, "fabric.mod.json")]
    for part in ("src", "loaders"):
        for dirpath, _, names in os.walk(os.path.join(ROOT, part)):
            paths += [os.path.join(dirpath, n) for n in names]
    h = hashlib.sha256()
    for rel, path in sorted((os.path.relpath(p, ROOT).replace("\\", "/"), p) for p in paths):
        data = open(path, "rb").read().replace(b"\r\n", b"\n")
        h.update(("%s %d\n" % (rel, len(data))).encode("utf-8"))
        h.update(data)
    return h.hexdigest()[:12]


def loader_jar():
    found = glob.glob(os.path.join(MC, "libraries", "net", "fabricmc", "fabric-loader", "*", "fabric-loader-*.jar"))
    if not found:
        sys.exit("no Fabric Loader jar under %s: install Fabric (any game version) first" % os.path.join(MC, "libraries"))
    return newest(found, key=lambda p: [int(x) if x.isdigit() else x for x in re.split(r"[.-]", os.path.basename(p)[len("fabric-loader-"):-4])])


# NeoForge's and Forge's loaders, for their early services' interfaces alone (src/mimicengine/NeoForgeStart.java, ForgeStart.java): compiled
# against, never put in the jar
LOADERS = [
    ("https://maven.neoforged.net/releases/net/neoforged/fancymodloader/loader/13.0.0/loader-13.0.0.jar",
     "af59c0b760f09a98aa81a2c1f79aa969c5f28975a3b0092de47bebb91c3ccce9"),
    ("https://maven.neoforged.net/releases/net/neoforged/mergetool/2.0.7/mergetool-2.0.7-api.jar",
     "e78f586e085206e3b5699bf0a8de3ee94c59dd34d8cd5b4033e8c58e5ac9c2ec"),
    ("https://maven.minecraftforge.net/net/minecraftforge/modlauncher/10.2.6/modlauncher-10.2.6.jar",
     "7370c0a0d59b5bb8c52a04269616abf0e3a4909e21c2b4da8670ca252c2a0834"),
]
# (each loader's service file in the jar: the interface it looks for, the class of ours)
SERVICES = {"net.neoforged.neoforgespi.EarlyBootstrapper": "mimicengine.NeoForgeStart",
            "cpw.mods.modlauncher.api.ITransformationService": "mimicengine.ForgeStart"}


def fetched(url, sha):
    """build/libs/NAME, downloaded once and held to its SHA-256"""
    path = os.path.join(ROOT, "build", "libs", url.rsplit("/", 1)[1])
    if not os.path.exists(path) or sha256(path) != sha:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        data = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "generic-client"})).read()
        open(path, "wb").write(data)
        if sha256(path) != sha:
            sys.exit("%s is not the file expected (its SHA-256 differs)" % url)
    return path


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def program():
    """The program folder held to its manifest: its version, and its files."""
    path = os.path.join(PROGRAM, MANIFEST)
    if not os.path.exists(path):
        sys.exit("no %s: the program is exported into program/ by its own build" % path)
    version, listed = None, set()
    for line in open(path, encoding="utf-8").read().splitlines():
        m = re.match(r"# version (\S+)$", line)
        if m:
            version = m.group(1)
            continue
        if not line.strip() or line.startswith("#"):
            continue
        sha, size, rel = line.split(" ", 2)
        file = os.path.join(PROGRAM, *rel.split("/"))
        if not os.path.isfile(file):
            sys.exit("program/%s: named by the manifest, not there" % rel)
        if os.path.getsize(file) != int(size) or sha256(file) != sha:
            sys.exit("program/%s: not the file the manifest names (its size or SHA-256 differs)" % rel)
        listed.add(rel)
    if version is None:
        sys.exit("%s names no '# version'" % path)
    for dirpath, _, names in os.walk(PROGRAM):
        for name in names:
            rel = os.path.relpath(os.path.join(dirpath, name), PROGRAM).replace("\\", "/")
            if rel != MANIFEST and rel not in listed:
                sys.exit("program/%s: not in the manifest" % rel)
    return version, len(listed)


def main(args):
    global MC
    if "--mc" in args:
        MC = os.path.abspath(args[args.index("--mc") + 1])
    ver, files = program()
    engine, game, download, jar_name = parts(ver)
    # (a jar holds one system's program, and says which: a Windows export stamped as Linux's would be told wrong by the mod)
    holds = "MimicEngine" if download.startswith("linux") else "MimicEngine.exe"
    if not os.path.isfile(os.path.join(PROGRAM, holds)):
        sys.exit("program/ is stamped %s and holds no %s" % (ver, holds))
    out = os.path.join(ROOT, "build")
    classes, stage = os.path.join(out, "classes"), os.path.join(out, "stage")
    for d in (classes, stage):
        if os.path.exists(d):
            shutil.rmtree(d)
        os.makedirs(d)

    # the Java half
    sources = glob.glob(os.path.join(ROOT, "src", "**", "*.java"), recursive=True)
    classpath = os.pathsep.join([loader_jar()] + [fetched(*l) for l in LOADERS])
    cmd = [javac(), "--release", "21", "-Xlint:all,-classfile", "-cp", classpath, "-d", classes] + sources
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit("javac failed:\n" + r.stdout + r.stderr)
    if r.stderr.strip():
        print(r.stderr.strip())

    # the staging tree: the classes, fabric.mod.json stamped, the icon it names, the program under mimic-engine/bin/
    shutil.copytree(classes, stage, dirs_exist_ok=True)
    manifest_json = open(os.path.join(ROOT, "fabric.mod.json"), encoding="utf-8").read().replace("${version}", ver)
    open(os.path.join(stage, "fabric.mod.json"), "w", encoding="utf-8", newline="\n").write(manifest_json)
    icon = os.path.join(ROOT, "icon.png")
    if not os.path.isfile(icon):
        sys.exit("no icon.png: the program's export puts the exe's own icon beside it")
    os.makedirs(os.path.join(stage, "assets", "mimic-engine"))
    shutil.copy2(icon, os.path.join(stage, "assets", "mimic-engine", "icon.png"))
    shutil.copytree(PROGRAM, os.path.join(stage, "mimic-engine", "bin"))
    # the game it is for and that game's asset index, for a launcher that names none (src/mimicengine/Find.java)
    version_json = os.path.join(MC, "versions", game, game + ".json")
    if not os.path.isfile(version_json):
        sys.exit("no %s: run Minecraft %s once from the launcher" % (version_json, game))
    index = json.load(open(version_json, encoding="utf-8"))["assetIndex"]["id"]
    # NeoForge's and Forge's: the mod's description for each and the services their loaders look for
    major, minor = game.split(".")[:2]
    os.makedirs(os.path.join(stage, "META-INF", "services"))
    for name in ("neoforge.mods.toml", "mods.toml"):
        text = open(os.path.join(ROOT, "loaders", name), encoding="utf-8").read()
        text = text.replace("${version}", ver).replace("${game}", game).replace("${game_next}", "%s.%d" % (major, int(minor) + 1))
        open(os.path.join(stage, "META-INF", name), "w", encoding="utf-8", newline="\n").write(text)
    for service, ours in SERVICES.items():
        open(os.path.join(stage, "META-INF", "services", service), "w", encoding="utf-8", newline="\n").write(ours + "\n")
    open(os.path.join(stage, "mimic-engine", "assets.txt"), "w", encoding="utf-8", newline="\n").write("%s %s\n" % (game, index))
    open(os.path.join(stage, "mimic-engine", "source.txt"), "w", encoding="utf-8", newline="\n").write(source() + "\n")

    # the jar
    jar = os.path.join(out, jar_name)
    if os.path.exists(jar):
        os.remove(jar)
    with zipfile.ZipFile(jar, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for dirpath, _, names in os.walk(stage):
            for name in sorted(names):
                path = os.path.join(dirpath, name)
                z.write(path, os.path.relpath(path, stage).replace("\\", "/"))
    print("built %s (%.1f MB): Mimic Engine %s, %d program files, loader %s" % (
        jar, os.path.getsize(jar) / 1e6, ver, files, os.path.basename(loader_jar())))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
