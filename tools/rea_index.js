// tools/rea_index.js : the exe's asset paths against the launcher's asset indexes (and the client jars).
// The exe is given --assets DIR and --asset-index ID: it reads an asset from the object store under DIR/objects
// (as the index names it) or from the game jar. A path in neither is a path the port has to supply.
//   node tools/rea_index.js                  : every index found, counts only
//   node tools/rea_index.js <index> ...      : + the paths each lacks
const fs = require("fs");
const path = require("path");
const MC = path.join(process.env.APPDATA, ".minecraft");
const DUMP = path.join(process.env.TEMP || ".", "exe_ascii.txt");

const S = [...new Set(fs.readFileSync(DUMP, "utf8").split("\n"))];
const ASSETS = S.filter((s) => /^assets\/[A-Za-z0-9_.\/-]+\.(png|ogg|json|mcmeta|ttf|otf|zip|jpg|gles2|fsh|vsh|txt|lang)$/.test(s.trim()));
const DATA = S.filter((s) => /^data\/[A-Za-z0-9_.\/-]+\.(json|txt)$/.test(s.trim()));

function jarEntries(jar) {
  const b = fs.readFileSync(jar);
  const n = new Set();
  for (let i = 0; i + 46 <= b.length; i++) {
    if (b.readUInt32LE(i) === 0x02014b50) {
      const l = b.readUInt16LE(i + 28);
      n.add(b.toString("utf8", i + 46, i + 46 + l));
      i += 46 + l + b.readUInt16LE(i + 30) + b.readUInt16LE(i + 32);
    }
  }
  return n;
}

const indexes = process.argv.slice(2).length ? process.argv.slice(2)
  : fs.readdirSync(path.join(MC, "assets", "indexes")).map((f) => f.replace(/\.json$/, ""));

for (const id of indexes) {
  const file = path.join(MC, "assets", "indexes", id + ".json");
  if (!fs.existsSync(file)) { console.log("index " + id + ": no index file"); continue; }
  const j = JSON.parse(fs.readFileSync(file, "utf8"));
  const keys = new Set(Object.keys(j.objects || {}));
  const store = path.join(MC, "assets", "objects");
  let have = 0, absent = 0;
  const missing = [];
  for (const p of ASSETS) {
    const key = p.replace(/^assets\/minecraft\//, "");   // the index's own root is the minecraft namespace
    const o = j.objects[key];
    if (o && fs.existsSync(path.join(store, o.hash.slice(0, 2), o.hash))) have++;
    else { absent++; missing.push(p); }
  }
  console.log("\n### asset index " + id + " (" + keys.size + " keys, " + (j.virtual ? "virtual" : "objects") + "): " +
              have + "/" + ASSETS.length + " asset paths present, " + absent + " missing");
  for (const m of missing) console.log("   " + m);
}

// and the data/ side: which jar has them
console.log("\n### data/ paths the exe names (" + DATA.length + ")");
const jars = [["1.21.1", path.join(MC, "versions", "1.21.1", "1.21.1.jar")], ["26.4", path.join(process.env.TEMP || ".", "mc264client.jar")]];
for (const [name, jar] of jars) {
  if (!fs.existsSync(jar)) { console.log(name + ": no jar"); continue; }
  const set = jarEntries(jar);
  const miss = DATA.filter((p) => !set.has(p));
  console.log(name + ": " + (DATA.length - miss.length) + "/" + DATA.length + " present, " + miss.length + " missing");
  for (const m of miss) console.log("   " + m);
}