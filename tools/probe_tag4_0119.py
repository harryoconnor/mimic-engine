import zipfile, glob, os, re, time

COMBO = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo"
REPO = r"C:\Users\Desktop\Desktop\mimic-engine"

# 1) object-value tag files in augmented jar
AUG = os.path.join(COMBO, "not-a-mimic-engine", "game-augmented.jar")
az = zipfile.ZipFile(AUG)
tagfiles = [n for n in az.namelist() if "/tags/" in n and n.endswith(".json")]
objtags = []
for n in tagfiles:
    try:
        b = az.read(n)
    except Exception:
        continue
    if b'"required"' in b or b'"id"' in b:
        # crude: object values appear as {"required":... or {"id":...
        if re.search(rb'\{\s*"id"\s*:', b) or re.search(rb'"required"\s*:', b):
            objtags.append(n)
print("== tag files: %d total, %d with object values ==" % (len(tagfiles), len(objtags)))
for n in objtags[:60]:
    print("  ", n)
if len(objtags) > 60:
    print("   ... +%d more" % (len(objtags) - 60))

# 2) the other two smithing tags
for n in ["data/allthewizardgear/tags/item/unobtainium_smithing.json",
          "data/allthewizardgear/tags/item/vibranium_smithing.json"]:
    if n in az.namelist():
        print("\n== %s ==" % n)
        print(az.read(n).decode("utf-8", "replace")[:400])

# 3) patch tags: replace key? object values? smithing type ids in 26.4
pz = zipfile.ZipFile(os.path.join(REPO, r"build\stage\not-a-mimic-engine\patch.jar"))
pn = pz.namelist()
rep = 0; obj = 0
for n in pn:
    if "/tags/" in n and n.endswith(".json"):
        b = pz.read(n)
        if b'"replace"' in b: rep += 1
        if re.search(rb'\{\s*"id"\s*:', b): obj += 1
print("\n== patch tags: %d total, replace-key=%d, object-id-values=%d ==" %
      (sum(1 for n in pn if "/tags/" in n and n.endswith(".json")), rep, obj))
# 26.4 smithing recipe type id
for n in pn:
    if n.startswith("data/minecraft/recipe/") and "smithing" in n and "template" not in n:
        b = pz.read(n).decode("utf-8", "replace")
        m = re.search(r'"type"\s*:\s*"([^"]+)"', b)
        print("26.4 smithing recipe %s -> type %s" % (n, m.group(1) if m else "?"))
        if "transform" in (m.group(1) if m else ""):
            print(b[:400])
        break
# any smithing_transform in patch at all?
st = 0
for n in pn:
    if n.startswith("data/minecraft/recipe/") and n.endswith(".json"):
        if b"smithing_transform" in pz.read(n):
            st += 1
print("patch recipes w/ smithing_transform type:", st)

# 4) engine logs
print("\n== Combo/mimic-engine/logs ==")
d = os.path.join(COMBO, "mimic-engine", "logs")
if os.path.isdir(d):
    for p in sorted(glob.glob(os.path.join(d, "*"))):
        print("  ", os.path.basename(p), os.path.getsize(p), time.strftime("%m-%d %H:%M:%S", time.localtime(os.path.getmtime(p))))
    latest = os.path.join(d, "latest.txt")
    if os.path.exists(latest):
        with open(latest, "rb") as f:
            t = f.read().decode("utf-8", "replace")
        print("---- latest.txt tail ----")
        for l in t.splitlines()[-60:]:
            print("  ", l[:220])
else:
    print("  (no dir)")

# 5) crash reports
print("\n== crash-reports ==")
for p in sorted(glob.glob(os.path.join(COMBO, "crash-reports", "*"))):
    print("  ", os.path.basename(p), os.path.getsize(p), time.strftime("%m-%d %H:%M:%S", time.localtime(os.path.getmtime(p))))
for p in sorted(glob.glob(os.path.join(COMBO, "crash-reports", "*.txt"))):
    print("---- %s ----" % os.path.basename(p))
    with open(p, "rb") as f:
        print(f.read().decode("utf-8", "replace")[:900])

# 6) tails of both JVM logs
for tagp, p in [("HARNESS-2042", os.path.join(REPO, "logs", "latest.log")),
                ("CF-2049", os.path.join(COMBO, "logs", "latest.log"))]:
    print("\n===== %s tail =====" % tagp)
    with open(p, "rb") as f:
        t = f.read().decode("utf-8", "replace")
    lines = t.splitlines()
    for l in lines[-45:]:
        print("  ", l[:230])

# 7) exe strings: tag path construction + required awareness
exe = os.path.join(COMBO, "mimic-engine", "bin", "MimicEngine.exe")
with open(exe, "rb") as f:
    blob = f.read()
for pat in [b"/tags/item/", b"%s/tags/", b"tags/%s/", b'"required"', b"required",
            b"data/%s/tags", b"smithing_transform", b"not an enchantment tag"]:
    idxs = [m.start() for m in re.finditer(re.escape(pat), blob)]
    print("\n-- exe %r: %d hits" % (pat, len(idxs)))
    for i in idxs[:5]:
        s = max(0, i - 80); e = min(len(blob), i + 120)
        txt = "".join(chr(c) if 32 <= c < 127 else "." for c in blob[s:e])
        print("   @%d: %s" % (i, txt))