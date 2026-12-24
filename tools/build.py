"""tools/build.py : the Not-A-Mimic-Engine mod jar - build/not-a-mimic-engine-VERSION.jar.

The mod's Java half (src/) compiled with the JDK's javac (--release 17: the classes run on Java 17, 21 and 25 alike) against Fabric Loader's
jar from the launcher's libraries plus each available loader API jar (no Gradle, no Loom: a pre-launch entry point touches no Minecraft class) -
Fabric Loader's for PreLaunch, Forge's universal + javafmllanguage for ForgePreLaunch's @Mod, NeoForge's fancymodloader + mergetool api jars for
NeoForgePreLaunch's @Mod, and LWJGL's (MC 1.21.1's bundled 3.3.3, findable in the CF install / launcher / test-tree / toolchain libraries) for
the render module's GL classes (src/mimicengine/render/: EngineScene, PostChain, GLUtil, RenderTest - the from-scratch
god-rays/bloom/water/particle renderer and its harness; without a findable LWJGL those four are dropped, RenderSettings
stays because the shader translation's pack feed needs it) - then zipped with fabric.mod.json AND META-INF/mods.toml AND META-INF/neoforge.mods.toml, each version stamped from
program/files.txt's
"# version" line, the program's own (Not-A-Mimic-Engine's version and the game's it is made for, as "0.1+26.4": a release is named by both) -
the icon it names (icon.png, the exe's own, put beside the program by its export) as assets/not-a-mimic-engine/icon.png,
and the prebuilt program under not-a-mimic-engine/bin/: program/ holds the exe, SDL3.dll, the Visual C++
runtime's DLLs (app-local), the data folder, NOTICES.txt and the manifest files.txt ("SHA256 SIZE PATH" a line), which the mod checks each
file against when it writes them out under the game directory (src/mimicengine/Launch.java). Every program file is held to the manifest
first: a jar is never built from a program folder that does not match it.

The jar also carries not-a-mimic-engine/patch.jar when a 26.4 jar is findable: EVERY 26.4 assets/ and data/ path. The exe is
a 26.4 program and a 1.21.1 game's jar holds the OLD format of every path the two share (its biome JSONs carry decimal
colours the 26.4 exe cannot read, its noise settings lack material_rule) and none of the newer-only paths, so at launch
(src/mimicengine/Launch.java) the game's jar's entries are copied into one jar - a path the patch set holds is skipped
and the 26.4 file written in its place - and the exe is started with that. A real 26.4 game needs no patch: its jar
already has every patched path in its own 26.4 content, and the augmented jar is not built.

Drop the jar into the mods folder of a Fabric, Forge or NeoForge profile of the game the metadata names;
tools/mod_test.py runs the whole path headless.
"""
import glob
import hashlib
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROGRAM = os.path.join(ROOT, "program")
MANIFEST = "files.txt"
MC = os.path.join(os.environ["APPDATA"], ".minecraft")
HOME = "C:/Users/Desktop/Desktop"
TOOLCHAIN = os.path.join(HOME, "build", "toolchain")     # the loader jars live here on machines without the launcher's
FORGE_TOML = os.path.join(ROOT, "META-INF", "mods.toml")  # the Forge twin of fabric.mod.json (stamped the same way)
NEOFORGE_TOML = os.path.join(ROOT, "META-INF", "neoforge.mods.toml")  # NeoForge 26.x's twin (stamped the same way)


def newest(paths, key=None):
    paths = list(paths)
    if not paths:
        return None
    return sorted(paths, key=key or os.path.getmtime)[-1]


def _jdk_roots():
    """Every place a JDK may live: JAVA_HOME, the portable toolchain, the Program Files roots, PATH."""
    roots = []
    if os.environ.get("JAVA_HOME"):
        roots.append(os.environ["JAVA_HOME"])
    for base in (os.path.join(HOME, "portable", "re_tools"), "E:/JusticianAI/portable/re_tools"):
        if not os.path.isdir(base):
            continue
        for d in sorted(os.listdir(base)):
            roots.append(os.path.join(base, d))
            sub = os.path.join(base, d)
            if os.path.isdir(sub):
                for d2 in sorted(os.listdir(sub)):
                    roots.append(os.path.join(sub, d2))
    for pf in filter(None, [os.environ.get("ProgramFiles"), os.environ.get("ProgramFiles(x86)")]):
        for pat in ("Eclipse Adoptium", "Java", "Zulu", "Microsoft Openjdk", "BellSoft", "Amazon Corretto"):
            top = os.path.join(pf, pat)
            if os.path.isdir(top):
                for d in sorted(os.listdir(top)):
                    roots.append(os.path.join(top, d))
    return roots


