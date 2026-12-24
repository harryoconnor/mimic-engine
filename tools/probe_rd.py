"""probe_rd.py : what the exe says around render-distance / water-vision / anisotropy / clouds / vignette.
Dumps every embedded string containing a key pattern, with neighbours, so the unit (chunks vs blocks)
and the option keys the engine writes can be pinned down."""
import re

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()
strings = [m.group(0).decode("ascii", "replace") for m in re.finditer(rb"[ -~]{4,}", data)]
KEYS = re.compile(r"render[-_ ]?distance|renderDistance|water[-_ ]?vision|anisotrop|cloud|vignette|shadowDistance|shadow_distance|taa|fxaa|ssao|god ?ray|bloom|emissive|oit|transparen|panorama|chunks|blocks", re.I)
seen = set()
for i, s in enumerate(strings):
    if KEYS.search(s) and s not in seen:
        seen.add(s)
        print(repr(s))
print("----", len(seen), "matches")