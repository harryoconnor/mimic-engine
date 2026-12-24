# The 0.1.12 rename check: every metadata file in the built jar must carry the new identity,
# and every embedded resource path must live under not-a-mimic-engine/.
# The version string is derived from the jar's own name (not-a-mimic-engine-<ver>+1.21.1.jar),
# so the probe works for every release.
# Usage: python tools/probe_jar_meta.py [JAR]
import zipfile, sys, re

JAR = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\Desktop\Desktop\mimic-engine\build\not-a-mimic-engine-0.1.12+1.21.1.jar"
m = re.search(r"not-a-mimic-engine-(\d+\.\d+\.\d+\+[\d.]+)\.jar$", JAR.replace("\\", "/"))
VER = m.group(1) if m else "0.1.12+1.21.1"
print("version under test:", VER)
z = zipfile.ZipFile(JAR)
names = z.namelist()
ok = True

def show(label, text, musts):
    global ok
    print("--- " + label)
    for m in musts:
        hit = m in text
        ok = ok and hit
        print(("    [ok] " if hit else "    [MISS] ") + repr(m))

show("fabric.mod.json", z.read("fabric.mod.json").decode("utf-8"),
     ['"id": "not-a-mimic-engine"', '"name": "Not-A-Mimic-Engine"',
      '"icon": "assets/not-a-mimic-engine/icon.png"', VER])
show("META-INF/mods.toml", z.read("META-INF/mods.toml").decode("utf-8"),
     ['modId = "not_a_mimic_engine"', 'displayName = "Not-A-Mimic-Engine"', VER])
show("META-INF/neoforge.mods.toml", z.read("META-INF/neoforge.mods.toml").decode("utf-8"),
     ['modId = "not_a_mimic_engine"', 'displayName = "Not-A-Mimic-Engine"', VER])
show("META-INF/MANIFEST.MF", z.read("META-INF/MANIFEST.MF").decode("utf-8"),
     ["Implementation-Title: Not-A-Mimic-Engine", "Implementation-Version: " + VER])

# embedded resources: every program file + patch.jar under not-a-mimic-engine/, icon under assets/not-a-mimic-engine/
bin_files = [n for n in names if n.startswith("not-a-mimic-engine/bin/")]
old_bin = [n for n in names if n.startswith("mimic-engine/")]
print("--- embedded paths")
for label, hit, want in [("not-a-mimic-engine/bin/ entries (41 manifest files + files.txt)", len(bin_files), 42),
                         ("not-a-mimic-engine/patch.jar", "not-a-mimic-engine/patch.jar" in names, True),
                         ("assets/not-a-mimic-engine/icon.png", "assets/not-a-mimic-engine/icon.png" in names, True),
                         ("stale mimic-engine/ entries", len(old_bin), 0),
                         ("stale assets/mimic-engine/icon.png", "assets/mimic-engine/icon.png" in names, False)]:
    good = hit == want
    ok = ok and good
    print(("    [ok] " if good else "    [MISS] ") + "%s: %s (want %s)" % (label, hit, want))

# the classes inside must reference the new constants
for cls, needles in [("mimicengine/Launch.class", [b"not-a-mimic-engine", b"mimic-engine", b"[Not-A-Mimic-Engine] "]),
                     ("mimicengine/ForgePreLaunch.class", [b"not_a_mimic_engine"]),
                     ("mimicengine/PreLaunch.class", [b"not-a-mimic-engine"]),
                     ("mimicengine/render/RenderSettings.class", [b"not-a-mimic-engine/render-settings.txt"])]:
    blob = z.read(cls)
    print("--- " + cls)
    for n in needles:
        hit = n in blob
        ok = ok and hit
        print(("    [ok] " if hit else "    [MISS] ") + repr(n.decode()))

print("=== " + ("ALL OK" if ok else "FAILURES ABOVE"))
sys.exit(0 if ok else 1)