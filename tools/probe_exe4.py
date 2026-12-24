"""probe_exe4.py : the exe's COMPLETE effect space - every mimic_* key, every effect-synonym string
(water/particle/sun/ray/shaft/caustic/wave/foam/flare/lens/glint/bubble/ripple/reflect/refract/displace/
normal/bump/parallax), the bin/data tree, and whether any data file holds GLSL source text.
Purpose: before building our own renderer from scratch, confirm exactly what the exe already has."""
import re, pathlib, collections

BIN = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\mimic-engine\bin")
data = (BIN / "MimicEngine.exe").read_bytes()
STR = re.compile(rb"[\x20-\x7e]{4,}")
strings = [s.decode() for s in STR.findall(data)]

def show(rx, label, limit=80):
    p = re.compile(rx, re.I)
    seen, out = set(), []
    for s in strings:
        if p.search(s) and s not in seen:
            seen.add(s)
            out.append(s)
    print(f"\n=== {label} ({len(out)}) ===")
    for h in out[:limit]:
        print("  ", h[:200])

show(r"^mimic_[a-z0-9_]+$", "mimic_* keys (complete)", 200)
show(r"^(water|particle|sun|ray|shaft|caustic|wave|foam|flare|lens|glint|sparkle|bubble|ripple|reflect|refract|displace|parallax|normal|bump)[a-z0-9_]*$", "effect-ish bare keys", 120)
show(r"water|particle|caustic|foam|wave|ripple|refract|reflect|displace|parallax|sun|ray|shaft|flare|glint|lens", "effect synonyms anywhere", 150)
show(r"^(god|sun|sky|cloud|fog|weather|rain|snow)[a-z0-9_]*$", "sky/weather keys", 80)
show(r"^(ssao|bloom|taa|fxaa|msaa|ssaa|occlusion|shadow|vignette|distort|blur|chroma|aberration|grain|dither|hdr|exposure|tonemap|color|saturation|brightness|gamma|contrast)[a-z0-9_]*$", "post-ish keys", 120)
show(r"^--?[a-z][a-z0-9_\-]{2,}$", "ALL flags (complete)", 200)

print("\n=== bin/data tree ===")
d = BIN / "data"
if d.exists():
    for p in sorted(d.rglob("*")):
        if p.is_file():
            print(f"  {p.relative_to(BIN)}  ({p.stat().st_size})")
else:
    print("  (no data dir)")
    for p in sorted(BIN.rglob("*")):
        if p.is_file() and p.suffix.lower() not in (".exe", ".dll"):
            print(f"  {p.relative_to(BIN)}  ({p.stat().st_size})")

print("\n=== GLSL source inside data files? ===")
GLSL = re.compile(rb"gl_Position|gl_FragColor|#version\s+(4[0-6]0|3[0-3]0)|uniform\s+\w+")
if d.exists():
    for p in sorted(d.rglob("*")):
        if p.is_file():
            blob = p.read_bytes()
            hits = GLSL.findall(blob)
            if hits:
                print(f"  {p.relative_to(BIN)}: {len(hits)} GLSL hits, e.g. {hits[0]!r}")
else:
    print("  (no data dir to scan)")

# any shader-like text embedded in the exe itself (the embedded GLSL shows as strings)
print("\n=== GLSL text embedded in the exe ===")
emb = [s for s in strings if "gl_Position" in s or "#version" in s or "gl_FragCoord" in s]
print(f"  {len(emb)} strings containing GLSL keywords")
for s in emb[:10]:
    print("   ", s[:160])