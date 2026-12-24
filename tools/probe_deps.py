# Scan all AU mods' metadata for dependencies on colorwheel / iris / sodium / flywheel / oculus.
# Purpose: when Not-A-Mimic-Engine is loaded (engine render path), which mods still need their JVM-side
# render mods, and what would our substitute have to cover?
import zipfile, re, sys, pathlib, collections

MODS = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\mods")
NEEDED = ["colorwheel", "iris", "sodium", "flywheel", "oculus", "embeddium"]

# dependency declarations we look for (case-insensitive)
TOML_DEP = re.compile(r'depends\s*=\s*\{([^}]*)\}', re.I)
TOML_ENTRY = re.compile(r'([a-z0-9_\-\.]+)\s*=\s*"([^"]*)"')
FABRIC_DEPS = re.compile(r'"(depends|recommends|breaks|suggests)"\s*:\s*\{(.*?)\}', re.S)
FABRIC_ENTRY = re.compile(r'"([^"]+)"\s*:')

def scan_toml(data: bytes):
    hits = []
    text = data.decode("utf-8", "replace")
    # (a) inline depends = { "mod" = "range" } style (fabric-ish / some neoforge)
    for m in TOML_DEP.finditer(text):
        body = m.group(1)
        for k, v in TOML_ENTRY.findall(body):
            kl = k.lower()
            if any(n in kl for n in NEEDED):
                hits.append((kl, v))
    # (b) [[dependencies.<modid>]] sections: modId = "x", versionRange = "y"
    for m in re.finditer(r'\[\[dependencies[^\]]*\]\](.*?)(?=\n\[|\Z)', text, re.S):
        body = m.group(1)
        mid = re.search(r'\bmodId\s*=\s*"([^"]+)"', body)
        ver = re.search(r'\bversionRange\s*=\s*"([^"]*)"', body)
        if mid:
            kl = mid.group(1).lower()
            if any(n in kl for n in NEEDED):
                hits.append((kl, ver.group(1) if ver else ""))
    return hits

def scan_fabric(data: bytes):
    hits = []
    try:
        text = data.decode("utf-8", "replace")
    except Exception:
        return hits
    for m in FABRIC_DEPS.finditer(text):
        kind, body = m.group(1), m.group(2)
        for k in FABRIC_ENTRY.findall(body):
            kl = k.lower()
            if any(n in kl for n in NEEDED):
                hits.append((kl, kind))
    return hits

def main():
    results = collections.defaultdict(list)   # needed-name -> [(mod jar, dep spec)]
    modnames = {}                             # mod id from metadata -> jar name
    for jar in sorted(MODS.glob("*.jar")):
        try:
            zf = zipfile.ZipFile(jar)
        except Exception:
            continue
        names = set(zf.namelist())
        for entry in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml", "fabric.mod.json"):
            if entry not in names:
                continue
            data = zf.read(entry)
            hits = scan_toml(data) if entry.endswith(".toml") else scan_fabric(data)
            # capture mod id for reverse mapping
            if entry.endswith(".toml"):
                m = re.search(rb'\bmodId\s*=\s*"([^"]+)"', data)
            else:
                m = re.search(rb'"id"\s*:\s*"([^"]+)"', data)
            if m:
                modnames[m.group(1).decode()] = jar.name
            for k, v in hits:
                results[k].append((jar.name, v))
            break
        zf.close()

    print("=== mods declaring deps on render mods ===")
    for name in NEEDED:
        if name in results:
            print(f"\n{name} ({len(results[name])} dependents):")
            seen = set()
            for jar, spec in results[name]:
                if jar not in seen:
                    seen.add(jar)
                    print(f"  {jar}   ({spec})")
        else:
            print(f"\n{name}: no dependents found")

    print("\n=== are the render mods themselves present in mods/? ===")
    for jar in sorted(MODS.glob("*.jar")):
        low = jar.name.lower()
        if any(n in low for n in NEEDED):
            print(f"  {jar.name}")

if __name__ == "__main__":
    main()