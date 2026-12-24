"""probe_exe6.py : the exe's ACTUAL water / rays / particle / transparency surface.
exe5 proved no god_rays/water_*/bloom keys. Now pull the raw-byte context around the few
effect strings that DO exist (u_water_mask, sunstreak, MINECRAFT RAYS, improvedTransparency,
particles, ripples, wave, WATER_BORDER, ssao/SSAO, bloom/BLOOM, god/GOD) to see exactly what
the engine renders for water, rays, particles, and transparency."""
import re, pathlib

BIN = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\mimic-engine\bin")
exe = (BIN / "MimicEngine.exe").read_bytes()

def ctx(needle, label, span=300, nth=0):
    i, found = -1, 0
    start = 0
    while True:
        j = exe.find(needle, start)
        if j < 0:
            break
        if found == nth:
            i = j
            break
        found += 1
        start = j + 1
    print(f"\n=== {label!r} (hit #{nth}, byte {i}, total {exe.count(needle)}) ===")
    if i < 0:
        print("   (not found)")
        return
    lo = max(0, i - span)
    chunk = exe[lo:i + len(needle) + span]
    print("   " + "".join(chr(c) if 32 <= c < 127 else "." for c in chunk))

ctx(b"u_water_mask", "u_water_mask")
ctx(b"sunstreak", "sunstreak")
ctx(b"MINECRAFT RAYS", "MINECRAFT RAYS")
ctx(b"u_rays", "u_rays (RayCommand)", nth=0)
ctx(b"improvedTransparency", "improvedTransparency")
ctx(b"u_blended", "u_blended")
ctx(b"particles:", "particles: option")
ctx(b"particle_render_stats", "particle_render_stats")
ctx(b"ripples", "ripples")
ctx(b"WATER_BORDER", "WATER_BORDER")
ctx(b"water_level", "water_level")

print("\n=== case-insensitive effect-word counts ===")
for w in (b"ssao", b"bloom", b"god", b"ray", b"shaft", b"caustic", b"fresnel",
          b"refract", b"reflect", b"absorb", b"foam", b"wave", b"displace",
          b"parallax", b"normal map", b"bump", b"dof", b"depth of field",
          b"motion blur", b"chroma", b"grain", b"dither", b"tonemap", b"exposure",
          b"hdr", b"lut", b"color grade", b"saturation", b"water_mask", b"water_mask"):
    n = exe.lower().count(w.lower())
    if n:
        print(f"  {w.decode()!r}: {n}")

# the exe's own options keys (vanilla namespace) that mention effects
print("\n=== options.* / bare effect keys the exe parses (from strings near 'options.') ===")
STR = re.compile(rb"[\x20-\x7e]{3,}")
for s in STR.findall(exe):
    t = s.decode()
    if re.match(r"^(options\.)?(improved|taa|msaa|ssaa|vignette|water|particle|cloud|fog|shadow|ao|render|graphics|preset|fps|vsync|bob|gamma|brightness|gui|window|fullscreen|leaves|mipmap|biome|entity|occlusion|chunk)", t, re.I) and len(t) < 60:
        print("  ", t)