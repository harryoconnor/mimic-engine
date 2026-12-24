import os, re, json

B = r'C:\Users\Desktop\curseforge\minecraft\Instances'
TARGETS = ['All Ultimate Selection [The Ultimate All-in-One Mods]',
           'Create Ultimate Selection 2 _ Create Aeronautics  Create Addons & Aeronautics Addons',
           'All of Create']

for inst in TARGETS:
    d = os.path.join(B, inst)
    print('=' * 100)
    print('INSTANCE:', inst)
    # loader + version
    for fn in ('minecraftinstance.json', 'manifest.json'):
        p = os.path.join(d, fn)
        if os.path.isfile(p):
            m = json.load(open(p, encoding='utf-8-sig'))
            print('  meta:', m.get('name') or m.get('instanceName'), '| gameVersion:', m.get('gameVersion') or m.get('minecraftVersion'))
            break
    # mimic-engine artifacts in instance dir
    me = os.path.join(d, 'mimic-engine')
    if os.path.isdir(me):
        print('  mimic-engine dir EXISTS:', os.listdir(me)[:10])
        acc = os.path.join(me, 'account')
        if os.path.isdir(acc):
            for f in os.listdir(acc):
                print('    account/', f, '->', open(os.path.join(acc, f), errors='replace').read()[:200])
    else:
        print('  mimic-engine dir: MISSING (never extracted)')
    # jar presence
    mods = os.path.join(d, 'mods')
    if os.path.isdir(mods):
        for f in os.listdir(mods):
            if 'mimic' in f.lower():
                print('  mod jar:', f, os.path.getsize(os.path.join(mods, f)))
    # log tail
    log = os.path.join(d, 'logs', 'latest.log')
    if os.path.isfile(log):
        lines = open(log, encoding='utf-8', errors='replace').read().splitlines()
        print('  log lines:', len(lines))
        print('  --- first mimic/mimicengine lines ---')
        n = 0
        for i, l in enumerate(lines):
            if re.search(r'mimic|MimicEngine|from-mod', l, re.I):
                print('   %5d| %s' % (i, l[:220]))
                n += 1
                if n > 25:
                    break
        if n == 0:
            print('   (no mimic lines at all)')
        print('  --- last 40 log lines ---')
        for l in lines[-40:]:
            print('   |', l[:220])
    # crash reports
    cr = os.path.join(d, 'crash-reports')
    if os.path.isdir(cr):
        fs = sorted(os.listdir(cr), key=lambda f: os.path.getmtime(os.path.join(cr, f)), reverse=True)
        if fs:
            print('  --- newest crash report:', fs[0])
            head = open(os.path.join(cr, fs[0]), encoding='utf-8', errors='replace').read()
            for l in head.splitlines()[:25]:
                print('   c|', l[:200])