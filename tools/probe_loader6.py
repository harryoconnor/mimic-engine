import zipfile, glob, struct, os

jars = glob.glob('C:/Users/Desktop/curseforge/minecraft/Install/libraries/net/neoforged/fancymodloader/loader/*/loader-*.jar')
jars += glob.glob('C:/Users/Desktop/Desktop/build/toolchain/fancymodloader/loader/*/loader-*.jar')
jars += glob.glob('C:/Users/Desktop/Desktop/build/mc1211/libraries/net/neoforged/fancymodloader/loader/*/loader-*.jar')
print('loader jars:')
for j in sorted(set(jars)):
    try:
        z = zipfile.ZipFile(j)
        d = z.read('net/neoforged/fml/common/Mod.class')
        major = struct.unpack_from('>H', d, 6)[0]
        has_depends = b'depends' in d
        print('  %-30s Mod.class major=%d (Java %d) depends-member=%s' % (os.path.basename(os.path.dirname(os.path.dirname(j))), major, major - 44, has_depends))
    except Exception as e:
        print('  %s: %s' % (j, e))

merg = glob.glob('C:/Users/Desktop/curseforge/minecraft/Install/libraries/net/neoforged/mergetool/*/mergetool-*-api.jar')
print('mergetool api jars:')
for j in sorted(merg):
    try:
        z = zipfile.ZipFile(j)
        d = z.read('net/neoforged/api/distmarker/Dist.class')
        major = struct.unpack_from('>H', d, 6)[0]
        print('  %-50s Dist.class major=%d' % (os.path.basename(j), major))
    except Exception as e:
        print('  %s: %s' % (j, e))

# also: what java does the 26.2 instance actually run on? check for a runtime the CF app knows
for p in ('C:/Users/Desktop/curseforge/minecraft/Install/java',
          'C:/Users/Desktop/AppData/Roaming/curseforge',
          'C:/Users/Desktop/curseforge/java'):
    print(p, '->', os.path.isdir(p))