import re
p = r"C:\Users\Desktop\Desktop\mimic-engine\tools\launch_combo.ps1"
s = open(p, encoding="utf-8-sig").read()
pat = re.compile(r'\$INST\s*=\s*Join-Path \$ROOT\s*"Instances\\[^"]+"')
s2, n = pat.subn('$INST   = Join-Path $ROOT "Instances\\\\Combo"', s)
print("replacements:", n)
assert n == 1
open(p, "w", encoding="utf-8").write(s2)
m = re.search(r'\$INST\s*=.*', s2)
print(m.group(0))