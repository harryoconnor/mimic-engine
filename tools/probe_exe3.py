# Focused probe: exact CLI flags + settings around shadow/AO/TAA/quality/import-folder semantics.
import re, pathlib

BIN = pathlib.Path(r"C:\Users\Desktop\curseforge\minecraft\Instances\All Ultimate Selection [The Ultimate All-in-One Mods]\mimic-engine\bin")
data = (BIN / "MimicEngine.exe").read_bytes()
STR = re.compile(rb"[\x20-\x7e]{4,}")
strings = [s.decode() for s in STR.findall(data)]

def show(rx, label, limit=60):
    p = re.compile(rx, re.I)
    seen, out = set(), []
    for s in strings:
        if p.search(s) and s not in seen:
            seen.add(s)
            out.append(s)
    print(f"\n=== {label} ({len(out)}) ===")
    for h in out[:limit]:
        print("  ", h[:220])

# all flags containing these keywords
show(r"^--?[a-z0-9_\-]*(shadow|ao|occlu|taa|msaa|ssaa|qual|distort|godray|bloom|blur|chroma|reflect|water|fog|cloud|glint|vignette|preset|graph)[a-z0-9_\-]*$", "quality-ish flags")
# context around import folder / import semantics
show(r"import", "import", 40)
# options.* keys (vanilla-compatible settings the engine reads/writes)
show(r"^options\.[a-z_.]+$", "options.* keys", 80)
# ao / ambient occlusion context
show(r"ambient|occlu|\bao\b|ao ", "AO context", 40)
# shadow quality / resolution / distance settings
show(r"shadow(distance|map|resolution|quality|render)|render(shadow|Distance)|shadowDistance|updateInterval", "shadow settings", 40)
# graphics preset values
show(r"^(fast|fancy|fabulous|ultimate|high|medium|low|custom)$", "preset values", 20)
show(r"preset.*(fast|fancy|fabulous)|graphics mode", "preset semantics", 20)