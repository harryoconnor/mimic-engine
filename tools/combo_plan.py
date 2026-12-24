# Combo cleanup planner: classify every jar in mods/ as
#   LOADED-NEOFORGE / LOADED-CONNECTOR / DUP-OF-LOADED / DEAD (skipped, no equiv) / DISABLED
# using: probe metadata (combo_meta.json), crash-report loaded mod list, latest.log skip warnings.
# Writes build/combo_actions.json + prints summary. Usage: python tools/combo_plan.py
import json, os, re, zipfile, collections

COMBO = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo"
MODS = os.path.join(COMBO, "mods")
META = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "build", "combo_meta.json")
CRASH = os.path.join(COMBO, "crash-reports", "crash-2026-12-23_18.03.18-client.txt")
LOG = os.path.join(COMBO, "logs", "latest.log")
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "build", "combo_actions.json")

# --- 1. loaded mod list from crash report: "<jar> |<name> |<modid> |<ver> |Manifest..."
loaded = {}   # jar filename -> modid
with open(CRASH, "rb") as fh:
    for line in fh.read().decode("utf-8", "replace").splitlines():
        if line.startswith("\t\t") and line.count("|") >= 3:
            parts = [p.strip() for p in line.strip().split("|")]
            if parts[0].endswith(".jar") and parts[2]:
                loaded[parts[0]] = parts[2]
loaded_ids = collections.Counter(loaded.values())

# --- 2. skip list from latest.log
skipped = set()
with open(LOG, "rb") as fh:
    for line in fh.read().decode("utf-8", "replace").splitlines():
        m = re.search(r"Skipping jar\. File mods\\(.+?) is", line)
        if m:
            skipped.add(m.group(1))

# --- 3. probe metadata (fix strict JSON for fabric mods with control chars)
meta = json.load(open(META))
for f, info in meta.items():
    if "err" in info and info.get("meta") is None:
        p = os.path.join(MODS, f)
        if os.path.isfile(p):
            try:
                z = zipfile.ZipFile(p)
                names = set(z.namelist())
                for entry in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml", "fabric.mod.json"):
                    if entry in names:
                        data = z.read(entry).decode("utf-8", "replace")
                        if entry == "fabric.mod.json":
                            j = json.loads(data, strict=False)
                            info["id"] = j.get("id", "?")
                            info["v"] = str(j.get("version", "?"))
                            info["loader"] = "fabric"
                            info["mc"] = (j.get("depends", {}) or {}).get("minecraft", "")
                        else:
                            m2 = re.search(r'^\s*modId\s*=\s*"([^"]+)"', data, re.M)
                            info["id"] = m2.group(1) if m2 else "?"
                            info["loader"] = "javafml"
                        info["meta"] = entry
                        break
                z.close()
            except Exception as e:
                info["err"] = str(e)[:100]

# --- 4. classify
actions = {}
summary = collections.Counter()
for f in sorted(os.listdir(MODS)):
    if not (f.endswith(".jar") or f.endswith(".jar.disabled")):
        continue
    info = meta.get(f, {})
    mid = info.get("id", "?")
    if f.endswith(".jar.disabled"):
        cat = "DISABLED"
    elif f in loaded:
        cat = "LOADED"          # loader picked this exact file
    elif f in skipped:
        # skipped by NeoForge discovery: dup of a loaded modId, or dead weight?
        if any(mid == lid for lid in loaded_ids):
            cat = "DUP-SKIPPED"     # another jar with same modId loaded
        elif info.get("loader") == "fabric":
            cat = "FABRIC-SKIPPED"  # Connector may still grab it (check loaded for same id)
        else:
            cat = "DEAD-SKIPPED"
    else:
        # not in loaded list, not in skip list, active: duplicate where loader kept another file
        same = [jf for jf, lid in loaded.items() if lid == mid and jf != f]
        cat = "DUP-ACTIVE" if same else "UNKNOWN"
    actions[f] = {"cat": cat, "id": mid, "v": info.get("v", "?"), "mcBucket": info.get("mcBucket", "?")}
    summary[cat] += 1

# FABRIC-SKIPPED refinement: does the same modId appear in loaded (Connector loaded another file)?
for f, a in actions.items():
    if a["cat"] == "FABRIC-SKIPPED" and a["id"] in loaded_ids:
        a["cat"] = "DUP-SKIPPED"

print("=== category summary ===")
for cat, n in summary.most_common():
    print("  %-14s %d" % (cat, n))

print("\n=== DUP-ACTIVE (active jar whose modId is loaded by a DIFFERENT active file) ===")
for f, a in sorted(actions.items()):
    if a["cat"] == "DUP-ACTIVE":
        keeper = [jf for jf, lid in loaded.items() if lid == a["id"]]
        print("  %-55s id=%-22s v=%-18s keeper=%s" % (f, a["id"], a["v"], ",".join(keeper)))

print("\n=== DUP-SKIPPED (skipped; same modId loaded elsewhere) ===")
for f, a in sorted(actions.items()):
    if a["cat"] == "DUP-SKIPPED":
        print("  %-55s id=%-22s v=%-18s" % (f, a["id"], a["v"]))

print("\n=== DEAD-SKIPPED (1.20.1-forge etc., no loaded equivalent) ===")
for f, a in sorted(actions.items()):
    if a["cat"] == "DEAD-SKIPPED":
        print("  %-55s id=%-22s v=%-18s" % (f, a["id"], a["v"]))

print("\n=== FABRIC-SKIPPED (fabric mods NeoForge skipped; Connector verdict below) ===")
for f, a in sorted(actions.items()):
    if a["cat"] == "FABRIC-SKIPPED":
        print("  %-55s id=%-22s v=%-18s mc=%s" % (f, a["id"], a["v"], a.get("mc", "")))

print("\n=== UNKNOWN (active, not loaded, not skipped, no dup) ===")
for f, a in sorted(actions.items()):
    if a["cat"] == "UNKNOWN":
        print("  %-55s id=%-22s v=%-18s" % (f, a["id"], a["v"]))

json.dump(actions, open(OUT, "w"), indent=1)
print("\nwrote", os.path.normpath(OUT))