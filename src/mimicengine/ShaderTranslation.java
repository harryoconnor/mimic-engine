// THE SHADER TRANSLATION: Iris's shader packs, Colorwheel's contract and the player's own Iris choices read at launch and carried into the
// program's settings, so a pack the game already has (config/iris.properties -> shaderpacks/<name>.zip) shapes how Not-A-Mimic-Engine renders even
// though the program never reads a pack itself - it has its own renderers (TAA, improved transparency/OIT, improved fog, vignette, clouds,
// entity shadows, anisotropy, water vision) and its own options.txt + command line. The faithful model of "what the pack is set to":
//   1. the pack's GLSL defaults (every #define NAME value / const TYPE NAME = value; under shaders/ - a bare #define is GLSL's "yes"),
//   2. over the player's Iris choices when they exist (the queue file Iris writes beside the pack in shaderpacks/ when the shader menu or a
//      profile was used),
//   3. over Iris's own maxShadowRenderDistance when it is set (> 0, in chunks; 0 leaves the pack's shadowDistance to govern).
// What is carried across, and how:
//   RAISE-ONLY (the program's own quality is never lowered by a pack; the pack raises it toward what the pack asks for):
//     FXAA_DEFINE >= 1                  -> mimic_taa:true            (the pack's FXAA/TAA ask: temporal smoothing on)
//     TAA_DEFINE >= 1                   -> mimic_taa:true            (the pack's own TAA ask: the same one temporal stack)
//     TAA_SMOOTHING n (2-4)             -> mimic_taa_strength:n/4    (the pack's smoothing tier on the program's 0-1 scale)
//     TAA_JITTER n (0-3)                -> mimic_taa_jitter:n        (the pack's jitter amount)
//     ANISOTROPIC_FILTER n >= 1         -> maxAnisotropyBit:floor(log2(n))
//     CAVE_FOG on (bare define)         -> improvedFog:true
//     BORDER_FOG on (bare define)       -> improvedFog:true          (the program's improved fog stands in for border fog)
//     VIGNETTE_R on (bare define)       -> vignette:true
//     SSAO_QUALI_DEFINE >= 1            -> ao:true                   (the program's ambient occlusion stands in for SSAO)
//     PLAYER_SHADOW >= 1                -> entityShadows:true        (the program's entity shadows cover the player's)
//     SHADOW_QUALITY >= 1               -> entityShadows:true        (shadows on; the program's shadow pipeline has its own fixed tiers)
//     DETAIL_QUALITY >= 2               -> mipmapLevels:4; >= 3 -> biomeBlendRadius:2   (the program's detail knobs)
//     Colorwheel oit = true             -> improvedTransparency:true (the pack's OIT contract: the program's OIT stands in)
//     shadowDistance (blocks, /16)      -> --render-distance <chunks>, and only when above the current renderDistance
// The program's own settings file is <gameDir>/mimic-engine/options.txt - the program's folder, which the prebuilt exe
// HARDCODES under --game-dir (Launch.ENGINE_DIR; the mod's own records live in not-a-mimic-engine/) - the game's vanilla
// options.txt is the game's, and the program keeps its own; the merge writes there, quoting and order kept.
//   DIRECT (the pack means it; the program obeys as the game would):
//     CLOUD_QUALITY 0 / >= 1            -> renderClouds:"false" / "true"   (the quotes kept as the program writes them)
//     CLOUD_STYLE_DEFINE 0 / >= 1       -> renderClouds:"false" / "true"   (a style other than OFF means clouds on, OFF means off;
//                                        -1 "set by style" leaves them; applied after CLOUD_QUALITY, so a style of OFF wins)
//     ENTITY_SHADOW -1 / >= 1           -> entityShadows:false / true
//     WATER_REFLECT_QUALITY >= 1 / <= 0 -> --water-vision on / off          (per session, on the command line)
//   NAMES THE PROGRAM HAS NO EQUIVALENT FOR (bloom, light shafts, motion blur, chromatic aberration, world-space reflections,
//   block reflections, colored lighting, rain puddles, FXAA strength, shadow map resolution, cloud style): found, logged as one
//   list, and left to the program's own renderers. (The exe's strings confirm it: no bloom/godray/chroma/reflection pipeline,
//   its blur is the menu's, and its GLSL is embedded - a pack's GLSL cannot be loaded from disk.)
//   0.1.16: the whole shaderpacks folder is inventoried EVERY LAUNCH (zips AND folders - the Euphoria patch folders and friends):
//   each pack's version digits, family, tier, size, profiles, final/composite stage presence, Colorwheel contract and every option
//   name it sets (mapped, known-unmapped, keyword-worthy) are logged as one review per pack, and the no-selection pick is the
//   inventory's best - within a family the highest version (zip over folder), across families the Complementary Reimagined tier
//   first, then version, then size. Keyword-named settings (BLOOM_*, LIGHTSHAFT_*, WATER_*, SSAO_*, ...) are no longer dropped:
//   they reach RenderSettings.keywordFallback, which maps them to the closest engine effect by name family. A FOLDER pack named
//   in iris.properties is translated from its disk inventory exactly like a zip's (the manifest hash stands in for the file SHA
//   in the stamps), so Euphoria-patched folders shape the session the same way their zip counterparts do.
// The merged options.txt is stamped (not-a-mimic-engine/translation.txt: pack name | pack SHA-256 | our version | values hash) so the merge is
// only rewritten when the pack, the player's choices or our version change - an option the player later sets by hand in the program's own
// settings menu survives. A failure anywhere falls back to "the program starts with its own settings": the caller catches, never the launch.
// The same pack values also feed the engine's own from-scratch render module (not-a-mimic-engine/render-settings.txt: god rays, bloom, water
// and transparency, particles, TAA/vignette) via RenderSettings.applyPackValue - the effects the prebuilt exe has no pipeline for
// (bloom, light shafts, water-reflection quality) are the render module's to draw, and it now honours the pack's settings for them.
package mimicengine;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import mimicengine.render.RenderSettings;
import mimicengine.render.ShaderPack;

final class ShaderTranslation {

    static final String STAMP = "translation.txt";   // under the mod's folder: what the options.txt merge was last done for
    static final String RS_STAMP = "render-translation.txt"; // under the mod's folder: what the render-settings.txt pack feed was last done for

