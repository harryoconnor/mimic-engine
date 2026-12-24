import zipfile, re, json

z = zipfile.ZipFile(r'C:/Users/Desktop/curseforge/minecraft/Install/libraries/net/neoforged/fancymodloader/loader/11.0.16/loader-11.0.16.jar')

# 1) the message keys
lang = json.loads(z.read('lang/en_us.json').decode('utf-8'))
print('===== lang keys mentioning forge/fabric/neoforge mod loading')
for k, v in lang.items():
    if any(w in v.lower() for w in ('fabric mod', 'older version of neoforge', 'minecraft forge', 'old forge', ' bukkit', 'optifine')):
        print(' ', k, '=', v)

# 2) who calls IncompatibleModReason / how detection is ordered
pat = re.compile(rb'[\x20-\x7e]{6,}')
print('===== classes referencing IncompatibleModReason')
for n in z.namelist():
    if not n.endswith('.class') or 'IncompatibleModReason' in n:
        continue
    d = z.read(n)
    if b'IncompatibleModReason' in d:
        print(' ', n)

# 3) IModFile$Type constant names (raw, unfiltered)
print('===== IModFile$Type raw constants')
d = z.read('net/neoforged/neoforgespi/locating/IModFile$Type.class')
for m in pat.finditer(d):
    s = m.group().decode()
    if s.isupper() or s.replace('_', '').isalnum() and s.isupper():
        print('  UPPER:', s)
# also all constant-pool UTF8 via simple heuristic: print all strings with underscores
for m in pat.finditer(d):
    s = m.group().decode()
    if '_' in s and len(s) < 30:
        print('  US:', s)