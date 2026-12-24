import re
exe = open(r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/bin/MimicEngine.exe","rb").read()
def ctx(pat, w=260, limit=6):
    out=[]
    for m in re.finditer(re.escape(pat).encode() if isinstance(pat,str) else pat, exe):
        s=max(0,m.start()-w//2); out.append(exe[s:m.start()+w//2].decode("utf-8","replace"))
        if len(out)>=limit: break
    return out
for p in ["watchdog","--stall-stacks","stall","has not moved on","the frame","frame thread","the world's start","300","deadline","no close","the process ended"]:
    hits = ctx(p, limit=5)
    print(f"=== {p!r}: {len(hits)}")
    for h in hits[:5]:
        print("   ", h.replace("\x00"," ")[:240])
