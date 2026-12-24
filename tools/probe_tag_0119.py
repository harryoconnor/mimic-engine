import zipfile, sys, io, json

AUG = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo\not-a-mimic-engine\game-augmented.jar"
PATCH_RES = r"C:\Users\Desktop\Desktop\mimic-engine\build\patch.jar"

z = zipfile.ZipFile(AUG)
names = z.namelist()
print("total entries:", len(names))

# 1) all allthewizardgear entries
atw = [n for n in names if "allthewizardgear" in n]
print("\n== allthewizardgear entries (%d) ==" % len(atw))
for n in atw:
    print(" ", n)

# 2) data/ entries of that namespace
data_atw = [n for n in atw if n.startswith("data/")]
print("\n== data/ allthewizardgear entries (%d) ==" % len(data_atw))
for n in data_atw:
    print(" ", n)

# 3) tag files mentioning allthemodium_smithing anywhere
taghits = [n for n in names if "tags" in n and "allthemodium" in n]
print("\n== entries with 'tags' + 'allthemodium' (%d) ==" % len(taghits))
for n in taghits[:60]:
    print(" ", n)

# 4) which recipe files reference the tag (bridged or raw form)
ref = "allthewizardgear:allthemodium_smithing"
refs = []
for n in names:
    if n.startswith("data/") and ("recipe" in n) and n.endswith(".json"):
        try:
            b = z.read(n)
        except Exception as e:
            continue
        if ref.encode() in b:
            refs.append(n)
print("\n== recipe files referencing %r (%d) ==" % (ref, len(refs)))
for n in refs[:40]:
    print(" ", n)
    try:
        print("     ", z.read(n).decode("utf-8", "replace")[:400].replace("\n", " "))
    except Exception:
        pass

# 5) does ANY file (not just recipes) reference the tag?
other = [n for n in names if n.startswith("data/") and not ("recipe" in n) and n.endswith(".json")]
othrefs = []
for n in other:
    try:
        b = z.read(n)
    except Exception:
        continue
    if ref.encode() in b:
        othrefs.append(n)
print("\n== non-recipe data files referencing tag (%d) ==" % len(othrefs))
for n in othrefs[:40]:
    print(" ", n)

# 6) patch.jar conventions: where do 26.4 item tags live?
pz = zipfile.ZipFile(PATCH_RES)
pn = pz.namelist()
ptags = [n for n in pn if "/tags/" in n and n.endswith(".json")]
print("\n== patch.jar tag entries (%d), sample ==" % len(ptags))
mc_item = [n for n in ptags if n.startswith("data/minecraft/tags/item/")]
print("minecraft item tags in patch:", len(mc_item))
for n in mc_item[:10]:
    print(" ", n)
    print("   ", pz.read(n).decode("utf-8", "replace")[:300])
# any non-minecraft namespace tags in patch?
ns_set = set()
for n in ptags:
    p = n.split("/")
    if len(p) > 3 and p[0] == "data":
        ns_set.add(p[1])
print("namespaces with tags in patch:", sorted(ns_set)[:30])
# check tag ref syntax inside patch recipes
prec = [n for n in pn if n.startswith("data/minecraft/recipe") and n.endswith(".json")]
print("\npatch minecraft recipes:", len(prec))
for n in prec[:3]:
    print(" ", n)
    print("   ", pz.read(n).decode("utf-8", "replace")[:400])