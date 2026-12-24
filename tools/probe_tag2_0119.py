import zipfile, glob, os, re, sys

COMBO = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo"

# A) find patch.jar candidates
print("== patch.jar candidates ==")
for pat in [r"C:\Users\Desktop\Desktop\mimic-engine\build\**\patch.jar",
            r"C:\Users\Desktop\Desktop\mimic-engine\**\patch.jar"]:
    for p in glob.glob(pat, recursive=True):
        print(" ", p, os.path.getsize(p))

# B) find allthewizardgear mod jar in Combo/mods
print("\n== wizard mod jars ==")
mods = glob.glob(os.path.join(COMBO, "mods", "*.jar"))
for p in mods:
    b = os.path.basename(p).lower()
    if "wizard" in b or "allthemodium" in b or "arcanist" in b:
        print(" ", os.path.basename(p), os.path.getsize(p))

# C) inspect each wizard-ish jar's data entries
for p in mods:
    b = os.path.basename(p).lower()
    if "wizard" not in b:
        continue
    z = zipfile.ZipFile(p)
    ns = z.namelist()
    data = [n for n in ns if n.startswith("data/")]
    print("\n== %s: %d entries, %d data ==" % (os.path.basename(p), len(ns), len(data)))
    for n in data:
        print("  ", n)
    # dump the smithing tag + one recipe if present
    for n in data:
        if "allthemodium_smithing" in n or "mage_boots_smithing" in n:
            print("  ---- %s ----" % n)
            print(z.read(n).decode("utf-8", "replace")[:600])

# D) patch.jar tag/recipe layout (find real path first)
pj = None
for pat in [r"C:\Users\Desktop\Desktop\mimic-engine\build\patch.jar",
            r"C:\Users\Desktop\Desktop\mimic-engine\build\staging\patch.jar",
            r"C:\Users\Desktop\Desktop\mimic-engine\build\**\patch.jar"]:
    g = glob.glob(pat, recursive=True)
    if g:
        pj = g[0]; break
if pj:
    pz = zipfile.ZipFile(pj)
    pn = pz.namelist()
    print("\n== patch.jar %s: %d entries ==" % (pj, len(pn)))
    mc_item_tags = [n for n in pn if n.startswith("data/minecraft/tags/item/")]
    print("minecraft item tags:", len(mc_item_tags), mc_item_tags[:5])
    other_ns = sorted(set(n.split("/")[1] for n in pn if n.startswith("data/") and n.count("/") > 2 and not n.startswith("data/minecraft/")))
    print("non-minecraft data namespaces:", other_ns[:20])
    prec = [n for n in pn if n.startswith("data/minecraft/recipe")]
    print("minecraft recipes in patch:", len(prec), prec[:5])
    # any allthemodium/wizard in patch?
    weird = [n for n in pn if "allthemodium" in n or "wizard" in n]
    print("patch entries w/ allthemodium|wizard:", len(weird), weird[:10])
    if mc_item_tags:
        print("sample tag body:", pz.read(mc_item_tags[0]).decode("utf-8", "replace")[:300])
    if prec:
        print("sample recipe body:", pz.read(prec[0]).decode("utf-8", "replace")[:300])

# E) exe strings around tag/FATAL messages
exe = os.path.join(COMBO, "mimic-engine", "bin", "MimicEngine.exe")
if not os.path.exists(exe):
    exe = r"C:\Users\Desktop\Desktop\mimic-engine\program\bin\MimicEngine.exe"
print("\n== exe strings ==", exe, os.path.getsize(exe) if os.path.exists(exe) else "MISSING")
with open(exe, "rb") as f:
    blob = f.read()
for pat in [b"not a item tag", b"tags/item", b"recipes were not read", b"the trim palette",
            b"disable-multiplayer", b"title-shot", b"--test"]:
    idxs = [m.start() for m in re.finditer(re.escape(pat), blob)]
    print("\n-- %r: %d hits" % (pat, len(idxs)))
    for i in idxs[:8]:
        s = max(0, i - 90); e = min(len(blob), i + 130)
        ctx = blob[s:e]
        txt = "".join(chr(c) if 32 <= c < 127 else "." for c in ctx)
        print("   @%d: %s" % (i, txt))

# F) crash txt 432B + engine logs
print("\n== crash files ==")
for p in glob.glob(os.path.join(COMBO, "crash-reports", "*.txt")):
    print(" ", p, os.path.getsize(p))
print("\n== engine log files ==")
for p in glob.glob(os.path.join(COMBO, "mimic-engine", "logs", "*")) + glob.glob(os.path.join(COMBO, "logs", "*.txt")):
    import time
    print(" ", p, os.path.getsize(p), time.strftime("%H:%M:%S", time.localtime(os.path.getmtime(p))))