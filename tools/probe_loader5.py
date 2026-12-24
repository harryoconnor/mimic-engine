import zipfile, re

z = zipfile.ZipFile(r'C:/Users/Desktop/curseforge/minecraft/Install/libraries/net/neoforged/fancymodloader/loader/11.0.16/loader-11.0.16.jar')
pat = re.compile(rb'[\x20-\x7e]{4,}')

print('===== readers package')
for n in sorted(z.namelist()):
    if '/readers/' in n and n.endswith('.class'):
        print(' ', n)

print('===== IModFile$Type ALL strings')
d = z.read('net/neoforged/neoforgespi/locating/IModFile$Type.class')
for m in pat.finditer(d):
    print('  ', m.group().decode()[:100])

print('===== JarModsDotTomlModFileReader ALL strings')
d = z.read('net/neoforged/fml/loading/moddiscovery/readers/JarModsDotTomlModFileReader.class')
for m in pat.finditer(d):
    s = m.group().decode()
    if s[0] not in '()[]L<' and not s.startswith(('java/', 'org/', 'com/', 'net/neoforged/neoforgespi/locating/IModFile')):
        print('  ', s[:170])