def _exe(name):
    found = []
    for root in _jdk_roots():
        p = os.path.join(root, "bin", name)
        if os.path.isfile(p):
            found.append(p)
    for entry in filter(None, os.environ.get("PATH", "").split(os.pathsep)):
        p = os.path.join(entry.strip(), name)
        if os.path.isfile(p):
            found.append(p)
    return found


def javac():
    found = _exe("javac.exe")
    if not found:
        sys.exit("no javac found (JAVA_HOME, portable re_tools, Program Files, PATH all searched)")
    return newest(found, key=lambda p: p)


def loader_jar():
    found = glob.glob(os.path.join(MC, "libraries", "net", "fabricmc", "fabric-loader", "*", "fabric-loader-*.jar"))
    found += glob.glob(os.path.join(HOME, "build", "mc1211", "libraries", "net", "fabricmc", "fabric-loader", "*", "fabric-loader-*.jar"))
    found += glob.glob(os.path.join(TOOLCHAIN, "fabric-loader*.jar"))
    if not found:
        sys.exit("no Fabric Loader jar under %s, the test tree, or %s" % (os.path.join(MC, "libraries"), TOOLCHAIN))

    def ver_key(p):
        name = os.path.basename(p)
        body = name[len("fabric-loader-"):-4] if name.startswith("fabric-loader-") else ""
        return tuple(int(x) if x.isdigit() else 0 for x in re.split(r"[.-]", body))

    return newest(found, key=lambda p: (ver_key(p), p))


def forge_jars():
    """Forge's jars for ForgePreLaunch's compile classpath: the universal jar (the @Mod annotation's home on older
    Forge) and javafmllanguage - where Forge 1.21+'s modular split MOVED the annotations (net.minecraftforge.fml.common.Mod
    lives in javafmllanguage's jar there; the universal jar carries the coremods and game content only). The toolchain
    copies and the test tree's (env_setup.js forge)."""
    found = glob.glob(os.path.join(TOOLCHAIN, "forge-universal*.jar"))
    found += glob.glob(os.path.join(HOME, "build", "mc1211", "libraries", "net", "minecraftforge", "forge", "*", "forge-*-universal.jar"))
    found += glob.glob(os.path.join(TOOLCHAIN, "javafmllanguage*.jar"))
    found += glob.glob(os.path.join(HOME, "build", "mc1211", "libraries", "net", "minecraftforge", "javafmllanguage", "*", "*.jar"))
    return found


def neoforge_loader_jars():
    """NeoForge's jars for NeoForgePreLaunch's compile classpath: the fancymodloader loader jar (net.neoforged.
    fml.common.Mod - the annotation NeoForge 21.x AND 26.x's loader discover @Mod by; the loader jar ships NO
    net.minecraftforge annotation, which is why the 26.x game skipped the Forge-only jar) and mergetool's api jars
    (the Dist annotation's type, net.neoforged.api.distmarker.Dist). The CurseForge install's libraries and the
    toolchain / test-tree copies.

    The loader jar is picked by its Mod.class's CLASS-FILE VERSION, oldest readable first: the 26.x loaders (11.x,
    13.x) are compiled for Java 25 (class file 69) and a JDK 21 javac cannot read them, while loader-4.0.45 (the
    NeoForge 21.x era, Java 21, class file 65) carries the SAME annotation - same FQCN, same value() member - and
    an annotation resolves BY NAME at runtime, so compiling against the oldest readable jar's copy works on every
    loader that runs the jar (a Java 25 JVM reads a 65 annotation fine)."""
    roots = [os.path.join(HOME, "build", "toolchain"),
             os.path.join(HOME, "build", "mc1211", "libraries"),
             os.path.join(MC, "libraries")]
    cf = "C:/Users/Desktop/curseforge/minecraft/Install/libraries"
    if os.path.isdir(cf):
        roots.append(os.path.join(cf, "net", "neoforged"))
        roots.append(os.path.join(cf, "net", "neoforged", "mergetool"))
    found = []
    for root in roots:
        found += glob.glob(os.path.join(root, "fancymodloader", "loader", "*", "loader-*.jar"))
        found += glob.glob(os.path.join(root, "mergetool", "*", "mergetool-*-api.jar"))

    def mod_major(path):
        try:
            with zipfile.ZipFile(path) as z:
                d = z.read("net/neoforged/fml/common/Mod.class")
            return struct.unpack_from(">H", d, 6)[0]
        except Exception:
            return 999

    loaders = [p for p in found if os.path.basename(p).startswith("loader-")]
    apis = [p for p in found if not os.path.basename(p).startswith("loader-")]
    out = []
    if loaders:
        out.append(min(loaders, key=lambda p: (mod_major(p), p)))
    out += apis
    return out


