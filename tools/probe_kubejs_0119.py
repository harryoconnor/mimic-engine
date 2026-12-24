import zipfile, os, glob, re, subprocess, sys

INST = r"C:\Users\Desktop\curseforge\minecraft\Instances"
COMBO = os.path.join(INST, "Combo")
MODS = os.path.join(COMBO, "mods")

def strings(b, minlen=4):
    out = []
    cur = bytearray()
    for c in b:
        if 32 <= c < 127:
            cur.append(c)
        else:
            if len(cur) >= minlen:
                out.append(cur.decode())
            cur = bytearray()
    if len(cur) >= minlen:
        out.append(cur.decode())
    return out

kj = glob.glob(os.path.join(MODS, "kubejs*.jar"))
gal = glob.glob(os.path.join(MODS, "*alosphere*.jar"))
print("kubejs jars:", kj)
print("galosphere jars:", gal)

z = zipfile.ZipFile(kj[0])
names = z.namelist()

# 1. event class FQCNs
rel = [n for n in names if re.search(r"(RecipeViewerEvents|ItemEvents|JEIEvents|WorldgenEvents)(\$[\w]+)?\.class$", n)]
print("\n== event classes ==")
for n in rel:
    print("  ", n)

# 2. strings of RecipeViewerEvents + ItemEvents (methods/descriptors)
for n in rel:
    base = n.split("$")[0]
    if not (base.endswith("RecipeViewerEvents.class") or base.endswith("ItemEvents.class")):
        continue
    print("\n== strings:", n, "==")
    for s in strings(z.read(n)):
        print("   ", s)

# 3. jar-wide: which tag folders does KubeJS 2101 support? (biome_modifier etc.)
print("\n== jar-wide 'biome_modifier' / 'worldgen' hits ==")
for n in names:
    if n.endswith(".class"):
        b = z.read(n)
        if b"biome_modifier" in b or b"worldgen" in b:
            hits = [s for s in strings(b) if "biome_modifier" in s or ("worldgen" in s and len(s) < 80)]
            print("  ", n)
            for h in hits[:10]:
                print("       ", h)

# 4. Galosphere worldgen entries
if gal:
    gz = zipfile.ZipFile(gal[0])
    gn = gz.namelist()
    bm = [n for n in gn if ("biome_modifier" in n or "worldgen" in n) and n.endswith(".json")]
    print("\n== galosphere worldgen json entries:", len(bm))
    for n in bm:
        b = gz.read(n).decode("utf-8", "replace")
        if "silver" in b.lower():
            print("==", n)
            print(b[:700])

# 5. ATM10 kubejs scripts
ATM = os.path.join(INST, "All the Mods 10 - ATM10")
KB = os.path.join(ATM, "kubejs")
print("\n== ATM10 kubejs dirs ==")
for sub in ("startup_scripts", "client_scripts", "server_scripts"):
    d = os.path.join(KB, sub)
    if os.path.isdir(d):
        print("--", sub)
        for f in sorted(os.listdir(d)):
            print("   ", f)

for rel in ("client_scripts/tooltips.js", "client_scripts/RecipeViewer.js",
            "startup_scripts/disable_biome_modifier.js", "server_scripts/tags.js"):
    p = os.path.join(KB, rel)
    if os.path.isfile(p):
        print("\n===== ATM10", rel, "=====")
        t = open(p, encoding="utf-8", errors="replace").read()
        print(t[:3500])
        if len(t) > 3500:
            print("... [TRUNCATED, total %d chars]" % len(t))

# 6. ATM10 kubejs jar version (is it same 2101.7.x?)
atmkj = glob.glob(os.path.join(os.path.join(ATM, "mods"), "kubejs*.jar"))
print("\nATM10 kubejs jars:", atmkj)