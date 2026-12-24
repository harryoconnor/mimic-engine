"""probe_exe7.py : the RENAME decision - does the exe hardcode "mimic-engine/" relative to --game-dir,
or derive its settings folder from its own executable path? (The mod is becoming Not-A-Mimic-Engine:
its own folder renames, but the exe's options.txt/account/logs stay wherever the exe puts them.)
Checks: every "mimic-engine"/"mimic_engine"/"Mimic Engine" literal (ASCII + UTF-16), byte context
around each hit, the options/account/logs path fragments, and exe-path APIs."""
import re, pathlib

EXE = pathlib.Path(r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe")
data = EXE.read_bytes()

def ascii_strings(b):
    return [s.decode() for s in re.findall(rb"[\x20-\x7e]{4,}", b)]

def utf16_strings(b):
    return [m.group().decode("utf-16-le") for m in re.finditer(rb"(?:[\x20-\x7e][\x00]){4,}", b)]

a, u = ascii_strings(data), utf16_strings(data)
all_s = a + u

def show(rx, label, limit=60, src=None):
    p = re.compile(rx, re.I)
    seen, out = set(), []
    for s in (src if src is not None else all_s):
        if p.search(s) and s not in seen:
            seen.add(s)
            out.append(s)
    print(f"\n=== {label} ({len(out)}) ===")
    for h in out[:limit]:
        print("  ", h[:220])

show(r"mimic[-_ ]?engine", "mimic engine (any spelling, any encoding)")
show(r"not[-_ ]?a[-_ ]?mimic", "not-a-mimic (pre-existing?)")

def ctx(needle, label, span=200, maxhits=6):
    print(f"\n=== byte context around {label!r} ===")
    start, n = 0, 0
    while n < maxhits:
        i = data.find(needle, start)
        if i < 0:
            break
        lo = max(0, i - span)
        chunk = data[lo:i + len(needle) + span]
        printable = "".join(chr(c) if 32 <= c < 127 else "." for c in chunk)
        print(f"  [{i}] {printable}")
        start = i + len(needle)
        n += 1
    if n == 0:
        print("   (not found)")

ctx(b"mimic-engine/", "mimic-engine/ (hardcoded relative path?)")
ctx(b"mimic-engine", "mimic-engine (any)")
ctx(b"/options.txt", "/options.txt")
ctx(b"options.txt", "options.txt")
ctx(b"account", "account", maxhits=4)
ctx(b"logs", "logs", maxhits=4)
ctx(b"GetModuleFileName", "GetModuleFileName (exe-path API)")
ctx(b"..\\", r"..\ (parent-dir fragments)")

print("\n=== strings that look like exe-side relative paths ===")
for s in all_s:
    if re.search(r"(^|[/\\])(mimic[-_]|options\.txt|account|logs|bin|data|worlds|saves)([/\\]|$)", s) and len(s) < 160:
        print("  ", s)