def lwjgl_jars():
    """LWJGL's jars for the render module's compile classpath (src/mimicengine/render/: GLUtil, PostChain,
    EngineScene and RenderTest touch org.lwjgl.opengl / org.lwjgl.glfw). MC 1.21.1 bundles LWJGL 3.3.3; the
    CurseForge install's libraries are searched first, then the launcher's, the test tree's and the toolchain's.
    An empty list means no LWJGL is findable anywhere: the render module's GL classes are dropped from the
    build (they draw nothing on their own - RenderTest is the harness) and RenderSettings (pure Java, what
    ShaderTranslation's pack feed writes) still compiles and ships."""
    names = ["lwjgl", "lwjgl-glfw", "lwjgl-opengl", "lwjgl-jemalloc"]
    roots = ["C:/Users/Desktop/curseforge/minecraft/Install/libraries",
             os.path.join(MC, "libraries"),
             os.path.join(HOME, "build", "mc1211", "libraries"),
             TOOLCHAIN]
    seen, found = set(), []
    for root in roots:
        for name in names:
            for p in glob.glob(os.path.join(root, "org", "lwjgl", name, "*", "%s-*.jar" % name)):
                base = os.path.basename(p)
                if base in seen:
                    continue
                seen.add(base)
                found.append(p)
    return found


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def _ver_key(name):
    """A jar file name's version as a sortable tuple: 1.21.1 -> (1, 21, 1, 9999, ...), 26.4-snapshot-3 -> (26, 4, 0, 0, 3, 9999).
    Missing parts sort as a huge number, so a release sorts AFTER the pre-releases of the same number: 26.4 > 26.4-snapshot-3
    (a bare tuple's prefix rule would rank the release BELOW its own snapshots), 1.21.1 > 1.21.1-pre."""
    body = name[:-4] if name.lower().endswith(".jar") else name
    parts = tuple(int(x) if x.isdigit() else 0 for x in re.split(r"[.-]", body))
    return parts + (9999,) * (6 - len(parts)) if len(parts) < 6 else parts


def zip_directory(path):
    """A zip as (blob, {name: (method, compressed size, local-header offset)}): the central directory, walked from the
    end-of-central-directory record (a forward signature scan desyncs on signature bytes inside compressed data)."""
    with open(path, "rb") as f:
        blob = f.read()
    e = blob.rfind(b"PK\x05\x06")
    if e < 0:
        sys.exit("%s: no zip end-of-central-directory record" % path)
    count = struct.unpack_from("<H", blob, e + 10)[0]
    i = struct.unpack_from("<I", blob, e + 16)[0]
    out = {}
    for _ in range(count):
        if blob[i:i + 4] != b"PK\x01\x02":
            break
        method = struct.unpack_from("<H", blob, i + 10)[0]
        csize = struct.unpack_from("<I", blob, i + 20)[0]
        n, x, c = struct.unpack_from("<HHH", blob, i + 28)
        name = blob[i + 46:i + 46 + n].decode("utf-8")
        out[name] = (method, csize, struct.unpack_from("<I", blob, i + 42)[0])
        i += 46 + n + x + c
    return blob, out


def zip_entry(blob, method, csize, lho):
    """One entry's bytes: raw when stored, raw-deflate when the directory says deflated."""
    n, x = struct.unpack_from("<HH", blob, lho + 26)
    start = lho + 30 + n + x
    raw = blob[start:start + csize]
    return raw if method == 0 else zlib.decompress(raw, -15)


