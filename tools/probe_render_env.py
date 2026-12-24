"""probe_render_env.py : what a from-scratch JVM renderer gets for free -
(a) NeoForge 21.1 render events (RenderLevelEvent and friends: stages, Replace?),
(b) the mixin annotation processor + refmap tooling in the libraries,
(c) LWJGL jars on the game classpath (what GL version/API surface),
(d) a C++ toolchain under Desktop/build/toolchain (the from-scratch-in-C++ option),
(e) Fabric-side equivalents if we ever want them."""
import json, os, re, zipfile, pathlib

MC = pathlib.Path(r"C:\Users\Desktop\Desktop\build\mc1211")
INSTALL = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Install")

def list_jar_classes(jar, rx, limit=40):
    p = re.compile(rx)
    out = []
    try:
        zf = zipfile.ZipFile(jar)
        for n in zf.namelist():
            if n.endswith(".class") and p.search(n.replace("/", ".")):
                out.append(n.replace("/", "."))
        zf.close()
    except Exception as e:
        out = [f"<err {e}>"]
    return out[:limit]

# (a) NeoForge render events
neoforge = None
for v in sorted((INSTALL / "versions").glob("neoforge-21.1.*")):
    neoforge = v
print("=== neoforge version dir:", neoforge)
if neoforge:
    j = json.loads((neoforge / (neoforge.name + ".json")).read_text(encoding="utf-8"))
    libs = [l["name"] for l in j.get("libraries", []) if "neoforge" in l["name"].lower() or "fancymodloader" in l["name"].lower() or "mixin" in l["name"].lower()]
    print("neoforge/mixin libs:", libs)
    for name in libs:
        for root in (INSTALL, MC):
            cand = root / "libraries" / pathlib.Path(*name.split(":")[0].split("."), name.split(":")[1], name.split(":")[2], name.split(":")[1] + "-" + name.split(":")[2] + ".jar")
            if cand.exists():
                hits = list_jar_classes(cand, r"(RenderLevel|RenderBlock|RenderHand|RenderGui|RenderPlayer|RenderLiving|LevelRender|RenderFrame|RenderBlockEntity).*Event|event.*render")
                if hits:
                    print(f"\n  [{cand.name}] render-ish event classes:")
                    for h in hits:
                        print("    ", h)
                break

# (b) mixin AP + refmap in libraries
print("\n=== mixin / mixin AP jars anywhere in the libraries ===")
for root in (INSTALL / "libraries", MC / "libraries"):
    if not root.exists():
        continue
    for p in sorted(root.rglob("mixin*.jar")):
        print(f"  {p}")
    for p in sorted(root.rglob("*refmap*.jar")):
        print(f"  {p}")

# (c) LWJGL on the classpath
print("\n=== LWJGL jars (game classpath surface) ===")
vanilla = json.loads((MC / "versions" / "1.21.1" / "1.21.1.json").read_text(encoding="utf-8"))
for l in vanilla.get("libraries", []):
    if "lwjgl" in l["name"].lower():
        print("  ", l["name"])

# (d) C++ toolchain
print("\n=== Desktop/build/toolchain ===")
tc = pathlib.Path(r"C:\Users\Desktop\Desktop\build\toolchain")
if tc.exists():
    for p in sorted(tc.rglob("*")):
        if p.is_file() and p.suffix.lower() in (".exe", ".bat", ".cmd", ""):
            print(f"  {p.relative_to(tc)}  ({p.stat().st_size})")
else:
    print("  (none)")
for exe in ("cl.exe", "clang.exe", "gcc.exe", "g++.exe", "cmake.exe", "ninja.exe"):
    import shutil
    w = shutil.which(exe)
    print(f"  PATH {exe}: {w}")

# (e) what the AU instance itself ships (mixin via neoform? connector?)
print("\n=== AU mods: mixin/connector presence ===")
au = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\mods")
for p in sorted(au.glob("*.jar")):
    low = p.name.lower()
    if "mixin" in low or "connector" in low or "sinytra" in low:
        print("  ", p.name)