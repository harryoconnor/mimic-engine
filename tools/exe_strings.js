// exe_strings.js — scan MimicEngine.exe for ASCII + UTF-16LE strings, then search for version/data/protocol clues.
const fs = require('fs');
const path = require('path');
const exe = path.join(__dirname, '..', 'program', 'MimicEngine.exe');
const buf = fs.readFileSync(exe);
console.log('exe bytes:', buf.length);

// collect ASCII strings (>=5) and UTF-16LE strings (>=5 chars)
const ascii = [], wide = [];
let runA = [], runW = [];
function flushA() { if (runA.length >= 5) ascii.push(Buffer.from(runA).toString('latin1')); runA = []; }
function flushW() { if (runW.length >= 10) wide.push(Buffer.from(runW).toString('utf16le')); runW = []; }
for (let i = 0; i < buf.length; i++) {
  const b = buf[i];
  if (b >= 0x20 && b < 0x7f) { runA.push(b); } else flushA();
  // wide: char + 0x00
  if (i + 1 < buf.length && b >= 0x20 && b < 0x7f && buf[i + 1] === 0) { runW.push(b); i++; } else flushW();
}
flushA(); flushW();
console.log('ascii strings:', ascii.length, '| wide strings:', wide.length);

function search(label, list, res, limit = 30) {
  const hits = [];
  for (const s of list) {
    if (res.test(s)) hits.push(s.length > 160 ? s.slice(0, 160) + '…' : s);
    if (hits.length >= limit) break;
  }
  console.log(`\n===== ${label} (${hits.length}${hits.length >= limit ? '+' : ''}) =====`);
  for (const h of hits) console.log('  ' + h);
}

search('version-ish (26.4 / 1.21 / 0.1.)', ascii, /26\.4|1\.21|0\.1\.[0-9]/);
search('version-ish wide', wide, /26\.4|1\.21|0\.1\.[0-9]/);
search('data files / paths', ascii, /\.txt$|^data\/|data\\|block_facts|item_atlas|mob_models|files\.txt|NOTICES/);
search('cli flags', ascii, /^--?[a-z][a-z-]{2,}$/);
search('protocol / version numbers', ascii, /protocol|Protocol|PROTOCOL|dataVersion|data_version|767|773|774/);
search('MIMIC / engine env', ascii, /MIMIC|ME_|mimic/i);
search('mojang / services', ascii, /minecraftservices|sessionserver|api\.mojang|textures\.minecraft/);
search('jar / assets / version json', ascii, /--jar|--assets|--asset-index|--game-dir|--username|--uuid|--title-shot|--from-mod|--disable-|assetIndex|versions\//);
search('sdl3 / gl', ascii, /SDL3|opengl|OpenGL|4\.6|AVX2|avx2/);
search('save / world', ascii, /mimic-engine|worlds|account|logs\/latest/);