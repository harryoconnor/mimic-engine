"""probe_referenced.py : how many of the 88,215 bridge-candidate item ids are
actually REFERENCED by the pack's data (recipes / tags / loot tables / structures)?

Strategy:
  A = the bridge's candidate ids (same scan as probe_moditems.py:
      assets/<ns>/items/<rel>.json or assets/<ns>/models/item/<rel>.json, ns != minecraft)
  R = ids appearing as string values / tokens in:
      data/<ns>/recipe(s)/**.json        (ingredients + results)
      data/<ns>/tags/**.json             (tag members - the FATAL family)
      data/<ns>/loot_table(s)/**.json    (loot item ids)
      data/<ns>/worldgen/structure*/**   (structure placements - cheap extra)
      data/minecraft/attributes/**, data/<ns>/advancements/**? (skipped - big)
  Token regex: bare "ns:path" strings and plain tokens inside "values" arrays.
Report: |A|, |A&R| per family, union, and per-namespace breakdown.
"""
import zipfile, pathlib, re, collections

JAR = pathlib.Path(r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/game-augmented.jar")

ID_RE = re.compile(r'"([a-z0-9_.\-]+:[a-z0-9_./\-]+)"')

families = ("recipe", "recipes", "tags", "loot_table", "loot_tables",
            "structure", "structures", "worldgen")

ids_A = set()
ns_A = collections.Counter()
z = zipfile.ZipFile(JAR)
names = z.namelist()

# --- A: bridge candidates (mirror of probe_moditems.py) ---
for e in names:
    if not e.startswith("assets/") or not e.endswith(".json"):
        continue
    slash = e.find("/", 7)
    if slash < 0 or slash == 7:
        continue
    ns = e[7:slash]
    if ns == "minecraft":
        continue
    di = e.find("/items/", slash)
    mi = e.find("/models/item/", slash)
    rel = None
    if di >= 0 and (mi < 0 or di < mi):
        rel = e[di + 7 : len(e) - 5]
    elif mi >= 0:
        rel = e[mi + 13 : len(e) - 5]
    if rel:
        ids_A.add(ns + ":" + rel)
        ns_A[ns] += 1
print("A (bridge candidates): %d ids across %d namespaces" % (len(ids_A), len(ns_A)))

# --- R: referenced ids from data/** json ---
fam_counts = collections.Counter()
R = set()
R_by_fam = collections.defaultdict(set)
nscanned = collections.Counter()
for e in names:
    if not e.startswith("data/") or not e.endswith(".json"):
        continue
    # family = first path segment under data/<ns>/
    parts = e.split("/")
    if len(parts) < 3:
        continue
    fam = parts[2]
    if fam not in families:
        continue
    try:
        text = z.read(e).decode("utf-8", "replace")
    except Exception:
        continue
    nscanned[fam] += 1
    found = ID_RE.findall(text)
    # also bare tokens inside "values":[ "a:b", ... ] are caught by the same regex
    s = set(found)
    R_by_fam[fam] |= s
    R |= s
z.close()

inter = ids_A & R
print("R (all ids referenced in data recipes/tags/loot/worldgen): %d tokens" % len(R))
print("A inter R: %d of %d (%.1f%%)" % (len(inter), len(ids_A), 100.0 * len(inter) / max(1, len(ids_A))))
print("files scanned per family:", dict(nscanned))
for fam, s in sorted(R_by_fam.items()):
    print("  %-12s referenced ids: %6d  in A: %6d" % (fam, len(s), len(s & ids_A)))

# union of just the FATAL families (recipes + tags + loot)
fatal_fams = ("recipes", "recipe", "tags", "loot_tables", "loot_table")
R_fatal = set()
for f in fatal_fams:
    R_fatal |= R_by_fam.get(f, set())
inter_fatal = ids_A & R_fatal
print("A inter FATAL-families(recipes+tags+loot): %d" % len(inter_fatal))

# per-namespace counts of the intersection (which namespaces survive a trim)
ns_inter = collections.Counter(i.split(":")[0] for i in inter)
print("top namespaces in A inter R:", ns_inter.most_common(12))
ns_lost = collections.Counter(ns for ns, c in ns_A.items() if ns not in ns_inter)
print("namespaces with 0 referenced ids: %d (e.g. %s)" % (len(ns_lost), list(ns_lost)[:8]))
print("DONE")