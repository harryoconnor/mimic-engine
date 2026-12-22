"""tools/build.py : the Mimic Engine mod jar - build/mimic-engine-VERSION.jar.

The mod's Java half (src/) compiled with the JDK's javac against Fabric Loader's jar from the launcher's libraries (no Gradle, no Loom: a
pre-launch entry point touches no Minecraft class), then zipped with fabric.mod.json - its version stamped from program/files.txt's
"# version" line, the program's own (Mimic Engine's version and the game's it is made for, as "0.1+26.4": a release is named by both) -
the icon it names (icon.png, the exe's own, put beside the program by its export) as assets/mimic-engine/icon.png,
and the prebuilt program under mimic-engine/bin/: program/ holds the exe, SDL3.dll, the Visual C++
runtime's DLLs (app-local), the data folder, NOTICES.txt and the manifest files.txt ("SHA256 SIZE PATH" a line), which the mod checks each
file against when it writes them out under the game directory (src/mimicengine/Launch.java). Every program file is held to the manifest
first: a jar is never built from a program folder that does not match it. Drop the jar into the mods folder of a Fabric profile of the game
fabric.mod.json names;
tools/mod_test.py runs the whole path headless.
"""
import glob
import hashlib
import os
import re
import shutil
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROGRAM = os.path.join(ROOT, "program")
MANIFEST = "files.txt"


def mc_dirs():
    dirs = []
    if "APPDATA" in os.environ:
        dirs.append(os.path.join(os.environ["APPDATA"], ".minecraft"))
    home = os.path.expanduser("~")
    dirs.extend([
        os.path.join(home, ".minecraft"),
        os.path.join(home, ".local", "share", "PrismLauncher"),
        os.path.join(home, ".var", "app", "org.prismlauncher.PrismLauncher", "data", "PrismLauncher"),
        os.path.join(home, "Library", "Application Support", "minecraft"),
    ])
    return [d for d in dirs if os.path.isdir(d)]


def newest(paths, key=None):
    paths = list(paths)
    if not paths:
        return None
    return sorted(paths, key=key or os.path.getmtime)[-1]


def javac():
    found = []
    if os.environ.get("JAVA_HOME"):
        for name in ("javac.exe", "javac"):
            p = os.path.join(os.environ["JAVA_HOME"], "bin", name)
            if os.path.isfile(p):
                found.append(p)
    which = shutil.which("javac")
    if which:
        found.append(which)
    found += glob.glob("C:/Program Files/Eclipse Adoptium/jdk-*/bin/javac.exe")
    found += glob.glob("C:/Program Files/Java/jdk*/bin/javac.exe")
    found += glob.glob("/usr/lib/jvm/*/bin/javac")
    for d in mc_dirs():
        found += glob.glob(os.path.join(d, "java", "*", "bin", "javac"))
    if not found:
        sys.exit("no javac found (install a JDK 21 or later, or set JAVA_HOME)")
    return newest(found, key=lambda p: p)


def loader_jar():
    found = []
    for d in mc_dirs():
        found += glob.glob(os.path.join(d, "libraries", "net", "fabricmc", "fabric-loader", "*", "fabric-loader-*.jar"))
    if not found:
        sys.exit("no Fabric Loader jar found under Minecraft/Prism libraries: install Fabric (any game version) first")
    return newest(found, key=lambda p: [int(x) if x.isdigit() else x for x in re.split(r"[.-]", os.path.basename(p)[len("fabric-loader-"):-4])])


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
    ver, files = program()
    out = os.path.join(ROOT, "build")
    classes, stage = os.path.join(out, "classes"), os.path.join(out, "stage")
    for d in (classes, stage):
        if os.path.exists(d):
            shutil.rmtree(d)
        os.makedirs(d)

    # the Java half
    sources = glob.glob(os.path.join(ROOT, "src", "**", "*.java"), recursive=True)
    cmd = [javac(), "--release", "21", "-Xlint:all", "-cp", loader_jar(), "-d", classes] + sources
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

    # the jar
    jar = os.path.join(out, "mimic-engine-%s.jar" % ver)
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
