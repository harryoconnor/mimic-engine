# 0.1.15 survey: common.glsl directive anatomy — every #define/#ifndef/#const relevant
# to the final pass, plus pipelineSettings.glsl and colors/blocklightColors.glsl heads.
# Usage: python tools/probe_pack_common.py [ZIP]
import zipfile, sys, re

ZIP = sys.argv[1] if len(sys.argv) > 1 else \
    r"C:\Users\Desktop\curseforge\minecraft\Instances\Actions & Better [ON JAVA] (1)\shaderpacks\ComplementaryReimagined_r5.10.1.zip"

z = zipfile.ZipFile(ZIP)

def scan(name, patterns):
    src = z.read(name).decode("utf-8", "replace")
    print("\n===== " + name + " (" + str(len(src.splitlines())) + " lines) =====")
    for i, line in enumerate(src.splitlines(), 1):
        for p in patterns:
            if re.search(p, line):
                print("%4d: %s" % (i, line.strip()))
                break

scan("shaders/lib/common.glsl", [
    r"^\s*#\s*(define|undef|ifndef|ifdef|if|elif|else|endif|include|version)",
    r"shadowDistance", r"VIGNETTE_R", r"UNDERWATER_DISTORTION", r"\bTAA\b",
    r"WORLD_SPACE_REFLECTIONS_INTERNAL", r"COLORED_LIGHTING_INTERNAL",
    r"IRIS_FEATURE", r"IS_IRIS", r"MC_VERSION", r"IRIS_VERSION",
])
scan("shaders/lib/pipelineSettings.glsl", [r"."])
scan("shaders/lib/util/commonFunctions.glsl", [r"GetLuminance", r"^\s*#\s*(define|include)"])
scan("shaders/lib/colors/blocklightColors.glsl", [r"^\s*#\s*(define|include|if)"])