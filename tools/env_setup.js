// tools/env_setup.js : stand up a test game directory the way the launcher would, so the backported mod can be run on
// Forge and on Fabric for Minecraft 1.21.1 without the launcher itself.
//
//   node tools/env_setup.js            : every step, reporting what it did
//   node tools/env_setup.js vanilla    : only versions/1.21.1 + launcher_profiles.json
//   node tools/env_setup.js libs       : only the missing vanilla libraries
//   node tools/env_setup.js forge      : only the Forge profile (runs the installer)
//   node tools/env_setup.js fabric     : only the Fabric profile (from meta.fabricmc.net)
//   node tools/env_setup.js assets     : only the asset objects the index names
//
// Everything lands under C:/Users/Desktop/Desktop/build/mc1211 (a folder laid out as .minecraft: versions/,
// libraries/, assets/). The launcher's own .minecraft is read for what it already has - the 1.21.1 client jar, the
// lwjgl natives, the asset objects - and copied or downloaded into the test tree only where it is missing, so the
// test tree is self-contained and never mutates the launcher's.
//
// Forge is NOT synthesised: the installer is run (java -jar forge-installer.jar --installClient <tree>) after the
// vanilla step puts versions/1.21.1 and launcher_profiles.json in place. The installer then writes
// versions/1.21.1-forge-52.1.22/1.21.1-forge-52.1.22.json (mainClass net.minecraftforge.bootstrap.ForgeBootstrap,
// arguments.game ["--launchTarget","forge_client"]), downloads Forge's 49 libraries, and BINPATCHes the client jar
// to libraries/net/minecraftforge/forge/1.21.1-52.1.22/forge-1.21.1-52.1.22-client.jar. That profile is the
// authority; nothing here guesses at it.
//
// Fabric IS synthesised, because the loader list endpoint carries everything needed:
// meta.fabricmc.net/v2/versions/loader/1.21.1 -> newest stable loader, with launcherMeta.mainClass.client and
// launcherMeta.libraries.common (asm + sponge-mixin). The profile json is written from those.
const fs = require("fs");
const path = require("path");
const https = require("https");
const { execFileSync, spawnSync } = require("child_process");
const { readZip } = require("C:/Users/Desktop/Desktop/mimic-engine/tools/zip.js");

const HOME = "C:/Users/Desktop/Desktop";
const REPO = path.join(HOME, "mimic-engine");
const MC = path.join(process.env.APPDATA, ".minecraft");           // the launcher's own (read only)
const ROOT = path.join(HOME, "build", "mc1211");                   // our test tree
const TOOLCHAIN = path.join(HOME, "build", "toolchain");           // installer, universal jar, loader jars
const GAME = "1.21.1";
const FORGE = "1.21.1-52.1.22";
const FORGE_ID = GAME + "-forge-" + FORGE.slice(GAME.length + 1);  // "1.21.1-forge-52.1.22" - the installer's own id
const FABRIC_FALLBACK = "0.20.1";                                  // the only stable loader for 1.21.1 as of 2026-12
const MIRROR = "https://maven.minecraftforge.net/";
const MOJANG = "https://libraries.minecraft.net/";
const FABRIC_MAVEN = "https://maven.fabricmc.net/";
const FABRIC_META = "https://meta.fabricmc.net/v2";

function log(...a) { console.log(...a); }
function ensure(dir) { fs.mkdirSync(dir, { recursive: true }); return dir; }

// ---------------------------------------------------------------- java discovery

