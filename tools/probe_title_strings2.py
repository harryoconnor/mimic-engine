# Round 2: which exact literal feeds the title-screen tag "(Mimic Engine 0.1.6)"?
import re

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()

def show(label, needle, ctx=56, limit=8):
    offs = [m.start() for m in re.finditer(re.escape(needle), data)]
    print(f"\n=== {label}: {len(offs)} occurrence(s) ===")
    for o in offs[:limit]:
        print(f"@ {o} (0x{o:x}):", repr(data[max(0, o - ctx):o + len(needle) + ctx]))
    return offs

show("name+version", b"Mimic Engine 0")
show("engine version", b"0.1.6")
show("mc title fmt", b"Minecraft %")
show("paren fmt", b"(%s")
show("product name key", b"product")
# the standalone product-name string and its exact neighbours
o = 44893819
print("\n=== around 44893819 (standalone candidate) ===")
print(repr(data[o - 96:o + 96]))
# every standalone 'Mimic Engine\0' (preceded by \0 or start)
print("\n=== standalone 'Mimic Engine\\0' occurrences ===")
for m in re.finditer(rb"(?:\x00|Mimic Engine\x00)", data):
    pass
cnt = 0
for m in re.finditer(rb"\x00Mimic Engine\x00", data):
    cnt += 1
    o = m.start() + 1
    print(f"@ {o} (0x{o:x}):", repr(data[o - 24:o + 40]))
print("standalone count:", cnt)