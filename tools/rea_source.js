// tools/rea_source.js : the exe's embedded C++ source. MimicEngine.exe carries source text in its strings (animation
// functions, switch tables, file names) - enough to read how the compiled half works without the engine's own repo.
// This finds every contiguous run of source-like strings, measures it, and writes the biggest runs to %TEMP% so they
// can be read.
//   node tools/rea_source.js            : the blocks (index range, line count, first/last line) + writes the top ones
//   node tools/rea_source.js <n>        : write block n alone to %TEMP%/block<n>.txt
const fs = require("fs");
const path = require("path");
const DUMP = path.join(process.env.TEMP || ".", "exe_ascii.txt");
const S = fs.readFileSync(DUMP, "utf8").split("\n");

// a source-like line: a declaration, a control statement, a case label, a brace, or a call
const SRC = /^\s*(\/\/|\/\*|\*|#\w|case .*:|default:|[A-Za-z_][\w:*&<> ,\[\]]*\s+[A-Za-z_]\w*\s*\([^;]*\)\s*(const)?\s*\{?\s*$|[A-Za-z_][\w:\-<>]*\s*[+\-*/%&|^=!<>~]*=?\s*[^;]*;\s*$|[{}()\[\];]+\s*$|\s+[A-Za-z_][\w.()\[\]<>,\s*&=!+\-*/%|?:]*\s*[;{])\s*$/;

const blocks = [];
let start = -1, run = 0;
for (let i = 0; i < S.length; i++) {
  if (SRC.test(S[i])) {
    if (start < 0) start = i;
    run = 0;
  } else if (start >= 0) {
    if (++run > 12) {                      // a gap of more than 12 non-source strings ends the block
      blocks.push({ start, end: i - run });
      start = -1;
      run = 0;
    }
  }
}
if (start >= 0) blocks.push({ start, end: S.length - 1 });

const big = blocks.map((b, n) => ({ n, ...b, lines: b.end - b.start + 1 }))
  .filter((b) => b.lines >= 40)
  .sort((a, b) => b.lines - a.lines);
console.log(S.length + " strings; " + blocks.length + " source-like blocks; " + big.length + " of them 40+ lines");
let total = 0;
for (const b of big) {
  total += b.lines;
  console.log("block %d: strings %d..%d, %d lines, %s  ->  %s", b.n, b.start, b.end, b.lines,
              S[b.start].slice(0, 70).replace(/\s+/g, " "), S[b.end].slice(0, 70).replace(/\s+/g, " "));
}
console.log("source-like lines in all big blocks: " + total);

const only = process.argv[2];
if (only !== undefined) {
  const b = big[Number(only)];
  if (!b) process.exit("no such block");
  const out = path.join(process.env.TEMP || ".", "block" + b.n + ".txt");
  fs.writeFileSync(out, S.slice(b.start, b.end + 1).join("\n"));
  console.log("wrote " + out + " (" + b.lines + " lines)");
} else {
  for (const b of big.slice(0, 6)) {
    const out = path.join(process.env.TEMP || ".", "block" + b.n + ".txt");
    fs.writeFileSync(out, S.slice(b.start, b.end + 1).join("\n"));
    console.log("wrote " + out);
  }
}