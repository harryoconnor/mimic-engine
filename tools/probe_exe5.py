"""probe_exe5.py : implement-vs-vestigial test for the exe's effect keys.
The exe strings contain mimic_god_rays, mimic_water_reflections, bloom_strength, ssao_strength,
motion_blur, depth_of_field, chromatic_aberration, wet_effect, particle_density, waving_blocks...
Earlier probes concluded "no bloom/godray/chroma strings" - that was WRONG (case/underscore misses).
Now: (1) UI labels (capitalized words) for these effects, (2) embedded GLSL uniform names,
(3) raw-byte context around mimic_god_rays / mimic_water_reflections, (4) occurrence counts,
(5) the AU engine options.txt tail (which mimic_* keys the engine itself wrote back)."""
import re, pathlib, collections

BIN = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\mimic-engine\bin")
exe = (BIN / "MimicEngine.exe").read_bytes()
STR = re.compile(rb"[\x20-\x7e]{4,}")
strings = [s.decode() for s in STR.findall(exe)]

def show(rx, label, limit=60):
    p = re.compile(rx)
    seen, out = set(), []
    for s in strings:
        if p.search(s) and s not in seen:
            seen.add(s)
            out.append(s)
    print(f"\n=== {label} ({len(out)}) ===")
    for h in out[:limit]:
        print("  ", h[:180])

# (1) UI labels: capitalized multi-word phrases mentioning our effects
show(r"(God|Ray|Shaft|Light Shaft|Water|Wave|Foam|Fresnel|Reflect|Refract|Absorb|Transparen|Bloom|Glow|Particle|Shadow|Vignette|Motion Blur|Depth of Field|Chromatic|Aberration|Waving|Wet|Cloud|Fog|Sky|Sun|Moon|Star|Aurora|Caustic|Distort|Grain|Dither|Tonemap|Exposure|HDR|Saturation|Contrast|Gamma|Color|Weather|Rain|Snow|Underwater|Lava|Nether|Portal)", "UI-label-ish phrases", 200)

# (2) embedded GLSL: extract strings that look like shader source, pull uniform/varying names
print("\n=== embedded GLSL strings ===")
glsl_strings = [s for s in strings if re.search(r"#version|gl_Position|gl_FragCoord|uniform |varying |in vec|out vec|sampler2D|texture\(", s)]
print(f"  {len(glsl_strings)} GLSL-ish strings")
unis = collections.Counter()
for s in glsl_strings:
    for m in re.finditer(r"\b(?:uniform|in|out)\s+(?:lowp|mediump|highp)?\s*\w+\s+(\w+)", s):
        unis[m.group(1)] += 1
godish = [u for u in unis if re.search(r"god|ray|shaft|bloom|water|wave|foam|fresnel|reflect|refract|caustic|particle|ssao|dof|depth|chroma|blur|vignette|fog|cloud|sun|wet|waving|distort|shadow", u, re.I)]
print("  effect-ish uniform/varying names:", sorted(godish)[:120])
print("  ALL uniform-ish names:", sorted(unis)[:200])

# (3) raw-byte context around key strings
def ctx(needle, label, span=260):
    i = exe.find(needle)
    print(f"\n=== context around {label!r} (byte {i}) ===")
    if i < 0:
        print("   (not found)")
        return
    lo = max(0, i - span)
    chunk = exe[lo:i + len(needle) + span]
    printable = "".join(chr(c) if 32 <= c < 127 else "." for c in chunk)
    print("   " + printable)

ctx(b"mimic_god_rays", "mimic_god_rays")
ctx(b"mimic_water_reflections", "mimic_water_reflections")
ctx(b"bloom_strength", "bloom_strength")
ctx(b"particle_density", "particle_density")
ctx(b"waving_blocks", "waving_blocks")

# (4) occurrence counts (a setting key appears in: parse table, apply code, UI)
print("\n=== occurrence counts ===")
for n in (b"mimic_god_rays", b"mimic_water_", b"bloom_strength", b"ssao_strength", b"motion_blur",
          b"depth_of_field", b"chromatic_aberration", b"particle_density", b"waving_blocks",
          b"mimic_taa", b"mimic_water_wave", b"mimic_fog", b"mimic_clouds", b"mimic_vignette",
          b"God Rays", b"god rays", b"Water", b"Bloom", b"Particle"):
    print(f"  {n.decode()!r}: {exe.count(n)}")

# (5) AU engine options.txt: which mimic_* keys did the engine write back?
opt = (BIN.parent / "options.txt").read_text(encoding="utf-8", errors="replace")
print("\n=== AU mimic-engine/options.txt: mimic_* + effect keys ===")
for line in opt.splitlines():
    if re.match(r"^(mimic_|.*(?i:god|water|bloom|particle|waving|wet|dof|depth|chroma|motion|ssao|vignette|fog|cloud|sun|sky))", line):
        print("  ", line[:120])
print("\n  (total lines:", len(opt.splitlines()), ")")