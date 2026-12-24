# 0.1.15 survey: dump everything the pack-final display pass needs from a shaderpack zip:
#  - world0/final.vsh|fsh stubs (exact bytes)
#  - program/final.glsl (full)
#  - lib/uniforms.glsl sampler/uniform declarations
#  - shaders.properties: texture.*, program.*.enabled, profile.* lines
# Usage: python tools/probe_pack_final.py [ZIP]
import zipfile, sys

ZIP = sys.argv[1] if len(sys.argv) > 1 else \
    r"C:\Users\Desktop\curseforge\minecraft\Instances\Actions & Better [ON JAVA] (1)\shaderpacks\ComplementaryReimagined_r5.10.1.zip"

z = zipfile.ZipFile(ZIP)
names = z.namelist()
print("zip:", ZIP)
print("entries:", len(names))

def dump(n):
    print("\n===== " + n + " =====")
    try:
        print(z.read(n).decode("utf-8", "replace"))
    except KeyError:
        print("(absent)")

for n in ["shaders/world0/final.vsh", "shaders/world0/final.fsh",
          "shaders/world1/final.vsh", "shaders/world1/final.fsh",
          "shaders/world-1/final.vsh", "shaders/world-1/final.fsh",
          "shaders/lib/uniforms.glsl"]:
    dump(n)

dump("shaders/program/final.glsl")

print("\n===== shaders.properties (filtered) =====")
props = z.read("shaders/shaders.properties").decode("utf-8", "replace")
for line in props.splitlines():
    s = line.strip()
    if not s or s.startswith("#"):
        continue
    if (s.startswith("texture.") or s.startswith("profile.") or s.startswith("program.")
            or s.startswith("sliders") or "vignette" in s.lower()
            or s.startswith("uniform.float.") and any(k in s for k in ("viewWidth", "viewHeight", "cameraPosition", "frameTime", "isEyeInWater", "near", "far", "projection", "modelView"))):
        print(s)

print("\n===== world dirs =====")
wd = sorted(set(n.split("/")[1] for n in names if n.startswith("shaders/world") and len(n.split("/")) > 2))
print(wd)
print("\n===== program dir listing =====")
for n in sorted(names):
    if n.startswith("shaders/program/"):
        print(n)