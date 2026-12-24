import re
exe = open(r"C:/Users/Desktop/curseforge/minecraft/Instances/Combo/not-a-mimic-engine/bin/MimicEngine.exe","rb").read()
def ctx(pat, w=160, limit=8):
    out=[]
    for m in re.finditer(re.escape(pat).encode() if isinstance(pat,str) else pat, exe):
        s=max(0,m.start()-w//2); out.append(exe[s:m.start()+w//2].decode("utf-8","replace"))
        if len(out)>=limit: break
    return out
for p in ["exit code","the quit","quit the program","the window closed","closed the window","ended with","exit 1","exit 0","EXITCODE","SetExitCode","the title screen","play the world","the world's start"]:
    hits = ctx(p)
    print(f"=== {p!r}: {len(hits)} shown")
    for h in hits[:4]:
        print("   ", h.replace("\x00"," ")[:200])
