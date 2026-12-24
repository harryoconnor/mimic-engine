import zipfile, struct, re, os

J = r'C:\Users\Desktop\curseforge\minecraft\Install\libraries\net\neoforged\fancymodloader\loader\4.0.45\loader-4.0.45.jar'
z = zipfile.ZipFile(J)

print('===== loader-4.0.45 parser-related classes =====')
for n in z.namelist():
    if 'moddiscovery' in n and n.endswith('.class'):
        print('  ', n)

print('===== ModFileParser strings =====')
d = z.read('net/neoforged/fml/loading/moddiscovery/ModFileParser.class')
strs = re.findall(rb'[\x20-\x7e]{4,}', d)
for s in strs:
    t = s.decode()
    if any(k in t.lower() for k in ('modloader', 'loader', 'toml', 'json', 'version', 'lang')):
        print('   |', t)

print('===== JarModsDotTomlModFileReader strings =====')
d = z.read('net/neoforged/fml/loading/moddiscovery/readers/JarModsDotTomlModFileReader.class')
for s in re.findall(rb'[\x20-\x7e]{4,}', d):
    t = s.decode()
    if any(k in t.lower() for k in ('modloader', 'loader', 'toml', 'json', 'lang', 'lowcode', 'java')):
        print('   |', t)

print('===== ModFileInfo strings =====')
d = z.read('net/neoforged/fml/loading/moddiscovery/ModFileInfo.class')
for s in re.findall(rb'[\x20-\x7e]{4,}', d):
    t = s.decode()
    if any(k in t.lower() for k in ('modloader', 'lang', 'java', 'lowcode', 'version')):
        print('   |', t)

# what ModLoaders exist in the loader?
print('===== ModLoader impls in loader jar =====')
for n in z.namelist():
    if 'ModLoader' in n and n.endswith('.class') and 'impl' in n.lower():
        print('  ', n)

# check lowcodefml presence
for n in z.namelist():
    if 'lowcode' in n.lower():
        print('  lowcode:', n)