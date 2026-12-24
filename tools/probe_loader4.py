import zipfile, re

z = zipfile.ZipFile(r'C:/Users/Desktop/curseforge/minecraft/Install/libraries/net/neoforged/fancymodloader/loader/11.0.16/loader-11.0.16.jar')
pat = re.compile(rb'[\x20-\x7e]{5,}')
for n in z.namelist():
    if 'DiscoveryPipeline' in n or n.endswith('ModDiscoverer.class') or 'AbstractJarFileModProvider' in n or 'JarInclusionValidator' in n:
        d = z.read(n)
        print('=====', n)
        seen = set()
        for m in pat.finditer(d):
            s = m.group().decode()
            if s in seen:
                continue
            seen.add(s)
            if s[0] in '()[]L<' or s.startswith(('java/', 'org/', 'com/')):
                continue
            print('  ', s[:170])