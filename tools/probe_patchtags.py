import zipfile, io, re, collections
MODJAR = r"C:/Users/Desktop/Desktop/mimic-engine/build/not-a-mimic-engine-0.1.19+1.21.1.jar"
mj = zipfile.ZipFile(MODJAR)
patch = zipfile.ZipFile(io.BytesIO(mj.read("not-a-mimic-engine/patch.jar")))
pn = [n for n in patch.namelist() if n.startswith("data/") and "/tags/" in n and n.endswith(".json")]
print("patch tag files:", len(pn))
stats = collections.Counter()
idfiles, repfiles, reqfiles, condfiles = [], [], [], []
for n in pn:
    b = patch.read(n)
    if b'"id"' in b: idfiles.append(n)
    if b'"replace"' in b: repfiles.append(n)
    if b'"required"' in b: reqfiles.append(n)
    if b'"conditions"' in b or b'load_conditions' in b: condfiles.append(n)
print('with "id":', len(idfiles), idfiles[:6])
print('with "replace":', len(repfiles), repfiles[:6])
print('with "required":', len(reqfiles), reqfiles[:6])
print('with conditions:', len(condfiles), condfiles[:6])
types = collections.Counter()
for n in pn:
    m = re.match(r"data/minecraft/tags/([^/]+)/", n)
    if m: types[m.group(1)] += 1
print("tag types:", dict(types.most_common(20)))
# sample item tag names + one full file
item = sorted(n for n in pn if n.startswith("data/minecraft/tags/item/"))
print("item tag names sample:", item[:10])
print("--- one full item tag ---")
print(patch.read(item[0]).decode("utf-8","replace")[:400])
# do any patch tags live outside data/minecraft?
out = [n for n in pn if not n.startswith("data/minecraft/")]
print("patch tags outside minecraft ns:", len(out), out[:6])