    /** A GLSL define: `#define NAME value` (the value's // comment off) or a bare `#define NAME` (GLSL's "yes", an empty value). */
    static final Pattern DEFINE = Pattern.compile("(?m)^[ \t]*#define[ \t]+(\\w+)(?:[ \t]+([^\\n]*?))?[ \t]*$");
    /** A GLSL constant: `const float shadowDistance = 192.0;` (a uniform or a precision-qualified declaration alike). */
    static final Pattern CONST = Pattern.compile("(?m)^[ \t]*(?:const[ \t]+|uniform[ \t]+)?(?:highp[ \t]+|mediump[ \t]+|lowp[ \t]+)?\\w+[ \t]+(\\w+)[ \t]*=[ \t]*([^;\\n]+);");
    /** 0.1.16: a version run in a pack name - an optional v/r prefix, separators, then the digits. Traced:
     *  "ComplementaryReimagined_r5.10.1" -> 5.10.1, "BSL_v10.1.1" -> 10.1.1, "I Like Vanilla v1.5.0b" -> 1.5.0 (the trailing
     *  letter joins the last component for the log; comparisons are numeric), "AstraLex V93.0" -> 93.0,
     *  "miniature-shader-2.19" -> 2.19, "ComplementaryReimagined_r5.10.1 + EuphoriaPatches_1.11.8" -> 5.10.1 (leftmost wins).
     *  A name with no digits (Chocapic13's family name) yields none. */
    static final Pattern VERSION_IN_NAME = Pattern.compile("(?<![A-Za-z0-9])[vVrR]?[_\\-\\.\\s(]*(\\d+(?:\\.\\d+)*[a-zA-Z]?)");
    /** The files a pack's GLSL lives in (Iris compiles exactly these; .properties and .lang are not GLSL). */
    static final Set<String> GLSL_EXTENSIONS = Set.of(".glsl", ".fsh", ".vsh", ".frag", ".vert", ".geom", ".gsh", ".gba", ".inc");
    /** The names the translation maps to something the program has (see the header). */
    static final Set<String> MAPPED = Set.of("FXAA_DEFINE", "TAA_DEFINE", "TAA_SMOOTHING", "TAA_JITTER", "ANISOTROPIC_FILTER",
                                             "CLOUD_QUALITY", "CLOUD_STYLE_DEFINE", "ENTITY_SHADOW", "CAVE_FOG", "BORDER_FOG", "VIGNETTE_R",
                                             "SSAO_QUALI_DEFINE", "PLAYER_SHADOW", "SHADOW_QUALITY", "DETAIL_QUALITY",
                                             "WATER_REFLECT_QUALITY", "shadowDistance");
    /** The names found and logged as having no program equivalent - the pack's own renderers decide them. */
    static final Set<String> KNOWN_UNMAPPED = Set.of("FXAA_STRENGTH", "shadowMapResolution", "LIGHTSHAFT_QUALI_DEFINE",
                                                     "BLOOM_ENABLED", "BLOOM_STRENGTH", "MOTION_BLUR_EFFECT", "CHROMA_ABERRATION",
                                                     "WORLD_SPACE_REFLECTIONS", "BLOCK_REFLECT_QUALITY", "RAIN_PUDDLES",
                                                     "COLORED_LIGHTING", "CLOUD_STYLE");
    /** 0.1.16: the name fragments marking a setting as one the render module's keyword fallback can classify
     *  (RenderSettings.keywordFallback). A pack define whose name contains one of these is never dropped: it reaches the
     *  settings feed, and the fallback maps it to the closest engine effect by name family (BLOOM_* -> bloom,
     *  LIGHTSHAFT_* / GODRAY_* -> god rays, WATER_* -> water, SSAO_* / AMBIENT -> ssao, TAA / FXAA -> taa, ...). */
    static final String[] KEYWORD_TOKENS = {
            "BLOOM", "GODRAY", "GOD_RAY", "LIGHTSHAFT", "LIGHT_RAY", "SHAFT", "VOLUMETRIC", "SUNRAY", "SUN_RAY",
            "CLOUD", "WATER", "TAA", "FXAA", "MSAA", "SSAA", "SUPERSAMPLE", "SSAO", "AMBIENT", "_AO", "FOG", "SHADOW",
            "VIGNETTE", "MOTION_BLUR", "MOTIONBLUR", "CHROMA", "WSR", "DITHER", "SHARPEN", "BORDER", "PARTICLE",
            "EXPOSURE", "TONEMAP" };

    static boolean keywordWorthy(String name) {
        String up = name.toUpperCase(Locale.ROOT);
        for (String t : KEYWORD_TOKENS) if (up.contains(t)) return true;
        return false;
    }

    private ShaderTranslation() {}

