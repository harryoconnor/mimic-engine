"""probe_neoforge.py : the integration surface for a from-scratch JVM renderer.
(a) NeoForge 21.1 render events in the neoforge unified jar (RenderLevelEvent & friends, stages, Replace?)
(b) mixin annotation processor availability (META-INF/services in the mixin jar)
(c) the game jar's render classes we'd mixin (LevelRenderer, GameRenderer, RenderSystem, MultiPlayerGameMode...)
(d) AU Sodium/Iris/Colorwheel/Flywheel versions (delegate candidates)
(e) build/toolchain contents (confirm empty) + any VS/BuildTools
(f) what assets the exe/game expose for textures (asset index 17)"""
import json, re, zipfile, pathlib, shutil, collections

INSTALL = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Install")
MC = pathlib.Path(r"C:\Users\Desktop\Desktop\build\mc1211")
AU = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]")

# (a) NeoForge render events
nf = INSTALL / "versions" / "neoforge-21.1.268" / "neoforge-21.1.268.jar"
print("=== (a) neoforge jar:", nf.exists(), nf)
if nf.exists():
    zf = zipfile.ZipFile(nf)
    names = zf.namelist()
    ev = [n for n in names if "/client/event/" in n and n.endswith(".class") and re.search(r"Render|Level|Frame|World", n)]
    print("  render-ish client events:")
    for n in sorted(ev)[:80]:
        print("    ", n.replace("/", "."))
    # stages / inner classes
    stages = [n for n in names if "RenderLevelEvent" in n or "RenderBlockEvent" in n or "RenderHandEvent" in n]
    print("  RenderLevel/Block/Hand inner classes:")
    for n in sorted(stages)[:60]:
        print("    ", n.replace("/", "."))
    zf.close()

# (b) mixin AP
print("\n=== (b) mixin annotation processor ===")
for m in (INSTALL / "libraries" / "org" / "spongepowered" / "mixin", MC / "libraries" / "org" / "spongepowered" / "mixin"):
    if not m.exists():
        continue
    for jar in m.rglob("mixin-*.jar"):
        try:
            zf = zipfile.ZipFile(jar)
            svc = [n for n in zf.namelist() if "META-INF/services" in n]
            has_ap = any("javax.annotation.processing.Processor" in n for n in svc)
            print(f"  {jar}: services={svc} AP={has_ap}")
            if has_ap:
                for n in svc:
                    if "Processor" in n:
                        print("     processor:", zf.read(n).decode().strip()[:200])
            zf.close()
        except Exception as e:
            print(f"  {jar}: err {e}")

# (c) game render classes (mixin targets)
print("\n=== (c) game-jar render classes (mixin targets) ===")
gamejars = []
for v in (MC / "versions" / "1.21.1", nf.parent):
    if v.exists():
        for j in v.glob("*.jar"):
            if j.stat().st_size > 4_000_000:
                gamejars.append(j)
for j in gamejars[:3]:
    try:
        zf = zipfile.ZipFile(j)
        targets = [n for n in zf.namelist() if re.search(r"(LevelRenderer|GameRenderer|RenderSystem|ChunkRenderDispatcher|VertexConsumer|MultiPlayerGameMode|LevelRendererAccess)\.class$", n)]
        print(f"  [{j.name}] ({j.stat().st_size//1000000}MB):")
        for n in sorted(set(targets))[:30]:
            print("    ", n)
        zf.close()
    except Exception as e:
        print(f"  [{j.name}] err {e}")

# (d) AU delegate candidates
print("\n=== (d) AU render-mod versions ===")
mods = AU / "mods"
for p in sorted(mods.glob("*.jar")):
    low = p.name.lower()
    if re.match(r"^(sodium|iris|colorwheel|flywheel|oculus|embeddium|canvas|voyager|indium|replaymod|entityculling)", low):
        print("  ", p.name)

# (e) toolchain
print("\n=== (e) toolchain ===")
tc = pathlib.Path(r"C:\Users\Desktop\Desktop\build\toolchain")
print("  build/toolchain exists:", tc.exists())
if tc.exists():
    for p in sorted(tc.rglob("*"))[:40]:
        print("    ", p.relative_to(tc), "(dir)" if p.is_dir() else f"({p.stat().st_size})")
for cand in (r"C:\Program Files\Microsoft Visual Studio", r"C:\Program Files (x86)\Microsoft Visual Studio",
             r"C:\BuildTools", r"C:\Program Files\CMake", r"C:\Program Files\ninja"):
    c = pathlib.Path(cand)
    print(f"  {cand}: {c.exists()}")
for exe in ("cl.exe", "cmake.exe", "ninja.exe", "clang.exe", "gcc.exe", "link.exe"):
    print(f"  PATH {exe}: {shutil.which(exe)}")

# (f) asset index
print("\n=== (f) asset index ===")
ai = MC / "assets" / "indexes"
if ai.exists():
    for p in sorted(ai.glob("*.json")):
        print("  ", p.name)
# also the game's own assets dir
for ad in (MC / "assets", INSTALL / "assets"):
    if ad.exists():
        print(f"  assets dir {ad}: {sum(1 for _ in ad.rglob('*'))} entries")