function java() {
  const cands = [];
  if (process.env.JAVA_HOME) cands.push(path.join(process.env.JAVA_HOME, "bin", "java.exe"));
  // portable toolchain JDKs (this machine's real JDK lives here)
  for (const root of [path.join(HOME, "portable", "re_tools"), "E:/JusticianAI/portable/re_tools"]) {
    try {
      for (const d of fs.readdirSync(root)) {
        const sub = path.join(root, d, "bin", "java.exe");
        if (fs.existsSync(sub)) cands.push(sub);
        try {
          for (const d2 of fs.readdirSync(path.join(root, d))) {
            const sub2 = path.join(root, d, d2, "bin", "java.exe");
            if (fs.existsSync(sub2)) cands.push(sub2);
          }
        } catch (_) {}
      }
    } catch (_) {}
  }
  // Program Files roots
  for (const pf of [process.env["ProgramFiles"], process.env["ProgramFiles(x86)"]].filter(Boolean)) {
    for (const pat of [/^jdk-?\d*/i, /^Eclipse Adoptium$/i, /^Java$/i, /^Zulu$/i, /^Microsoft Openjdk$/i]) {
      try {
        for (const d of fs.readdirSync(pf)) {
          if (!pat.test(d)) continue;
          const sub = path.join(pf, d, "bin", "java.exe");
          if (fs.existsSync(sub)) cands.push(sub);
          try {
            for (const d2 of fs.readdirSync(path.join(pf, d))) {
              const sub2 = path.join(pf, d, d2, "bin", "java.exe");
              if (fs.existsSync(sub2)) cands.push(sub2);
            }
          } catch (_) {}
        }
      } catch (_) {}
    }
  }
  // PATH
  for (const p of (process.env.PATH || "").split(";")) {
    if (!p) continue;
    const sub = path.join(p.trim(), "java.exe");
    if (fs.existsSync(sub)) cands.push(sub);
  }
  for (const c of cands) {
    try {
      const r = spawnSync(c, ["-version"], { encoding: "utf8" });
      const v = (r.stdout || "") + (r.stderr || "");   // java -version writes to stderr
      if (/version "(\d+)/.test(v)) return { exe: c, version: v.split("\n")[0].trim() };
    } catch (_) {}
  }
  throw new Error("no java.exe found (JAVA_HOME, portable re_tools, Program Files, PATH all searched)");
}

// ---------------------------------------------------------------- http

function get(url, dest) {
  return new Promise((resolve, reject) => {
    const follow = (u, redirects) => {
      const req = https.get(u, (res) => {
        if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location) {
          res.resume();
          return follow(res.headers.location, redirects + 1);
        }
        if (res.statusCode !== 200) { res.resume(); return reject(new Error(url + " -> HTTP " + res.statusCode)); }
        const chunks = [];
        res.on("data", (c) => chunks.push(c));
        res.on("end", () => {
          const buf = Buffer.concat(chunks);
          if (dest) { ensure(path.dirname(dest)); fs.writeFileSync(dest, buf); }
          resolve(buf);
        });
      });
      req.on("error", reject);
      req.setTimeout(60000, () => req.destroy(new Error(url + " timeout")));
    };
    follow(url, 0);
  });
}

async function download(url, dest, label) {
  if (fs.existsSync(dest)) {
    log("  have  " + label + " (" + (fs.statSync(dest).size / 1024).toFixed(0) + " KB)");
    return dest;
  }
  ensure(path.dirname(dest));
  const t0 = Date.now();
  const buf = await get(url, dest);
  log("  get   " + label + " (" + (buf.length / 1024).toFixed(0) + " KB, " + ((Date.now() - t0) / 1000).toFixed(1) + " s)");
  return dest;
}

function readVersionJson(dir) {
  const p = path.join(dir, path.basename(dir) + ".json");
  return JSON.parse(fs.readFileSync(p, "utf8"));
}

// ---------------------------------------------------------------- vanilla

async function vanilla() {
  log("\n### vanilla " + GAME + " (the installer's own prerequisites)");
  const src = path.join(MC, "versions", GAME);
  const dst = ensure(path.join(ROOT, "versions", GAME));
  for (const f of [GAME + ".json", GAME + ".jar"]) {
    if (fs.existsSync(path.join(dst, f))) { log("  have  " + f); continue; }
    if (!fs.existsSync(path.join(src, f))) throw new Error("the launcher's tree has no " + f);
    fs.copyFileSync(path.join(src, f), path.join(dst, f));
    log("  copy  " + f + " (" + (fs.statSync(path.join(dst, f)).size / 1e6).toFixed(1) + " MB)");
  }
  const lpSrc = path.join(MC, "launcher_profiles.json");
  const lpDst = path.join(ROOT, "launcher_profiles.json");
  if (fs.existsSync(lpDst)) log("  have  launcher_profiles.json");
  else if (fs.existsSync(lpSrc)) { fs.copyFileSync(lpSrc, lpDst); log("  copy  launcher_profiles.json"); }
  else { fs.writeFileSync(lpDst, JSON.stringify({ profiles: {}, version: 2 }, null, 2)); log("  write launcher_profiles.json (empty)"); }
  return {};
}

// ---------------------------------------------------------------- libraries

function allowedRules(rules) {
  if (!rules) return true;
  let ok = false;
  for (const r of rules) {
    const os = r.os || {};
    const osOk = !("name" in os) || (os.name === "windows" && (!("arch" in os) || os.arch === "x64"));
    if (osOk) ok = r.action === "allow";
  }
  return ok;
}

function libDest(name, artPath) { return path.join(ROOT, "libraries", ...artPath.split("/")); }