    /** THE WHOLE TRANSLATION: the CLI flags the program is started with (never empty on its own - the pack's asks are merged into the
     *  options.txt, and these are the per-session flags: --water-vision, and --render-distance when the pack's shadow distance is above
     *  the player's view distance). Throws where anything is unreadable; the caller (Launch.run) catches and starts the program with
     *  its own settings, so a broken pack never loses the launch. */
    static List<String> translate(Path gameDir, String version) throws Exception {
        List<String> flags = new ArrayList<>();
        Path irisConfigPath = gameDir.resolve("config").resolve("iris.properties");
        if (!Files.isRegularFile(irisConfigPath)) {
            Launch.log("the shader translation: no Iris config (" + irisConfigPath + ") - the program starts with its own settings");
            return flags;
        }
        Properties iris = new Properties();
        try (var in = Files.newBufferedReader(irisConfigPath, StandardCharsets.ISO_8859_1)) {
            iris.load(in);
        }
        // Iris: enableShaders is on unless it is literally "false" (IrisConfig: !"false".equals(...)) - absent means on
        if ("false".equals(iris.getProperty("enableShaders", "").trim())) {
            Launch.log("the shader translation: Iris has shaders off (enableShaders=false) - the program starts with its own settings");
            return flags;
        }
        // 0.1.16: THE FOLDER REVIEW - every pack on disk (zips AND folders) is inventoried before anything is chosen:
        // versions, families, profiles, final/composite stage presence, Colorwheel contracts and every option name each
        // pack sets are logged, one line per pack. The no-selection pick below ranks on the same inventory.
        List<PackInfo> catalog = scanFolder(gameDir.resolve("shaderpacks"));
        logFolderReview(catalog);
        String packName = iris.getProperty("shaderPack", "").trim();
        if (packName.isEmpty() || packName.equals("(internal)")) {
            // Iris's config names none (a fresh instance, or a config reset): the packs on disk still decide what the session looks
            // like. Pick the folder's best candidate from the inventory (Complementary Reimagined first - the family the engine's
            // own rendering was ported from), record it in iris.properties so Iris's menu and the vanilla path use it too, and
            // translate it.
            String picked = pickBest(catalog);
            if (picked == null) {
                Launch.log("the shader translation: Iris has no shader pack selected and the pack folder holds none - the program starts with its own settings");
                return flags;
            }
            packName = picked;
            writeBackIrisPack(irisConfigPath, picked);
            Launch.log("the shader translation: Iris had no pack selected - defaulting to " + picked
                       + " (the folder's best candidate), written back to iris.properties so Iris itself uses it too");
        }
        Path pack = gameDir.resolve("shaderpacks").resolve(packName);
        if (!Files.isRegularFile(pack) && !Files.isDirectory(pack)) {
            Launch.log("the shader translation: the pack " + packName + " is not in " + gameDir.resolve("shaderpacks")
                       + " - the program starts with its own settings");
            return flags;
        }
        // 0.1.16: a FOLDER pack (Euphoria patches and friends) is translated from its disk inventory exactly like a
        // zip's: the catalog entry computed above carries the option hits, profiles, Colorwheel contract and stage
        // presence, and the folder's manifest hash stands in for the file SHA in the stamps.
        PackInfo folderInfo = null;
        for (PackInfo pi : catalog) {
            if (pi.name.equals(packName)) { folderInfo = pi; break; }
        }
        Map<String, String> values = new LinkedHashMap<>();          // the pack's GLSL defaults, in scan order, first definition wins
        Map<String, String> unmapped = new TreeMap<>();              // known names the program has no equivalent for
        List<String> profiles = new ArrayList<>();
        String defaultProfile = null;
        boolean colorwheelOit = false;
        boolean colorwheelSeen = false;
        String packSha;
        if (folderInfo != null) {
            packSha = folderInfo.sha;
            profiles.addAll(folderInfo.profiles);
            defaultProfile = folderInfo.defaultProfile;
            colorwheelSeen = folderInfo.colorwheelSeen;
            colorwheelOit = Boolean.TRUE.equals(folderInfo.colorwheelOit);
            for (Map.Entry<String, String> e : folderInfo.optionHits.entrySet()) {
                String name = e.getKey();
                if (MAPPED.contains(name)) {
                    if (!values.containsKey(name)) values.put(name, e.getValue());
                } else if (!unmapped.containsKey(name)) {
                    unmapped.put(name, e.getValue());
                }
            }
            Launch.log("the shader translation: the pack " + packName + " is a FOLDER pack - its inventory carries "
                       + values.size() + " mapped value(s), " + unmapped.size() + " known/keyword name(s), "
                       + profiles.size() + " profile(s), final=" + folderInfo.hasFinal + ", composite=" + folderInfo.hasComposite);
        } else {
        packSha = Launch.sha256(pack);
        try (ZipFile zf = new ZipFile(pack.toFile())) {
            // shaders.properties: the profiles (for the log and the default-profile marker), never for values - Iris's active values are
            // the GLSL defaults under a queue file, and the queue file (when the player used the menu) holds the player's choices
            Properties sp = zipProperties(zf, "shaders/shaders.properties");
            for (String key : sp.stringPropertyNames()) {
                if (key.startsWith("profile.")) profiles.add(key.substring("profile.".length()));
            }
            // the lang files mark the default profile: `profile.HIGH=§eHigh (Default)`
            for (ZipEntry e : Collections.list(zf.entries())) {
                String n = e.getName();
                if (n.startsWith("shaders/lang/") && n.endsWith(".lang")) {
                    for (String line : read(zf, e).split("\n")) {
                        int eq = line.indexOf('=');
                        if (eq < 0 || !line.startsWith("profile.")) continue;
                        String name = line.substring("profile.".length(), eq);
                        String label = line.substring(eq + 1);
                        if (label.contains("(Default)")) defaultProfile = name;
                    }
                }
            }
            if (!profiles.isEmpty()) {
                Launch.log("the shader translation: the pack offers " + profiles.size() + " profiles ("
                           + String.join(", ", profiles) + ")" + (defaultProfile != null ? ", the default " + defaultProfile : "")
                           + " - the GLSL defaults and the player's queue file decide, as in Iris");
            }
            // colorwheel.properties: Colorwheel's contract with the pack (oit = true: the pack's translucents want order-independent
            // transparency - the program's improved transparency stands in for Colorwheel's OIT)
            Properties cw = zipProperties(zf, "shaders/colorwheel.properties");
            if (cw != null) {
                colorwheelSeen = true;
                colorwheelOit = "true".equalsIgnoreCase(cw.getProperty("oit", "").trim());
                Launch.log("the shader translation: the pack's Colorwheel contract: oit = " + colorwheelOit
                           + (cw.containsKey("oit.gbuffers.coefficientRanks") ? " (" + cw.getProperty("oit.gbuffers.coefficientRanks")
                              + " coefficient ranks)" : ""));
            } else {
                Launch.log("the shader translation: the pack has no Colorwheel contract (no colorwheel.properties)");
            }
            // the GLSL: every define and const under shaders/ in zip order; a mapped, known or keyword-worthy name is kept,
            // the first definition wins (0.1.16: keyword names reach the render module's keywordFallback instead of being dropped)
            for (ZipEntry e : Collections.list(zf.entries())) {
                String n = e.getName();
                if (!n.startsWith("shaders/") || e.isDirectory() || !glsl(n)) continue;
                String text = read(zf, e);
                for (Pattern p : new Pattern[]{DEFINE, CONST}) {
                    Matcher m = p.matcher(text);
                    while (m.find()) {
                        String name = m.group(1);
                        if (!MAPPED.contains(name) && !KNOWN_UNMAPPED.contains(name) && !keywordWorthy(name)) continue;
                        String value = clean(m.group(2));
                        if (MAPPED.contains(name)) {
                            if (!values.containsKey(name)) values.put(name, value);
                        } else if (!unmapped.containsKey(name)) {
                            unmapped.put(name, value);
                        }
                    }
                }
            }
        }
        }
        Launch.log("the shader translation: the pack " + packName + " (SHA-256 " + packSha.substring(0, 16) + "...), Iris's config read");
        // the player's Iris choices: the queue file Iris writes beside the pack when the shader menu or a profile was used
        // (Iris persists the choices as a Properties file; without one, the GLSL defaults govern - the AU's case)
        Path queue = null;
        String base = packName.contains(".") ? packName.substring(0, packName.lastIndexOf('.')) : packName;
        for (String candidate : new String[]{packName + ".properties", packName + ".txt", base + ".properties", base + ".txt"}) {
            Path c = gameDir.resolve("shaderpacks").resolve(candidate);
            if (Files.isRegularFile(c)) {
                queue = c;
                break;
            }
        }
        if (queue != null) {
            Properties q = new Properties();
            try (var in = Files.newBufferedReader(queue, StandardCharsets.ISO_8859_1)) {
                q.load(in);
            }
            // 0.1.16: the player's choices override the mapped names AND add keyword-worthy ones (a queue file may hold
            // BLOOM_*/LIGHTSHAFT_*/WATER_* settings the GLSL scan never sees - the menu wrote them, the pack's defaults didn't)
            for (String name : q.stringPropertyNames()) {
                if (MAPPED.contains(name)) {
                    String old = values.get(name);
                    String now = clean(q.getProperty(name));
                    values.put(name, now);
                    Launch.log("the shader translation: the player's Iris choice at " + queue.getFileName() + " overrides " + name
                               + (old != null ? " (" + (old.isEmpty() ? "on" : old) + ")" : "") + " -> " + (now.isEmpty() ? "on" : now));
                } else if (keywordWorthy(name) && !unmapped.containsKey(name)) {
                    unmapped.put(name, clean(q.getProperty(name)));
                    Launch.log("the shader translation: the player's Iris choice at " + queue.getFileName() + " adds " + name
                               + " (no direct program equivalent - the render module's keyword fallback decides)");
                }
            }
        } else {
            Launch.log("the shader translation: no Iris queue file beside the pack - the pack's GLSL defaults govern (as in Iris)");
        }
        // Iris's own shadow-distance override (chunks; 0 leaves the pack's shadowDistance to govern)
        int shadowChunks = -1;
        String msrd = iris.getProperty("maxShadowRenderDistance", "0").trim();
        if (!msrd.isEmpty()) {
            try {
                int v = Integer.parseInt(msrd);
                if (v > 0) shadowChunks = Math.max(2, Math.min(32, v));
            } catch (NumberFormatException ignored) {
                // (a word where a number belongs: the pack's own value governs)
            }
        }

        // THE MERGE'S DESIRED STATE: raise-only and direct, as the header's table; the water-vision ask goes to the flags
        Map<String, String> raise = new LinkedHashMap<>();     // option -> the value the program is raised to (never lowered)
        Map<String, String> direct = new LinkedHashMap<>();    // option -> the value the program is set to, whatever it holds
        raiseOrSet(raise, direct, values, colorwheelOit, colorwheelSeen, flags);

        // shadowDistance (blocks) -> chunks, and the CLI flag only when it is above the player's view distance (raise-only)
        String sd = values.get("shadowDistance");
        double blocks = sd == null ? Double.NaN : num(sd);
        int packChunks = Double.isNaN(blocks) ? -1 : (int) Math.round(blocks / 16.0);
        if (shadowChunks > 0) packChunks = shadowChunks;
        if (packChunks > 0) {
            Path optionsPath = gameDir.resolve(Launch.ENGINE_DIR).resolve("options.txt");
            int current = readIntOption(optionsPath, "renderDistance");
            if (packChunks > current) {
                flags.add("--render-distance");
                flags.add(String.valueOf(packChunks));
                Launch.log("the shader translation: the pack's shadow distance is " + packChunks + " chunks ("
                           + (sd == null ? "Iris's maxShadowRenderDistance" : "shadowDistance " + sd + " blocks") + "), the program's render distance is "
                           + current + " -> the program is started with --render-distance " + packChunks);
            } else {
                Launch.log("the shader translation: the pack's shadow distance is " + packChunks + " chunks, the program's render distance is "
                           + current + " - no --render-distance flag (the program's own distance stands)");
            }
        }

        // THE STAMP: what the merge was last done for; a current stamp means the options.txt already holds the translation and the
        // player's own later edits survive
        StringBuilder hashInput = new StringBuilder();
        for (Map.Entry<String, String> e : new TreeMap<>(values).entrySet()) hashInput.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        String valuesHash = sha256Of(hashInput.toString());
        String want = packName + "|" + packSha + "|" + version + "|" + valuesHash;
        Path stampPath = gameDir.resolve(Launch.MOD_ID).resolve(STAMP);
        boolean stampCurrent = false;
        if (Files.isRegularFile(stampPath)) {
            try {
                stampCurrent = Files.readString(stampPath).equals(want + "\n");
            } catch (Exception ignored) {
                // (unreadable: re-merged below)
            }
        }
        if (stampCurrent) {
            Launch.log("the shader translation: the options.txt merge is already current for this pack (" + STAMP + ") - left as it is");
        } else {
            int changed = mergeOptions(gameDir.resolve(Launch.ENGINE_DIR).resolve("options.txt"), direct, raise);
            Files.createDirectories(stampPath.getParent());
            Files.writeString(stampPath, want + "\n");
            Launch.log("the shader translation: " + changed + " option" + (changed == 1 ? "" : "s") + " merged into the program's options.txt,"
                       + " stamped at " + stampPath);
        }
        // THE RENDER MODULE'S SETTINGS: the same pack values (mapped + known-unmapped) feed our from-scratch render module's
        // RenderSettings (not-a-mimic-engine/render-settings.txt) - god rays, bloom, water, particles, SSAO, clouds, TAA/vignette - so
        // the effects the prebuilt exe has no pipeline for are ours to draw. Like the options.txt merge, the feed is stamped
        // (render-translation.txt): a current stamp means the player's own later edits to render-settings.txt survive.
        Path rsStampPath = gameDir.resolve(Launch.MOD_ID).resolve(RS_STAMP);
        boolean rsStampCurrent = false;
        if (Files.isRegularFile(rsStampPath)) {
            try {
                rsStampCurrent = Files.readString(rsStampPath).equals(want + "\n");
            } catch (Exception ignored) {
                // (unreadable: re-fed below)
            }
        }
        if (rsStampCurrent && Files.isRegularFile(RenderSettings.defaultFile(gameDir))) {
            Launch.log("the render module: the pack feed is already current (" + RS_STAMP + ") - render-settings.txt left as it is");
        } else {
            applyRenderSettings(gameDir, values, unmapped);
            try {
                Files.createDirectories(rsStampPath.getParent());
                Files.writeString(rsStampPath, want + "\n");
                Launch.log("the render module: the pack feed stamped at " + rsStampPath);
            } catch (Exception e) {
                Launch.log("the render module: the feed stamp could not be written (" + e + ") - the next launch re-feeds");
            }
        }
        // 0.1.15: the render module's OWN pack loader (ShaderPack) needs to know which pack and profile to load.
        // Record the identity in render-settings.txt (shader_pack= / shader_profile=); it is a fact about the session,
        // not a preference, so it is re-recorded every launch and survives the player's edits to other keys.
        // 0.1.16: the recorded profile is the QUALITY-RANKED best (ShaderPack.bestProfile - ULTRA over HIGH over
        // POTATO, whatever the pack calls its richest tier); the lang-marked default only stands in when the pack
        // offers no profiles at all (then the loader's own defaultProfile applies).
        String recordedProfile = ShaderPack.bestProfile(profiles);
        if (recordedProfile == null) recordedProfile = defaultProfile;
        recordRenderPack(gameDir, pack, recordedProfile);
        if (!unmapped.isEmpty()) {
            List<String> known = new ArrayList<>();
            List<String> keyword = new ArrayList<>();
            for (Map.Entry<String, String> e : unmapped.entrySet()) {
                String item = e.getKey() + "=" + (e.getValue().isEmpty() ? "on" : e.getValue());
                if (KNOWN_UNMAPPED.contains(e.getKey())) known.add(item);
                else keyword.add(item);
            }
            if (!known.isEmpty()) {
                Launch.log("the shader translation: the program has no equivalent for " + String.join(", ", known)
                           + " - its own renderers decide, as they would without a pack");
            }
            if (!keyword.isEmpty()) {
                Launch.log("the shader translation: " + keyword.size() + " keyword-named setting(s) with no direct program equivalent ("
                           + String.join(", ", keyword) + ") - the render module's keyword fallback classifies them by effect family");
            }
        }
        Launch.log("the shader translation: done" + (flags.isEmpty() ? " (no command-line flags)" : " (the program is started with "
                   + String.join(" ", flags) + ")"));
        return flags;
    }

