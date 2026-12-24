import zipfile, io, re, os, collections

MODJAR = r"C:/Users/Desktop/Desktop/mimic-engine/build/not-a-mimic-engine-0.1.19+1.21.1.jar"
AUG = r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/game-augmented.jar"
MODS = r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/mods"
EXE = r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/bin/MimicEngine.exe"

# ---------- 1. patch.jar ground truth ----------
mj = zipfile.ZipFile(MODJAR)
patch = zipfile.ZipFile(io.BytesIO(mj.read("not-a-mimic-engine/patch.jar")))
pn = patch.namelist()
print("== patch.jar: data/minecraft/tags/item/ entries ==")
pitem = [n for n in pn if n.startswith("data/minecraft/tags/item/")]
print("count:", len(pitem))
colon = [n for n in pitem if ":" in n]
print("with ':' in name:", len(colon), colon[:10])
print("sample names:", pitem[:8])
# any patch tag file with ':' anywhere?
anyc = [n for n in pn if "/tags/" in n and ":" in n.rsplit("/", 1)[-1]]
print("patch tag files with ':' filename (any ns/type):", len(anyc), anyc[:10])
# namespaces under patch data/*/tags/
nsm = collections.Counter()
for n in pn:
    m = re.match(r"data/([^/]+)/tags/", n)
    if m:
        nsm[m.group(1)] += 1
print("patch tags by namespace:", dict(nsm.most_common(10)))
# dump 2 sample patch item tags (one with replace if present)
for n in pitem[:2]:
    print("--- patch", n, "---")
    print(patch.read(n)[:300].decode("utf-8", "replace"))
rep = [n for n in pitem if b'"replace"' in patch.read(n)]
print("patch item tags carrying replace:", len(rep), rep[:5])
if rep:
    print("--- replace-carrying sample", rep[0], "---")
    print(patch.read(rep[0])[:300].decode("utf-8", "replace"))

# ---------- 2. augmented jar: per-namespace tag layout ----------
az = zipfile.ZipFile(AUG)
an = az.namelist()
nsitem = collections.Counter()
for n in an:
    m = re.match(r"data/([^/]+)/tags/item/[^/]+\.json$", n)
    if m:
        nsitem[m.group(1)] += 1
print("\n== augmented jar: data/<ns>/tags/item/ file counts (top 30) ==")
for k, v in nsitem.most_common(30):
    print(f"   {k}: {v}")
print("total namespaces:", len(nsitem), "total files:", sum(nsitem.values()))

# object-format tag files remaining in augmented jar (sanity: bridge worked)
obj = 0
for n in an:
    if re.match(r"data/[^/]+/tags/[^/]+/[^/]+\.json$", n):
        b = az.read(n)
        if b'"id"' in b:
            obj += 1
print("augmented tag files still containing '\"id\":' :", obj)

# ---------- 3. mod jars: allthewizardgear + allthemodium ----------
print("\n== mod jars w/ allthewizardgear / allthemodium ==")
for f in sorted(os.listdir(MODS)):
    fl = f.lower()
    if "wizardgear" in fl or "allthemodium" in fl:
        print("  ", f)
        try:
            z = zipfile.ZipFile(os.path.join(MODS, f))
            tags = [n for n in z.namelist() if "/tags/" in n and n.endswith(".json")]
            print("     tag files:", len(tags))
            for t in tags[:12]:
                print("       ", t)
        except Exception as e:
            print("     ERR", e)

# ---------- 4. exe strings around the FATAL ----------
print("\n== exe strings: tag FATAL + path templates ==")
with open(EXE, "rb") as fh:
    data = fh.read()
for pat in [b"tag in the jar", b"tags/item", b"tags/", b"not a "]:
    idxs = [m.start() for m in re.finditer(re.escape(pat), data)]
    print(f"--- {pat!r}: {len(idxs)} hits ---")
    for i in idxs[:6]:
        ctx = data[max(0, i - 60): i + 90]
        s = "".join(chr(c) if 32 <= c < 127 else "." for c in ctx)
        print("   @%d: %s" % (i, s))