# Round 4: exact slot boundaries, PE layout, and every remaining brand literal.
import re, struct

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()

# --- PE header: image base + sections (so we can map offsets -> RVA/section) ---
pe_off = struct.unpack_from("<I", data, 0x3C)[0]
machine, nsec, _, _, _, _, szopt, _, _, _ = struct.unpack_from("<HHIIIHHHHH", data, pe_off + 4)
opt = pe_off + 24
magic = struct.unpack_from("<H", data, opt)[0]
image_base = struct.unpack_from("<Q", data, opt + 24)[0] if magic == 0x20B else struct.unpack_from("<I", data, opt + 28)[0]
sec_off = opt + szopt
sections = []
for i in range(nsec):
    o = sec_off + 40 * i
    name = data[o:o+8].rstrip(b"\x00").decode("latin1")
    vsize, vaddr, rsize, raddr = struct.unpack_from("<IIII", data, o + 8)
    sections.append((name, vaddr, vsize, raddr, rsize))
print(f"PE+ machine={machine:#x} magic={magic:#x} imageBase={image_base:#x} sections={nsec}")
for s in sections:
    print("  sec", s[0], f"vaddr={s[1]:#x} vsize={s[2]:#x} rawoff={s[3]:#x} rawsize={s[4]:#x}")

def where(off):
    for name, vaddr, vsize, raddr, rsize in sections:
        if raddr <= off < raddr + rsize:
            return f"{name} rva={vaddr + (off - raddr):#x}"
    return "?"

def show(label, needle, ctx=64, limit=12):
    offs = [m.start() for m in re.finditer(re.escape(needle), data)]
    print(f"\n=== {label}: {len(offs)} ===")
    for o in offs[:limit]:
        print(f"@ {o} (0x{o:x}) [{where(o)}]:", repr(data[max(0, o - ctx):o + len(needle) + ctx]))

show("wide ctx 45350130 region", data[45350040:45350240], ctx=0, limit=1)
show("Minecraft 1.21.1", b"Minecraft 1.21.1")
show("0.2.1", b"0.2.1")
show("MimicEngine utf8", b"MimicEngine", ctx=40, limit=20)
show("space-Mimic Engine", b" Mimic Engine", ctx=40, limit=12)
show("Mimic Engine space", b"Mimic Engine ", ctx=40, limit=12)

# --- full version-info block dump (u16 region) ---
print("\n=== version info block 53169500..53170100 ===")
blk = data[53169500:53170100]
print(repr(blk))

# --- slot analysis: exact bytes around each patch candidate ---
for label, off, n in (("footer frag ' (Mimic Engine '", 45350130, 16),
                      ("slash frag '/Mimic Engine '", 45350115, 15),
                      ("standalone product", 44893819, 13),
                      ("0.1.6 literal", 45086269, 6),
                      ("ME 0.2.1", 45099211, 19)):
    print(f"\n--- {label} @ {off} ---")
    print("before:", repr(data[off-24:off]))
    print("slot  :", repr(data[off:off+n+16]))

# pointer/reference scan: any 4-byte LE equal to imageBase+rva of candidates?
def sec_of(off):
    for name, vaddr, vsize, raddr, rsize in sections:
        if raddr <= off < raddr + rsize:
            return vaddr + (off - raddr)
    return None

for label, off in (("footer frag", 45350130), ("slash frag", 45350115),
                   ("standalone", 44893819), ("0.1.6", 45086269), ("ME 0.2.1", 45099211)):
    rva = sec_of(off)
    va = image_base + rva
    hits = [m.start() for m in re.finditer(re.escape(struct.pack("<I", va)), data)]
    print(f"\nrefs to {label} (VA {va:#x}): {len(hits)}", [hex(h) for h in hits[:6]])