import zipfile, io, re, collections
MODJAR = r"C:/Users/Desktop/Desktop/mimic-engine/build/not-a-mimic-engine-0.1.19+1.21.1.jar"
AUG = r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/game-augmented.jar"
mj = zipfile.ZipFile(MODJAR)
patch = zipfile.ZipFile(io.BytesIO(mj.read("not-a-mimic-engine/patch.jar")))
az = zipfile.ZipFile(AUG)

def nested(names, label):
    tot = flat = 0
    ex = []
    nsm = collections.Counter()
    for n in names:
        m = re.match(r"data/([^/]+)/tags/([^/]+)/(.+\.json)$", n)
        if not m: continue
        tot += 1
        ns, typ, rel = m.groups()
        if "/" in rel:
            if len(ex) < 10: ex.append(n)
            nsm[ns] += 1
        else:
            flat += 1
    print(f"== {label}: tag files {tot}, flat {flat}, NESTED {tot-flat} ==")
    print("   nested namespaces:", dict(nsm.most_common(10)))
    for e in ex: print("   ex:", e)

nested(patch.namelist(), "patch")
nested(az.namelist(), "augmented")
# augmented non-minecraft nested only (the ones we'd canonicalize)
cnt = 0
for n in az.namelist():
    m = re.match(r"data/([^/]+)/tags/([^/]+)/(.+\.json)$", n)
    if m and m.group(1) != "minecraft" and "/" in m.group(3):
        cnt += 1
print("augmented non-minecraft-ns nested tag files (canonicalization targets with subdirs):", cnt)
# non-minecraft flat count
fl = sum(1 for n in az.namelist()
         if (m := re.match(r"data/([^/]+)/tags/([^/]+)/([^/]+\.json)$", n)) and m.group(1) != "minecraft")
print("augmented non-minecraft-ns FLAT tag files:", fl)