    /** THE RENDER-MODULE FEED: every pack value (the mapped ones and the known-unmapped ones alike) goes through
     *  RenderSettings.applyPackValue, so the from-scratch render module preconfigures god rays, bloom, water, particles and
     *  TAA/vignette from the pack the same way the options.txt merge preconfigures the exe. The settings live in
     *  <gameDir>/not-a-mimic-engine/render-settings.txt and persist like the options merge: a player's later manual edits to the
     *  file survive the next launch's load, and re-applying the same pack values is idempotent. Returns how many values the
     *  render module handled; any failure logs and returns 0 - the render module's defaults stand, the launch never lost. */
    static int applyRenderSettings(Path gameDir, Map<String, String> values, Map<String, String> unmapped) {
        try {
            Path rsPath = RenderSettings.defaultFile(gameDir);
            RenderSettings rs = RenderSettings.load(rsPath);
            List<String> notes = new ArrayList<>();
            int applied = 0;
            for (Map<String, String> m : List.of(values, unmapped)) {
                for (Map.Entry<String, String> e : m.entrySet()) {
                    String note = rs.applyPackValue(e.getKey(), e.getValue());
                    if (note != null) {
                        notes.add(e.getKey() + " -> " + note);
                        ++applied;
                    }
                }
            }
            if (applied > 0) {
                rs.save();
                Launch.log("the render module: " + applied + " pack value" + (applied == 1 ? "" : "s") + " applied to "
                           + rsPath.getFileName() + " (" + String.join("; ", notes) + ")");
            } else {
                Launch.log("the render module: no pack values it handles were found - its defaults stand");
            }
            return applied;
        } catch (Exception e) {
            Launch.log("the render module: settings feed failed (" + e + ") - its defaults stand");
            return 0;
        }
    }

    /** 0.1.15: record the pack identity (shader_pack= / shader_profile=) in render-settings.txt so the render module's own
     *  pack loader (ShaderPack, driven by RenderTest / future in-engine loading) knows what to load. The path is stored
     *  relative to gameDir. 0.1.16: the profile recorded is the QUALITY-RANKED best of the pack's profiles
     *  (ShaderPack.bestProfile - ULTRA over VERYHIGH over ... over POTATO); the lang-marked default only stands in when
     *  the pack offers no profiles at all, and then the loader's own defaultProfile applies. A fact about the session,
     *  not a preference: re-recorded every launch, and the player's edits to the file's other keys survive (load, set, save). */
    static void recordRenderPack(Path gameDir, Path pack, String profile) {
        try {
            Path rsPath = RenderSettings.defaultFile(gameDir);
            RenderSettings rs = RenderSettings.load(rsPath);
            String rel = gameDir.relativize(pack.toAbsolutePath()).toString().replace('\\', '/');
            rs.shaderPack = rel;
            if (profile != null && !profile.isEmpty()) rs.shaderProfile = profile;
            rs.save();
            Launch.log("the render module: shader pack " + pack.getFileName() + " (profile " + rs.shaderProfile
                       + ") recorded in " + rsPath.getFileName() + " as shader_pack=" + rel);
        } catch (Exception e) {
            Launch.log("the render module: the pack identity could not be recorded (" + e + ") - the loader's defaults stand");
        }
    }

