// tools/rea_assets.js : what the exe asks the game jar for, and what a given jar has.
// MimicEngine.exe reads the game's own assets (textures, models, sounds, languages, fonts) out of the client jar by
// path, and a path it cannot read is a FATAL. So: every asset path named in the exe's strings, checked against each
// jar we have - the gaps are exactly the port's work.
//   node tools/rea_assets.js                     : the summary (counts, the missing lists' sizes)
//   node tools/rea_assets.js <jar>               : + every path the jar lacks, by folder
//   node tools/rea_assets.js <jar> <path-filter> : + the matching paths only
const fs = require("fs");
const path = require("path");
const { execFileSync } = require("child_process");
const ROOT = path.dirname(__filename).replace(/[\\/]tools$/, "");
const DUMP = path.join(process.env.TEMP || ".", "exe_ascii.txt");

// --- the exe's strings -------------------------------------------------------------
const S = fs.readFileSync(DUMP, "utf8").split("\n");
const U = [...new Set(S)];
// a path the game serves: assets/<namespace>/... with a known extension, or a bare game path like textures/gui/x.png
const ASSET = /^assets\/[a-z0-9_.-]+\/[A-Za-z0-9_./-]+\.(png|ogg|json|mcmeta|ttf|otf|zip|jpg|gles2|fsh|vsh|txt|lang)$/i;
const wanted = U.filter((s) => ASSET.test(s)).map((s) => s.trim());
// the exe's own data files
const DATA = U.filter((s) => /^[a-z_]+\.txt$/.test(s));

// --- a jar's contents --------------------------------------------------------------
function jarEntries(jar) {
  // list the zip's central directory with node's own reader (no unzip on PATH): PK\x01\x02 records
  const b = fs.readFileSync(jar);
  const names = new Set();
  for (let i = 0; i + 46 <= b.length; i++) {
    if (b.readUInt32LE(i) === 0x02014b50) {
      const n = b.readUInt16LE(i + 28);
      names.add(b.toString("utf8", i + 46, i + 46 + n).replace(/\\/g, "/"));
      i += 46 + n + b.readUInt16LE(i + 30) + b.readUInt16LE(i + 32);
    }
  }
  return names;
}

const jars = process.argv.slice(2).filter((a) => a.endsWith(".jar"));
const filter = process.argv[3];
const names = new Map();
for (const j of jars) names.set(j, jarEntries(j));

console.log("the exe names " + wanted.length + " distinct asset paths and " + DATA.length + " data files");
for (const [j, set] of names) console.log(path.basename(j) + ": " + set.size + " entries");
for (const j of jars) {
  const set = names.get(j);
  const missing = wanted.filter((p) => !set.has(p));
  const present = wanted.length - missing.length;
  console.log("\n### " + path.basename(j) + ": " + present + "/" + wanted.length + " asset paths present, " + missing.length + " missing");
  const byFolder = new Map();
  for (const m of missing) {
    const f = m.split("/").slice(0, -1).join("/");
    if (!byFolder.has(f)) byFolder.set(f, []);
    byFolder.get(f).push(m);
  }
  const folders = [...byFolder.entries()].sort((a, b) => b[1].length - a[1].length);
  console.log("missing, by folder (" + folders.length + " folders):");
  for (const [f, list] of folders.slice(0, filter ? 400 : 40)) console.log("  " + String(list.length).padStart(4) + "  " + f + (filter ? "" : "  e.g. " + list[0]));
  if (filter) for (const m of missing) if (m.includes(filter)) console.log("   MATCH " + m);
}