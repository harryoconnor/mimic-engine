"""probe_watchdog.py : exe strings around the watchdog flag + items stage."""
import re, pathlib
exe = pathlib.Path(r"C:/Users/Desktop/Desktop/mimic-engine/program/MimicEngine.exe").read_bytes()
def hits(needle, label, maxhits=10, span=200):
    out=[]; start=0
    while len(out)<maxhits:
        i=exe.find(needle,start)
        if i<0: break
        ctx=exe[max(0,i-span//2):i+len(needle)+span//2]
        out.append((i,re.sub(rb"[^\x20-\x7e]",b".",ctx).decode()))
        start=i+1
    print("-- %s (%r): %d hits" % (label,needle,len(out)))
    for i,t in out: print("   @%d: %s" % (i,t))
hits(b"--watchdog","watchdog flag")
hits(b"watchdog","watchdog any")
hits(b"has not moved on","no-progress msg")
hits(b"moved on","progress msg")
hits(b"the loader: the items","items stage name")
hits(b"items to hold","items-to-hold")
hits(b"the items","stage names")
hits(b"--no-watchdog","no watchdog")
hits(b"deadline","deadline")