    /** THE MAPPING TABLE, one place: every ask the pack (or the player's choices over it) makes is turned into a raise-only or a direct
     *  program option here, the water-vision ask becomes a command-line flag, and each mapping is said in the log. */
    static void raiseOrSet(Map<String, String> raise, Map<String, String> direct, Map<String, String> values, boolean colorwheelOit,
                           boolean colorwheelSeen, List<String> flags) {
        // FXAA_DEFINE >= 1 -> mimic_taa:true (raise-only: the program's TAA stack is never lowered by a pack that wants none)
        double fxaa = num(values.get("FXAA_DEFINE"));
        if (!Double.isNaN(fxaa)) {
            if (fxaa >= 1) raise.put("mimic_taa", "true");
            else Launch.log("the shader translation: the pack wants no FXAA/TAA (FXAA_DEFINE=" + fmt(fxaa) + ") - the program's TAA is left as it is");
        }
        // TAA_DEFINE >= 1 -> mimic_taa:true (raise-only; the same temporal stack FXAA_DEFINE raises)
        double taa = num(values.get("TAA_DEFINE"));
        if (!Double.isNaN(taa)) {
            if (taa >= 1) raise.put("mimic_taa", "true");
            else Launch.log("the shader translation: the pack wants no TAA (TAA_DEFINE=" + fmt(taa) + ") - the program's TAA is left as it is");
        }
        // TAA_SMOOTHING n (2-4) -> mimic_taa_strength = n/4 (raise-only: the pack's tier on the program's 0-1 scale)
        double smooth = num(values.get("TAA_SMOOTHING"));
        if (!Double.isNaN(smooth) && smooth > 0) raise.put("mimic_taa_strength", fmt(smooth / 4.0));
        // TAA_JITTER n (0-3) -> mimic_taa_jitter = n (raise-only)
        double jitter = num(values.get("TAA_JITTER"));
        if (!Double.isNaN(jitter) && jitter > 0) raise.put("mimic_taa_jitter", String.valueOf((int) jitter));
        // ANISOTROPIC_FILTER n >= 1 -> maxAnisotropyBit = floor(log2(n)) (raise-only)
        double aniso = num(values.get("ANISOTROPIC_FILTER"));
        if (!Double.isNaN(aniso) && aniso >= 1) {
            int bits = 0;
            while ((1L << (bits + 1)) <= (long) aniso) ++bits;
            raise.put("maxAnisotropyBit", String.valueOf(bits));
        } else if (!Double.isNaN(aniso)) {
            Launch.log("the shader translation: the pack wants no anisotropic filtering (ANISOTROPIC_FILTER=0) - the program's is left as it is");
        }
        // CLOUD_QUALITY 0 / >= 1 -> renderClouds:"false" / "true" (direct: the pack means it; the quotes as the program writes them)
        double cloud = num(values.get("CLOUD_QUALITY"));
        if (!Double.isNaN(cloud)) direct.put("renderClouds", cloud >= 1 ? "\"true\"" : "\"false\"");
        // ENTITY_SHADOW -1 / >= 1 -> entityShadows:false / true (direct)
        double ent = num(values.get("ENTITY_SHADOW"));
        if (!Double.isNaN(ent)) direct.put("entityShadows", ent == -1 ? "false" : "true");
        // CAVE_FOG on -> improvedFog:true (raise-only); VIGNETTE_R on -> vignette:true (raise-only)
        if (isOn(values.get("CAVE_FOG"))) raise.put("improvedFog", "true");
        if (isOn(values.get("VIGNETTE_R"))) raise.put("vignette", "true");
        // Colorwheel's oit contract -> improvedTransparency:true (raise-only: the program's OIT stands in for Colorwheel's)
        if (colorwheelSeen && colorwheelOit) raise.put("improvedTransparency", "true");
        // WATER_REFLECT_QUALITY >= 1 / <= 0 -> --water-vision on / off (direct, per session: a flag, never merged into the options)
        double water = num(values.get("WATER_REFLECT_QUALITY"));
        if (!Double.isNaN(water)) {
            String ask = water >= 1 ? "on" : "off";
            flags.add("--water-vision");
            flags.add(ask);
            Launch.log("the shader translation: the pack's water reflection quality is " + fmt(water) + " -> the program is started with --water-vision " + ask);
        }
        // SSAO_QUALI_DEFINE >= 1 -> ao:true (raise-only: the program's ambient occlusion stands in for the pack's SSAO)
        double ssao = num(values.get("SSAO_QUALI_DEFINE"));
        if (!Double.isNaN(ssao)) {
            if (ssao >= 1) raise.put("ao", "true");
            else Launch.log("the shader translation: the pack wants no SSAO (SSAO_QUALI_DEFINE=0) - the program's AO is left as it is");
        }
        // PLAYER_SHADOW >= 1 / SHADOW_QUALITY >= 1 -> entityShadows:true (raise-only: the program's entity shadows cover both asks)
        double pshadow = num(values.get("PLAYER_SHADOW"));
        if (!Double.isNaN(pshadow) && pshadow >= 1) raise.put("entityShadows", "true");
        double sq = num(values.get("SHADOW_QUALITY"));
        if (!Double.isNaN(sq)) {
            if (sq >= 1) raise.put("entityShadows", "true");
            else if (sq == -1) Launch.log("the shader translation: the pack wants no real-time shadows (SHADOW_QUALITY=-1) - the program's shadows are left as they are");
        }
        // DETAIL_QUALITY >= 2 -> mipmapLevels:4, >= 3 -> biomeBlendRadius:2 (raise-only: the program's detail knobs)
        double detail = num(values.get("DETAIL_QUALITY"));
        if (!Double.isNaN(detail)) {
            if (detail >= 2) raise.put("mipmapLevels", "4");
            if (detail >= 3) raise.put("biomeBlendRadius", "2");
        }
        // CLOUD_STYLE_DEFINE 0 / >= 1 -> renderClouds:"false" / "true" (direct; -1 "set by style" leaves them; after
        // CLOUD_QUALITY so a style of OFF wins over any quality)
        double cstyle = num(values.get("CLOUD_STYLE_DEFINE"));
        if (!Double.isNaN(cstyle)) {
            if (cstyle == 0) direct.put("renderClouds", "\"false\"");
            else if (cstyle >= 1) direct.put("renderClouds", "\"true\"");
        }
    }

    /** A bare #define is GLSL's "yes"; a numbered one is on when it is not 0 or negative. */
    static boolean isOn(String raw) {
        if (raw == null) return false;
        if (raw.isEmpty()) return true;
        double v = num(raw);
        return !Double.isNaN(v) && v > 0;
    }

    /** A value trimmed with its // comment off; null or empty stays empty (a bare define). */
    static String clean(String raw) {
        if (raw == null) return "";
        int c = raw.indexOf("//");
        if (c >= 0) raw = raw.substring(0, c);
        return raw.trim();
    }

