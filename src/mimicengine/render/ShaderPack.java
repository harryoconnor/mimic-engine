package mimicengine.render;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/**
 * Shader-pack loader for the Not-A-Mimic-Engine render module (0.1.15): the
 * "build their abilities directly into our mods engine" half of the shader-pack
 * ask. The prebuilt exe embeds its GLSL and cannot load a pack; this class makes
 * the MOD's from-scratch render module load one instead.
 *
 * <p>What it does, in the order Iris/OptiFine do it:
 * <ol>
 *   <li><b>Seeds the preprocessor</b> with the Iris built-ins a Complementary
 *       pack tests for — {@code IS_IRIS}, {@code IRIS_FEATURE_CUSTOM_IMAGES},
 *       {@code IRIS_VERSION=11814}, {@code MC_VERSION=12101} — then the active
 *       profile's {@code K=V} overrides. First definition wins: the pack's own
 *       {@code #define}s of an already-seeded name are skipped, exactly like
 *       Iris's option pipeline (this is how a profile redirects SHADOW_QUALITY,
 *       COLORED_LIGHTING, WORLD_SPACE_REFLECTIONS, ...). Since 0.1.16 the
 *       automatic profile pick is QUALITY-RANKED: {@link #bestProfile} scores
 *       every profile name (ULTRA &gt; VERYHIGH &gt; ... &gt; POTATO) so each pack
 *       runs its richest tier, whatever it calls that tier.</li>
 *   <li><b>Expands {@code #include}</b> textually (phase 1): {@code "/path"}
 *       resolves against the pack's shaders root, a relative path against the
 *       includer's directory; a per-chain guard set stops include cycles.</li>
 *   <li><b>Runs the preprocessor</b> (phase 2): {@code #define} (first-wins,
 *       object- and function-like), {@code #undef}, {@code #if/#ifdef/#ifndef/
 *       #elif/#else/#endif} with a recursive-descent expression evaluator
 *       ({@code defined X} and {@code defined(X)}, C operator precedence,
 *       ternary for safety), {@code #version} stripping (the caller prepends
 *       its own), macro expansion in code lines (with a visiting-set cycle
 *       guard), and the const-slider rewrite — {@code const float
 *       shadowDistance = 192.0;} is the pack's ONLY const-valued slider, so a
 *       seeded name matching a {@code const} declaration gets its RHS replaced
 *       with the seeded value and leaves the macro table (later references
 *       resolve to the const, as in OptiFine).</li>
 *   <li><b>Synthesizes programs</b>: {@link #programSource} returns the pack's
 *       {@code world0/<name>.fsh|vsh} (or a synthesized stub when absent) fully
 *       preprocessed, prefixed with {@code #version 130}; the vertex side gets
 *       the fixed-function shim (nmvc* attributes, gl_Vertex/gl_MultiTexCoord0/
 *       gl_ModelViewProjectionMatrix/gl_TextureMatrix array/ftransform defines)
 *       so pack vertex shaders written for Iris's legacy pipeline compile in a
 *       GL 4.6 core context.</li>
 *   <li><b>Adopts the pack's art</b>: {@link #noiseImage()} loads
 *       {@code texture.noise} (Complementary: lib/textures/noise.png) so the
 *       final pass's dither uses the pack's own noise.</li>
 * </ol>
 *
 * <p>Pure JDK (zip + ImageIO): unlike the GL classes it compiles with or
 * without LWJGL, and ShaderTranslation records the chosen pack's identity in
 * render-settings.txt ({@code shader_pack=} / {@code shader_profile=}) for
 * RenderTest and any future loader to consume.
 */
public final class ShaderPack implements AutoCloseable {

