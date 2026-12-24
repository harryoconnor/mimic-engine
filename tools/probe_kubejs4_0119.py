import zipfile, os, re

KJ = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo\mods\kubejs-neoforge-2101.7.2-build.381.jar"
z = zipfile.ZipFile(KJ)
names = z.namelist()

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

# 1. locate RemoveEntriesCompletelyKubeEvent + all recipe/viewer classes
print("== all recipe/viewer classes ==")
for n in names:
    if "recipe/viewer" in n and n.endswith(".class"):
        print("  ", n)

# 2. KubeJSIngredients full strings ('@' parsing)
print("\n===== strings: KubeJSIngredients.class =====")
for s in strings(z.read("dev/latvian/mods/kubejs/ingredient/KubeJSIngredients.class")):
    print("   ", s)

# 3. KubeJSIngredient full strings
print("\n===== strings: KubeJSIngredient.class =====")
for s in strings(z.read("dev/latvian/mods/kubejs/ingredient/KubeJSIngredient.class")):
    print("   ", s)

# 4. ServerEvents: generateData event signatures
print("\n== ServerEvents nested + generateData ==")
for n in names:
    if n.endswith(".class") and "ServerEvents" in n:
        print("  ", n)
for n in names:
    if n.endswith("ServerEvents.class"):
        ss = strings(z.read(n))
        hits = [s for s in ss if "enerate" in s or "ata" in s and len(s) < 60]
        for h in sorted(set(hits)):
            print("   ", h)

# 5. GeneratedData-related JS-facing class (GeneratedDataManager?)
print("\n== classes w/ GeneratedData in name ==")
for n in names:
    if "eneratedData" in n and n.endswith(".class"):
        print("  ", n)