    static double num(String v) {
        if (v == null) return Double.NaN;
        try {
            return Double.parseDouble(v.trim());
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    static boolean glsl(String name) {
        for (String ext : GLSL_EXTENSIONS)
            if (name.endsWith(ext)) return true;
        return false;
    }

    /** A properties file inside the pack's zip, or null when the pack has none. */
    static Properties zipProperties(ZipFile zf, String name) throws Exception {
        ZipEntry e = zf.getEntry(name);
        if (e == null) return null;
        Properties p = new Properties();
        p.load(new java.io.StringReader(read(zf, e)));
        return p;
    }

    static String read(ZipFile zf, ZipEntry e) throws Exception {
        try (var in = zf.getInputStream(e)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** An option's value from an options.txt, or 0 when the file or the key is absent (the merge's raise-only baseline). */
    static int readIntOption(Path options, String key) {
        if (!Files.isRegularFile(options)) return 0;
        try {
            for (String line : Files.readAllLines(options, StandardCharsets.UTF_8)) {
                int c = line.indexOf(':');
                if (c < 0) continue;
                if (line.substring(0, c).trim().equals(key)) {
                    String v = line.substring(c + 1).trim().replace("\"", "");
                    try {
                        return (int) Double.parseDouble(v);
                    } catch (RuntimeException ignored) {
                        return 0;
                    }
                }
            }
        } catch (Exception ignored) {
            // (unreadable: every raise starts from 0, the file is rewritten whole below)
        }
        return 0;
    }

    /** THE OPTIONS.TXT MERGE: every desired option written in, the file's order, quoting and everything else kept. Raise-only options
     *  are written only where the program's value is lower (booleans: false is lower; numbers: compared as numbers); direct options are
     *  written as they are, the existing line's quote style kept. A key the file does not hold is appended (renderClouds quoted, as the
     *  program writes it). Returns the number of lines changed. */
    static int mergeOptions(Path options, Map<String, String> direct, Map<String, String> raise) throws Exception {
        List<String> lines = new ArrayList<>();
        if (Files.isRegularFile(options)) lines.addAll(Files.readAllLines(options, StandardCharsets.UTF_8));
        int changed = 0;
        for (boolean isRaise : new boolean[]{false, true}) {   // the direct options first, then the raise-only ones
            Map<String, String> wanted = isRaise ? raise : direct;
            for (Map.Entry<String, String> e : wanted.entrySet()) {
                String key = e.getKey();
                String want = e.getValue().replace("\"", "");
                int at = -1;
                for (int i = 0; i < lines.size(); ++i) {
                    int c = lines.get(i).indexOf(':');
                    if (c >= 0 && lines.get(i).substring(0, c).trim().equals(key)) {
                        at = i;
                        break;
                    }
                }
                if (at >= 0) {
                    String oldRaw = lines.get(at).substring(lines.get(at).indexOf(':') + 1).trim();
                    boolean quoted = oldRaw.startsWith("\"");
                    String old = oldRaw.replace("\"", "");
                    if (old.equals(want)) continue;
                    boolean write = !isRaise || greater(want, old);
                    if (!write) {
                        Launch.log("the shader translation: " + key + " is " + (old.isEmpty() ? "unset" : old) + " in the program's settings,"
                                   + " the pack asks for " + want + " - the program's own setting stands (raise-only)");
                        continue;
                    }
                    String line = key + ":" + (quoted ? "\"" + want + "\"" : want);
                    lines.set(at, line);
                    ++changed;
                    Launch.log("the shader translation: " + key + " " + (old.isEmpty() ? "(unset)" : old) + " -> " + want
                               + (isRaise ? " (raised by the pack)" : " (the pack means it)"));
                } else {
                    String line = key.equals("renderClouds") ? key + ":" + "\"" + want + "\"" : key + ":" + want;
                    lines.add(line);
                    ++changed;
                    Launch.log("the shader translation: " + key + " appended to the program's options.txt as " + want);
                }
            }
        }
        if (changed > 0) {
            StringBuilder sb = new StringBuilder();
            for (String line : lines) sb.append(line).append('\n');
            Files.writeString(options, sb.toString(), StandardCharsets.UTF_8);
        }
        return changed;
    }

    /** greater(new, old): booleans compare false < true, numbers as numbers, anything else lexicographically. */
    static boolean greater(String want, String old) {
        double a = num(want), b = num(old);
        if (!Double.isNaN(a) && !Double.isNaN(b)) return a > b;
        if (want.equals("true") && !old.equals("true")) return true;
        if (!old.equals("true") && !want.equals("true")) return want.compareTo(old) > 0;
        return false;
    }

    static String sha256Of(String text) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b));
        return hex.toString();
    }

    // ---- 0.1.16: THE FOLDER REVIEW - version digits, families, the inventory, the pick ----------------

    /** The version digits in a pack name ("ComplementaryReimagined_r5.10.1" -> [5,10,1], "I Like Vanilla v1.5.0b" -> [1,5,0]).
     *  The leftmost number-like run wins; a trailing letter (1.5.0b) is kept for the log's sake but the comparison is numeric.
     *  Empty when the name carries no version at all. */
    static int[] versionOf(String name) {
        Matcher m = VERSION_IN_NAME.matcher(name);
        if (!m.find()) return new int[0];
        String digits = m.group(1).replaceAll("[^.]", "");
        if (digits.isEmpty()) return new int[0];
        String[] parts = digits.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; ++i) {
            try {
                out[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                out[i] = 0;
            }
        }
        return out;
    }