    // ---- fixed-function shim for pack shaders (0.1.15) --------------------------
    // The pack's shaders are written for Iris/OptiFine's legacy pipeline: the
    // final vertex shader runs `ftransform()` and reads gl_MultiTexCoord0 /
    // gl_TextureMatrix[0], AND common.glsl's GetLightMapCoordinates() (ungated,
    // so its body compiles into BOTH stages) reads gl_MultiTexCoord1 /
    // gl_TextureMatrix[1]. A GL 4.6 core context has none of them, so the shim
    // is prepended to BOTH stages and feeds the shaders nmvc* attributes
    // instead. gl_TextureMatrix MUST stay an array: `gl_TextureMatrix[N] *
    // gl_MultiTexCoordN` is matrix-times-vector. Declarations the stage never
    // uses (nmvcVertex in a fragment shader, nmvcTexCoord1 when the lightmap
    // helper is never called) are stripped by the compiler - PostChain binds
    // attributes by name and tolerates -1.
    private static final String SHADER_SHIM = """
            // Not-A-Mimic-Engine: fixed-function shims so the pack's shaders
            // (written for Iris/OptiFine's legacy pipeline) compile in a core context.
            uniform mat4 nmvcMvp;
            uniform mat4 nmvcTexMat[8];
            in vec4 nmvcVertex;
            in vec2 nmvcTexCoord;
            in vec2 nmvcTexCoord1;
            #define gl_Vertex nmvcVertex
            // gl_MultiTexCoordN is a vec4 in the legacy pipeline; the pack does
            // `gl_TextureMatrix[N] * gl_MultiTexCoordN` (mat4 * vec4), so the shim
            // must expand to a vec4 expression, not a bare vec2.
            #define gl_MultiTexCoord0 vec4(nmvcTexCoord, 0.0, 1.0)
            #define gl_MultiTexCoord1 vec4(nmvcTexCoord1, 0.0, 1.0)
            #define gl_ModelViewProjectionMatrix nmvcMvp
            #define gl_TextureMatrix nmvcTexMat
            #define ftransform() (gl_ModelViewProjectionMatrix * gl_Vertex)
            // texture2DLod(sampler2D, vec2, lod) and gl_FragData[N]: the pre-1.20
            // names Iris/OptiFine bridge for packs. At #version 130 the NVIDIA
            // compiler rejects them outright (error C7533 "deprecated after
            // version 120"), so bridge them to their 1.30 equivalents. The pack
            // always indexes gl_FragData (gl_FragData[0]), hence the array -
            // an unused out array in the vertex stage is stripped by the linker.
            #define texture2DLod(s, uv, lod) textureLod(s, uv, lod)
            out vec4 nmvcFragData[8];
            #define gl_FragData nmvcFragData
            """;

    private static final Pattern INCLUDE_LINE =
            Pattern.compile("^#\\s*include\\s+(?:\"([^\"]+)\"|<([^>]+)>)");
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern CONST_DECL = Pattern.compile(
            "^(\\s*const\\s+(?:float|int|uint|bool|double|vec[234]|ivec[234]|uvec[234]|mat[234])\\s+)"
                    + "([A-Za-z_]\\w*)(\\s*=\\s*)([^;]+)(;.*)?$");
    private static final Pattern DEFINED_FN = Pattern.compile(
            "defined\\s*\\(\\s*([A-Za-z_]\\w*)\\s*\\)|defined\\s+(?![\\(])([A-Za-z_]\\w*)");
    private static final Pattern NUMBER = Pattern.compile(
            "0[xX][0-9a-fA-F]+|(?:\\d+\\.\\d*(?:[eE][+-]?\\d+)?|\\.\\d+(?:[eE][+-]?\\d+)?|\\d+(?:[eE][+-]?\\d+)?)");
    private static final Pattern NUMBERED_COMPOSITE = Pattern.compile(
            "^(?:world0/|program/)?composite(\\d+)\\.(?:fsh|glsl)$");

    /** A function-like macro: parameters and body (comments already stripped). */
    private record FuncMacro(List<String> params, String body) {}

    /** One #if/#ifdef/#elif/#else frame on the conditional stack. */
    private static final class Frame {
        final boolean parentEmit;
        boolean taken;
        boolean seenTrue;
        Frame(boolean parentEmit, boolean taken) { this.parentEmit = parentEmit; this.taken = taken; this.seenTrue = taken; }
    }

    private final ZipFile zip;
    /** Prefix of every shader entry: "" or "SomePackDir/shaders/" — the part up to and including "shaders/". */
    private final String shaderRoot;
    private final Properties props = new Properties();
    private final Map<String, String> textCache = new HashMap<>();
    /** First-wins macro table: seeds first, then the active profile's overrides, then whatever the pack defines. */
    private final Map<String, String> macros = new LinkedHashMap<>();
    private final Map<String, FuncMacro> funcMacros = new LinkedHashMap<>();
    private final List<String> profileNames = new ArrayList<>();
    private String profile;
    private int firstWinsSkips;
    private int constRewrites;

    // ---- construction ---------------------------------------------------------

    public static ShaderPack load(Path zipPath, String profileName) throws IOException {
        ShaderPack p = new ShaderPack(zipPath);
        p.useProfile(profileName);
        return p;
    }

