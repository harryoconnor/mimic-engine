# Combo cleanup applier: renames dup/dead/fabric-skipped jars to .jar.disabled,
# installs zetafix + connector-extras into mods/. Usage: python tools/combo_apply.py
import json, os, shutil, sys

COMBO = r"C:\Users\Desktop\curseforge\minecraft\Instances\Combo"
MODS = os.path.join(COMBO, "mods")
ACTIONS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "build", "combo_actions.json")
ZETAFIX = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "build", "dl", "zetafix-1.0.0.jar")
if not os.path.isfile(ZETAFIX):
    ZETAFIX = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "build", "dl", "zetafix-1.0.0.jar")
CE_URL = "https://cdn.modrinth.com/data/FYpiwiBR/versions/dgLCqZyo/ConnectorExtras-1.12.1%2B1.21.1.jar"
CE_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "build", "dl", "ConnectorExtras-1.12.1+1.21.1.jar")

# extra dups found by crash-report id verification (not in combo_actions categories)
EXTRAS = [
    "mezz_config-1.21.1-neoforge-0.7.1-standalone.jar",
    "mezz_config-1.21.1-neoforge-0.7.6-standalone.jar",
    "supermartijn642corelib-1.1.29-neoforge-mc1.21.jar",
    "EuphoriaPatcher-1.11.8-r5.10.1-fabric.jar",
]

CATS = {"DUP-ACTIVE", "DEAD-SKIPPED", "FABRIC-SKIPPED", "DUP-SKIPPED"}

actions = json.load(open(ACTIONS))
to_disable = [f for f, a in actions.items() if a["cat"] in CATS]
to_disable += [f for f in EXTRAS if f not in to_disable]

renamed, missing = [], []
for f in sorted(set(to_disable)):
    src = os.path.join(MODS, f)
    if not os.path.isfile(src):
        missing.append(f)
        continue
    dst = src + ".disabled"
    os.rename(src, dst)
    renamed.append(f)

# downloads
import urllib.request
def fetch(url, dst):
    if os.path.isfile(dst) and os.path.getsize(dst) > 0:
        return dst
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    req = urllib.request.Request(url, headers={"User-Agent": "combo-probe/1.0"})
    with urllib.request.urlopen(req) as r, open(dst, "wb") as out:
        shutil.copyfileobj(r, out)
    return dst

installed = []
for jar in (ZETAFIX, fetch(CE_URL, CE_PATH)):
    if os.path.isfile(jar):
        dst = os.path.join(MODS, os.path.basename(jar))
        if not os.path.isfile(dst):
            shutil.copy2(jar, dst)
            installed.append(os.path.basename(jar))
        else:
            installed.append(os.path.basename(jar) + " (already present)")
    else:
        installed.append("MISSING: " + jar)

print("renamed to .jar.disabled: %d" % len(renamed))
by_cat = {}
for f in renamed:
    cat = actions.get(f, {}).get("cat", "EXTRA")
    by_cat.setdefault(cat, []).append(f)
for cat in sorted(by_cat):
    print("  %-14s %d" % (cat, len(by_cat[cat])))
if missing:
    print("NOT FOUND (%d):" % len(missing))
    for f in missing:
        print("  " + f)
print("installed:", ", ".join(installed))

# final census
n_jar = sum(1 for f in os.listdir(MODS) if f.endswith(".jar"))
n_dis = sum(1 for f in os.listdir(MODS) if f.endswith(".jar.disabled"))
print("mods/ now: %d active .jar, %d .jar.disabled" % (n_jar, n_dis))