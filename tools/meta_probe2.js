// tools/meta_probe2.js : full loader entry for 1.21.1 + every json-endpoint shape, to find the one that returns the profile.
const https = require("https");
function get(url) {
  return new Promise((resolve, reject) => {
    https.get(url, (res) => {
      if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location) { res.resume(); return resolve(get(res.headers.location)); }
      const chunks = [];
      res.on("data", (c) => chunks.push(c));
      res.on("end", () => resolve({ code: res.statusCode, body: Buffer.concat(chunks).toString("utf8") }));
    }).on("error", reject);
  });
}
(async () => {
  const l = await get("https://meta.fabricmc.net/v2/versions/loader/1.21.1");
  const loaders = JSON.parse(l.body);
  const stable = loaders.find((x) => x.loader.stable);
  console.log("### full stable entry");
  console.log(JSON.stringify(stable, null, 2));
  const v = stable.loader.version;
  const shapes = [
    "/v2/versions/loader/1.21.1/" + v + "/json",
    "/v2/versions/loader/1.21.1/" + v + "/0.16.14/json",
    "/v2/versions/loader/1.21.1/" + v + "/1.21.1/json",
    "/v2/versions/game/1.21.1",
  ];
  for (const s of shapes) {
    const r = await get("https://meta.fabricmc.net" + s);
    console.log("\n### " + s + " -> " + r.code + " (" + r.body.length + " bytes)");
    if (r.code === 200 && r.body.length < 3000) console.log(r.body);
    else if (r.code === 200) {
      const j = JSON.parse(r.body);
      console.log("  id=" + j.id + " mainClass=" + j.mainClass + " libs=" + (j.libraries || []).length);
    }
  }
  // game entry raw
  const g = await get("https://meta.fabricmc.net/v2/versions/game");
  const games = JSON.parse(g.body);
  console.log("\n### raw 1.21.1 game entries");
  for (const x of games.filter((x) => x.version === "1.21.1")) console.log(JSON.stringify(x));
})().catch((e) => { console.error(e.message); process.exit(1); });