    private ShaderPack(Path zipPath) throws IOException {
        zip = new ZipFile(zipPath.toFile());
        // locate the shaders root: some packs wrap everything in a top-level folder
        String root = null;
        for (ZipEntry e : java.util.Collections.list(zip.entries())) {
            String n = e.getName();
            if (n.endsWith("shaders/shaders.properties")) {
                // the root is the directory CONTAINING shaders.properties (i.e. including the
                // "shaders/" segment, plus any wrapper folder): programSource, includes and the
                // noise art all resolve shader-relative names against it.
                root = n.substring(0, n.length() - "shaders/shaders.properties".length()) + "shaders/";
                break;
            }
        }
        if (root == null) throw new IOException("no shaders/shaders.properties in " + zipPath);
        shaderRoot = root;
        loadProperties(root + "shaders.properties");
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("profile.")) profileNames.add(key.substring("profile.".length()));
        }
        profileNames.sort(String::compareToIgnoreCase);
        // the Iris built-ins a Complementary pack tests for; seeds are overwritten by nothing
        // (first-wins), the pack's own #defines of these names are skipped, profiles override seeds.
        seedMacros();
        System.out.println("[MimicRender] shader pack: " + zipPath.getFileName()
                + " (root '" + root + "', " + profileNames.size() + " profiles: "
                + String.join(", ", profileNames) + ")");
    }

    private void loadProperties(String entryName) throws IOException {
        ZipEntry e = zip.getEntry(entryName);
        if (e == null) return;
        try (var in = zip.getInputStream(e)) {
            props.load(new java.io.InputStreamReader(in, StandardCharsets.ISO_8859_1));
        }
    }

    private void seedMacros() {
        macros.put("MC_VERSION", "12101");          // MC 1.21.1
        macros.put("IRIS_VERSION", "11814");        // Iris 1.8.14-beta.1
        macros.put("IS_IRIS", "");                  // bare define: present means Iris
        macros.put("IRIS_FEATURE_CUSTOM_IMAGES", "");
        // NOT seeded: TAA (the pack's TAA_DEFINE=-1 must stay off), VOXY, DH_*, MC_OS_MAC,
        // SHADER_STYLE etc. - undefined names make Complementary's error/feature branches fall through cleanly.
    }

    // ---- profiles ---------------------------------------------------------------

    /** Activate a profile: its {@code profile.NAME = K=V ...} line seeds the macro table after the built-ins. */
    public void useProfile(String name) {
        String pick = name;
        if (pick == null || pick.isEmpty() || props.getProperty("profile." + pick) == null) {
            pick = defaultProfile();
            if (pick == null) {
                System.err.println("[MimicRender] shader pack: no usable profile (asked '" + name + "') - the pack's GLSL defaults stand");
                pick = "(none)";
            }
        }
        profile = pick;
        macros.clear();
        funcMacros.clear();
        seedMacros();
        String line = props.getProperty("profile." + pick);
        int applied = 0;
        if (line != null) {
            for (String tok : line.trim().split("\\s+")) {
                int eq = tok.indexOf('=');
                if (eq > 0) { macros.put(tok.substring(0, eq), tok.substring(eq + 1)); ++applied; }
            }
        }
        System.out.println("[MimicRender] shader pack: profile " + pick + " (" + applied + " option overrides seeded, first-wins)");
    }

    // ---- 0.1.16: quality-ranked profile selection ----------------------------------
    // The ask: "choose the best one that is best qualitys and abilities" across every
    // pack in the instances' shaderpack folders. A quality score per profile NAME
    // lets any pack (Complementary, BSL, MakeUp, Mellow, Bliss, I Like Vanilla,
    // miniature-shader, AstraLex, ...) pick its richest tier without knowing it:
    //   ULTRA(10) > VERYHIGH(9) > EXTREMEPLUS(8) > FABULOUS(7) > HIGH(6) >
    //   FANCY(5) > SHADOWLESS-high(5) > MEDIUM(4) > NORMAL/SHADOWLESS-med(3) >
    //   LOW/FAST(2) > POTATO-tier/SHADOWLESS-low(1) > unknown(0).
    // Check order is load-bearing: SHADOWLESS first (SHADOWLESS_HIGH must NOT score
    // 6), VERY_LOW/VERYHIGH before the generic LOW/HIGH substrings, EXTREMEPLUS
    // before EXTREME. Ties: strictly-greater keeps the alphabetically-first name
    // (profileNames is sorted case-insensitively at construction).

    /** Quality score of a profile name (higher = richer). Unknown names score 0. */
    public static int profileScore(String name) {
        String n = name.toUpperCase(Locale.ROOT);
        if (n.contains("SHADOWLESS")) {
            if (n.contains("ULTRA") || n.contains("VERYHIGH") || n.contains("EXTREME")
                    || n.contains("FABULOUS") || n.contains("HIGH")) return 5;
            if (n.contains("MEDIUM") || n.contains("NORMAL")) return 3;
            return 1;
        }
        if (n.contains("POTATO") || n.contains("VERY_LOW") || n.contains("VERYLOW")
                || n.contains("LOWEST") || n.contains("TOASTER") || n.contains("UNPLAYABLE")
                || n.contains("NO_EFFECTS") || n.contains("NOEFFECTS")) return 1;
        if (n.contains("ULTRA")) return 10;
        if (n.contains("VERYHIGH") || n.contains("VERY_HIGH")) return 9;
        if (n.contains("EXTREMEPLUS") || n.contains("EXTREME_PLUS")) return 8;
        if (n.contains("FABULOUS")) return 7;
        if (n.contains("HIGH")) return 6;
        if (n.contains("FANCY")) return 5;
        if (n.contains("MEDIUM") || n.contains("MED")) return 4;
        if (n.contains("NORMAL")) return 3;
        if (n.contains("FAST")) return 2;
        if (n.contains("LOW")) return 2;
        return 0;
    }

    /**
     * The highest-quality profile among {@code names} (0.1.16). Ties: the
     * alphabetically-first name wins. Null only when the collection is empty.
     * Used by {@link #defaultProfile()} and by ShaderTranslation.recordRenderPack
     * so the recorded shader_profile is the pack's BEST tier, not just its HIGH.
     */
    public static String bestProfile(Collection<String> names) {
        String best = null;
        int bestScore = -1;
        for (String n : names) {
            int sc = profileScore(n);
            if (sc > bestScore) { bestScore = sc; best = n; }
        }
        return best;
    }

    /**
     * The best-quality profile for this pack (0.1.16: replaces the old fixed
     * HIGH > COMPLEMENTARY > first rule). Falls back to the alphabetically
     * first profile when every name scores 0 or there are no profiles.
     */
    public String defaultProfile() {
        String best = bestProfile(profileNames);
        if (best != null) return best;
        return profileNames.isEmpty() ? null : profileNames.get(0);
    }

    public String profile() { return profile; }

    public List<String> profileNames() { return List.copyOf(profileNames); }

    // ---- program sources ----------------------------------------------------------

    public boolean hasProgram(String name) {
        if ("false".equalsIgnoreCase(props.getProperty("program." + name + ".enabled", "true").trim())) return false;
        // 0.1.16: three on-disk layouts - OptiFine program/<name>.glsl, Iris per-world
        // world0/<name>.fsh, and the plain Iris shaders/<name>.fsh (Skygleam, Mellow, ...).
        return entryExists("program/" + name + ".glsl") || entryExists("world0/" + name + ".fsh")
                || entryExists(name + ".fsh");
    }

    /** 0.1.16: highest-numbered composite pass (I Like Vanilla ships composite1..99). Null if none. */
    public String bestNumberedComposite() {
        int best = -1;
        for (ZipEntry e : java.util.Collections.list(zip.entries())) {
            String n = e.getName();
            if (!n.startsWith(shaderRoot)) continue;
            String rel = n.substring(shaderRoot.length());
            Matcher m = NUMBERED_COMPOSITE.matcher(rel);
            if (m.find()) {
                int k;
                try { k = Integer.parseInt(m.group(1)); } catch (NumberFormatException x) { continue; }
                if (k > best) best = k;
            }
        }
        return best < 0 ? null : "composite" + best;
    }

    /**
     * The fully preprocessed source of a program's vertex or fragment stage,
     * ready to compile after the caller's own {@code #version} line. Prefers the
     * pack's {@code world0/<name>.fsh|vsh}; synthesizes the standard stub when
     * absent. The vertex side carries the fixed-function shim.
     */
    public String programSource(String name, boolean fragment) throws IOException {
        String ext = fragment ? ".fsh" : ".vsh";
        String rel = "world0/" + name + ext;
        // 0.1.16: plain-Iris layout second - shaders/<name>.fsh|vsh (Skygleam & Co.).
        if (readText(rel) == null && readText(name + ext) != null) rel = name + ext;
        String stub = null;
        if (readText(rel) == null) {
            stub = "#version 130\n\n#define " + (fragment ? "FRAGMENT_SHADER" : "VERTEX_SHADER")
                    + "\n#define OVERWORLD\n#define FINAL\n\n#include \"/program/" + name + ".glsl\"\n";
            System.out.println("[MimicRender] shader pack: no " + rel + " - synthesized the standard stub");
        }
        StringBuilder flat = new StringBuilder();
        Set<String> guard = new HashSet<>();
        guard.add(rel);
        expandIncludes(rel, guard, flat, stub);
        // Each stage preprocesses against a CLEAN macro table. Without the
        // snapshot/restore the vertex call's pack defines leak into the fragment
        // call (0.1.15 build 3: the leaked VERTEX_SHADER define emitted the
        // vertex block into the fragment source - duplicate main, gl_Position
        // and gl_MultiTexCoord0 in a fragment shader, texCoord out-vs-in clash -
        // and the leaked nightVision define made common.glsl's
        // `nightVisionWithAddedSupport = ... ? 1.0 : nightVision` self-reference).
        Map<String, String> savedMacros = new LinkedHashMap<>(macros);
        Map<String, FuncMacro> savedFuncs = new LinkedHashMap<>(funcMacros);
        String pp;
        try {
            pp = preprocess(flat.toString(), rel);
        } finally {
            macros.clear();
            macros.putAll(savedMacros);
            funcMacros.clear();
            funcMacros.putAll(savedFuncs);
        }
        // 0.1.16: NVIDIA rejects legacy `varying`/`attribute` at #version 130 in a
        // core context (error C7555 "deprecated, use in/out instead" - Skygleam's
        // composite.vsh/fsh declare both; Complementary only passed because it
        // ships zero `varying`). Bridge per stage with word-boundary regexes so
        // identifiers like `myvarying` are untouched: vertex varying->out,
        // attribute->in; fragment varying->in. #version stays 130 (texture2D,
        // gl_FragColor and the shim's in/out all validate at 130).
        if (pp.contains("varying") || (!fragment && pp.contains("attribute"))) {
            System.out.println("[MimicRender] shader pack: bridging legacy varying/attribute keywords to in/out (" + rel + ")");
        }
        if (fragment) {
            pp = pp.replaceAll("\\bvarying\\b", "in");
        } else {
            pp = pp.replaceAll("\\bvarying\\b", "out").replaceAll("\\battribute\\b", "in");
        }
        StringBuilder out = new StringBuilder(pp.length() + 512);
        out.append("#version 130\n");
        out.append(SHADER_SHIM).append('\n');   // BOTH stages: the lightmap helper reads gl_MultiTexCoord1
        out.append(pp);
        return out.toString();
    }

    // ---- pack art ------------------------------------------------------------------

    /** The pack's noise texture (texture.noise), for the final pass's dither. Null when the pack names none. */
    public BufferedImage noiseImage() throws IOException {
        String t = props.getProperty("texture.noise");
        if (t == null) return null;
        t = t.trim();
        if (t.startsWith("/")) t = t.substring(1);
        ZipEntry e = zip.getEntry(shaderRoot + t);
        if (e == null) {
            System.err.println("[MimicRender] shader pack: texture.noise not found (" + t + ")");
            return null;
        }
        try (var in = zip.getInputStream(e)) {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(in.readAllBytes()));
            System.out.println("[MimicRender] shader pack: adopted " + t + " ("
                    + (img == null ? "unreadable" : img.getWidth() + "x" + img.getHeight()) + ")");
            return img;
        }
    }

    // ---- phase 1: textual include expansion ----------------------------------------

    private void expandIncludes(String rel, Set<String> guard, StringBuilder out) throws IOException {
        expandIncludes(rel, guard, out, null);
    }

    /** Same, but a missing entry falls back to {@code stub} (0.1.16: the synthesized program stub). */
    private void expandIncludes(String rel, Set<String> guard, StringBuilder out, String stub) throws IOException {
        String src = readText(rel);
        if (src == null) {
            if (stub == null) {
                System.err.println("[MimicRender] shader pack: include not found: " + rel);
                return;
            }
            src = stub;
        }
        src = stripComments(src);
        for (String line : src.split("\n", -1)) {
            Matcher mi = INCLUDE_LINE.matcher(line.trim());
            if (mi.find()) {
                String target = mi.group(1) != null ? mi.group(1) : mi.group(2);
                String child = resolveInclude(target, rel);
                if (guard.contains(child)) continue;   // include cycle: drop
                Set<String> g2 = new HashSet<>(guard);
                g2.add(child);
                expandIncludes(child, g2, out);
                out.append('\n');
            } else {
                out.append(line).append('\n');
            }
        }
    }

    private String resolveInclude(String target, String fromRel) {
        String t = target.trim();
        if (t.startsWith("/")) return normalize(t.substring(1));
        String dir = fromRel.contains("/") ? fromRel.substring(0, fromRel.lastIndexOf('/') + 1) : "";
        return normalize(dir + t);
    }

    private static String normalize(String p) {
        Deque<String> out = new ArrayDeque<>();
        for (String seg : p.split("/")) {
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) { if (!out.isEmpty()) out.removeLast(); continue; }
            out.addLast(seg);
        }
        return String.join("/", out);
    }

    // ---- phase 2: the preprocessor ---------------------------------------------------

    private String preprocess(String flat, String rel) {
        firstWinsSkips = 0;
        constRewrites = 0;
        String[] lines = flat.split("\n", -1);
        StringBuilder out = new StringBuilder(flat.length());
        Deque<Frame> stack = new ArrayDeque<>();
        // 0.1.16: multi-line function-like macro calls. Complementary's error
        // files call printString(( ... )); with the char list spread over
        // several lines (the OUTER parens group the whole list into ONE macro
        // argument). matchParen only scans the text it is handed, so the
        // per-line expander left such calls untouched and the driver died with
        // "undefined variable printString" (run27). Buffer any code line whose
        // parens do not balance, keep absorbing continuation lines, and expand
        // the joined text once they do.
        StringBuilder pending = null;
        // 0.1.16: C line splicing. A line ending in a backslash continues on the
        // next; the \<newline> pair is deleted with NO separator inserted (the
        // continuation's own leading whitespace separates tokens). Complementary's
        // textRenderer.glsl defines printString(...) across four spliced lines, and
        // ULTRA's COLORED_LIGHTING=256 pulls that include in via ANY_ERROR_MESSAGE -
        // un-spliced, the fragments leaked into the output as bare code and the
        // macro expanded to just its first line's "{" (run26: pack-final.fsh failed
        // to compile at ULTRA). \r is normalized away first so CRLF packs splice too.
        int li = 0;
        while (li < lines.length) {
            String line = lines[li];
            if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            while (line.endsWith("\\") && li + 1 < lines.length) {
                String nxt = lines[li + 1];
                if (nxt.endsWith("\r")) nxt = nxt.substring(0, nxt.length() - 1);
                line = line.substring(0, line.length() - 1) + nxt;
                li++;
            }
            li++;
            String t = line.trim();
            if (t.startsWith("#")) {
                String rest = t.substring(1).trim();
                if (rest.isEmpty()) continue;
                int sp = 0;
                while (sp < rest.length() && !Character.isWhitespace(rest.charAt(sp))) sp++;
                String word = rest.substring(0, sp);
                String body = rest.substring(sp).trim();
                boolean emit = active(stack);
                switch (word) {
                    case "define" -> {
                        if (emit) handleDefine(body);
                    }
                    case "undef" -> {
                        if (emit) { macros.remove(body); funcMacros.remove(body); }
                    }
                    case "if" -> {
                        boolean cond = emit && evalExpr(body) != 0;
                        stack.push(new Frame(emit, cond));
                    }
                    case "ifdef" -> {
                        boolean cond = emit && macros.containsKey(body);
                        stack.push(new Frame(emit, cond));
                    }
                    case "ifndef" -> {
                        boolean cond = emit && !macros.containsKey(body);
                        stack.push(new Frame(emit, cond));
                    }
                    case "elif" -> {
                        Frame f = stack.peek();
                        boolean cond = f != null && !f.seenTrue && f.parentEmit && evalExpr(body) != 0;
                        if (f != null) { f.taken = cond; if (cond) f.seenTrue = true; }
                    }
                    case "else" -> {
                        Frame f = stack.peek();
                        boolean cond = f != null && !f.seenTrue && f.parentEmit;
                        if (f != null) { f.taken = cond; f.seenTrue = true; }
                    }
                    case "endif" -> {
                        if (!stack.isEmpty()) stack.pop();
                    }
                    default -> { /* #version, #extension, ...: the caller owns the version; skip the rest */ }
                }
            } else if (active(stack)) {
                String l = constRewrite(line);
                if (pending == null && openParens(l) == 0) {
                    out.append(expand(l, new HashSet<>())).append('\n');
                    continue;
                }
                if (pending == null) pending = new StringBuilder(l.length() + 32);
                else pending.append('\n');
                pending.append(l);
                if (openParens(pending.toString()) > 0) continue;
                out.append(expand(pending.toString(), new HashSet<>())).append('\n');
                pending = null;
            }
        }
        if (pending != null) {
            // Unbalanced at EOF: expand what we have so no code is silently dropped.
            out.append(expand(pending.toString(), new HashSet<>())).append('\n');
        }
        System.out.println("[MimicRender] shader pack: preprocessed " + rel + " (" + lines.length + " lines -> "
                + out.length() + " chars; " + firstWinsSkips + " first-wins skips, " + constRewrites
                + " const rewrites, " + macros.size() + " macros)");
        return out.toString();
    }

    private static boolean active(Deque<Frame> stack) {
        Frame f = stack.peek();
        return f == null || f.taken;
    }

    private void handleDefine(String body) {
        Matcher m = IDENT.matcher(body);
        if (!m.find() || m.start() != 0) return;
        String name = m.group();
        String rest = body.substring(name.length());
        int k = 0;
        while (k < rest.length() && rest.charAt(k) == ' ') k++;
        if (k < rest.length() && rest.charAt(k) == '(') {
            int close = matchParen(rest, k);
            if (close < 0) return;
            List<String> params = new ArrayList<>();
            for (String p : rest.substring(k + 1, close).split(",")) {
                String pp = p.trim();
                if (!pp.isEmpty()) params.add(pp);
            }
            if (macros.containsKey(name) || funcMacros.containsKey(name)) { ++firstWinsSkips; return; }
            funcMacros.put(name, new FuncMacro(params, rest.substring(close + 1).trim()));
        } else {
            if (macros.containsKey(name)) { ++firstWinsSkips; return; }
            macros.put(name, rest.trim());
        }
    }

    /** {@code const float shadowDistance = 192.0;} with a seeded name: rewrite the RHS, drop the macro. */
    private String constRewrite(String line) {
        Matcher m = CONST_DECL.matcher(line);
        if (!m.matches()) return line;
        String name = m.group(2);
        String val = macros.get(name);
        if (val == null) return line;
        if (!NUMBER.matcher(val.trim()).matches()) return line;   // bare defines don't rewrite consts
        macros.remove(name);
        funcMacros.remove(name);
        ++constRewrites;
        return m.group(1) + name + m.group(3) + val.trim() + (m.group(5) == null ? ";" : m.group(5));
    }

    // ---- macro expansion ---------------------------------------------------------------

    /** Replace every macro occurrence in {@code text} (object- and function-like). */
    private String expand(String text, Set<String> visiting) {
        if (visiting.size() > 24) return text;
        StringBuilder sb = new StringBuilder(text.length() + 16);
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (Character.isLetter(c) || c == '_') {
                int j = i;
                while (j < text.length() && isIdentPart(text.charAt(j))) j++;
                String id = text.substring(i, j);
                int k = j;
                while (k < text.length() && text.charAt(k) == ' ') k++;
                FuncMacro fm = funcMacros.get(id);
                if (fm != null && k < text.length() && text.charAt(k) == '(') {
                    int close = matchParen(text, k);
                    if (close > 0) {
                        sb.append(expandCall(fm, text.substring(k + 1, close), visiting));
                        i = close + 1;
                        continue;
                    }
                }
                String val = macros.get(id);
                if (val != null && !visiting.contains(id)) {
                    Set<String> v2 = new HashSet<>(visiting);
                    v2.add(id);
                    sb.append(expand(val, v2));
                } else {
                    sb.append(id);
                }
                i = j;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    private String expandCall(FuncMacro fm, String args, Set<String> visiting) {
        List<String> argv = new ArrayList<>();
        int depth = 0;
        StringBuilder cur = new StringBuilder();
        for (char c : args.toCharArray()) {
            if (c == '(' || c == '[') depth++;
            if (c == ')' || c == ']') depth--;
            if (c == ',' && depth == 0) { argv.add(cur.toString()); cur.setLength(0); }
            else cur.append(c);
        }
        argv.add(cur.toString());
        // substitute parameters by word boundary, then expand the result
        StringBuilder body = new StringBuilder();
        Matcher m = IDENT.matcher(fm.body());
        int last = 0;
        while (m.find()) {
            body.append(fm.body(), last, m.start());
            int idx = fm.params().indexOf(m.group());
            body.append(idx >= 0 && idx < argv.size() ? argv.get(idx) : m.group());
            last = m.end();
        }
        body.append(fm.body(), last, fm.body().length());
        return expand(body.toString(), visiting);
    }

    private static int matchParen(String s, int open) {
        if (open >= s.length() || s.charAt(open) != '(') return -1;
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') depth++;
            else if (c == ')') { depth--; if (depth == 0) return i; }
        }
        return -1;
    }

    /** Net open-paren count of a chunk of shader text (comments/strings already gone). */
    private static int openParens(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') n++;
            else if (c == ')') n--;
        }
        return n;
    }

    private static boolean isIdentPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    // ---- #if expression evaluation --------------------------------------------------------

    private double evalExpr(String expr) {
        // `defined X` / `defined(X)` BEFORE macro expansion (defined is not a macro)
        StringBuilder d = new StringBuilder(expr.length());
        Matcher dm = DEFINED_FN.matcher(expr);
        int last = 0;
        while (dm.find()) {
            d.append(expr, last, dm.start());
            String name = dm.group(1) != null ? dm.group(1) : dm.group(2);
            d.append(macros.containsKey(name) || funcMacros.containsKey(name) ? "1" : "0");
            last = dm.end();
        }
        d.append(expr, last, expr.length());
        String e = expand(d.toString(), new HashSet<>());
        return new ExprEval(tokenize(e)).parse();
    }

    private List<String> tokenize(String e) {
        List<String> toks = new ArrayList<>();
        int i = 0;
        while (i < e.length()) {
            char c = e.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            if (Character.isLetter(c) || c == '_') {
                int j = i;
                while (j < e.length() && isIdentPart(e.charAt(j))) j++;
                toks.add(e.substring(i, j));
                i = j;
                continue;
            }
            Matcher nm = NUMBER.matcher(e);
            nm.region(i, e.length());
            if (nm.lookingAt() && nm.end() > i) {
                toks.add(nm.group());
                i = nm.end();
                continue;
            }
            // longest-match operators
            String[] ops = {"<<=", ">>=", "<<", ">>", "<=", ">=", "==", "!=", "&&", "||",
                            "+", "-", "*", "/", "%", "<", ">", "!", "~", "&", "|", "^",
                            "(", ")", "?", ":", ","};
            boolean found = false;
            for (String op : ops) {
                if (e.startsWith(op, i)) { toks.add(op); i += op.length(); found = true; break; }
            }
            if (!found) i++;   // skip anything else (stray characters)
        }
        return toks;
    }

    /** Recursive-descent evaluator: C precedence, ternary for safety, unknown identifiers read as 0. */
    private final class ExprEval {
        private final List<String> t;
        private int pos;
        ExprEval(List<String> t) { this.t = t; }

        double parse() {
            try { return ternary(); } catch (Exception e) { return 0; }
        }
        private boolean peek(String op) { return pos < t.size() && t.get(pos).equals(op); }
        private String next() { return pos < t.size() ? t.get(pos++) : ""; }

        private double ternary() {
            double v = or();
            if (peek("?")) {
                next();
                double a = ternary();
                if (peek(":")) next();
                double b = ternary();
                return v != 0 ? a : b;
            }
            return v;
        }
        private double or() {
            double v = and();
            while (peek("||")) { next(); v = (and() != 0 || v != 0) ? 1 : 0; }
            return v;
        }
        private double and() {
            double v = bitor();
            while (peek("&&")) { next(); v = (bitor() != 0 && v != 0) ? 1 : 0; }
            return v;
        }
        private double bitor() {
            long v = (long) bitxor();
            while (peek("|")) { next(); v |= (long) bitxor(); }
            return v;
        }
        private double bitxor() {
            long v = (long) bitand();
            while (peek("^")) { next(); v ^= (long) bitand(); }
            return v;
        }
        private double bitand() {
            long v = (long) eq();
            while (peek("&")) { next(); v &= (long) eq(); }
            return v;
        }
        private double eq() {
            double v = rel();
            while (peek("==") || peek("!=")) {
                String op = next();
                double r = rel();
                v = op.equals("==") ? (v == r ? 1 : 0) : (v != r ? 1 : 0);
            }
            return v;
        }
        private double rel() {
            double v = shift();
            while (peek("<") || peek(">") || peek("<=") || peek(">=")) {
                String op = next();
                double r = shift();
                v = switch (op) {
                    case "<" -> v < r ? 1 : 0;
                    case ">" -> v > r ? 1 : 0;
                    case "<=" -> v <= r ? 1 : 0;
                    default -> v >= r ? 1 : 0;
                };
            }
            return v;
        }
        private double shift() {
            long v = (long) add();
            while (peek("<<") || peek(">>")) {
                String op = next();
                long r = (long) add();
                v = op.equals("<<") ? v << r : v >> r;
            }
            return v;
        }
        private double add() {
            double v = mul();
            while (peek("+") || peek("-")) {
                String op = next();
                double r = mul();
                v = op.equals("+") ? v + r : v - r;
            }
            return v;
        }
        private double mul() {
            double v = unary();
            while (peek("*") || peek("/") || peek("%")) {
                String op = next();
                double r = unary();
                v = switch (op) {
                    case "*" -> v * r;
                    case "/" -> r != 0 ? v / r : 0;
                    default -> r != 0 ? (long) v % (long) r : 0;
                };
            }
            return v;
        }
        private double unary() {
            if (peek("!")) { next(); return unary() != 0 ? 0 : 1; }
            if (peek("-")) { next(); return -unary(); }
            if (peek("+")) { next(); return unary(); }
            if (peek("~")) { next(); return ~(long) unary(); }
            return primary();
        }
        private double primary() {
            if (pos >= t.size()) return 0;
            String tok = t.get(pos);
            if (tok.equals("(")) {
                next();
                double v = ternary();
                if (peek(")")) next();
                return v;
            }
            next();
            if (tok.equals("true")) return 1;
            if (tok.equals("false")) return 0;
            if (NUMBER.matcher(tok).matches()) {
                if (tok.startsWith("0x") || tok.startsWith("0X")) return (int) Long.parseLong(tok.substring(2), 16);
                return Double.parseDouble(tok);
            }
            return 0;   // unknown identifier: read as 0, never fatal
        }
    }

    // ---- zip helpers ------------------------------------------------------------------------

    private boolean entryExists(String shaderRel) {
        return zip.getEntry(shaderRoot + shaderRel) != null;
    }

    private String readText(String shaderRel) throws IOException {
        String cached = textCache.get(shaderRel);
        if (cached != null) return cached.isEmpty() ? null : cached;
        ZipEntry e = zip.getEntry(shaderRoot + shaderRel);
        if (e == null) { textCache.put(shaderRel, ""); return null; }
        String s = new String(zip.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8);
        textCache.put(shaderRel, s);
        return s;
    }

    /** Comment stripper that respects string literals; block comments collapse to nothing (newlines kept). */
    static String stripComments(String src) {
        StringBuilder sb = new StringBuilder(src.length());
        int i = 0, n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (c == '"') {
                sb.append(c);
                i++;
                while (i < n) {
                    char d = src.charAt(i);
                    sb.append(d);
                    i++;
                    if (d == '\\' && i < n) { sb.append(src.charAt(i)); i++; }
                    else if (d == '"') break;
                }
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < n && !(src.charAt(i) == '*' && src.charAt(i + 1) == '/')) {
                    if (src.charAt(i) == '\n') sb.append('\n');
                    i++;
                }
                i += 2;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    @Override public void close() {
        try { zip.close(); } catch (IOException ignored) {}
    }
}