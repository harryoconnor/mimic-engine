import zipfile, io, re, collections

MODJAR = r"C:/Users/Desktop/Desktop/mimic-engine/build/not-a-mimic-engine-0.1.19+1.21.1.jar"
AUG = r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/game-augmented.jar"
EXE = r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/bin/MimicEngine.exe"

mj = zipfile.ZipFile(MODJAR)
patch = zipfile.ZipFile(io.BytesIO(mj.read("not-a-mimic-engine/patch.jar")))
pn = patch.namelist()
az = zipfile.ZipFile(AUG)
an = set(az.namelist())

# ---------- 1. the 214 < 241 mystery ----------
pitem = set(n for n in pn if n.startswith("data/minecraft/tags/item/"))
aminecraft = set(n for n in an if n.startswith("data/minecraft/tags/item/"))
missing = pitem - aminecraft
print("== patch item tags:", len(pitem), " augmented minecraft item tags:", len(aminecraft))
print("patch item tags MISSING from augmented:", len(missing))
for n in sorted(missing)[:30]:
    print("   ", n)
extra = aminecraft - pitem
print("augmented-only (game jar leftovers):", len(extra), sorted(extra)[:8])

# ---------- 2. the 54 remaining "id": tag files ----------
print("\n== augmented tag files still containing '\"id\":' ==")
cnt = 0
for n in an:
    if re.match(r"data/[^/]+/tags/[^/]+/[^/]+\.json$", n):
        b = az.read(n)
        if b'"id"' in b:
            cnt += 1
            if cnt <= 12:
                print("---", n, "---")
                print(b[:360].decode("utf-8", "replace"))
print("total:", cnt)

# ---------- 3. patch directory census (26.4 conventions) ----------
print("\n== patch.jar: data/minecraft/<dir>/ census (top 40) ==")
cens = collections.Counter()
for n in pn:
    m = re.match(r"data/minecraft/([^/]+)/", n)
    if m:
        cens[m.group(1)] += 1
for k, v in cens.most_common(40):
    print(f"   {k}: {v}")

# ---------- 4. augmented: same census (mods' conventions) ----------
print("\n== augmented jar: data/minecraft/<dir>/ census (top 40) ==")
cens2 = collections.Counter()
for n in an:
    m = re.match(r"data/minecraft/([^/]+)/", n)
    if m:
        cens2[m.group(1)] += 1
for k, v in cens2.most_common(40):
    print(f"   {k}: {v}")

# ---------- 5. loot/advancement/recipe dir names across ALL namespaces ----------
print("\n== augmented: loot_table vs loot_tables, advancement vs advancements, recipe vs recipes (all ns) ==")
for pat in [r"data/[^/]+/loot_table/", r"data/[^/]+/loot_tables/",
            r"data/[^/]+/advancement/", r"data/[^/]+/advancements/",
            r"data/[^/]+/recipe/", r"data/[^/]+/recipes/"]:
    c = sum(1 for n in an if re.match(pat, n))
    print(f"   {pat}: {c}")
print("== patch: same ==")
for pat in [r"data/[^/]+/loot_table/", r"data/[^/]+/loot_tables/",
            r"data/[^/]+/advancement/", r"data/[^/]+/advancements/",
            r"data/[^/]+/recipe/", r"data/[^/]+/recipes/"]:
    c = sum(1 for n in pn if re.match(pat, n))
    print(f"   {pat}: {c}")

# ---------- 6. exe strings: FATAL families + data/minecraft/ paths ----------
print("\n== exe strings: FATAL families ==")
with open(EXE, "rb") as fh:
    data = fh.read()
for pat in [b"loot table", b"advancement", b"recipe", b"tag pattern", b"not in the jar"]:
    idxs = [m.start() for m in re.finditer(re.escape(pat), data)]
    print(f"--- {pat!r}: {len(idxs)} hits ---")
    for i in idxs[:5]:
        ctx = data[max(0, i - 50): i + 80]
        s = "".join(chr(c) if 32 <= c < 127 else "." for c in ctx)
        print("   @%d: %s" % (i, s))

print("\n== exe strings: data/minecraft/ path index ==")
idxs = [m.start() for m in re.finditer(re.escape(b"data/minecraft/"), data)]
print("total hits:", len(idxs))
seen = set()
for i in idxs:
    m = re.match(rb"data/minecraft/([a-z_]+)/", data[i:i + 60])
    if m:
        d = m.group(1).decode()
        if d not in seen:
            seen.add(d)
            print("   ", d)