def patch_jar(stage):
    """not-a-mimic-engine/patch.jar: EVERY 26.4 jar assets/ and data/ path, overwriting. The exe is a 26.4 program; on a
    1.21.1 game the shared paths carry the OLD format - a 1.21.1 biome JSON's decimal colours read as a 26.4 hex, a
    noise setting's missing material_rule - and the exe stops on the first one it cannot read, so the patch carries the
    26.4 content of EVERY shared path, not only the newer-only ones (the GUI sprite set, the item-model JSONs that
    replaced models/item, the redesigned biome JSONs). Launch.augment() copies the game's jar's entries into one jar -
    a patch-held path is skipped and the 26.4 file written in its place - and starts the exe with that
    (src/mimicengine/Launch.java). Skipped when either jar is not findable: the mod then runs the game's jar as it is,
    which is right on a real 26.4 game - its jar already has every patched path, in its own 26.4 content."""
    newer = newest(glob.glob(os.path.join(MC, "versions", "26.4*", "*.jar"))
                   + glob.glob(os.path.join(HOME, "build", "mc1211", "versions", "26.4*", "*.jar")),
                   key=lambda p: (_ver_key(os.path.basename(p)), p))
    # the older jar the patch is computed against, and only ever to count: 1.21.1 preferred (the backport's target,
    # what the test profiles run); else the OLDEST 1.21.x findable. The patch set is every 26.4 content path whether
    # the older jar has it or not - the runtime skips the game jar's entries the patch holds, overwriting - so the
    # count only feeds the log line and the "already patched" check below.
    olds = sorted(glob.glob(os.path.join(HOME, "build", "mc1211", "versions", "1.21*", "*.jar"))
                  + glob.glob(os.path.join(MC, "versions", "1.21*", "*.jar")),
                  key=lambda p: (_ver_key(os.path.basename(p)), p))
    older = next((p for p in olds if _ver_key(os.path.basename(p))[:3] == (1, 21, 1)), olds[0] if olds else None)
    if not newer or not older:
        print("no patch set staged: %s" % ("no 26.4 jar found" if not newer else "no 1.21.x jar found"))
        return 0
    new_blob, new_dir = zip_directory(newer)
    _, old_dir = zip_directory(older)
    all_paths = sorted(n for n in new_dir.keys()
                       if (n.startswith("assets/") or n.startswith("data/")) and not n.endswith("/"))
    if not all_paths:
        print("the 26.4 jar holds no content path: no patch set staged")
        return 0
    shared = len(new_dir.keys() & old_dir.keys())
    path = os.path.join(stage, "not-a-mimic-engine", "patch.jar")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    total = 0
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for name in all_paths:
            method, csize, lho = new_dir[name]
            data = zip_entry(new_blob, method, csize, lho)
            total += len(data)
            z.writestr(name, data)
    print("patch set: %d 26.4 content paths (%.1f MB) staged as not-a-mimic-engine/patch.jar (%.1f MB): %s over %s"
          " (%d paths a %s jar already has - the runtime overwrites them)"
          % (len(all_paths), total / 1e6, os.path.getsize(path) / 1e6, os.path.basename(newer), os.path.basename(older),
             shared, os.path.basename(older)))
    return len(all_paths)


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

    # the Java half: every loader API the entry classes touch on the compile classpath - Fabric Loader's jar for
    # PreLaunch, Forge's universal + javafmllanguage jars for ForgePreLaunch's @Mod, NeoForge's fancymodloader +
    # mergetool api jars for NeoForgePreLaunch's @Mod (each class is referenced only from its own loader's
    # metadata, so no game ever loads another's class). Without a loader's jars its twin is skipped.
    sources = glob.glob(os.path.join(ROOT, "src", "**", "*.java"), recursive=True)
    cp = loader_jar()
    forge = forge_jars()
    if forge:
        cp += os.pathsep + os.pathsep.join(forge)
    else:
        sources = [s for s in sources if os.path.basename(s) != "ForgePreLaunch.java"]
        print("no Forge jars: building the Fabric twin only")
    neoforge = neoforge_loader_jars()
    if neoforge:
        cp += os.pathsep + os.pathsep.join(neoforge)
    else:
        sources = [s for s in sources if os.path.basename(s) != "NeoForgePreLaunch.java"]
        print("no NeoForge loader jars: building the Forge twin too, skipping the NeoForge twin")
    # the render module (src/mimicengine/render/): GLUtil, PostChain, EngineScene and RenderTest compile against
    # LWJGL (MC 1.21.1's bundled 3.3.3). Without a findable LWJGL the four GL classes are dropped - RenderSettings
    # is pure Java and ShaderTranslation's pack feed needs it, so it always ships.
    lw = lwjgl_jars()
    if lw:
        cp += os.pathsep + os.pathsep.join(lw)
    else:
        sources = [s for s in sources
                   if os.path.basename(s) not in ("GLUtil.java", "PostChain.java", "EngineScene.java", "RenderTest.java")]
        print("no LWJGL jars: the render module's GL classes are dropped from the build (RenderSettings stays)")
    # --release 17: the mod's classes run on Java 17 (Forge 47 / MC 1.20.1), 21 (Forge 52 / MC 1.21.1) and 25
    # (NeoForge 26.x) alike - the code touches no API newer than 17.
    cmd = [javac(), "--release", "17", "-Xlint:all", "-cp", cp, "-d", classes] + sources
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit("javac failed:\n" + r.stdout + r.stderr)
    if r.stderr.strip():
        print(r.stderr.strip())

    # the staging tree: the classes, fabric.mod.json stamped, the icon it names, the program under not-a-mimic-engine/bin/
    shutil.copytree(classes, stage, dirs_exist_ok=True)
    manifest_json = open(os.path.join(ROOT, "fabric.mod.json"), encoding="utf-8").read().replace("${version}", ver)
    open(os.path.join(stage, "fabric.mod.json"), "w", encoding="utf-8", newline="\n").write(manifest_json)
    # the Forge twin: META-INF/mods.toml, stamped the same way. One jar, every loader - Fabric reads fabric.mod.json,
    # Forge 47/52 reads META-INF/mods.toml, NeoForge 21.x/26.x reads META-INF/neoforge.mods.toml (and its loader
    # classifies a bare-mods.toml jar as "a Forge mod" and skips it), and the classes they name
    # (mimicengine.PreLaunch / ForgePreLaunch / NeoForgePreLaunch) are the same program launch.
    os.makedirs(os.path.join(stage, "META-INF"), exist_ok=True)
    # The jar manifest: LoaderUseMetadata tells the 26.x loaders (11/13) to skip the legacy mods.toml path and use
    # their new-style parser (which reads neoforge.mods.toml and never throws on a missing modLoader), and ModSide
    # CLIENT keeps the mod out of dedicated-server scans. Loader 4.0.45 (NeoForge 21.x) ignores both keys but
    # still needs modLoader/loaderVersion IN neoforge.mods.toml - which is now there.
    manifest = ("Manifest-Version: 1.0\r\n"
                "Implementation-Title: Not-A-Mimic-Engine\r\n"
                "Implementation-Version: %s\r\n"
                "ModSide: CLIENT\r\n"
                "LoaderUseMetadata: true\r\n"
                "\r\n" % ver)
    open(os.path.join(stage, "META-INF", "MANIFEST.MF"), "w", encoding="utf-8", newline="").write(manifest)
    if os.path.isfile(FORGE_TOML):
        toml = open(FORGE_TOML, encoding="utf-8").read().replace("${version}", ver)
        open(os.path.join(stage, "META-INF", "mods.toml"), "w", encoding="utf-8", newline="\n").write(toml)
    if os.path.isfile(NEOFORGE_TOML):
        toml = open(NEOFORGE_TOML, encoding="utf-8").read().replace("${version}", ver)
        open(os.path.join(stage, "META-INF", "neoforge.mods.toml"), "w", encoding="utf-8", newline="\n").write(toml)
    icon = os.path.join(ROOT, "icon.png")
    if not os.path.isfile(icon):
        sys.exit("no icon.png: the program's export puts the exe's own icon beside it")
    os.makedirs(os.path.join(stage, "assets", "not-a-mimic-engine"))
    shutil.copy2(icon, os.path.join(stage, "assets", "not-a-mimic-engine", "icon.png"))
    shutil.copytree(PROGRAM, os.path.join(stage, "not-a-mimic-engine", "bin"))
    patched = patch_jar(stage)

    # the jar
    jar = os.path.join(out, "not-a-mimic-engine-%s.jar" % ver)
    if os.path.exists(jar):
        os.remove(jar)
    with zipfile.ZipFile(jar, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for dirpath, _, names in os.walk(stage):
            for name in sorted(names):
                path = os.path.join(dirpath, name)
                z.write(path, os.path.relpath(path, stage).replace("\\", "/"))
    print("built %s (%.1f MB): Not-A-Mimic-Engine %s, %d program files%s, loader %s%s%s%s" % (
        jar, os.path.getsize(jar) / 1e6, ver, files,
        ", %d patch paths" % patched if patched else "", os.path.basename(loader_jar()),
        ", + META-INF/mods.toml (Forge)" if os.path.isfile(os.path.join(stage, "META-INF", "mods.toml")) else "",
        ", + META-INF/neoforge.mods.toml (NeoForge)" if os.path.isfile(os.path.join(stage, "META-INF", "neoforge.mods.toml")) else "",
        ", + MANIFEST.MF (ModSide/LoaderUseMetadata)"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
