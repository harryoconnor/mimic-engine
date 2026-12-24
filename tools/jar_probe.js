// tools/jar_probe.js : count local headers vs central-directory entries in a jar, and grep every entry's content.
//   node tools/jar_probe.js <jar>                 : counts + the names the central directory is missing
//   node tools/jar_probe.js <jar> <regex>         : + print, per entry whose content matches, the matching strings
const fs = require("fs");
const zlib = require("zlib");

const file = process.argv[2];
const re = process.argv[3] ? new RegExp(process.argv[3], "i") : null;
const b = fs.readFileSync(file);

// local headers: scan for the signature, skipping past each entry's name+extra
const locals = [];
for (let i = 0; i + 30 <= b.length; i++) {
  if (b.readUInt32LE(i) !== 0x04034b50) continue;
  const n = b.readUInt16LE(i + 26), x = b.readUInt16LE(i + 28);
  const method = b.readUInt16LE(i + 8), csize = b.readUInt32LE(i + 18), usize = b.readUInt32LE(i + 22);
  const flags = b.readUInt16LE(i + 6);
  const name = b.toString("utf8", i + 30, i + 30 + n);
  locals.push({ i, name, method, csize, usize, flags, n, x, start: i + 30 + n + x });
  i += 30 + n + x - 1;
}

// central directory
const centrals = [];
for (let i = 0; i + 46 <= b.length; i++) {
  if (b.readUInt32LE(i) !== 0x02014b50) continue;
  const n = b.readUInt16LE(i + 28), x = b.readUInt16LE(i + 30), c = b.readUInt16LE(i + 32);
  centrals.push({ name: b.toString("utf8", i + 46, i + 46 + n), offset: b.readUInt32LE(i + 42), method: b.readUInt16LE(i + 10), size: b.readUInt32LE(i + 20) });
  i += 46 + n + x + c - 1;
}

const cNames = new Set(centrals.map((e) => e.name));
const lNames = new Set(locals.map((e) => e.name));
console.log(file + "  " + b.length + " bytes");
console.log("  local headers: " + locals.length + "   central entries: " + centrals.length);
console.log("  in local but not central (" + [...lNames].filter((n) => !cNames.has(n)).length + "):");
for (const n of [...lNames].filter((n) => !cNames.has(n))) console.log("    " + n);
console.log("  in central but not local (" + [...cNames].filter((n) => !lNames.has(n)).length + "):");
for (const n of [...cNames].filter((n) => !lNames.has(n))) console.log("    " + n);

if (re) {
  console.log("\n### content matches for /" + re.source + "/i");
  for (const e of locals) {
    if (!e.name.endsWith(".class") && !e.name.endsWith(".json") && !e.name.endsWith(".txt")) continue;
    if (e.usize === 0) continue;
    let out;
    try { out = e.method === 8 ? zlib.inflateRawSync(b.subarray(e.start, e.start + e.csize)) : e.method === 0 ? b.subarray(e.start, e.start + e.csize) : null; }
    catch (err) { console.log("  !! " + e.name + ": " + err.message); continue; }
    if (!out) continue;
    const strs = out.toString("latin1").match(/[\x20-\x7e]{4,}/g) || [];
    const hits = [...new Set(strs.filter((s) => re.test(s)))];
    if (hits.length) { console.log("=== " + e.name); for (const h of hits) console.log("    " + h); }
  }
}