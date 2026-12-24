// tools/zip.js : a small zip reader/writer for the port's tools (no unzip on PATH, and the jars here are ours to read).
//   const { readZip, writeZip } = require("./zip");
//   readZip(path) -> Map<name, Buffer>          (decompresses; method 0 stored, 8 deflate)
//   readZipEntries(path) -> [{name, size, method}]   (central directory only, cheap)
//   writeZip(path, [{name, data}])              (deflate level 9)
const fs = require("fs");
const zlib = require("zlib");

function localHeaders(b) {
  const out = [];
  for (let i = 0; i + 30 <= b.length; i++) {
    if (b.readUInt32LE(i) === 0x04034b50) {
      const n = b.readUInt16LE(i + 26), x = b.readUInt16LE(i + 28);
      out.push({ hdr: i, method: b.readUInt16LE(i + 8), csize: b.readUInt32LE(i + 18), usize: b.readUInt32LE(i + 22), n, x });
      i += 30 + n + x;
    }
  }
  return out;
}

function readZipEntries(file) {
  const b = fs.readFileSync(file);
  // the end record, then the central directory it names: a forward signature scan can desync on
  // 0x02014b50 bytes inside compressed data, the EOCD walk cannot.
  let e = -1;
  for (let i = b.length - 22; i >= 0 && i >= b.length - 22 - 65535; i--) {
    if (b.readUInt32LE(i) === 0x06054b50) { e = i; break; }
  }
  if (e < 0) throw new Error(file + ": no zip end-of-central-directory record");
  const count = b.readUInt16LE(e + 10);
  let i = b.readUInt32LE(e + 16);
  const out = [];
  for (let k = 0; k < count && b.readUInt32LE(i) === 0x02014b50; k++) {
    const n = b.readUInt16LE(i + 28), x = b.readUInt16LE(i + 30), c = b.readUInt16LE(i + 32);
    out.push({ name: b.toString("utf8", i + 46, i + 46 + n), method: b.readUInt16LE(i + 10), size: b.readUInt32LE(i + 20), offset: b.readUInt32LE(i + 42) });
    i += 46 + n + x + c;
  }
  return out;
}

function readZip(file) {
  const b = fs.readFileSync(file);
  const map = new Map();
  for (const e of readZipEntries(file)) {
    const o = e.offset;
    if (b.readUInt32LE(o) !== 0x04034b50) continue;
    const n = b.readUInt16LE(o + 26), x = b.readUInt16LE(o + 28);
    const start = o + 30 + n + x;
    const raw = b.subarray(start, start + e.size);
    map.set(e.name, e.method === 0 ? Buffer.from(raw) : e.method === 8 ? zlib.inflateRawSync(raw) : raw);
  }
  return map;
}

let CRC_TABLE = null;
function crc32(buf) {
  if (!CRC_TABLE) {
    CRC_TABLE = new Int32Array(256);
    for (let n = 0; n < 256; n++) {
      let c = n;
      for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
      CRC_TABLE[n] = c;
    }
  }
  let c = -1;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ -1) >>> 0;
}

function writeZip(file, entries) {
  const locals = [], centrals = [];
  let offset = 0;
  for (const { name, data } of entries) {
    const nb = Buffer.from(name, "utf8");
    const comp = zlib.deflateRawSync(data, { level: 9 });
    const useStore = comp.length >= data.length;
    const body = useStore ? data : comp;
    const crc = crc32(data);
    const lh = Buffer.alloc(30);
    lh.writeUInt32LE(0x04034b50, 0);
    lh.writeUInt16LE(20, 4);
    lh.writeUInt16LE(0x0800, 6);
    lh.writeUInt16LE(useStore ? 0 : 8, 8);
    lh.writeUInt32LE(crc, 14);
    lh.writeUInt32LE(body.length, 18);
    lh.writeUInt32LE(data.length, 22);
    lh.writeUInt16LE(nb.length, 26);
    lh.writeUInt16LE(0, 28);
    locals.push(lh, nb, body);
    const ch = Buffer.alloc(46);
    ch.writeUInt32LE(0x02014b50, 0);
    ch.writeUInt16LE(0x0014, 4);              // version made by (as the original jars: OS 0, v1.4)
    ch.writeUInt16LE(20, 6);                  // version needed
    ch.writeUInt16LE(0x0800, 8);              // flags: names are UTF-8
    ch.writeUInt16LE(useStore ? 0 : 8, 10);   // method
    ch.writeUInt32LE(crc, 16);
    ch.writeUInt32LE(body.length, 20);
    ch.writeUInt32LE(data.length, 24);
    ch.writeUInt16LE(nb.length, 28);
    ch.writeUInt32LE(offset, 42);
    centrals.push(ch, nb);
    offset += lh.length + nb.length + body.length;
  }
  const localBuf = Buffer.concat(locals);
  const centralBuf = Buffer.concat(centrals);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(entries.length, 8);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(centralBuf.length, 12);
  eocd.writeUInt32LE(localBuf.length, 16);
  fs.writeFileSync(file, Buffer.concat([localBuf, centralBuf, eocd]));
}

module.exports = { readZip, readZipEntries, writeZip, crc32 };