async function libraries() {
  log("\n### vanilla libraries (" + GAME + ")");
  const vanilla = readVersionJson(path.join(ROOT, "versions", GAME));
  let copied = 0, downloaded = 0, already = 0;
  for (const l of vanilla.libraries || []) {
    if (!allowedRules(l.rules)) continue;
    const d = l.downloads || {};
    const entries = [];
    if (d.artifact) entries.push(["artifact", d.artifact]);
    for (const [k, c] of Object.entries(d.classifiers || {})) entries.push([k, c]);
    for (const [kind, art] of entries) {
      const dest = libDest(l.name, art.path);
      const src = path.join(MC, "libraries", ...art.path.split("/"));
      if (fs.existsSync(dest)) { already++; continue; }
      if (fs.existsSync(src)) { ensure(path.dirname(dest)); fs.copyFileSync(src, dest); copied++; continue; }
      const base = /minecraft\.net/.test(art.url || "") ? MOJANG : MIRROR;
      await download(art.url || base + art.path, dest, l.name + (kind === "artifact" ? "" : " [" + kind + "]"));
      downloaded++;
    }
  }
  log("  " + already + " already, " + copied + " copied from the launcher's, " + downloaded + " downloaded");
  return { copied, downloaded, already };
}

// ---------------------------------------------------------------- Forge

async function forge() {
  log("\n### Forge " + FORGE + " (the installer writes the profile; we only run it)");
  const j = java();
  log("  java: " + j.exe + " (" + j.version + ")");
  const installer = path.join(TOOLCHAIN, "forge-installer.jar");
  if (!fs.existsSync(installer)) throw new Error("no forge-installer.jar at " + installer);
  const profilePath = path.join(ROOT, "versions", FORGE_ID, FORGE_ID + ".json");
  if (fs.existsSync(profilePath)) {
    const p = JSON.parse(fs.readFileSync(profilePath, "utf8"));
    log("  profile already installed: mainClass " + p.mainClass + ", " + (p.libraries || []).length + " libraries");
    const clientJar = libDest("net.minecraftforge:forge:" + FORGE + ":client",
      "net/minecraftforge/forge/" + FORGE + "/forge-" + FORGE + "-client.jar");
    log("  client jar: " + (fs.existsSync(clientJar) ? "present" : "MISSING") + " (" + clientJar + ")");
    return { installed: true };
  }
  await vanilla();  // the installer demands versions/1.21.1 + launcher_profiles.json
  log("  running: java -jar forge-installer.jar --installClient " + ROOT);
  const out = execFileSync(j.exe, ["-jar", installer, "--installClient", ROOT], { stdio: "inherit", timeout: 15 * 60 * 1000 });
  const p = JSON.parse(fs.readFileSync(profilePath, "utf8"));
  log("  installed: mainClass " + p.mainClass + ", " + (p.libraries || []).length + " libraries, game args " + JSON.stringify((p.arguments || {}).game));
  return { installed: true };
}

// ---------------------------------------------------------------- Fabric

async function fabric() {
  log("\n### Fabric Loader for " + GAME);
  let loader = null;
  try {
    const body = (await get(FABRIC_META + "/versions/loader/" + GAME)).toString("utf8");
    const entries = JSON.parse(body);
    loader = entries.find((e) => e.loader.stable) || entries[0];
    log("  meta: " + entries.length + " loaders for " + GAME + "; using " + loader.loader.version + (loader.loader.stable ? " (stable)" : ""));
  } catch (e) {
    log("  meta unreachable (" + e.message + "); falling back to " + FABRIC_FALLBACK);
    loader = {
      loader: { version: FABRIC_FALLBACK, maven: "net.fabricmc:fabric-loader:" + FABRIC_FALLBACK },
      launcherMeta: {
        mainClass: { client: "net.fabricmc.loader.impl.launch.knot.KnotClient" },
        libraries: { common: [{ name: "net.fabricmc:sponge-mixin:0.17.5+mixin.0.8.7" }] },
      },
    };
  }
  const v = loader.loader.version;
  const lm = loader.launcherMeta || {};
  const mainClass = (lm.mainClass || {}).client || "net.fabricmc.loader.impl.launch.knot.KnotClient";
  const verId = "fabric-loader-" + v + "-" + GAME;
  const verDir = ensure(path.join(ROOT, "versions", verId));

  // the loader jar itself
  const loaderJar = libDest("net.fabricmc:fabric-loader:" + v, "net/fabricmc/fabric-loader/" + v + "/fabric-loader-" + v + ".jar");
  await download(FABRIC_MAVEN + "net/fabricmc/fabric-loader/" + v + "/fabric-loader-" + v + ".jar", loaderJar, "fabric-loader-" + v + ".jar");

  // the loader's own libraries (asm + sponge-mixin), resolved against the fabric maven
  const libs = [{
    name: "net.fabricmc:fabric-loader:" + v,
    downloads: { artifact: { path: "net/fabricmc/fabric-loader/" + v + "/fabric-loader-" + v + ".jar", url: FABRIC_MAVEN + "net/fabricmc/fabric-loader/" + v + "/fabric-loader-" + v + ".jar" } },
  }];
  for (const l of (lm.libraries || {}).common || []) {
    const g = l.name.split(":");
    const rel = g[0].replace(/\./g, "/") + "/" + g[1] + "/" + g[2] + "/" + g[1] + "-" + g[2] + ".jar";
    const dest = libDest(l.name, rel);
    await download(FABRIC_MAVEN + rel, dest, l.name);
    libs.push({ name: l.name, downloads: { artifact: { path: rel, url: FABRIC_MAVEN + rel } } });
  }

  // the profile: vanilla's inheritance fields + the loader's main class and libraries
  const vanilla = readVersionJson(path.join(ROOT, "versions", GAME));
  const profile = {
    _comment: "Not-A-Mimic-Engine test profile: Fabric Loader " + v + " on " + GAME + ". Built by tools/env_setup.js from " +
              "meta.fabricmc.net/v2/versions/loader/" + GAME + " (launcherMeta.mainClass + launcherMeta.libraries.common).",
    id: verId,
    inheritsFrom: GAME,
    inheritsFrom_version: GAME,
    mainClass,
    assets: vanilla.assets,
    assetIndex: vanilla.assetIndex,
    javaVersion: vanilla.javaVersion,
    libraries: libs,
    arguments: vanilla.arguments,
    logging: vanilla.logging,
    type: "release",
    compatibilityLevel: { supportSort: 1, supports32Bit: false, supportsExperiments: false, supportsModding: true },
    releaseTime: vanilla.releaseTime,
    version_group: GAME.split(".").slice(0, 2).join("."),
    version_type: "release",
    loaderVersion: v,
  };
  fs.writeFileSync(path.join(verDir, verId + ".json"), JSON.stringify(profile, null, 2));
  log("  wrote " + verId + ".json (" + libs.length + " libraries, main " + mainClass + ")");
  return { version: v, mainClass };
}

