// tools/rea_gap.js : the exe's asset paths, classified per game. Usage: node tools/rea_gap.js <indexId> <jar> [more...]
// Prints four groups - both, only-first, only-later, neither - so the port's asset work is a list, not a search.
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
const srcs = process.argv.slice(2).map((a) => {
  if (a.endsWith(".jar")) return { name: path.basename(a), jar: jarEntries(a) };
  const j = JSON.parse(fs.readFileSync(path.join(MC, "assets", "indexes", a + ".json"), "utf8"));
  return { name: "index" + a, objects: j.objects || {} };
});
const has = (src, p) => src.objects
  ? (() => { const o = src.objects[p.replace(/^assets\//, "")]; return !!(o && fs.existsSync(path.join(store, o.hash.slice(0, 2), o.hash))); })()
  : src.jar.has(p);

const groups = new Map(srcs.map((s) => [s.name, []]));
const cls = ASSETS.map((p) => {
  const flags = srcs.map((s) => has(s, p));
  const all = flags.every(Boolean), any = flags.some(Boolean);
  const key = all ? "every game has it" : any ? "only some" : "NO game has it";
  if (!groups.has(key)) groups.set(key, []);
  groups.get(key).push([p, flags.map((f, i) => (f ? "+" : "-") + srcs[i].name).join(" ")]);
  return null;
});
for (const [name, list] of groups) {
  console.log("\n### " + name + " (" + list.length + ")");
  for (const [p, w] of list) console.log("   " + p + "   [" + w + "]");
}
console.log("\n" + ASSETS.length + " asset paths; " + [...groups].map(([k, v]) => k + " " + v.length).join("; "));