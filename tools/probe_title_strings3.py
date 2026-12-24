# Round 3: pin down every literal that can put the brand on a screen.
import re

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()

def show(label, needle, ctx=48, limit=10):
    offs = [m.start() for m in re.finditer(re.escape(needle), data)]
    print(f"\n=== {label}: {len(offs)} ===")
    for o in offs[:limit]:
        print(f"@ {o} (0x{o:x}):", repr(data[max(0, o - ctx):o + len(needle) + ctx]))

show("Engine 0.1.6", b"Engine 0.1.6")
show("paren Mimic", b"(Mimic")
show("Minecraft fmt paren", b"Minecraft %s (")
show("u16 Mimic Engine", "Mimic Engine".encode("utf-16-le"))
show("u16 Mimic", "Mimic".encode("utf-16-le"))
show("splash", b"Splash")
show("loading tag", b"Loading")
show("window title", b"title")
show("Mimic Engine 0.2.1 neighbours", b"Mimic Engine 0.2.1", ctx=80, limit=3)
show("0.1.6 neighbours", b"\x000.1.6\x00", ctx=80, limit=3)