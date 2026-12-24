import zipfile, re, sys

z = zipfile.ZipFile(r'C:/Users/Desktop/curseforge/minecraft/Install/libraries/net/neoforged/fancymodloader/loader/11.0.16/loader-11.0.16.jar')
pat = re.compile(rb'[\x20-\x7e]{6,}')
names = [
    'net/neoforged/fml/loading/moddiscovery/IncompatibleModReason.class',
    'net/neoforged/fml/loading/moddiscovery/readers/JarModsDotTomlModFileReader.class',
    'net/neoforged/fml/loading/moddiscovery/ModFileParser.class',
    'net/neoforged/fml/loading/moddiscovery/ModFileInfo.class',
    'net/neoforged/fml/loading/moddiscovery/locators/GameLocator.class',
]
for n in names:
    d = z.read(n)
    print('=====', n.split('/')[-1])
    seen = set()
    for m in pat.finditer(d):
        s = m.group().decode()
        if s in seen:
            continue
        seen.add(s)
        if s[0] in '()[' or s.startswith('L'):
            continue
        print('  ', s[:170])