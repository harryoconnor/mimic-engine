# Where does the title-screen tag "Mimic Engine" live in the prebuilt exe?
# Dump every occurrence of the name (UTF-8 and UTF-16LE) with surrounding bytes,
# so we can see terminators, slack and format strings around it.
import re, sys

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()
print("exe size", len(data))

for label, needle in (("utf8", "Mimic Engine".encode("utf-8")),
                      ("utf16", "Mimic Engine".encode("utf-16-le"))):
    offs = [m.start() for m in re.finditer(re.escape(needle), data)]
    print(f"\n=== {label}: {len(offs)} occurrence(s) ===")
    for o in offs:
        lo = max(0, o - 48)
        hi = min(len(data), o + len(needle) + 48)
        chunk = data[lo:hi]
        print(f"@ {o} (0x{o:x})")
        print("  before:", repr(chunk[:48]))
        print("  match :", repr(data[o:o + len(needle)]))
        print("  after :", repr(chunk[48:]))

# also look for the footer format and any brand/product-name overrides
for label, needle in (("footer fmt", b"Minecraft %"),
                      ("product", b"ProductName"),
                      ("brand", b"brand"),
                      ("not-a", b"Not-A-Mimic"),
                      ("not-a u16", "Not-A-Mimic".encode("utf-16-le"))):
    offs = [m.start() for m in re.finditer(re.escape(needle), data)]
    print(f"\n=== {label}: {len(offs)} occurrence(s) ===")
    for o in offs[:6]:
        print(f"@ {o}: ", repr(data[max(0, o - 32):o + 64]))