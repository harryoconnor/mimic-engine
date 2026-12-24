import zipfile, struct, re

z = zipfile.ZipFile(r'C:/Users/Desktop/Desktop/mimic-engine/build/mimic-engine-0.1.7+1.21.1.jar')
names = z.namelist()

print('===== entry classes')
for n in sorted(names):
    if n.endswith('.class') and 'mimicengine' in n:
        d = z.read(n)
        minor, major = struct.unpack_from('>HH', d, 4)
        print('  %-45s major=%d (Java %d)' % (n, major, major - 44))

print('===== metadata')
for n in ('fabric.mod.json', 'META-INF/mods.toml', 'META-INF/neoforge.mods.toml'):
    d = z.read(n).decode('utf-8')
    print('  --', n, '(stamped: %s)' % ('${version}' not in d))
    if n == 'fabric.mod.json':
        print('     minecraft dep:', re.search(r'"minecraft":\s*"([^"]+)"', d).group(1))
    else:
        for line in d.splitlines():
            s = line.strip()
            if s.startswith(('modLoader', 'loaderVersion', 'modId', 'version', 'versionRange', 'mandatory')):
                print('    ', s)

print('===== NeoForgePreLaunch annotation')
d = z.read('mimicengine/NeoForgePreLaunch.class')
print('  references net/neoforged/fml/common/Mod:', b'net/neoforged/fml/common/Mod' in d)
print('  annotation Lnet/neoforged/fml/common/Mod;:', b'Lnet/neoforged/fml/common/Mod;' in d)
d2 = z.read('mimicengine/ForgePreLaunch.class')
print('  ForgePreLaunch references net.minecraftforge.fml.common.Mod:', b'net/minecraftforge/fml/common/Mod' in d2)
print('  ForgePreLaunch.boot exists:', b'boot' in d2)

print('===== patch + program')
print('  patch.jar:', 'mimic-engine/patch.jar' in names, z.getinfo('mimic-engine/patch.jar').file_size if 'mimic-engine/patch.jar' in names else '')
print('  bin/MimicEngine.exe:', 'mimic-engine/bin/MimicEngine.exe' in names)
print('  files.txt version line:', [l for l in z.read('mimic-engine/bin/files.txt').decode().splitlines() if l.startswith('# version')])