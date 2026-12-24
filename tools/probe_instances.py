import json, os, glob, sys

B = r'C:\Users\Desktop\curseforge\minecraft\Instances'
JAR = r'C:\Users\Desktop\Desktop\mimic-engine\build\mimic-engine-0.1.7+1.21.1.jar'
NEW = os.path.getsize(JAR)

print('build jar size (new):', NEW)
print()
rows = []
for inst in sorted(os.listdir(B)):
    d = os.path.join(B, inst)
    if not os.path.isdir(d):
        continue
    # manifest
    loader = mc = name = '?'
    mf = os.path.join(d, 'manifest.json')
    if os.path.isfile(mf):
        try:
            m = json.load(open(mf, encoding='utf-8-sig'))
            name = m.get('instanceName', inst)
            tg = m.get('targets') or []
            if tg:
                loader = tg[0].get('identifier', '?')
                mc = tg[0].get('version', '?')
            else:
                # old-style manifest: single 'minecraft' key, maybe dict {'identifier':..,'version':..}
                mcobj = m.get('minecraft', m.get('target', '?'))
                if isinstance(mcobj, dict):
                    loader = mcobj.get('identifier', '?')
                    mc = mcobj.get('version', '?')
                else:
                    loader = str(mcobj)
                    mc = m.get('latestVersion', '?')
        except Exception as e:
            loader = 'manifest-err: %s' % e
    if not name:
        name = inst
    # jars
    mods = os.path.join(d, 'mods')
    jars = []
    if os.path.isdir(mods):
        for f in os.listdir(mods):
            if 'mimic' in f.lower() and f.lower().endswith('.jar'):
                p = os.path.join(mods, f)
                jars.append((f, os.path.getsize(p)))
    status = 'NONE' if not jars else ('OK-1' if len(jars) == 1 and jars[0][1] == NEW else 'BAD(%d)' % len(jars))
    rows.append((name, loader, mc, jars, status))

print('%-58s | %-24s | %-8s | %s' % ('instanceName', 'loader', 'mcver', 'jars'))
for name, loader, mc, jars, status in rows:
    jtxt = ' | '.join('%s %d' % (j[0], j[1]) for j in jars) or '-'
    print('%-58s | %-24s | %-8s | %s  [%s]' % (name[:56], loader[:22], str(mc)[:7], jtxt[:120], status))

print()
print('summary: %d instances, %d with exactly one new jar' % (len(rows), sum(1 for r in rows if r[4] == 'OK-1')))