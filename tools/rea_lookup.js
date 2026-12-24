// tools/rea_lookup.js : for each asset path the exe names, where it lives in a given game - the asset index, the
// client jar, or nowhere. The three answers mean three different things for the port:
//   index  : the launcher downloads it (objects/<hash>), any version's index can carry it
//   jar    : the client jar carries it, so it is version-frozen with the jar
//   neither: the port must supply it (or the exe must stop asking)
//   node tools/rea_lookup.js <indexId> <clientJar> [...]
const fs = require("fs");
const path = require("path");
const MC = path.join(process.env.APPDATA, ".minecraft");
const DUMP = path.join(process.env.TEMP || ".", "exe_ascii.txt");
const S = [...new Set(fs.readFileSync(DUMP, "utf8").split("\n"))];
const ASSETS = S.filter((s) => /^assets\/[A-Za-z0-9_.\/-]+\.(png|ogg|json|mcmeta|ttf|otf|zip|jpg|gles2|fsh|vsh|txt|lang)$/.test(s.trim()));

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

const store = path.join(MC, "assets", "objects");
const seen = new Map();
for (const arg of process.argv.slice(2)) {
  const m = arg.match(/^(?:index:)?(\d+)$/) || arg.match(/indexes[/\\](\d+)\.json$/);
  if (m && !arg.endsWith(".jar")) {
    const j = JSON.parse(fs.readFileSync(path.join(MC, "assets", "indexes", m[1] + ".json"), "utf8"));
    seen.set("index " + m[1], { kind: "index", objects: j.objects || {} });
  } else if (arg.endsWith(".jar")) {
    seen.set(path.basename(arg), { kind: "jar", set: jarEntries(arg) });
  }
}
const rows = [];
for (const p of ASSETS) {
  const key = p.replace(/^assets\//, "");            // index keys carry the namespace: minecraft/textures/...
  const where = [];
  for (const [name, src] of seen) {
    if (src.kind === "index") {
      const o = src.objects[key];
      where.push(o && fs.existsSync(path.join(store, o.hash.slice(0, 2), o.hash)) ? name + ":index" : name + ":-");
    } else where.push(src.set.has(p) ? name + ":jar" : name + ":-");
  }
  rows.push([p, where.join("  ")]);
}
for (const [p, w] of rows) console.log(w.replace(/:(index|jar|-)/g, (s) => s === ":-" ? " ." : s === ":jar" ? " J" : " I") + "  " + p);
const tally = new Map();
for (const [, w] of rows) {
  const k = w.replace(/ [A-Za-z0-9_.-]+\.jar/g, "jar").replace(/index \d+/g, "index");
  tally.set(k, (tally.get(k) || 0) + 1);
}
console.log("\n" + rows.length + " asset paths; patterns:");
for (const [k, n] of [...tally].sort((a, b) => b[1] - a[1])) console.log("  " + String(n).padStart(3) + "  " + k);