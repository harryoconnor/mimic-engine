"""probe_pack.py : v0.1.9 grounding - value ranges/semantics of every pack name we want to map
(TAA stack, SSAO, PLAYER_SHADOW, BORDER_FOG, DETAIL_QUALITY, CLOUD_STYLE, RAIN_PUDDLES) from the
pack's shaders.properties (profile/screen/slider entries) and GLSL definition context."""
import re, zipfile

PACK = r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\shaderpacks\ComplementaryReimagined_r5.9.3.zip"
NAMES = ["TAA_DEFINE", "TAA_SMOOTHING", "TAA_JITTER", "FXAA_STRENGTH", "SSAO_QUALI_DEFINE", "PLAYER_SHADOW",
         "BORDER_FOG", "CAVE_FOG", "DETAIL_QUALITY", "CLOUD_STYLE", "RAIN_PUDDLES", "COLORED_LIGHTING",
         "SHADOW_QUALITY", "shadowMapResolution", "BLOOM_ENABLED", "BLOOM_STRENGTH", "LIGHTSHAFT_QUALI_DEFINE",
         "MOTION_BLUR_EFFECT", "CHROMA_ABERRATION", "WORLD_SPACE_REFLECTIONS", "BLOCK_REFLECT_QUALITY",
         "FXAA_DEFINE", "ANISOTROPIC_FILTER", "CLOUD_QUALITY", "ENTITY_SHADOW", "WATER_REFLECT_QUALITY", "shadowDistance"]

zf = zipfile.ZipFile(PACK)
namelist = zf.namelist()

print("==== shaders.properties: profile / screen / slider lines mentioning the names ====")
props = zf.read("shaders/shaders.properties").decode("utf-8", "replace")
for line in props.splitlines():
    ls = line.strip()
    if not ls or ls.startswith("#"):
        continue
    if ls.startswith(("profile.", "screen.", "sliders", "slider.")) or any(n.lower() in ls.lower() for n in NAMES):
        print("  ", ls[:220])

print("\n==== lang lines for the names (tooltips give the semantics) ====")
for entry in namelist:
    if entry.startswith("shaders/lang/") and entry.endswith(".lang"):
        text = zf.read(entry).decode("utf-8", "replace")
        for line in text.splitlines():
            if any(n.lower() in line.lower().replace("_", " ") or n.lower() in line.lower() for n in NAMES):
                print(f"  [{entry}] {line.strip()[:200]}")
        break  # first lang file is enough

print("\n==== GLSL definitions + 2 lines of context before each ====")
GLSL_EXT = (".glsl", ".fsh", ".vsh", ".frag", ".vert", ".geom", ".gsh", ".gba", ".inc")
for n in NAMES:
    shown = 0
    for entry in namelist:
        if shown >= 2:
            break
        if not entry.startswith("shaders/") or not entry.lower().endswith(GLSL_EXT):
            continue
        text = zf.read(entry).decode("utf-8", "replace")
        lines = text.splitlines()
        for i, line in enumerate(lines):
            if re.search(r"(?:#define\s+|const\s+\w+\s+)" + re.escape(n) + r"\b", line):
                print(f"  {n}  [{entry}]")
                for j in range(max(0, i - 2), i):
                    c = lines[j].strip()
                    if c:
                        print(f"      ctx: {c[:140]}")
                print(f"      def: {line.strip()[:160]}")
                shown += 1
                break
    if shown == 0:
        print(f"  {n}: NOT DEFINED in pack GLSL")
zf.close()