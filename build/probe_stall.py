import re
EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()
for pat in [rb"--stall-stacks", rb"stall", rb"--watchdog"]:
    offs = [m.start() for m in re.finditer(re.escape(pat), data)]
    print(f"=== {pat.decode()}: {len(offs)} occurrences ===")
    for o in offs[:12]:
        ctx = data[max(0, o - 100):o + 260]
        # printable ASCII runs only
        runs = re.findall(rb"[\x20-\x7e]{6,}", ctx)
        print(f"@{o}: " + " | ".join(r.decode() for r in runs[:6]))
    print()