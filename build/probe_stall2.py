import re
EXE = r"C:\Users\Desktop\Desktop\mimic-engine\program\MimicEngine.exe"
data = open(EXE, "rb").read()
for pat in [rb"stall", rb"--hang-test", rb"--tick-hang-test", rb"--region-watchdog"]:
    offs = [m.start() for m in re.finditer(re.escape(pat), data)]
    print(f"=== {pat.decode()}: {len(offs)} occurrences ===")
    for o in offs:
        ctx = data[max(0, o - 220):o + 320]
        runs = re.findall(rb"[\x20-\x7e]{4,}", ctx)
        print(f"@{o}: " + " | ".join(r.decode() for r in runs))
        print()