import zipfile, re, os

PATCH = r"C:\Users\Desktop\Desktop\mimic-engine\build\stage\not-a-mimic-engine\patch.jar"
pz = zipfile.ZipFile(PATCH)

# any optional/required markers in 26.4 tags at all?
opt = 0; req = 0; samples = []
for n in pz.namelist():
    if "/tags/" in n and n.endswith(".json"):
        b = pz.read(n).decode("utf-8", "replace")
        if '"optional"' in b:
            opt += 1
            if len(samples) < 3:
                samples.append((n, b[:300]))
        if '"required"' in b:
            req += 1
print("patch tags: optional-key=%d required-key=%d" % (opt, req))
for n, b in samples:
    print("==", n)
    print(b)

# sample a few 26.4 tag bodies with replace + strings
shown = 0
for n in pz.namelist():
    if n.startswith("data/minecraft/tags/item/") and shown < 3:
        b = pz.read(n).decode("utf-8", "replace")
        if '"replace"' in b:
            print("==", n)
            print(b[:400])
            shown += 1

# check the failing tag's referenced item exists in augmented jar (item model/json)
AUG = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo\not-a-mimic-engine\game-augmented.jar"
az = zipfile.ZipFile(AUG)
hits = [n for n in az.namelist() if "allthemodium_upgrade_smithing_template" in n]
print("\nentries w/ allthemodium_upgrade_smithing_template:", len(hits))
for n in hits[:10]:
    print("  ", n)