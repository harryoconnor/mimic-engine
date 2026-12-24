// tools/meta_probe.js : pin down the Fabric meta endpoints for a game version, so env_setup.js can build a real
// Fabric profile instead of a hand-made one. Prints: the game entry (intermediary), the stable loaders, and the
// 4-segment version-json endpoint result for the chosen loader.
//   node tools/meta_probe.js 1.21.1
const https = require("https");

function get(url) {
  return new Promise((resolve, reject) => {
    https.get(url, (res) => {
      if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location) {
        res.resume(); return resolve(get(res.headers.location));
      }
      const chunks = [];
      res.on("data", (c) => chunks.push(c));
      res.on("end", () => resolve({ code: res.statusCode, body: Buffer.concat(chunks).toString("utf8") }));
    }).on("error", reject);
  });
}

const GAME = process.argv[2] || "1.21.1";

(async () => {
  // 1. the game entry: gives the intermediary mapping version
  const g = await get("https://meta.fabricmc.net/v2/versions/game");
  const games = JSON.parse(g.body);
  const mine = games.filter((x) => x.version === GAME);
  console.log("### /v2/versions/game  (total " + games.length + ")");
  for (const x of mine) console.log("  " + GAME + "  stable=" + x.stable + "  intermediary=" + x.intermediary);
  const inter = mine.length ? mine[0].intermediary : null;

  // 2. loaders for this game: newest stable, plus the newest overall
  const l = await get("https://meta.fabricmc.net/v2/versions/loader/" + GAME);
  const loaders = JSON.parse(l.body);
  console.log("\n### /v2/versions/loader/" + GAME + "  (" + loaders.length + " entries)");
  const stable = loaders.find((x) => x.loader.stable);
  const newest = loaders[0];
  for (const x of [stable, newest]) {
    console.log("  " + x.loader.version + "  stable=" + x.loader.stable + "  main=" + (x.launcherMeta && x.launcherMeta.mainClass && x.launcherMeta.mainClass.client));
  }

  // 3. the 4-segment json endpoint: <mc>/<loader>/<intermediary>/json
  const loader = (stable || newest).loader.version;
  const tries = inter ? [inter, "1", "1+" + GAME] : ["1"];
  for (const p of tries) {
    const r = await get("https://meta.fabricmc.net/v2/versions/loader/" + GAME + "/" + loader + "/" + p + "/json");
    console.log("\n### /v2/versions/loader/" + GAME + "/" + loader + "/" + p + "/json -> " + r.code + " (" + r.body.length + " bytes)");
    if (r.code === 200) {
      const j = JSON.parse(r.body);
      console.log("  id=" + j.id + "  mainClass=" + j.mainClass);
      console.log("  libraries: " + (j.libraries || []).map((x) => x.name).join("\n               "));
      console.log("  inheritsFrom=" + j.inheritsFrom + "  assetIndex=" + JSON.stringify(j.assetIndex));
    }
  }
})().catch((e) => { console.error(e.message); process.exit(1); });