// ---------------------------------------------------------------- assets

async function assets() {
  log("\n### assets (" + GAME + ", index " + (readVersionJson(path.join(ROOT, "versions", GAME)).assetIndex || {}).id + ")");
  const idxId = readVersionJson(path.join(ROOT, "versions", GAME)).assetIndex.id;
  const srcIdx = path.join(MC, "assets", "indexes", idxId + ".json");
  const dstIdx = path.join(ROOT, "assets", "indexes", idxId + ".json");
  ensure(path.dirname(dstIdx));
  if (!fs.existsSync(dstIdx)) fs.copyFileSync(srcIdx, dstIdx);
  const index = JSON.parse(fs.readFileSync(dstIdx, "utf8"));
  const objects = index.objects || {};
  const srcStore = path.join(MC, "assets", "objects");
  const dstStore = path.join(ROOT, "assets", "objects");
  let have = 0, copied = 0, missing = 0;
  const miss = [];
  for (const [k, o] of Object.entries(objects)) {
    const rel = path.join(o.hash.slice(0, 2), o.hash);
    const dst = path.join(dstStore, rel);
    if (fs.existsSync(dst)) { have++; continue; }
    const src = path.join(srcStore, rel);
    if (fs.existsSync(src)) { ensure(path.dirname(dst)); fs.copyFileSync(src, dst); copied++; continue; }
    missing++; miss.push(k);
  }
  log("  " + have + " present, " + copied + " copied, " + missing + " to download");
  if (missing) {
    log("  downloading " + missing + " objects...");
    for (const k of miss) {
      const o = objects[k];
      await download("https://resources.download.minecraft.net/" + o.hash.slice(0, 2) + "/" + o.hash,
                     path.join(dstStore, o.hash.slice(0, 2), o.hash), k);
    }
  }
  return { have, copied, missing };
}

// ---------------------------------------------------------------- main

async function main() {
  const only = process.argv[2];
  ensure(ROOT);
  log("test tree: " + ROOT);
  log("launcher's: " + MC + " (read only)");
  const steps = [];
  if (!only || only === "vanilla") steps.push(["vanilla", vanilla]);
  if (!only || only === "libs") steps.push(["libraries", libraries]);
  if (!only || only === "forge") steps.push(["forge", forge]);
  if (!only || only === "fabric") steps.push(["fabric", fabric]);
  if (!only || only === "assets") steps.push(["assets", assets]);
  for (const [name, fn] of steps) {
    try { await fn(); } catch (e) { log("  !! " + name + ": " + e.message); }
  }
  log("\ndone. Run the mod with:");
  log("  python tools/mod_test.py --mc " + ROOT + "            (Fabric)");
  log("  python tools/mod_test.py --mc " + ROOT + " --forge     (Forge)");
  return 0;
}

main().then((c) => process.exit(c)).catch((e) => { console.error(e); process.exit(1); });