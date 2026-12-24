import zipfile, os, re

KJ = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo\mods\kubejs-neoforge-2101.7.2-build.381.jar"
z = zipfile.ZipFile(KJ)
names = z.namelist()

def strings(b, minlen=2):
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

# 1. RecipeViewerEvents.class full strings
n = "dev/latvian/mods/kubejs/plugin/builtin/event/RecipeViewerEvents.class"
print("===== strings:", n, "=====")
for s in strings(z.read(n)):
    print("   ", s)

# 2. classes containing a literal '@' AND 'Ingredient' in name
print("\n== Ingredient-named classes w/ '@' byte ==")
for n in names:
    if n.endswith(".class") and "ngredient" in n:
        b = z.read(n)
        if b"@" in b:
            print("  ", n)
            at = [s for s in strings(b) if "@" in s and len(s) < 70]
            for s in at[:20]:
                print("       ", s)

# 3. any class with the literal "@mod" or "@create"-style parse
print("\n== classes w/ '@' + 'startsWith' hint ==")
for n in names:
    if n.endswith(".class") and "$" not in n:
        b = z.read(n)
        if b"@#" in b or (b"@" in b and b"namespace" in b.lower() and "ngredient" not in n and "Event" not in n):
            print("  ", n)