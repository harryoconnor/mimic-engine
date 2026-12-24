import zipfile, re, glob, os

roots = [r'C:\Users\Desktop\curseforge\minecraft\Install\libraries\net\neoforged',
         r'C:\Users\Desktop\Desktop\build\mc1211\libraries\net\neoforged',
         r'C:\Users\Desktop\Desktop\build\toolchain\net\neoforged']
jars = []
for r in roots:
    jars += glob.glob(os.path.join(r, '**', '*.jar'), recursive=True)

print('=== which jars define JavaFMLLanguageProvider / LowCodeFML ===')
for j in sorted(set(jars)):
    try:
        z = zipfile.ZipFile(j)
        for n in z.namelist():
            if 'JavaFMLLanguage' in n or 'LowCodeFML' in n or 'ILanguageProvider' in n:
                print('  %-90s %s' % (os.path.basename(j), n))
    except Exception:
        pass

print()
print('=== loader-4.0.45: strings mentioning javafml / lowcodefml / lang providers ===')
J = r'C:\Users\Desktop\curseforge\minecraft\Install\libraries\net\neoforged\fancymodloader\loader\4.0.45\loader-4.0.45.jar'
z = zipfile.ZipFile(J)
for n in z.namelist():
    if n.endswith('.class'):
        d = z.read(n)
        if b'javafml' in d.lower() or b'lowcodefml' in d.lower():
            print('  class w/ lang strings:', n)
            for s in re.findall(rb'[\x20-\x7e]{4,}', d):
                t = s.decode()
                if 'fml' in t.lower() and ('lang' in t.lower() or 'provider' in t.lower() or t.lower() in ('javafml', 'lowcodefml', 'java')):
                    print('     |', t[:120])

print()
print('=== language provider registry in loader-4.0.45 ===')
for n in z.namelist():
    if 'language' in n.lower() and n.endswith('.class'):
        print('  ', n)