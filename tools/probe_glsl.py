"""probe_glsl.py : exact lines for TAA_DEFINE, BORDER_FOG, VIGNETTE_R, CAVE_FOG, ENTITY_SHADOW, shadowDistance, FXAA_DEFINE in common.glsl."""
import re, zipfile

PACK = r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\shaderpacks\ComplementaryReimagined_r5.9.3.zip"
zf = zipfile.ZipFile(PACK)
cg = zf.read("shaders/lib/common.glsl").decode("utf-8", "replace").splitlines()
PAT = re.compile(r"TAA_DEFINE|BORDER_FOG|VIGNETTE_R|CAVE_FOG|ENTITY_SHADOW|shadowDistance|FXAA_DEFINE|CLOUD_QUALITY|WATER_REFLECT|ANISOTROPIC_FILTER")
for i, line in enumerate(cg):
    if PAT.search(line):
        print(f"{i+1:5d} {line!r}")