import zipfile, os, glob, re

INST = r"C:\Users\Desktop\curseforge\minecraft\Instances"
COMBO = os.path.join(INST, "Combo")
ATM = os.path.join(INST, "All the Mods 10 - ATM10")
VALH = os.path.join(INST, "Valhelsia 6")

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

# ---- 1. main kubejs jar: RecipeViewerEvents + ItemEvents method sets ----
KJ = os.path.join(COMBO, "mods", "kubejs-neoforge-2101.7.2-build.381.jar")
z = zipfile.ZipFile(KJ)
names = z.namelist()

# find event classes by directory listing
ev = [n for n in names if "Events" in n and n.endswith(".class") and "$" not in n]
print("== all *Events.class entries ==")
for n in sorted(ev):
    print("  ", n)

for target in ("RecipeViewerEvents", "ItemEvents"):
    cands = [n for n in ev if n.endswith("/" + target + ".class")]
    for n in cands:
        print("\n===== strings:", n, "=====")
        for s in strings(z.read(n)):
            print("   ", s)

# nested classes of RecipeViewerEvents (event objects)
nested = [n for n in names if "RecipeViewerEvents$" in n and n.endswith(".class")]
print("\n== RecipeViewerEvents nested classes ==")
for n in nested:
    print("  ", n)

# ---- 2. kubejs jar: biome modifier / worldgen support ----
print("\n== kubejs jar: classes mentioning BiomeModifier / worldgen ==")
for n in names:
    if n.endswith(".class"):
        b = z.read(n)
        if b"BiomeModifier" in b or b"biome_modifier" in b:
            print("  ", n)

# ---- 3. ATM10: find disable_biome_modifier.js + any worldgen scripts (recursive) ----
print("\n== ATM10 kubejs recursive: worldgen/biome scripts ==")
AKB = os.path.join(ATM, "kubejs")
for root, dirs, files in os.walk(AKB):
    for f in files:
        if f.endswith(".js"):
            p = os.path.join(root, f)
            rel = os.path.relpath(p, AKB)
            low = rel.lower()
            if "worldgen" in low or "biome" in low or "ore" in low:
                print("  ", rel)

# ---- 4. ATM10 RecipeViewer.js + tooltips.js full ----
for rel in ("client_scripts/RecipeViewer.js", "client_scripts/tooltips.js"):
    p = os.path.join(AKB, rel.replace("/", os.sep))
    if os.path.isfile(p):
        print("\n===== ATM10", rel, "=====")
        t = open(p, encoding="utf-8", errors="replace").read()
        print(t[:4000])
        if len(t) > 4000:
            print("... [TRUNCATED, total %d chars]" % len(t))

# ---- 5. Valhelsia 6: find valhelsia.tooltip.* lang keys ----
print("\n== Valhelsia 6: jars with valhelsia.tooltip keys ==")
VMODS = os.path.join(VALH, "mods")
if os.path.isdir(VMODS):
    for jar in sorted(os.listdir(VMODS)):
        if not jar.endswith(".jar"):
            continue
        try:
            zz = zipfile.ZipFile(os.path.join(VMODS, jar))
        except Exception:
            continue
        for n in zz.namelist():
            if n.endswith(".json") and "/lang/" in n:
                try:
                    b = zz.read(n)
                except Exception:
                    continue
                if b"valhelsia.tooltip" in b:
                    print("  ", jar, "::", n)
                    txt = b.decode("utf-8", "replace")
                    for m in re.finditer(r'"valhelsia\.tooltip[^"]*"\s*:\s*"[^"]*"', txt):
                        print("       ", m.group(0))
        zz.close()
else:
    print("  (no Valhelsia 6 mods dir:", VMODS, ")")

# ---- 6. Combo kubejs/assets structure (can we add lang?) ----
print("\n== Combo kubejs/assets top-level ==")
CA = os.path.join(COMBO, "kubejs", "assets")
if os.path.isdir(CA):
    for d in sorted(os.listdir(CA))[:30]:
        print("  ", d)
    # any lang dirs?
    for root, dirs, files in os.walk(CA):
        if "lang" in dirs:
            print("  LANG DIR:", os.path.relpath(root, CA))