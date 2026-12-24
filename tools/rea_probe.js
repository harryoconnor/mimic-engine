// tools/rea_probe.js : reverse-engineering probes into program/MimicEngine.exe - its strings, read as evidence about
// what is Minecraft-version-specific. Writes %TEMP%/exe_ascii.txt (every ASCII run of 4+ bytes) the first time, then
// answers: the exe's own command-line flags, the source file names its messages name, every mention of a Minecraft
// version, the protocol, the registry/data-version facts, and the data files it reads.
//   node tools/rea_probe.js            : every probe
//   node tools/rea_probe.js <regex>    : just the strings matching (case-insensitive)
const fs = require("fs");
const path = require("path");
const ROOT = path.dirname(path.dirname(path.abspath ? path.abspath(__filename) : __filename));
const EXE = path.join(ROOT, "program", "MimicEngine.exe");
const DUMP = path.join(process.env.TEMP || ".", "exe_ascii.txt");

function strings() {
  if (fs.existsSync(DUMP)) return fs.readFileSync(DUMP, "utf8").split("\n");
  const b = fs.readFileSync(EXE);
  const out = [];
  let cur = [];
  for (let i = 0; i < b.length; i++) {
    const c = b[i];
    if (c >= 32 && c < 127) cur.push(c);
    else {
      if (cur.length >= 4) out.push(Buffer.from(cur).toString("latin1"));
      cur = [];
    }
  }
  if (cur.length >= 4) out.push(Buffer.from(cur).toString("latin1"));
  fs.writeFileSync(DUMP, out.join("\n"));
  return out;
}

const all = strings();
const uniq = [...new Set(all)];
const clip = (s, n) => (s.length > n ? s.slice(0, n) + " ..." : s);

function show(re, label, limit) {
  const m = uniq.filter((s) => re.test(s));
  console.log("=== " + label + " (" + m.length + " distinct of " + all.length + ") ===");
  for (const s of m.slice(0, limit || 40)) console.log("  " + clip(s, 220));
  console.log("");
}

const only = process.argv[2];
if (only) {
  const re = new RegExp(only, "i");
  const m = uniq.filter((s) => re.test(s));
  console.log(m.length + " matches");
  for (const s of m.slice(0, 400)) console.log("  " + clip(s, 300));
} else {
  show(/^--(game-dir|game|help|\?|version|mcversion|mc-version|data|dump|selftest|doctor|info|about|list-flags|flags|usage)$/, "short flags", 40);
  show(/\.(cpp|cc|cxx|h|hpp)$/, "source file names", 80);
  show(/[A-Za-z]:\\\\[^\n]*\.(cpp|h)\$/i, "windows source paths", 30);
  show(/(^|[^0-9.])(26\.[3-5]|1\.21(\.[0-9]+)?|1\.20|25w|24w)([^0-9]|$)/, "minecraft version mentions", 80);
  show(/protocol/i, "protocol", 40);
  show(/data.?version|registry.?version|world.?version|save.?format|bundle/i, "data / registry / save version", 40);
  show(/\.txt$/, "data files named", 60);
  show(/brittle_ice|pale_oak|creaking|blue_ice|copper_grate|trial_spawner|ominous/i, "26.x-only registry names", 40);
  show(/Mimic Engine|mimic/i, "its own name", 30);
  show(/^(FATAL|ERROR|WARN)/, "its own messages", 60);
}