# Probe MimicEngine.exe strings for: external GLSL loading, shader dirs, presets, and the
# effect keywords we declared "missing" (bloom/godray/motionblur/chroma/WSR/shadow quality).
import re, pathlib, collections

BIN = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\mimic-engine\bin")
EXE = BIN / "MimicEngine.exe"
data = EXE.read_bytes()
print("exe size:", len(data))

# extract ASCII strings >= 5 chars
STR = re.compile(rb"[\x20-\x7e]{5,}")
strings = [s.decode() for s in STR.findall(data)]
print("strings:", len(strings))

def show(pattern, label, limit=40):
    rx = re.compile(pattern, re.I)
    hits = [s for s in strings if rx.search(s)]
    # dedupe preserving order
    seen, out = set(), []
    for h in hits:
        if h not in seen:
            seen.add(h)
            out.append(h)
    print(f"\n=== {label} ({len(out)}) ===")
    for h in out[:limit]:
        print("  ", h[:200])

show(r"\.glsl|\.fsh|\.vsh|\.frag|\.vert|\.geom|\.comp\b", "GLSL file extensions")
show(r"shaders?[\\/]", "shader paths")
show(r"\bload.{0,20}shader|shader.{0,20}(load|file|path|dir)|shaderPack|shaderpack", "shader loading")
show(r"graphicsPreset|graphicsMode|preset", "presets")
show(r"\bbloom", "bloom")
show(r"god ?ray|light ?shaft|godray", "god rays / light shafts")
show(r"motion ?blur|motionblur|\bblur", "motion blur / blur")
show(r"chroma|aberration", "chromatic aberration")
show(r"world.?space.?reflect|\bwsr\b|reflect", "reflections")
show(r"\bssao\b|ambient.?occlusion|\bao\b|aoStrength|ao_strength", "SSAO / AO")
show(r"shadow", "shadows")
show(r"mimic_[a-z_]+", "mimic_* settings")
show(r"^--?[a-z][a-z0-9_\-]{2,}$", "flags (dedup sample)", 80)

# also: data dir next to exe
print("\n=== bin dir ===")
for p in sorted(BIN.rglob("*")):
    if p.is_file():
        print(f"  {p.relative_to(BIN)}  ({p.stat().st_size})")