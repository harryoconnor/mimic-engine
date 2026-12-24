# Combo profile inventory: scan every jar in mods/ for modId/version/loader/MC-range,
# group by modId to find duplicates, and bucket by loader + MC version.
# Usage: python tools/probe_combo.py [MODS_DIR]
import zipfile, re, json, os, sys, collections

MODS = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo\mods"
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "build", "combo_meta.json")

def mc_bucket(info):
    """Rough MC version bucket from filename + declared ranges."""
    f = info.get("file", "")
    low = f.lower()
    if "26.3" in low or "26.4" in low or "-26." in low or "_26." in low or "mc26" in low:
        return "26.x"
    if "1.20.1" in low or "1.20-1" in low or "mc1.20.1" in low or "1.20.2" in low or "1.20.4" in low or "1.20.6" in low or "1.20 " in low or "-1.20-" in low or "1.20-" in low:
        return "1.20.x"
    if "1.21.1" in low or "mc1.21.1" in low or "1.21-1.21.1" in low or "+1.21.1" in low or "1.21.10" in low:
        return "1.21.1"
    if "1.21" in low:
        return "1.21.x"
    return "?"

results = {}
for f in sorted(os.listdir(MODS)):
    p = os.path.join(MODS, f)
    if not os.path.isfile(p):
        continue
    base = f[:-len(".disabled")] if f.endswith(".jar.disabled") else f
    active = f.endswith(".jar")
    if not base.endswith(".jar"):
        continue
    info = {"file": f, "active": active}
    try:
        z = zipfile.ZipFile(p)
        names = set(z.namelist())
        got = False
        for entry in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml", "fabric.mod.json"):
            if entry in names:
                data = z.read(entry).decode("utf-8", "replace")
                got = True
                if entry == "fabric.mod.json":
                    j = json.loads(data)
                    info["id"] = j.get("id", "?")
                    info["v"] = str(j.get("version", "?"))
                    info["loader"] = "fabric"
                    info["mc"] = (j.get("depends", {}) or {}).get("minecraft", "")
                else:
                    m = re.search(r'^\s*modId\s*=\s*"([^"]+)"', data, re.M)
                    v = re.search(r'^\s*version\s*=\s*"([^"]+)"', data, re.M)
                    ml = re.search(r'^\s*modLoader\s*=\s*"([^"]+)"', data, re.M)
                    lv = re.search(r'^\s*loaderVersion\s*=\s*"([^"]+)"', data, re.M)
                    info["id"] = m.group(1) if m else "?"
                    info["v"] = v.group(1) if v else "?"
                    info["loader"] = ml.group(1) if ml else "?"
                    info["lv"] = lv.group(1) if lv else ""
                info["meta"] = entry
                break
        # neoforge loaderVersion at ROOT (our own rule)
        if not got:
            info["id"] = info.get("id", "?")
            info["loader"] = "NONE"
        z.close()
    except Exception as e:
        info["err"] = str(e)[:100]
    info["mcBucket"] = mc_bucket(info)
    results[f] = info

json.dump(results, open(OUT, "w"), indent=1)
print("scanned:", len(results), "->", os.path.normpath(OUT))

# duplicates by modId (active jars only)
byid = collections.defaultdict(list)
for f, info in results.items():
    if info.get("active") and info.get("id") not in (None, "?"):
        byid[info["id"]].append(f)
dups = {k: v for k, v in byid.items() if len(v) > 1}
print("\n=== duplicate modIds (active jars): %d ===" % len(dups))
for k in sorted(dups):
    print("  %s: %s" % (k, ", ".join(sorted(dups[k]))))

# loader + mc buckets
print("\n=== loader buckets (active) ===")
lb = collections.Counter((info.get("loader", "?"), info["mcBucket"]) for info in results.values() if info.get("active"))
for (ld, mc), n in sorted(lb.items()):
    print("  %-10s %-8s %d" % (ld, mc, n))

noerr = [f for f, i in results.items() if "err" in i]
print("\n=== unreadable: %d ===" % len(noerr))
for f in noerr[:20]:
    print("  " + f)