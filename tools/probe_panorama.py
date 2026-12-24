"""probe_panorama.py : what does MimicEngine.exe know about the title-screen background / panorama?"""
import re, sys

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()
strings = re.findall(rb"[ -~]{4,}", data)
pats = sys.argv[1:] or [r"panorama", r"Panorama", r"panomos", r"title[_ .]", r"Title", r"TITLE",
                        r"background", r"Background", r"menu.*blur", r"blur", r"Blur",
                        r"dirt", r"pano", r"splash", r"Splash"]
seen = set()
for s in strings:
    t = s.decode("ascii", "replace")
    for p in pats:
        if re.search(p, t):
            if t not in seen:
                seen.add(t)
                print(t)
            break
print("----", len(seen), "matches")