import zipfile

JAR = r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/game-augmented.jar"
z = zipfile.ZipFile(JAR)
names = z.namelist()

print("== entries matching 'allthewizardgear' ==")
hits = [n for n in names if "allthewizardgear" in n]
for n in hits:
    print("  ", repr(n))

print("\n== entries matching 'smithing' ==")
for n in names:
    if "smithing" in n.lower():
        print("  ", repr(n))

print("\n== entries under data/minecraft/tags/item/ containing ':' ==")
colon = [n for n in names if n.startswith("data/minecraft/tags/item/") and ":" in n]
print("count:", len(colon))
for n in colon[:20]:
    print("  ", repr(n))

print("\n== total data/minecraft/tags/item entries ==", sum(1 for n in names if n.startswith("data/minecraft/tags/item/")))

# If found, dump content
for n in hits:
    if n.endswith(".json"):
        b = z.read(n)
        print("\n== content of", n, "==")
        print(b[:300].decode("utf-8", "replace"))