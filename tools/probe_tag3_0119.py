import zipfile, glob, os, re, time

COMBO = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo"
REPO = r"C:\Users\Desktop\Desktop\mimic-engine"

# 1) 26.4 tag body format from patch.jar
pz = zipfile.ZipFile(os.path.join(REPO, r"build\stage\not-a-mimic-engine\patch.jar"))
pn = pz.namelist()
for n in ["data/minecraft/tags/item/planks.json", "data/minecraft/tags/item/trimmable_armor.json",
          "data/minecraft/tags/item/beacon_payment_items.json"]:
    if n in pn:
        print("== patch %s ==" % n)
        print(pz.read(n).decode("utf-8", "replace")[:400])
# a tag with object values in 26.4? count formats
obj_vals = 0; str_vals = 0
for n in pn:
    if n.startswith("data/minecraft/tags/item/") and n.endswith(".json"):
        b = pz.read(n).decode("utf-8", "replace")
        if '"required"' in b or '{"id"' in b:
            obj_vals += 1
        elif '"values"' in b:
            str_vals += 1
print("patch item tags: object-value=%d string-value=%d" % (obj_vals, str_vals))
# 26.4 recipe ingredient format sample (smithing)
for n in pn:
    if n.startswith("data/minecraft/recipe/") and "smithing" in n:
        print("== patch recipe %s ==" % n)
        print(pz.read(n).decode("utf-8", "replace")[:500])
        break

# 2) mod-side tag bodies in augmented jar
AUG = os.path.join(COMBO, "not-a-mimic-engine", "game-augmented.jar")
az = zipfile.ZipFile(AUG)
for n in ["data/allthewizardgear/tags/item/base_wizard_boots.json",
          "data/c/tags/item/ingots/allthemodium.json",
          "data/allthewizardgear/tags/item/allthemodium_smithing.json",
          "data/minecraft/recipe/allthemodium_mage_boots_smithing.json"]:
    if n in az.namelist():
        print("\n== aug %s ==" % n)
        print(az.read(n).decode("utf-8", "replace")[:500])
    else:
        print("\n== aug %s == MISSING" % n)

# 3) does the item allthemodium:allthemodium_upgrade_smithing_template exist?
hits = [n for n in az.namelist() if "upgrade_smithing_template" in n]
print("\n== aug entries w/ upgrade_smithing_template (%d) ==" % len(hits))
for n in hits[:20]:
    print("  ", n)
# allthemodium mod jar: does it define that item?
amj = os.path.join(COMBO, "mods", "allthemodium-3.2.1_mc_1.21.1.jar")
if os.path.exists(amj):
    mz = zipfile.ZipFile(amj)
    mn = [n for n in mz.namelist() if "smithing_template" in n or "upgrade" in n.lower()]
    print("\n== allthemodium jar w/ smithing_template|upgrade (%d) ==" % len(mn))
    for n in mn[:25]:
        print("  ", n)

# 4) exe strings (full section)
exe = os.path.join(COMBO, "mimic-engine", "bin", "MimicEngine.exe")
print("\nexe:", exe, os.path.getsize(exe))
with open(exe, "rb") as f:
    blob = f.read()
for pat in [b"not a item tag", b"not a %s tag", b"tags/item", b"recipes were not read",
            b"item tag in the jar"]:
    idxs = [m.start() for m in re.finditer(re.escape(pat), blob)]
    print("\n-- %r: %d hits" % (pat, len(idxs)))
    for i in idxs[:6]:
        s = max(0, i - 100); e = min(len(blob), i + 150)
        txt = "".join(chr(c) if 32 <= c < 127 else "." for c in blob[s:e])
        print("   @%d: %s" % (i, txt))

# 5) logs: 20:42 harness (repo logs/latest.log) + 20:49 CF (instance logs/latest.log)
for tagp, p in [("HARNESS-2042", os.path.join(REPO, "logs", "latest.log")),
                ("CF-2049", os.path.join(COMBO, "logs", "latest.log"))]:
    print("\n===== %s %s (%s) =====" % (tagp, p, os.path.getsize(p) if os.path.exists(p) else "MISSING"))
    if os.path.exists(p):
        with open(p, "rb") as f:
            data = f.read()
        try:
            txt = data.decode("utf-8")
        except UnicodeDecodeError:
            txt = data.decode("utf-16-le", "replace")
        lines = txt.splitlines()
        keep = [l for l in lines if re.search(r"recipe|tag|FATAL|fatal|not read|mobs|models|textures|title|exit|Exit|EXIT|handover|Handover|shader|water-vision|render-distance|disable-multiplayer|test", l, re.I)]
        print("total lines:", len(lines), "kept:", len(keep))
        for l in keep[:80]:
            print("  ", l[:240])

# 6) crash txt 432B
print("\n== crash reports ==")
for p in sorted(glob.glob(os.path.join(COMBO, "crash-reports", "*.txt"))):
    print(" ", os.path.basename(p), os.path.getsize(p), time.strftime("%m-%d %H:%M:%S", time.localtime(os.path.getmtime(p))))
newest = max(glob.glob(os.path.join(COMBO, "crash-reports", "*.txt")), key=os.path.getmtime)
with open(newest, "rb") as f:
    print("--- newest: %s ---" % os.path.basename(newest))
    print(f.read().decode("utf-8", "replace")[:1500])