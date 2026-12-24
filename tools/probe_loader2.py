import zipfile, re

z = zipfile.ZipFile(r'C:/Users/Desktop/curseforge/minecraft/Install/libraries/net/neoforged/fancymodloader/loader/11.0.16/loader-11.0.16.jar')
pat = re.compile(rb'[\x20-\x7e]{6,}')

# 1) where do the human messages live?
print('===== message search (all entries)')
for n in z.namelist():
    d = z.read(n)
    for key in (b'older version of NeoForge', b'Fabric mod', b'Forge or an older'):
        if key in d:
            print(' ', n, '->', key.decode())

# 2) IModFile$Type enum values
print('===== IModFile$Type')
for n in z.namelist():
    if n.endswith('IModFile$Type.class'):
        d = z.read(n)
        strs = sorted({m.group().decode() for m in pat.finditer(d)})
        print(' ', n)
        for s in strs:
            if not s.startswith(('(', ')', 'L', '[', '<')):
                print('   ', s[:120])

# 3) ModFileParser strings
print('===== ModFileParser')
d = z.read('net/neoforged/fml/loading/moddiscovery/ModFileParser.class')
for s in sorted({m.group().decode() for m in pat.finditer(d)}):
    if s[0] not in '()[]L<' and not s.startswith(('java/', 'net/', 'org/', 'com/')):
        print('   ', s[:160])