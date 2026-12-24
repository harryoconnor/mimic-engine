import zipfile, re, os

AUG = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo\not-a-mimic-engine\game-augmented.jar"
az = zipfile.ZipFile(AUG)

# classify object-value tag file forms across data/*/tags/**.json
forms = {}
samples = {}
total_tags = 0
obj_files = 0
for n in az.namelist():
    if not (n.startswith("data/") and "/tags/" in n and n.endswith(".json")):
        continue
    total_tags += 1
    b = az.read(n).decode("utf-8", "replace")
    if '"values"' not in b:
        continue
    # find each object inside values arrays
    hit = set()
    for m in re.finditer(r'\{[^{}]*\}', b):
        o = m.group(0)
        if '"id"' not in o:
            continue
        keys = re.findall(r'"(\w+)"\s*:', o)
        if set(keys) == {"id"}:
            hit.add("id-only")
        elif set(keys) == {"required", "id"}:
            order = re.findall(r'"(required|id)"\s*:', o)
            hit.add("req+id order=" + ",".join(order))
        else:
            hit.add("other keys=" + ",".join(keys))
    # array-valued ids?
    if re.search(r'"id"\s*:\s*\[', b):
        hit.add("ARRAY id")
    if hit:
        obj_files += 1
        for h in hit:
            forms[h] = forms.get(h, 0) + 1
            if h not in samples:
                samples[h] = (n, o[:300])

print("tag files total: %d, with object values: %d" % (total_tags, obj_files))
for h, c in sorted(forms.items(), key=lambda kv: -kv[1]):
    print("  %-30s %d files" % (h, c))
    n, o = samples[h]
    print("     sample %s: %s" % (n, o.replace("\n", " ")))

# also: do any tag files have object values in non-"values" positions (e.g. entry_types)?
odd = 0
for n in az.namelist():
    if n.startswith("data/") and "/tags/" in n and n.endswith(".json"):
        b = az.read(n).decode("utf-8", "replace")
        if '"values"' not in b and re.search(r'\{\s*"id"', b):
            odd += 1
            if odd <= 5:
                print("  ODD (no values key):", n, b[:200])
print("files with {id objects but no values key: %d" % odd)

# how many already-string-form tags contain "#tag" refs (sanity: bridge must not touch them)
tagrefs = 0
for n in az.namelist():
    if n.startswith("data/") and "/tags/" in n and n.endswith(".json"):
        b = az.read(n)
        if b'"#' in b:
            tagrefs += 1
print("tag files containing #ref strings: %d" % tagrefs)