    static String fmtVersion(int[] v) {
        if (v == null || v.length == 0) return "(none)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; ++i) {
            if (i > 0) sb.append('.');
            sb.append(v[i]);
        }
        return sb.toString();
    }

    /** Lexicographic over the longer length; a missing component compares as 0 (5.10 == 5.10.0). */
    static int cmpVersion(int[] a, int[] b) {
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; ++i) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    /** The pack's family: the lowercase name with the extension, every version run and every non-alphanumeric stripped.
     *  "ComplementaryReimagined_r5.10.1.zip" -> "complementaryreimagined"; "ComplementaryReimagined_r5.10.1 +
     *  EuphoriaPatches_1.11.8" -> "complementaryreimaginedeuphoripatches" - a patch folder is its own family, which is
     *  correct: a patched pack is a different thing from the base pack, and the cross-family pick then ranks them on
     *  tier, version and size (the zip's real size beats the folder's -1, so the loadable zip wins unless the folder
     *  is strictly newer). */
    static String familyOf(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = VERSION_IN_NAME.matcher(n).replaceAll("");
        n = n.replaceAll("[^a-z0-9]", "");
        return n.isEmpty() ? "(unnamed)" : n;
    }

    /** 0.1.16: ONE pack's inventory record - a zip or a folder. Everything the review logs and the pick ranks on, computed
     *  once in inventory(): the name, the version digits, the family, the tier, the size (folders: -1), the SHA (a zip's
     *  file hash; a folder's sorted-manifest hash), the profiles, the lang-marked default, the final/composite stage
     *  presence, the Colorwheel contract and every option hit (mapped, known-unmapped, keyword-worthy; first wins). */
    static final class PackInfo {
        final String name;
        final boolean folder;
        final long size;
        final int[] version;
        final String family;
        final int tier;
        final String sha;
        final List<String> profiles;
        final String defaultProfile;
        final boolean hasFinal;
        final boolean hasComposite;
        final boolean colorwheelSeen;
        final Boolean colorwheelOit;   // null: the pack has no Colorwheel contract
        final Map<String, String> optionHits;

        PackInfo(String name, boolean folder, long size, String sha, List<String> profiles, String defaultProfile,
                 boolean hasFinal, boolean hasComposite, boolean colorwheelSeen, Boolean colorwheelOit,
                 Map<String, String> optionHits) {
            this.name = name;
            this.folder = folder;
            this.size = size;
            this.version = versionOf(name);
            this.family = familyOf(name);
            this.tier = packTier(name);
            this.sha = sha;
            this.profiles = profiles;
            this.defaultProfile = defaultProfile;
            this.hasFinal = hasFinal;
            this.hasComposite = hasComposite;
            this.colorwheelSeen = colorwheelSeen;
            this.colorwheelOit = colorwheelOit;
            this.optionHits = optionHits;
        }
    }

    /** 0.1.16: every pack on disk (zips AND folders; .txt sidecars and other files are not packs), inventoried, sorted by
     *  name. A pack that fails to inventory is logged and skipped - the review never fails the launch. */
    static List<PackInfo> scanFolder(Path shaderpacks) {
        List<PackInfo> out = new ArrayList<>();
        if (!Files.isDirectory(shaderpacks)) return out;
        try (var st = Files.list(shaderpacks)) {
            List<Path> entries = new ArrayList<>();
            st.forEach(entries::add);
            entries.sort((a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString()));
            for (Path p : entries) {
                String n = p.getFileName().toString();
                boolean folder = Files.isDirectory(p);
                if (!folder && !n.toLowerCase(Locale.ROOT).endsWith(".zip")) continue;
                try {
                    out.add(inventory(p, n, folder));
                } catch (Exception e) {
                    Launch.log("the shader translation: the pack review could not inventory " + n + " (" + e + ") - skipped");
                }
            }
        } catch (Exception e) {
            Launch.log("the shader translation: the pack folder could not be listed (" + e + ") - no review this launch");
        }
        return out;
    }

    /** 0.1.16: ONE pack's full inventory - the facts behind every review line and every pick ranking. A zip is read through
     *  its ZipFile (the root located by the first entry ending "shaders/shaders.properties", wrapper folders supported);
     *  a folder is walked from its shaders/ directory. Both paths collect the same fields: profiles, the lang-marked
     *  default, the final/composite stage presence (program.X.enabled != false AND a program/X.glsl or world0/X.fsh),
     *  the Colorwheel contract, and every option hit under the GLSL (first definition wins). */
    static PackInfo inventory(Path p, String name, boolean isFolder) throws Exception {
        List<String> profiles = new ArrayList<>();
        String defaultProfile = null;
        boolean hasFinal = false;
        boolean hasComposite = false;
        boolean colorwheelSeen = false;
        Boolean colorwheelOit = null;
        Map<String, String> optionHits = new LinkedHashMap<>();
        if (isFolder) {
            Path root = p.resolve("shaders");
            if (Files.isDirectory(root)) {
                Properties sp = Files.isRegularFile(root.resolve("shaders.properties"))
                        ? loadProps(root.resolve("shaders.properties")) : null;
                if (sp != null) {
                    for (String key : sp.stringPropertyNames())
                        if (key.startsWith("profile.")) profiles.add(key.substring("profile.".length()));
                }
                Path langDir = root.resolve("lang");
                if (Files.isDirectory(langDir)) {
                    try (var st = Files.list(langDir)) {
                        List<Path> langs = new ArrayList<>();
                        st.forEach(langs::add);
                        for (Path lp : langs) {
                            if (!lp.getFileName().toString().endsWith(".lang")) continue;
                            for (String line : Files.readString(lp, StandardCharsets.UTF_8).split("\n")) {
                                int eq = line.indexOf('=');
                                if (eq < 0 || !line.startsWith("profile.")) continue;
                                String pname = line.substring("profile.".length(), eq);
                                if (line.substring(eq + 1).contains("(Default)")) defaultProfile = pname;
                            }
                        }
                    }
                }
                Path cwPath = root.resolve("colorwheel.properties");
                if (Files.isRegularFile(cwPath)) {
                    Properties cw = loadProps(cwPath);
                    colorwheelSeen = true;
                    colorwheelOit = "true".equalsIgnoreCase(cw.getProperty("oit", "").trim());
                }
                hasFinal = stageEnabled(sp, "final")
                        && (Files.isRegularFile(root.resolve("program").resolve("final.glsl"))
                            || Files.isRegularFile(root.resolve("world0").resolve("final.fsh")));
                hasComposite = stageEnabled(sp, "composite")
                        && (Files.isRegularFile(root.resolve("program").resolve("composite.glsl"))
                            || Files.isRegularFile(root.resolve("world0").resolve("composite.fsh")));
                List<Path> glsls = new ArrayList<>();
                try (var walk = Files.walk(root)) {
                    walk.filter(Files::isRegularFile)
                        .filter(f -> glsl(f.getFileName().toString()))
                        .forEach(glsls::add);
                }
                for (Path gf : glsls) scanHits(Files.readString(gf, StandardCharsets.UTF_8), optionHits);
            }
        } else {
            try (ZipFile zf = new ZipFile(p.toFile())) {
                String rootPrefix = "";
                for (ZipEntry e : Collections.list(zf.entries())) {
                    if (e.getName().endsWith("shaders/shaders.properties")) {
                        rootPrefix = e.getName().substring(0, e.getName().length() - "shaders/shaders.properties".length());
                        break;
                    }
                }
                Properties sp = zipProperties(zf, rootPrefix + "shaders/shaders.properties");
                if (sp != null) {
                    for (String key : sp.stringPropertyNames())
                        if (key.startsWith("profile.")) profiles.add(key.substring("profile.".length()));
                }
                for (ZipEntry e : Collections.list(zf.entries())) {
                    String n = e.getName();
                    if (!n.startsWith(rootPrefix + "shaders/lang/") || !n.endsWith(".lang")) continue;
                    for (String line : read(zf, e).split("\n")) {
                        int eq = line.indexOf('=');
                        if (eq < 0 || !line.startsWith("profile.")) continue;
                        String pname = line.substring("profile.".length(), eq);
                        if (line.substring(eq + 1).contains("(Default)")) defaultProfile = pname;
                    }
                }
                Properties cw = zipProperties(zf, rootPrefix + "shaders/colorwheel.properties");
                if (cw != null) {
                    colorwheelSeen = true;
                    colorwheelOit = "true".equalsIgnoreCase(cw.getProperty("oit", "").trim());
                }
                hasFinal = stageEnabled(sp, "final")
                        && (zf.getEntry(rootPrefix + "shaders/program/final.glsl") != null
                            || zf.getEntry(rootPrefix + "shaders/world0/final.fsh") != null);
                hasComposite = stageEnabled(sp, "composite")
                        && (zf.getEntry(rootPrefix + "shaders/program/composite.glsl") != null
                            || zf.getEntry(rootPrefix + "shaders/world0/composite.fsh") != null);
                for (ZipEntry e : Collections.list(zf.entries())) {
                    String n = e.getName();
                    if (!n.startsWith(rootPrefix + "shaders/") || e.isDirectory() || !glsl(n)) continue;
                    scanHits(read(zf, e), optionHits);
                }
            }
        }
        String sha = isFolder ? folderManifestSha(p) : Launch.sha256(p);
        return new PackInfo(name, isFolder, isFolder ? -1 : Files.size(p), sha, profiles, defaultProfile,
                            hasFinal, hasComposite, colorwheelSeen, colorwheelOit, optionHits);
    }

    /** A pack define/const whose name is mapped, known-unmapped or keyword-worthy is kept, first definition wins. */
    static void scanHits(String text, Map<String, String> hits) {
        for (Pattern p : new Pattern[]{DEFINE, CONST}) {
            Matcher m = p.matcher(text);
            while (m.find()) {
                String name = m.group(1);
                if (!MAPPED.contains(name) && !KNOWN_UNMAPPED.contains(name) && !keywordWorthy(name)) continue;
                if (!hits.containsKey(name)) hits.put(name, clean(m.group(2)));
            }
        }
    }

    /** A folder's SHA stand-in: the hash of its sorted manifest (every file's relative path and size), so the stamps
     *  change when the folder's content changes without hashing every byte of every file. */
    static String folderManifestSha(Path p) throws Exception {
        List<String> manifest = new ArrayList<>();
        try (var walk = Files.walk(p)) {
            List<Path> files = new ArrayList<>();
            walk.filter(Files::isRegularFile).forEach(files::add);
            for (Path f : files) manifest.add(p.relativize(f).toString().replace('\\', '/') + "\t" + Files.size(f));
        }
        Collections.sort(manifest);
        return sha256Of(String.join("\n", manifest) + "\n");
    }

    static Properties loadProps(Path file) throws Exception {
        Properties p = new Properties();
        try (var in = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
            p.load(in);
        }
        return p;
    }

    /** program.X.enabled is on unless it is literally "false" (absent means on), as in ShaderPack.hasProgram. */
    static boolean stageEnabled(Properties sp, String stage) {
        if (sp == null) return true;
        String v = sp.getProperty("program." + stage + ".enabled");
        return v == null || !"false".equalsIgnoreCase(v.trim());
    }

    /** 0.1.16: THE REVIEW, logged - one line per pack on disk: version, family, tier, size (or FOLDER), the profiles it
     *  offers, whether it ships a final/composite stage the render module can run, its Colorwheel contract, and the option
     *  names it sets (capped at 15 per pack so a 16-pack folder stays readable). This is the "fully review the shaders in
     *  the folder" ask made visible: every pack the player owns, and exactly what it asks of the engine. */
    static void logFolderReview(List<PackInfo> packs) {
        if (packs.isEmpty()) return;
        Launch.log("the shader translation: the pack folder review (" + packs.size() + " packs on disk):");
        for (PackInfo pi : packs) {
            List<String> names = new ArrayList<>(pi.optionHits.keySet());
            names.sort(String::compareTo);
            int cap = 15;
            StringBuilder sb = new StringBuilder("  ").append(pi.name)
                    .append(" [v").append(fmtVersion(pi.version))
                    .append(", family ").append(pi.family)
                    .append(", tier ").append(pi.tier)
                    .append(pi.folder ? ", FOLDER" : ", " + pi.size + " bytes")
                    .append(", profiles ").append(pi.profiles.isEmpty() ? "(none)"
                            : pi.profiles.size() + ": " + String.join(",", pi.profiles))
                    .append(", final=").append(pi.hasFinal)
                    .append(", composite=").append(pi.hasComposite)
                    .append(", colorwheel oit=").append(pi.colorwheelOit == null ? "no contract" : String.valueOf(pi.colorwheelOit))
                    .append(", option hits ").append(pi.optionHits.size()).append(": ")
                    .append(String.join(",", names.subList(0, Math.min(cap, names.size()))));
            if (names.size() > cap) sb.append(" +").append(names.size() - cap).append(" more");
            Launch.log(sb.toString());
        }
    }

    /** 0.1.16: THE PICK - the folder's best pack, from the full inventory. WITHIN a family the best is the highest version
     *  (numeric per component; a missing component compares as 0), then a zip over a folder, then the larger zip, then the
     *  name. ACROSS families the family winners compete on: the tier first (0 Complementary Reimagined - the family the
     *  engine's rendering was ported from - then Unbound, then any Complementary, then everything else), then the version,
     *  then the size (a folder's -1 loses to any zip, so the render module's loader can open the winner), then the name.
     *  The per-family winners and the final pick are logged with their rule. Null when the folder holds no pack. */
    static String pickBest(List<PackInfo> packs) {
        if (packs.isEmpty()) return null;
        Map<String, PackInfo> byFamily = new TreeMap<>();
        for (PackInfo pi : packs) {
            PackInfo cur = byFamily.get(pi.family);
            if (cur == null || beats(pi, cur)) byFamily.put(pi.family, pi);
        }
        for (Map.Entry<String, PackInfo> e : byFamily.entrySet()) {
            PackInfo w = e.getValue();
            Launch.log("the shader translation: family " + w.family + " -> " + w.name + " (v" + fmtVersion(w.version)
                       + ", tier " + w.tier + ", " + (w.folder ? "folder" : w.size + " bytes") + ", "
                       + w.profiles.size() + " profiles, final=" + w.hasFinal + ", composite=" + w.hasComposite
                       + ") - the family's best (version first, then zip over folder, then size)");
        }
        PackInfo best = null;
        for (PackInfo pi : byFamily.values()) {
            if (best == null || betterPick(pi, best)) best = pi;
        }
        Launch.log("the shader translation: the folder's best pack is " + best.name + " (v" + fmtVersion(best.version)
                   + ", tier " + best.tier + ", " + (best.folder ? "folder" : best.size + " bytes")
                   + ") - the pick rule: tier first, then version, then size, then name; zips over folders");
        return best.name;
    }

    /** Within one family: the version first (newer wins), then a zip over a folder, then the larger zip, then the name. */
    static boolean beats(PackInfo a, PackInfo b) {
        int c = cmpVersion(a.version, b.version);
        if (c != 0) return c > 0;
        if (a.folder != b.folder) return !a.folder;
        if (a.size != b.size) return a.size > b.size;
        return a.name.compareToIgnoreCase(b.name) < 0;
    }

    /** Across families: the tier first (0 Complementary Reimagined wins), then the version, then the size (a folder's -1
     *  loses to any zip), then the name. */
    static boolean betterPick(PackInfo a, PackInfo b) {
        if (a.tier != b.tier) return a.tier < b.tier;
        int c = cmpVersion(a.version, b.version);
        if (c != 0) return c > 0;
        if (a.size != b.size) return a.size > b.size;
        return a.name.compareToIgnoreCase(b.name) < 0;
    }

    /** The ranking of a pack name: 0 Complementary Reimagined, 1 Complementary Unbound, 2 any other Complementary, 3 everything else. */
    static int packTier(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.contains("reimagined")) return 0;
        if (n.contains("unbound")) return 1;
        if (n.contains("complementary")) return 2;
        return 3;
    }

    /** Record the default in Iris's own config: the shaderPack line replaced in place (comments and key order kept, ISO-8859-1 as Iris
     *  writes it), appended when the line is absent. Iris reads the same file for its shader menu and for the vanilla path's rendering,
     *  so from then on the choice is the player's too - and a later manual pick in Iris's menu outranks this default forever. */
    static void writeBackIrisPack(Path irisConfigPath, String packName) {
        try {
            String text = new String(Files.readAllBytes(irisConfigPath), StandardCharsets.ISO_8859_1);
            Matcher m = Pattern.compile("(?m)^shaderPack\\s*=.*$").matcher(text);
            String line = "shaderPack=" + packName;
            String out = m.find() ? m.replaceFirst(Matcher.quoteReplacement(line))
                                  : text + (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + line + "\n";
            Files.write(irisConfigPath, out.getBytes(StandardCharsets.ISO_8859_1));
        } catch (Throwable t) {
            Launch.log("the shader translation: the default pack could not be written back to iris.properties (" + t
                       + ") - the program uses it for this session anyway");
        }
    }
}