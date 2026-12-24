import zipfile, os, glob, re

INST = r"C:\Users\Desktop\curseforge\minecraft\Instances"
COMBO = os.path.join(INST, "Combo")
ATM = os.path.join(INST, "All the Mods 10 - ATM10")

def strings(b, minlen=3):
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

KJ = os.path.join(COMBO, "mods", "kubejs-neoforge-2101.7.2-build.381.jar")
z = zipfile.ZipFile(KJ)
names = z.namelist()

targets = [
    "dev/latvian/mods/kubejs/item/ModifyItemTooltipsKubeEvent.class",
    "dev/latvian/mods/kubejs/recipe/viewer/AddEntriesKubeEvent.class",
    "dev/latvian/mods/kubejs/recipe/viewer/RemoveEntriesCompletelyKubeEvent.class",
    "dev/latvian/mods/kubejs/recipe/viewer/RemoveEntriesKubeEvent.class",
    "dev/latvian/mods/kubejs/recipe/viewer/RecipeViewerEntryType.class",
]
for t in targets:
    if t in names:
        print("\n===== strings:", t, "=====")
        for s in strings(z.read(t)):
            print("   ", s)
    else:
        print("\n===== MISSING:", t)

# generate data event classes
gen = [n for n in names if "GenerateData" in n or "generate" in n.lower()]
print("\n== generate-data classes ==")
for n in gen:
    print("  ", n)
for n in gen:
    if n.endswith(".class") and "$" not in n:
        print("\n===== strings:", n, "=====")
        for s in strings(z.read(n)):
            print("   ", s)

# ingredient '@' support
ing = [n for n in names if "/ingredient/" in n and n.endswith(".class") and "$" not in n]
print("\n== ingredient classes ==")
for n in ing:
    print("  ", n)
for n in ing:
    b = z.read(n)
    if b"@" in b and ("Ingredient" in n):
        at = [s for s in strings(b) if s.strip() == "@" or s.startswith("@") or "'@'" in s or "namespace" in s.lower()]
        if at:
            print("\n===== @-strings in:", n)
            for s in at[:30]:
                print("   ", s)

# ATM10 biome modifier id list
print("\n== ATM10 disable_biome_modifier_ids.json ==")
p = os.path.join(ATM, "kubejs", "server_scripts", "Tweaks", "disable_biome_modifier_ids.json")
if os.path.isfile(p):
    print(open(p, encoding="utf-8", errors="replace").read()[:3000])
else:
    print("  MISSING:", p)

# Combo valhelsia lang keys
print("\n== Combo valhelsia en_us.json tooltip keys ==")
p2 = os.path.join(COMBO, "kubejs", "assets", "valhelsia", "lang", "en_us.json")
t = open(p2, encoding="utf-8", errors="replace").read()
for m in re.finditer(r'"valhelsia\.tooltip[^"]*"\s*:\s*"[^"]*"', t):
    print("  ", m.group(0))

# '@create' usage anywhere in any pack's scripts?
print("\n== scripts using Ingredient.of('@ or '@mod' ==")
for inst in (COMBO, ATM, os.path.join(INST, "Valhelsia 6"), os.path.join(INST, "All of Create")):
    kb = os.path.join(inst, "kubejs")
    if not os.path.isdir(kb):
        continue
    for root, dirs, files in os.walk(kb):
        for f in files:
            if f.endswith(".js"):
                p = os.path.join(root, f)
                try:
                    t = open(p, encoding="utf-8", errors="replace").read()
                except Exception:
                    continue
                if "@create" in t or re.search(r"Ingredient\.of\('@", t) or re.search(r"of\(\"@", t):
                    print("  ", os.path.relpath(p, kb), "->", [l.strip() for l in t.splitlines() if "@" in l and "Ingredient" in l][:3])