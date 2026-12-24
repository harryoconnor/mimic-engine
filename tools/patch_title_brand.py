# Patch the prebuilt exe's brand literals so every screen shows Not-A-Mimic-Engine.
# Static binary, address-referenced strings -> in-place same-slot replacement only.
# Each UTF-8 patch verifies the exact old bytes first; the u16 version-info values keep
# their wValueLength (13 chars = 26 bytes) so no structural field changes.
# Finally: refresh the MimicEngine.exe line (SHA256 + SIZE) in program/files.txt.
import hashlib, re, sys

EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
MANIFEST = r"C:\Users\Desktop\Desktop\mimic-engine\program\files.txt"

data = bytearray(open(EXE, "rb").read())
orig_len = len(data)

def patch8(off, old, new):
    """Write `new` (with NUL) over the slot holding `old` (with NUL). new must be <= len(old)."""
    assert bytes(data[off:off + len(old)]) == old, f"@{off}: expected {old!r}, found {bytes(data[off:off+len(old)])!r}"
    assert len(new) <= len(old), f"@{off}: {new!r} longer than slot"
    data[off:off + len(new)] = new
    # trailing bytes of the old slot keep their old content (the old NUL stays a NUL)
    print(f"patched @{off}: {old!r} -> {new[:len(new)-1].decode()!r} (slot {len(old)}B, wrote {len(new)}B)")

def u16str(b):
    """Decode a u16 string, stopping at the first NUL char."""
    out = []
    for i in range(0, len(b) - 1, 2):
        c = b[i] | (b[i + 1] << 8)
        if c == 0:
            break
        out.append(chr(c))
    return "".join(out)

def patch16(off, old, new):
    """u16 value of identical byte length; pad `new` with NUL chars."""
    assert bytes(data[off:off + len(old)]) == old, f"@{off} (u16): expected {old!r}"
    assert len(new) <= len(old), f"@{off} (u16): new longer than old"
    new = new + b"\x00" * (len(old) - len(new))
    data[off:off + len(old)] = new
    print(f"patched @{off} (u16): {u16str(old)!r} -> {u16str(new)!r}")

# --- UTF-8 literals -----------------------------------------------------------
# 1. the 19-byte slot holding "Mimic Engine 0.2.1" - exact fit for the new brand
patch8(45099211, b"Mimic Engine 0.2.1\x00", b"Not-A-Mimic-Engine\x00")
# 2. the standalone product-name slot (13B, no slack): "Not-A-Mimic" + NUL, old NUL stays
patch8(44893819, b"Mimic Engine\x00", b"Not-A-Mimic\x00")
# 3. the title-screen footer fragment " (Mimic Engine " (16B slot): keep the trailing space
patch8(45350130, b" (Mimic Engine \x00", b" (Not-A-Mimic \x00")
# 4. its neighbour "/Mimic Engine " (15B slot)
patch8(45350115, b"/Mimic Engine \x00", b"/Not-A-Mimic \x00")
# 5. the settings-menu page label "Mimic Engine Settings" (22B slot)
patch8(44621838, b"Mimic Engine Settings\x00", b"Not-A-Mimic Settings\x00")

# --- UTF-16 version info (FileDescription + ProductName values) -----------------
me16 = "Mimic Engine".encode("utf-16-le")
na16 = "Not-A-Mimic".encode("utf-16-le")
hits = [m.start() for m in re.finditer(re.escape(me16), bytes(data))]
vi = [o for o in hits if 53169000 <= o <= 53170500]
assert len(vi) == 2, f"expected 2 u16 'Mimic Engine' values in the version-info block, found {vi}"
for o in vi:
    patch16(o, me16 + b"\x00\x00", na16 + b"\x00\x00")  # 26B value slot (wValueLength 13)

assert len(data) == orig_len, "size changed - in-place patching only"
open(EXE, "wb").write(bytes(data))

sha = hashlib.sha256(bytes(data)).hexdigest()
size = len(data)
print(f"\nexe patched: {size} bytes, sha256 {sha}")

# --- refresh the manifest line ---------------------------------------------------
lines = open(MANIFEST, encoding="utf-8").read().splitlines()
out, seen = [], False
for ln in lines:
    if ln.endswith(" MimicEngine.exe"):
        parts = ln.split()
        assert len(parts) == 3 and parts[2] == "MimicEngine.exe", ln
        assert parts[1] == str(size), f"size changed? manifest {parts[1]} vs {size}"
        out.append(f"{sha} {size} MimicEngine.exe")
        seen = True
        print(f"manifest: {ln!r}\n      -> {out[-1]!r}")
    else:
        out.append(ln)
assert seen, "no MimicEngine.exe line in the manifest"
open(MANIFEST, "w", encoding="utf-8", newline="\n").write("\n".join(out) + "\n")
print("manifest updated")

# --- verify: re-read and dump every patched region --------------------------------
v = open(EXE, "rb").read()
for label, off, n in (("ME 0.2.1 slot", 45099211, 19), ("standalone product", 44893819, 13),
                      ("footer fragment", 45350130, 16), ("slash fragment", 45350115, 15),
                      ("settings label", 44621838, 22)):
    print(f"{label}: {v[off:off+n+8]!r}")
for o in vi:
    print(f"version-info value @{o}: {u16str(v[o:o+26])!r}")
print("old brand still in exe:", len(re.findall(re.escape(b"Mimic Engine"), v)), "utf8 'Mimic Engine' occurrences (was 60)")