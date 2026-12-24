"""probe_panorama2.py : every panorama-ish string with context; how the title background is gated."""
import re

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()
strings = re.findall(rb"[ -~]{4,}", data)
KEYS = [b"panorama", b"Panorama", b"PANORAMA", b"pano", b"Pano",
        b"title_screen", b"TitleScreen", b"titleBackground", b"menu_panorama", b"menu/panorama",
        b"fade", b"Fade", b"FOAD"]
for s in strings:
    for k in KEYS:
        if k in s:
            t = s.decode("ascii", "replace")
            print(repr(t))
            break