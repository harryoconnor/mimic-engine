// NOT-A-MIMIC-ENGINE's launcher, the mod's whole Java half: the program embedded in this jar is written out under the game directory -
// <gameDir>/not-a-mimic-engine/bin/, the one folder of ours, each file checked against the jar's manifest by size and SHA-256 and written again
// where it differs (a new version refreshes the files it changed, in the same folder: nothing piles up) - and started with the game's own
// paths (the jar, the asset store, the game directory, the player's name and profile id) and the launcher's session (its access token in the
// program's environment, never on a command line or in a log: the program checks the account with Mojang's services), then waited for:
//   exit 0  the window was closed: the JVM ends, and the launcher comes back;
//   exit 2  "Title screen": run() returns, and vanilla starts in its own window;
//   else    a failure of ours (or the exe missing, or not writable): a message box naming it, then a failure exit.
// Its files' copies and the exe's start are tried as the program's own save writes are (ten tries, waits between): a scanner holding the
// exe just written refuses its start a moment, and a launch must not fail for that. A file another running copy of the program holds (an
// older version's exe still open from another game) is refused all ten times: then the plain failure says so.
// Never vanilla on a failure of ours: an error is shown, not hidden.
// THE ONE PLATFORM: the program is 64-bit Windows' (x64); on any other system platform() says so and vanilla starts.
// Testable without Fabric: main(--game-dir DIR --jar JAR --assets DIR --asset-index ID --version V [--username NAME] [--test MODE])
// runs the same code with the paths given; -Dmimic.engine.test=MODE (or --test) - title-shot=PATH makes the exe draw its title screen
// hidden to PATH and exit, args=FLAGS starts it with its own flags, os=NAME/ARCH pretends another system - and the JVM ends whatever
// happens, never vanilla: the end-to-end check (tools/mod_test.py).
package mimicengine;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class Launch {
    /** THE MOD'S OWN FOLDER (the 0.1.12 rename: was "mimic-engine"): the game directory's not-a-mimic-engine/ holds every record
     *  the MOD writes - bin/ (the program's files), game-augmented.jar + its stamp, render-settings.txt, the two translation
     *  stamps, engine-active.txt. The old folder's mod-side records are carried over once (migrateOldFolder). */
    public static final String MOD_ID = "not-a-mimic-engine";
    /** THE PROGRAM'S OWN FOLDER, HARDCODED IN THE PREBUILT EXE: the binary appends "mimic-engine/" under --game-dir for ITS
     *  options.txt, account/ and logs/ (probe_exe7.py: the one "/mimic-engine" literal in its string table, never derived from
     *  the exe's own path; the launch log's mixed separators confirm it). The rename cannot move it - so the options merge
     *  (ShaderTranslation) and the engine-menu reads (SettingsBridge) target THIS constant, and the exe's records stay where
     *  the exe has always put them. */
    public static final String ENGINE_DIR = "mimic-engine";
    public static final String EXE = "MimicEngine.exe";
    /** THE ENGINE-ACTIVE MARKER: this system property (and the file beside it) is set when the program is about to take over rendering,
     *  and cleared when the program hands back to vanilla (its V button). Any mod on the JVM can ask {@link #engineActive()} - "is the
     *  program rendering, or is the game's own pipeline (Iris/Sodium/Colorwheel)?" - and stand down or substitute accordingly. */
    public static final String ACTIVE_PROPERTY = "mimic.engine.active";
    static final String ACTIVE_MARK = "engine-active.txt";   // under the mod's folder: the same fact as a file, for the program and for tools
    static final String RESOURCE_ROOT = "/not-a-mimic-engine/bin/";   // the embedded files, under this path in the jar
    static final String MANIFEST = "files.txt";                 // "SHA256 SIZE PATH" a line, as the program's export writes it
    static final String STAMP = "version.txt";                  // the version the folder was last written for
    static final String PATCH_RESOURCE = "/not-a-mimic-engine/patch.jar";   // the 26.4 patch set: every 26.4 assets/ and data/ file, overwriting the game's
    static final String AUGMENTED = "game-augmented.jar";             // the game's jar + the patch set, under the mod's folder
    static final String AUGMENTED_STAMP = "game-augmented.txt";
    /** THE REFERENCED-IDS RECORD (0.1.24): every non-minecraft id token the pack's data/ jsons mention, written beside the augmented
     *  jar at every merge. The exe's items stage costs about 3.3 ms per items.txt entry (measured: >294 s for 89,901 items before
     *  WER's hang auto-close killed the window), and the engine only ever FATALs on ids its data REFERENCES (recipe ingredients and
     *  results, tag members, loot table items) - probe_referenced.py: 80,119 of the 88,215 bridge candidates are referenced, the
     *  other 8,096 (bibliocraft and chipped variant ids mostly) are dead weight. modItemsBridge appends only the referenced ids,
     *  cutting the items stage to roughly 265 s; the record is rebuilt with every merge (the stamp's version component forces one).
     *  Its absence falls back to appending every candidate - never worse than 0.1.23. */
    static final String REFERENCED_ITEMS = "referenced-items.txt";
    /** An id token as data/ jsons write them: "namespace:path". */
    static final Pattern DATA_ID_TOKEN = Pattern.compile("[a-z0-9_.\\-]+:[a-z0-9_./\\-]+");
    static final int EXIT_VANILLA = 2;

    static final String TOKEN_ENV = "MIMIC_ENGINE_ACCESS_TOKEN";   // THE ACCOUNT's token, the program's environment alone

    /** The game's paths and the profile's name and id, from Fabric Loader or the command line (never the access token: a record says all it holds); and the
     *  launcher's two switches the game obeys (its --disableMultiplayer and --disableChat, Main's flags): multiplayer off, chat off - handed on to the program
     *  as its --disable-multiplayer and --disable-chat, which it obeys as the game does. */
    public record Paths(Path gameDir, Path gameJar, Path assetsDir, String assetIndex, String username, String uuid, String version, boolean disableMultiplayer,
                        boolean disableChat) {}

    private Launch() {}

    /** THE ONE PLATFORM: true on 64-bit Windows (x64), the program's system. On any other the player is told - the log always, a message
     *  box where there is a screen - and false: the caller returns and vanilla starts. The test mode os=NAME/ARCH pretends that system,
     *  says it in the log alone (a test shows no window) and ends the JVM, so no vanilla window opens from a test either. */
    public static boolean platform(String testMode) {
        String os = System.getProperty("os.name", ""), arch = System.getProperty("os.arch", "");
        boolean test = testMode != null && testMode.startsWith("os=");
        if (test) {
            String[] pretend = testMode.substring("os=".length()).split("/", 2);
            os = pretend[0];
            arch = pretend.length > 1 ? pretend[1] : arch;
            log("the test's system: " + os + " (" + arch + "), pretended");
        }
        boolean ok = os.toLowerCase(Locale.ROOT).startsWith("windows") && (arch.equals("amd64") || arch.equals("x86_64"));
        if (!ok) {
            String message = "Not-A-Mimic-Engine runs on 64-bit Windows only (this computer is " + os + ", " + arch + ").\nThe normal game will start.";
            log(message.replace("\n", " "));
            if (!test) show(message, false);
        }
        if (test) {
            log("the platform check's test: " + (ok ? "supported" : "not supported, vanilla would start") + "; the JVM ends here");
            System.exit(0);
        }
        return ok;
    }

    private static volatile boolean started = false;

    /** TRUE while the program is rendering: set when run() is about to start the exe, cleared when the exe hands back to vanilla
     *  (exit 2). The marker's readers: any mod's own code (System.getProperty(ACTIVE_PROPERTY) != null), and anything outside the JVM
     *  reading <gameDir>/not-a-mimic-engine/engine-active.txt. */
    public static boolean engineActive() {
        return System.getProperty(ACTIVE_PROPERTY) != null;
    }

    /** The whole run. Returns only when vanilla should start; otherwise the JVM ends here. `accessToken` the launcher's (null: none - the program
     *  then refuses play, and says why). The guard: one JVM can reach run() twice when the jar's two @Mod twins BOTH load - Sinytra
     *  Connector on a Forge profile loads ForgePreLaunch AND NeoForgePreLaunch - so the second caller returns and the
     *  first one's run stands. */
    public static void run(Paths p, String accessToken, String testMode) {
        if (started) {
            log("the program was already started by this jar's other entry point");
            return;
        }
        started = true;
        try {
            log("version " + p.version() + ", game directory " + p.gameDir() + ", jar " + p.gameJar() + ", assets " + p.assetsDir() + " index "
                + p.assetIndex());
            // THE RENAME'S CARRY (0.1.12): the mod's own folder changed name (mimic-engine/ -> not-a-mimic-engine/). Once, carry
            // the MOD-side records the translation and render module made under the old name into the new one. The exe-owned
            // records (options.txt, account/, logs/) stay under mimic-engine/ by design - the prebuilt exe hardcodes that
            // folder under --game-dir. bin/ and the augmented jar regenerate fresh in the new folder.
            migrateOldFolder(p.gameDir());
            Path bin = p.gameDir().resolve(MOD_ID).resolve("bin");
            extract(bin, p.version());
            // THE WER HANG-KILL EXCLUSION (0.1.25, see werExclude): moved AHEAD of the merge - WER hang-kills java.exe
            // itself too (2026-12-23 22:39:50/52 paired AppHangB1 events killed BOTH concurrent JVMs mid-merge), so the
            // exclusion must be in place BEFORE the ~7-minute merge runs, not only before the exe starts
            werExclude();
            // THE GAME'S JAR AUGMENTED (see augment): the program reads 26.4 content, a 1.21.1 jar holds none of it
            Path gameJar = p.gameJar();
            try {
                gameJar = augment(gameJar, p.gameDir().resolve(MOD_ID), p.version());
            } catch (Throwable t) {
                log("the jar could not be augmented (" + t + "): the game's own jar is used");
            }
            // THE MODDED ITEMS' REGISTRATION (0.1.22, see modItemsBridge): the exe's item registry is bin/data/items.txt and
            // it holds vanilla items only - the modded ids are appended here, after the refresh and the merge, before the exe starts
            try {
                modItemsBridge(gameJar, bin);
            } catch (Throwable t) {
                log("the modded items' registration failed (" + t + "): the engine's registry stays vanilla-scale");
            }
            // MOD SUPPORT (see ModCompat): which render-adjacent mods the user has installed alongside the engine (Iris, Sodium,
            // Colorwheel, Flywheel, Oculus, Embeddium, Canvas) - logged once, so the log says what the engine coexists with and
            // what exit-2 (the V button) hands the frame back to
            try {
                ModCompat.logOnce(p.gameDir());
            } catch (Throwable t) {
                log("the mod-support scan failed (" + t + ") - the engine renders and translates as usual");
            }
            // THE SHADER TRANSLATION (see ShaderTranslation): Iris's pack, Colorwheel's contract and the player's Iris choices read and
            // carried into the program's own settings - the game directory's options.txt merged (raise-only, or directly where the pack
            // means it) and the program's command line given the per-session flags the pack asks for (--water-vision, --render-distance)
            List<String> shaderFlags = List.of();
            try {
                shaderFlags = ShaderTranslation.translate(p.gameDir(), p.version());
            } catch (Throwable t) {
                log("the shader translation could not run (" + t + "): the program starts with its own settings");
            }
            // THE SETTINGS BRIDGE (see SettingsBridge): the choices in Minecraft's own video options (the game directory's
            // options.txt) and the engine menu's options (mimic-engine/options.txt) feed the render module's settings
            // (render-settings.txt), so the effects follow the game's and the menu's own choices
            try {
                SettingsBridge.apply(p.gameDir());
            } catch (Throwable t) {
                log("the settings bridge could not run (" + t + "): the render module's settings stand as they are");
            }
            List<String> command = new ArrayList<>();
            command.add(bin.resolve(EXE).toString());
            command.add("--from-mod");
            command.add("--jar");
            command.add(gameJar.toString());
            command.add("--assets");
            command.add(p.assetsDir().toString());
            command.add("--asset-index");
            command.add(p.assetIndex());
            command.add("--game-dir");
            command.add(p.gameDir().toString());
            if (p.username() != null && !p.username().isEmpty()) {
                command.add("--username");
                command.add(p.username());
            }
            if (p.uuid() != null && !p.uuid().isEmpty()) {
                command.add("--uuid");
                command.add(p.uuid());
            }
            // THE LAUNCHER'S SWITCHES (a family's launcher, a server's own): never dropped - the program turns multiplayer or chat off as the game would
            if (p.disableMultiplayer()) command.add("--disable-multiplayer");
            if (p.disableChat()) command.add("--disable-chat");
            // THE WATCHDOG (0.1.23): with 88,215 modded items appended to the registry (89,901 total), the items stage outgrows the
            // program's 60 s per-stage deadline - "FATAL: THE WATCHDOG: \"the loader: the items\" has not moved on for 60 s" (the
            // 0.1.22 run; the loader thread was at 100% CPU in real wide-string work, not parked on a dialog). 15 minutes for every
            // stage; --watchdog S is a real exe flag (probe_watchdog.py: flag table @44823288, test usages "--watchdog 5"/"--watchdog 3").
            command.add("--watchdog");
            command.add("900");
            // THE SHADER TRANSLATION's flags (see ShaderTranslation): per session, never written to the options - the pack's water
            // vision and shadow distance, as the program's own command line takes them
            command.addAll(shaderFlags);
            boolean test = testMode != null && !testMode.isEmpty();
            if (test) {
                if (testMode.startsWith("title-shot=")) {
                    command.add("--title-shot");
                    command.add(testMode.substring("title-shot=".length()));
                } else if (testMode.startsWith("args=")) {
                    // the exe's own flags, as given (a hidden bench or test started the way the mod starts the exe)
                    for (String arg : testMode.substring("args=".length()).trim().split("\\s+")) {
                        if (!arg.isEmpty()) command.add(arg);
                    }
                } else {
                    fail("an unknown test mode: " + testMode);
                }
            }
            // THE ENGINE-ACTIVE MARKER (see ACTIVE_PROPERTY): set before the program starts, so every mod's code - and the program itself -
            // can see that the engine's rendering stands in for the game's own pipeline from here on
            System.setProperty(ACTIVE_PROPERTY, p.version());
            try {
                Files.writeString(p.gameDir().resolve(MOD_ID).resolve(ACTIVE_MARK), p.version() + "\n", StandardCharsets.UTF_8);
            } catch (Throwable ignored) {
                // (the file is a convenience; the system property is the fact)
            }
            log("the engine-active marker set: " + ACTIVE_PROPERTY + " = " + p.version() + " (and " + MOD_ID + "/" + ACTIVE_MARK + ")");
            log("starting " + String.join(" ", command));
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.directory(bin.toFile());
            builder.inheritIO();
            // THE ACCOUNT: the token in the program's environment (it reads it and clears it), never on the command line logged above
            builder.environment().remove(TOKEN_ENV);
            if (accessToken != null && !accessToken.isEmpty()) builder.environment().put(TOKEN_ENV, accessToken);
            log(accessToken != null && !accessToken.isEmpty() ? "the launcher's session handed over (its token in the environment)"
                                                              : "no session from the launcher: the program will say an account is needed");
            long t0 = System.nanoTime();
            Process process = retried("the start of " + EXE, builder::start);   // (a scanner still reading the exe just written refuses its start a moment)
            int code = process.waitFor();
            log("the exe ended with exit code " + code + " after " + (System.nanoTime() - t0) / 1_000_000_000L + " s");
            if (test) {
                // the check's run ends here whatever happened: vanilla must never open a window from a test
                System.exit(code == 0 ? 0 : 1);
            }
            if (code == 0) {
                System.exit(0);
            } else if (code == EXIT_VANILLA) {
                // the program handed back to vanilla (its V button): the marker is cleared so the game's own pipeline (Iris/Sodium/
                // Colorwheel) is what renders from here on
                System.clearProperty(ACTIVE_PROPERTY);
                try {
                    Files.writeString(p.gameDir().resolve(MOD_ID).resolve(ACTIVE_MARK), "vanilla\n", StandardCharsets.UTF_8);
                } catch (Throwable ignored) {
                    // (the file is a convenience; the system property is the fact)
                }
                log("the engine-active marker cleared - the game's own rendering is on (vanilla)");
                log("Title screen: on into vanilla");
                return;
            } else {
                fail("Not-A-Mimic-Engine ended with exit code " + code + ".\nIts output is in the game's log; its folder is\n" + bin);
            }
        } catch (Throwable t) {
            fail("Not-A-Mimic-Engine could not start:\n" + t + "\n(the game's log has the details)");
        }
    }

    /** The embedded files written out under bin where any differs from the jar's, each checked by size and SHA-256; the stamp names the
     *  version written last. */
    static void extract(Path bin, String version) throws Exception {
        String manifest = readResource(RESOURCE_ROOT + MANIFEST);
        if (manifest == null) throw new IOException("the mod jar has no " + RESOURCE_ROOT + MANIFEST + ": not built by tools/build.py");
        int written = 0, checked = 0;
        for (String line : manifest.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split(" ", 3);
            if (f.length != 3) throw new IOException("a bad manifest line: " + line);
            String sha = f[0], rel = f[2];
            long size = Long.parseLong(f[1]);
            Path target = bin.resolve(rel);
            // (a file already there is kept only when its size AND its SHA-256 match the jar's - so a jar of another version, or of the same
            // version with other files, refreshes exactly the files that changed; the hash of the whole set is some 30 MB, well under a tenth
            // of a second)
            if (Files.isRegularFile(target) && Files.size(target) == size && sha256(target).equalsIgnoreCase(sha)) {
                ++checked;
                continue;
            }
            Files.createDirectories(target.getParent());
            if (Launch.class.getResource(RESOURCE_ROOT + rel) == null) throw new IllegalStateException("the mod jar lacks " + RESOURCE_ROOT + rel);
            // (the copy over a file the system holds - a scanner reading the exe written before, the exe still running from another launch -
            // tried as the program's save writes are: retried below, a fresh read of the jar's file each try)
            retried("the copy of " + rel, () -> {
                try (InputStream in = Launch.class.getResourceAsStream(RESOURCE_ROOT + rel)) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return null;
            });
            if (Files.size(target) != size) throw new IOException(rel + " was written " + Files.size(target) + " bytes, not " + size);
            String got = sha256(target);
            if (!got.equalsIgnoreCase(sha)) throw new IOException(rel + " was written with SHA-256 " + got + ", not " + sha);
            ++written;
        }
        if (!Files.isRegularFile(bin.resolve(EXE))) throw new IOException("the manifest names no " + EXE);
        Files.createDirectories(bin);
        Files.writeString(bin.resolve(STAMP), version + "\n");
        log("the program at " + bin + ": " + written + " files written, " + checked + " already there");
    }

    /** THE GAME'S JAR AUGMENTED. The program's tables and its asset reads are of 26.4; a 1.21.1 game jar (vanilla's, or
     *  Forge's BINPATCHed :client jar) holds the OLD format of every path the two versions share - a 1.21.1 biome JSON's
     *  decimal colours read as a 26.4 hex, a noise setting's missing material_rule - none of the newer-only files it
     *  reads (the GUI's new sprites, the item definitions that replaced models/item), and STALE files 26.4 renamed or
     *  removed that the 1.21.1 jar still holds (configured_feature/ became feature/, banner_duplicate.json became one
     *  per colour) - and the exe stops on the first one it cannot read, a stale one among them. The mod jar carries
     *  the patch set (tools/build.py: EVERY 26.4 file whose path is data/ or assets/), and here the game's jar is
     *  copied into one jar WITHOUT its data/ and assets/ entries - a path the patch set holds is written from the patch
     *  set in its place, one it does not hold is stale and left out - and everything else (the game's classes, its
     *  metadata) kept, and the exe is started with that. Since 0.1.14 the mods' own content joins the merge: every jar
     *  under the instance's mods/ folder contributes its assets/ and data/ entries (the program reads ONE jar and never
     *  scans the mods folder, so without this a modded world rendered vanilla-only), a path the game's jar or the patch
     *  set already holds kept as it is. Written under the mod's folder and stamped with the game jar's
     *  path, size, mtime, our version, the patch count and the mods' jar count and total size, reused while all hold;
     *  the exe is started with the augmented
     *  jar. A game jar that already has every patched path (a real 26.4) is passed as it is. A failure here falls back
     *  to the game's own jar rather than losing the launch. */
    static Path augment(Path gameJar, Path dir, String version) throws IOException, InterruptedException {
        byte[] patch = resourceBytes(PATCH_RESOURCE);
        if (patch == null) return gameJar;   // (no patch set staged: a build made without a 26.4 jar to read it from)
        Set<String> have = new HashSet<>();
        try (ZipFile zf = new ZipFile(gameJar.toFile())) {
            for (Enumeration<? extends ZipEntry> e = zf.entries(); e.hasMoreElements();) have.add(e.nextElement().getName());
        }
        Set<String> patched = new HashSet<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(patch))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null;)
                if (!e.isDirectory()) patched.add(e.getName());
        }
        // THE MODS' CONTENT (0.1.14): the program reads ONE jar - it never scans the mods folder (probe: no such string in the exe) -
        // so a modded instance's world rendered vanilla-only while 767 mod jars held 250k+ models, 124k textures and 65k
        // blockstates the engine never saw. Every mod jar's assets/ and data/ entries are merged into the augmented jar here,
        // a path the game's jar or the 26.4 patch set already holds kept as it is (the engine's tables are 26.4's: a mod's
        // 1.21.1-format override of a shared path would misread), the mods' own namespaces added whole.
        List<Path> modJars = modJars(dir.getParent().resolve("mods"));
        long modBytes = 0;
        for (Path m : modJars) modBytes += Files.size(m);
        if (patched.isEmpty() && modJars.isEmpty()) {
            log("the patch set is empty: the game's own jar is used");
            return gameJar;
        }
        List<String> missing = new ArrayList<>();
        for (String name : patched) if (!have.contains(name)) missing.add(name);
        if (missing.isEmpty() && modJars.isEmpty()) {
            log("the game's jar already has every path of the patch set: the game's own jar is used");
            return gameJar;
        }
        Path out = dir.resolve(AUGMENTED), stamp = dir.resolve(AUGMENTED_STAMP);
        String want = gameJar.toAbsolutePath() + "|" + Files.size(gameJar) + "|" + Files.getLastModifiedTime(gameJar).toMillis() + "|" + version + "|"
                      + patched.size() + "|" + modJars.size() + ":" + modBytes;
        if (Files.isRegularFile(out) && Files.isRegularFile(stamp)) {
            try {
                if (Files.readString(stamp).equals(want + "\n")) {
                    log("the augmented game jar at " + out + " is current (the game's jar's data/ and assets/ replaced"
                        + " by the 26.4 patch set, stale ones dropped" + (modJars.isEmpty() ? "" : ", the mods' content merged") + ")");
                    return out;
                }
            } catch (IOException ignored) {
                // (a stamp unreadable: rebuilt below)
            }
        }
        Files.createDirectories(dir);
        Path tmp = dir.resolve(AUGMENTED + ".tmp");
        int copied = 0, replaced = 0, stale = 0;
        int modAdded = 0, modSkipped = 0, trimBridged = 0, recipeBridged = 0, tagBridged = 0, tagCanonicalized = 0,
            itemDefsSynthesized = 0, refScanned = 0;
        Set<String> modNamespaces = new HashSet<>();
        // THE DATA's id REFERENCE SCAN (0.1.24): every data/**.json written into the augmented jar is tokenized here, on its way in
        // (the bytes are in memory already), and the non-minecraft id tokens are recorded beside the jar - the items' registration
        // (modItemsBridge) appends only ids the pack's data actually references (see REFERENCED_ITEMS).
        Set<String> refTokens = new HashSet<>();
        try (ZipInputStream src = new ZipInputStream(Files.newInputStream(gameJar));
             ZipInputStream patchIn = new ZipInputStream(new ByteArrayInputStream(patch));
             ZipOutputStream dst = new ZipOutputStream(Files.newOutputStream(tmp))) {
            Set<String> written = new HashSet<>();
            for (ZipEntry e; (e = src.getNextEntry()) != null;) {
                if (e.isDirectory()) continue;
                String name = e.getName();
                // the game's data/ and assets/ are all 26.4's in the augmented jar: a path the patch set holds is
                // written from the patch set below, one it does not hold is STALE (26.4 renamed or removed it -
                // configured_feature/ became feature/, banner_duplicate.json became one per colour) and left out,
                // its old format stopping the exe like any unreadable file would
                if (name.startsWith("data/") || name.startsWith("assets/")) {
                    if (patched.contains(name)) ++replaced;
                    else ++stale;
                    continue;
                }
                dst.putNextEntry(new ZipEntry(name));
                src.transferTo(dst);
                dst.closeEntry();
                written.add(name);
                ++copied;
            }
            for (ZipEntry e; (e = patchIn.getNextEntry()) != null;) {
                if (e.isDirectory()) continue;
                byte[] entry = patchIn.readAllBytes();
                dst.putNextEntry(new ZipEntry(e.getName()));
                dst.write(entry);
                dst.closeEntry();
                written.add(e.getName());
                if (e.getName().startsWith("data/") && e.getName().endsWith(".json")) {
                    scanDataRefs(entry, refTokens);
                    ++refScanned;
                }
            }
            // THE MODS' MERGE: assets/ and data/ only (the program reads no classes), a shared path left to the
            // game's and the patch set's, the mods' own namespaces added whole. A mod jar that cannot be read is
            // logged and left out - one bad jar must not lose the launch.
            for (Path m : modJars) {
                int addedHere = 0;
                try (ZipInputStream modIn = new ZipInputStream(Files.newInputStream(m))) {
                    for (ZipEntry e; (e = modIn.getNextEntry()) != null;) {
                        if (e.isDirectory()) continue;
                        String name = e.getName();
                        if (!name.startsWith("assets/") && !name.startsWith("data/")) continue;
                        if (!written.add(name)) { ++modSkipped; continue; }
                        byte[] entry = modIn.readAllBytes();
                        // THE TRIM MATERIALS' BRIDGE (0.1.17): a mod's 1.21.1-format trim_material json stops the 26.4-native
                        // exe (see trimPaletteBridge) - rewritten on its way in, every other field kept
                        if (name.startsWith("data/") && name.contains("/trim_material/") && name.endsWith(".json")) {
                            byte[] bridged = trimPaletteBridge(name, entry);
                            if (bridged != null) { entry = bridged; ++trimBridged; }
                        }
                        // THE RECIPES' BRIDGE (0.1.18): a mod's 1.21.1-format recipe json stops the 26.4-native
                        // exe (see recipeBridge) - its ingredient objects unwrapped on their way in
                        if (isRecipeJson(name)) {
                            String bridged = recipeBridge(new String(entry, StandardCharsets.UTF_8));
                            if (bridged != null) { entry = bridged.getBytes(StandardCharsets.UTF_8); ++recipeBridged; }
                        }
                        // THE TAGS' BRIDGE (0.1.19): a mod's 1.21.1-format tag json stops the 26.4-native exe
                        // (see tagBridge) - its {"id": ...} value entries unwrapped to bare ids on their way in
                        if (isTagJson(name)) {
                            String bridged = tagBridge(new String(entry, StandardCharsets.UTF_8));
                            if (bridged != null) { entry = bridged.getBytes(StandardCharsets.UTF_8); ++tagBridged; }
                            // THE TAGS' CANONICALISATION (0.1.20, Combo's tag FATAL surviving 0.1.19's bridge):
                            // the exe reads every tag from data/minecraft/tags/<type>/ with the tag id as the
                            // file name - "data/minecraft/tags/item/acacia_logs.json" for minecraft:acacia_logs
                            // (the patch set's own 241 item tags, zero colons) and
                            // "data/minecraft/tags/item/allthewizardgear:allthemodium_smithing.json" for a
                            // mod-namespace tag (the tag FATAL's own path) - and stops on the first id whose
                            // file is missing: "the recipes were not read: not a item tag in the jar: ...".
                            // The mod's own file is kept AND a copy with the same (bridged) content goes in at
                            // the canonical path, so scanning the minecraft directory and looking an id up
                            // both find it.
                            String canonical = canonicalTagPath(name);
                            if (canonical != null && written.add(canonical)) {
                                dst.putNextEntry(new ZipEntry(canonical));
                                dst.write(entry);
                                dst.closeEntry();
                                ++tagCanonicalized;
                            }
                        }
                        // the reference scan sees the BRIDGED content (the ids survive every bridge unchanged)
                        if (name.startsWith("data/") && name.endsWith(".json")) {
                            scanDataRefs(entry, refTokens);
                            ++refScanned;
                        }
                        dst.putNextEntry(new ZipEntry(name));
                        dst.write(entry);
                        dst.closeEntry();
                        ++modAdded; ++addedHere;
                        int root = name.startsWith("assets/") ? 7 : 5;
                        int slash = name.indexOf('/', root);
                        if (slash > root) modNamespaces.add(name.substring(root, slash));
                    }
                } catch (IOException ex) {
                    log("a mod jar could not be read for the merge (" + m.getFileName() + ": " + ex + ") - left out");
                }
                if (addedHere > 0) log("  merged from " + m.getFileName() + ": " + addedHere + " content paths");
            }
            // THE ITEM DEFINITIONS' BRIDGE (0.1.21, Combo's item-registry FATAL surviving 0.1.20's tag work):
            // the 26.4 engine registers an item ONLY from a definition at assets/<ns>/items/<id>.json of the shape
            // {"model": {"type": "minecraft:model", "model": "<ns>:item/<path>"}} - the patch set's own 1,686
            // vanilla definitions are exactly this - plus its built-in bin/data tables; a 1.21.1 mod jar ships
            // assets/<ns>/models/item/<id>.json MODELS and NO definitions at all (probe: 0 assets/*/items/ in every
            // namespace, allthemodium 211 models, irons_spellbooks 324, allthewizardgear 15), so every modded item
            // was unregistered and the first recipe tag member stopped the launch: "the recipes were not read: an
            // item of #allthewizardgear:allthemodium_smithing the registry has not got:
            // allthemodium:allthemodium_upgrade_smithing_template" - which EXISTS in the jar (model, texture and a
            // smithing recipe). For every merged non-vanilla model with no definition, a definition is synthesized
            // pointing at the model that IS in the jar (the item id is the model's path - the convention both
            // formats share), so the engine can register the item and resolve its appearance.
            String modelMarker = "/models/item/";
            for (String name : new ArrayList<>(written)) {
                if (!name.startsWith("assets/") || !name.endsWith(".json")) continue;
                int slash = name.indexOf('/', 7);
                if (slash < 0 || slash == 7) continue;
                String ns = name.substring(7, slash);
                if (ns.equals("minecraft")) continue;   // the patch set's definitions are vanilla 26.4's own
                int mi = name.indexOf(modelMarker, slash);
                if (mi < 0) continue;
                String rel = name.substring(mi + modelMarker.length(), name.length() - ".json".length());
                if (rel.isEmpty()) continue;
                String def = "assets/" + ns + "/items/" + rel + ".json";
                if (!written.add(def)) continue;
                dst.putNextEntry(new ZipEntry(def));
                dst.write(("{\"model\": {\"type\": \"minecraft:model\", \"model\": \"" + ns + ":item/" + rel + "\"}}")
                              .getBytes(StandardCharsets.UTF_8));
                dst.closeEntry();
                ++itemDefsSynthesized;
            }
        }
        try {
            retried("the move of " + tmp, () -> {
                Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
                return null;
            });
        } catch (IOException e) {
            // the move may have landed and then thrown (a scanner holding the fresh file, a destination still open): a
            // tmp gone but the out present is the move done, not a failure - the augmented jar is there and whole
            if (!Files.isRegularFile(tmp) && Files.isRegularFile(out)) {
                log("the move of " + tmp + ": the jar is in place at " + out + " though the move threw (" + e + ")");
            } else {
                throw e;
            }
        }
        Files.writeString(stamp, want + "\n");
        // THE REFERENCED-IDS RECORD (0.1.24): written with every merge, beside the jar it describes (the stamp's version
        // component forces a rebuild - and a rewrite - together). A failure here only costs the trim: modItemsBridge
        // falls back to appending every candidate, exactly as 0.1.23 did.
        try {
            StringBuilder refs = new StringBuilder();
            for (String t : refTokens) refs.append(t).append('\n');
            Files.writeString(dir.resolve(REFERENCED_ITEMS), refs.toString());
        } catch (IOException e) {
            log("the referenced-items record could not be written (" + e + "): the items' registration appends every candidate");
        }
        log("the game's jar augmented: " + copied + " of the game's jar's entries kept (its " + replaced
            + " data/assets paths replaced by the 26.4 patch set, " + stale + " stale ones dropped) + the 26.4 patch set ("
            + patched.size() + " paths, " + missing.size() + " the game's jar does not have)"
            + (modJars.isEmpty() ? "" : " + the mods' content (" + modJars.size() + " jars, " + modAdded + " paths merged"
                + (modSkipped > 0 ? ", " + modSkipped + " shared paths kept as the game's and the patch set's" : "")
                + (trimBridged > 0 ? ", " + trimBridged + " trim materials bridged to 26.4" : "")
                + (recipeBridged > 0 ? ", " + recipeBridged + " recipes bridged to 26.4" : "")
                + (tagBridged > 0 ? ", " + tagBridged + " tag files bridged to 26.4" : "")
                + (tagCanonicalized > 0 ? ", " + tagCanonicalized + " tags canonicalised to the exe's lookup paths" : "")
                + (itemDefsSynthesized > 0 ? ", " + itemDefsSynthesized + " item definitions synthesized for the modded items" : "")
                + (refScanned > 0 ? ", " + refScanned + " data jsons scanned for id references (" + refTokens.size()
                                  + " recorded in " + REFERENCED_ITEMS + " for the items' registration)" : "")
                + ", namespaces " + modNamespaces.size() + ")")
            + " -> " + out);
        return out;
    }

    /** THE MODDED ITEMS' REGISTRATION (0.1.22, Combo's recipe FATAL surviving 0.1.21's synthesized definitions): the exe's
     *  item registry is bin/data/items.txt - the ONE "items.txt" literal in its string table, among the data files it reads
     *  at startup (probe_exe8.py) - 1,686 vanilla lines, zero modded namespaces, plus the handful of items the exe knows by
     *  heart ("1696 items to hold"). The jar's assets/&lt;ns&gt;/items/ definitions are consulted ONLY for the minecraft
     *  namespace (the exe hardcodes the "assets/minecraft/items/" path fragment; no per-namespace read exists), which is why
     *  0.1.21's 86,738 synthesized definitions never entered the registry and the identical FATAL fired: "the recipes were
     *  not read: an item of #allthewizardgear:allthemodium_smithing the registry has not got:
     *  allthemodium:allthemodium_upgrade_smithing_template". So the modded items are appended to items.txt itself here:
     *  every assets/&lt;ns&gt;/items/&lt;id&gt;.json or assets/&lt;ns&gt;/models/item/&lt;rel&gt;.json path of a
     *  non-vanilla namespace in the jar the exe is started with becomes a "NAME - 64 - -" line - the file's own schema
     *  ("NAME BLOCK STACK ALSO PLACE": the item; the block it places or -; the most in one slot; other blocks this item
     *  stands for or -; the placing rule or -) - under a marker comment. The program's own refresh rewrites items.txt from
     *  the manifest on every launch (the appended file's SHA never matches the manifest's), so this runs after extract()
     *  every launch; the marker cut keeps a stale appended section from doubling if a refresh ever skips the file.
     *  THE TRIM (0.1.24, the 0.1.23 run's WER hang-kill): 88,215 appended ids put the items stage at ~5 minutes of
     *  UI-thread compute - more than WER's ~295 s hang tolerance (see werExclude) - so only ids the pack's own data
     *  actually references are appended: a second pass over the augmented jar's data trees collects every "ns:path"
     *  token (recipes' ingredients and results, tag members, loot tables, worldgen placements, and everything else the
     *  data mentions) and the appended set is the intersection. probe_referenced.py measured 80,119 of 88,215 (90.8%)
     *  referenced over the recipe/tag/loot/worldgen families alone; the full-data scan keeps a few more (spawn eggs,
     *  enchantment/attribute references). The dropped ids belong to library-type namespaces whose items no data file
     *  mentions (20 namespaces with zero references: blueprint, citadel, cyclopscore, dragonlib, ...). The record
     *  (0.1.25) is read FIRST when it is there - the merge writes it beside the jar on every rebuild (see
     *  REFERENCED_ITEMS) - and the jar's own data trees are scanned only as the fallback. */
    static final String ITEMS_MARKER = "# not-a-mimic-engine modded items (";
    /** An "ns:path" id token as it appears inside a data json (the quotes are part of the match - bare tokens in "values"
     *  arrays are quoted in both the 1.21.1 and the bridged 26.4 forms). */
    static final Pattern ITEM_ID_TOKEN = Pattern.compile("\"([a-z0-9_.\\-]+:[a-z0-9_./\\-]+)\"");
    /** One data json's id-reference scan (0.1.24): every non-minecraft "ns:path" token the file mentions is recorded for
     *  the items' registration's trim (see REFERENCED_ITEMS). Minecraft's own ids are already in the vanilla items.txt,
     *  so recording them would only inflate the record. */
    static void scanDataRefs(byte[] entry, Set<String> out) {
        Matcher m = ITEM_ID_TOKEN.matcher(new String(entry, StandardCharsets.UTF_8));
        while (m.find()) {
            String t = m.group(1);
            if (!t.startsWith("minecraft:")) out.add(t);
        }
    }
    static void modItemsBridge(Path jar, Path bin) throws IOException {
        Path itemsTxt = bin.resolve("data").resolve("items.txt");
        if (!Files.isRegularFile(itemsTxt)) {
            log("the modded items' registration has no " + itemsTxt + " to append to - the registry stays vanilla-scale");
            return;
        }
        Set<String> modded = new LinkedHashSet<>();
        Set<String> referenced = new HashSet<>();
        // THE RECORD-FIRST REFERENCE SOURCE (0.1.25): the merge's own scan is used when its record is there (written
        // beside the jar it describes on every rebuild - see REFERENCED_ITEMS) - the same tokens the self-scan below
        // would collect, at no cost. The jar's data trees are scanned only when the record is missing or unreadable
        // (a jar merged by an older build, a failed write).
        Path record = jar.getParent() == null ? null : jar.getParent().resolve(REFERENCED_ITEMS);
        boolean fromRecord = false;
        if (record != null && Files.isRegularFile(record)) {
            try {
                for (String line : Files.readAllLines(record)) {
                    String t = line.trim();
                    if (!t.isEmpty()) referenced.add(t);
                }
                fromRecord = true;
            } catch (IOException e) {
                log("the referenced-items record could not be read (" + record + ": " + e
                    + ") - the jar's data trees are scanned instead");
            }
        }
        try (ZipFile zf = new ZipFile(jar.toFile())) {
            for (Enumeration<? extends ZipEntry> en = zf.entries(); en.hasMoreElements();) {
                ZipEntry ze = en.nextElement();
                String n = ze.getName();
                if (!n.endsWith(".json")) continue;
                int slash = n.indexOf('/', 7);
                if (slash < 0 || slash == 7) continue;
                String ns = n.substring(7, slash);
                if (n.startsWith("assets/")) {
                    if (ns.equals("minecraft")) continue;   // the patch set's vanilla 26.4 definitions are already registered
                    int di = n.indexOf("/items/", slash);
                    int mi = n.indexOf("/models/item/", slash);
                    String rel = null;
                    if (di >= 0 && (mi < 0 || di < mi)) rel = n.substring(di + 7, n.length() - 5);
                    else if (mi >= 0) rel = n.substring(mi + 13, n.length() - 5);
                    if (rel != null && !rel.isEmpty()) modded.add(ns + ":" + rel);
                } else if (n.startsWith("data/") && !fromRecord) {
                    String text;
                    try (var in = zf.getInputStream(ze)) {
                        text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                    Matcher m = ITEM_ID_TOKEN.matcher(text);
                    while (m.find()) referenced.add(m.group(1));
                }
            }
        }
        // THE TRIM (0.1.24): only the ids the pack's data references are registered - the ~8,000 unreferenced ones
        // (library-namespace items no recipe, tag, loot table or worldgen file mentions) would each cost the exe's
        // items stage ~3.3 ms of UI-thread compute for nothing (see the method's doc comment)
        int candidates = modded.size();
        modded.retainAll(referenced);
        List<String> lines = Files.readAllLines(itemsTxt);
        int markerAt = -1;
        for (int i = 0; i < lines.size(); i++)
            if (lines.get(i).startsWith(ITEMS_MARKER)) { markerAt = i; break; }
        List<String> kept = markerAt < 0 ? lines : lines.subList(0, markerAt);
        Set<String> have = new HashSet<>();
        for (String l : kept) {
            int sp = l.indexOf(' ');
            if (!l.startsWith("#") && sp > 0) have.add(l.substring(0, sp));
        }
        StringBuilder out = new StringBuilder();
        for (String l : kept) out.append(l).append('\n');
        out.append(ITEMS_MARKER).append(modded.size()).append(" ids, appended at launch so the exe's registry has them)\n");
        int added = 0;
        for (String id : modded)
            if (have.add(id)) { out.append(id).append(" - 64 - -\n"); ++added; }
        Files.writeString(itemsTxt, out.toString());
        log("the modded items' registration: " + candidates + " modded item ids in " + jar.getFileName()
            + ", " + modded.size() + " of them referenced by the pack's data"
            + (fromRecord ? " (" + referenced.size() + " ids read from " + record.getFileName()
                           + ", written by the merge's scan)" : "")
            + ", " + added + " appended to " + itemsTxt + " (the registry now holds " + have.size() + " items)");
    }

    /** THE WER HANG-KILL EXCLUSION (0.1.24, the 0.1.23 Combo run's exit 1 with zero FATAL): Windows Error Reporting closes
     *  an application whose window stops pumping messages for ~5 minutes - event 1002 AppHangB1 "stopped interacting with
     *  Windows and was closed" - and that is exactly how the 0.1.23 run ended: the engine reached the title screen,
     *  imported the world, started the loader's items stage (89,901 items, ~3.3 ms each = ~5 minutes of UI-thread
     *  compute) and WER killed the unresponsive window at ~295 s - before --watchdog 900 could fire, with no FATAL of
     *  the engine's own and no crash dump. The prebuilt exe computes on the UI thread (its watchdog needs the message
     *  loop to fire too), so the only lever the mod has is to keep WER from closing the program at all:
     *  ExcludedApplications "MimicEngine.exe" under the WER key. HKCU needs no admin; reg add -f is idempotent and
     *  re-runs every launch (cost ~0). No timeout registry value extends the ~5-minute hang-kill itself (web-verified
     *  2026-12-23: HungAppTimeout governs the shutdown/End-Task dialogs only, the Hangs key only configures hang
     *  dumps, NHRTimes absent, and the per-app exclusion is the documented lever - MSDN WER Settings / WerAddExcludedApplication).
     *  0.1.25 EXTENDS THE EXCLUSION TO THE JVM: WER also kills java.exe - the 2026-12-23 22:39 paired run (two
     *  concurrent JVMs, contention doubled the merge past ~6.7 min) produced TWO Application/1002 AppHangB1 events
     *  at 22:39:50/52, both "java.exe version 25.0.5.1 stopped interacting with Windows", and neither JVM reached the
     *  exe. The mod's own merge phase runs on modloading-worker-0 with the main thread parked (no message pump), so
     *  on a slow or contended machine the MERGE itself - not just the exe's items stage - can be hang-killed. The
     *  exclusion is therefore written for MimicEngine.exe, java.exe and javaw.exe, and run() calls it BEFORE augment(). */
    static void werExclude() {
        for (String app : new String[] {EXE, "java.exe", "javaw.exe"}) {
            try {
                Process p = new ProcessBuilder("reg.exe", "add",
                        "HKCU\\Software\\Microsoft\\Windows\\Windows Error Reporting\\ExcludedApplications",
                        "/v", app, "/t", "REG_SZ", "/d", "", "/f")
                        .redirectErrorStream(true).start();
                String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                int code = p.waitFor();
                log("the WER hang-kill exclusion: " + app + (code == 0 ? " excluded (reg add exit 0)"
                        : " NOT excluded (reg add exit " + code + ": " + out + ")"));
            } catch (Throwable t) {
                log("the WER hang-kill exclusion for " + app + " could not be written (" + t
                    + ") - a long loader stage may be hang-killed by Windows");
            }
        }
    }

    /** The instance's mod jars, in name order (the merge's conflict rule: the first jar holding a path wins, so the order is
     *  deterministic across rebuilds). A missing or unreadable mods folder is simply no mods. */
    static List<Path> modJars(Path modsDir) {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(modsDir)) return out;
        try (var stream = Files.list(modsDir)) {
            stream.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                  .sorted()
                  .forEach(out::add);
        } catch (IOException e) {
            log("the mods folder could not be listed (" + modsDir + ": " + e + ") - the merge adds nothing");
        }
        return out;
    }

    /** THE TRIM MATERIALS' BRIDGE (0.1.17, Combo's two crashes): 26.4's trim materials name their palette with "palette_id" - a
     *  resource location whose png sits under textures/palettes/ - and the exe (26.4-native; probe: not one "minecraft:trim/"
     *  literal of its own, so it has no built-in palette ids) reads a trim_material json WITHOUT one as an EMPTY palette and
     *  stops the launch: "the trim palette  (armadillo_scute, minecraft:allthemodium) is not among textures/palettes/trim" -
     *  the empty slot the missing palette_id, the two names the item being equipped and the material derived from the json's
     *  file name. A mod's 1.21.1-format json - asset_name, ingredient, item_model_index - is rewritten here on its way into
     *  the augmented jar: "palette_id" is added, mapped onto one of the 16 palettes the 26.4 patch set ships (by name where
     *  known, else by hue between the json's description colour and the vanilla palettes' colours), every other field kept as
     *  the mod wrote it - the exe ignores what it does not read. Returns the rewritten bytes, or null where the json is not a
     *  legacy one (vanilla 26.4's already carry palette_id). */
    static byte[] trimPaletteBridge(String name, byte[] json) {
        String text = new String(json, StandardCharsets.UTF_8);
        if (!text.contains("\"asset_name\"") || text.contains("\"palette_id\"")) return null;
        String asset = jsonGroup(text, "\"asset_name\"\\s*:\\s*\"([^\"]*)\"");
        String color = jsonGroup(text, "\"color\"\\s*:\\s*\"#([0-9a-fA-F]{6})\"");
        String palette = TRIM_PALETTE_BY_NAME.get(asset == null ? "" : asset.toLowerCase(Locale.ROOT));
        String how = "named " + (asset == null ? "?" : asset);
        if (palette == null && color != null) {
            palette = nearestPalette(color);
            how = "colour #" + color + " -> " + palette;
        }
        if (palette == null) { palette = "iron"; how = "no colour read, the default"; }
        String id = "minecraft:trim/" + palette;
        int open = text.indexOf('{');
        if (open < 0) return null;
        log("  trim material " + name + ": the mod's " + (asset == null ? "?" : asset) + " (" + how + ") given palette_id " + id);
        return (text.substring(0, open + 1) + "\"palette_id\":\"" + id + "\"," + text.substring(open + 1))
                .getBytes(StandardCharsets.UTF_8);
    }

    /** A json string field's capture, null where absent. */
    static String jsonGroup(String text, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(text);
        return m.find() ? m.group(1) : null;
    }

    /** The exe's recipe files: data/<ns>/recipe/ or data/<ns>/recipes/ json (1.21+ singular, the odd mod
     *  still plural). Advancements' recipe unlocks (data/<ns>/advancement/recipes/...) are NOT recipes -
     *  the namespace-segment check leaves them out. */
    static boolean isRecipeJson(String name) {
        if (!name.startsWith("data/") || !name.endsWith(".json")) return false;
        int ns = name.indexOf('/', 5);
        if (ns < 0) return false;
        String rest = name.substring(ns + 1);
        return rest.startsWith("recipe/") || rest.startsWith("recipes/");
    }

    /** THE RECIPES' BRIDGE (0.1.18, Combo's recipe FATAL): 26.4's recipes name an ingredient with a bare
     *  id ("minecraft:stone") or a tag ("#minecraft:logs") - the 1.21.1 mods wrap them in {"item": ...} /
     *  {"tag": ...} objects, and the 26.4-native exe stops on the first one it meets: "the recipes were not
     *  read: an ingredient that is neither an id, a tag nor a list" - and then the loader sits in its error
     *  dialog while the watchdog calls the wait a hang (the two dialogs on screen after the 0.1.17 run).
     *  The objects are unwrapped here on their way into the augmented jar - {"item": "x"} becomes "x",
     *  {"tag": "t"} becomes "#t" - wherever an ingredient sits: key-map values, ingredient-list elements,
     *  single ingredient fields. Each regex matches only an object whose SOLE key is item/tag (a condition
     *  like {"type": ..., "item": ...} is left alone), whitespace and newlines included. The result holder
     *  ({"id": ..., "count": ...}) is the same in both formats and holds no such object, so it is untouched.
     *  Returns the rewritten text, or null where the recipe already uses the 26.4 forms. */
    static String recipeBridge(String text) {
        String out = text.replaceAll("\\{\\s*\"item\"\\s*:\\s*\"([^\"]*)\"\\s*\\}", "\"$1\"");
        out = out.replaceAll("\\{\\s*\"tag\"\\s*:\\s*\"([^\"]*)\"\\s*\\}", "\"#$1\"");
        return out.equals(text) ? null : out;
    }

    /** The mod tag files: data/<ns>/tags/<any subpath> json (item, block, fluid, entity_type, enchantment, ... -
     *  the exe reads every registry's tags and names each family in its FATAL: "not a item tag / block tag /
     *  structure tag / biome tag / fluid tag / enchantment tag in the jar"). Advancements' and recipes' jsons
     *  never sit under a tags/ segment, so the namespace-segment check leaves them out. */
    static boolean isTagJson(String name) {
        if (!name.startsWith("data/") || !name.endsWith(".json")) return false;
        int ns = name.indexOf('/', 5);
        if (ns < 0) return false;
        return name.substring(ns + 1).startsWith("tags/");
    }

    /** THE TAGS' BRIDGE (0.1.19, Combo's tag FATAL): 26.4's tag jsons list their entries as bare id strings
     *  ("minecraft:oak_planks", "#c:ingots/allthemodium" - the 26.4 patch set: 241 of 241 item tags, zero
     *  object entries, zero optional/required markers), while the 1.21.1 mods wrap entries in
     *  {"id": ..., "required": ...} objects (Combo: 6,138 of 18,622 tag files, from four shapes - id-first,
     *  required-first, _comment-bearing, id-only). The 26.4-native exe reads such a file as NO tag at all and
     *  stops on the first recipe referencing one: "the recipes were not read: not a item tag in the jar:
     *  data/minecraft/tags/item/allthewizardgear:allthemodium_smithing.json" - the mod's file sits at
     *  data/allthewizardgear/tags/item/, so the reported path is the exe's own fallback lookup, not the file
     *  that failed to load. Every flat object holding an "id" string inside a tag file is unwrapped here on
     *  its way into the augmented jar to its bare id - any other keys (_comment, required) go with it, the
     *  entry keeps its place in the values array, and #tag refs are untouched. The regex cannot span objects
     *  (no braces inside the match), so the top-level {"replace": ..., "values": [...]} object is never
     *  rewritten wholesale.
     *  0.1.20 (Combo's 54 remaining "id" files): the conditional-entry shape - an object holding "id" PLUS
     *  nested condition arrays ({"id": ..., "fabric:load_conditions": [{...}], "neoforge:conditions": [{...}]},
     *  supplementaries/sable and friends) - defeats the flat regex (a brace inside the match), so a second
     *  pass allows exactly one nesting level: the inner {..} objects are consumed as units and the whole
     *  entry still unwraps to its bare id, the conditions going with it (26.4's tag format has no place for
     *  them: the patch set carries zero object entries, zero conditions, zero required markers). A lazy tail
     *  always stops at the entry's OWN closing brace - every earlier "}" sits inside a consumed unit - so
     *  sibling entries and the top-level object are never over-matched.
     *  0.1.20 also strips the "replace" key: 26.4's top-level tag files carry NONE (the patch set: 917 of
     *  917 without one - the 10 carrying it sit in datapacks/ sub-folders, another loader's files), and the
     *  1.21.1 mods' "replace": false files are exactly the ones the exe stopped on (allthewizardgear's tag
     *  FATAL'd with the key present). Additive semantics are 26.4's anyway; a "replace": true tag merges
     *  like any other. Returns the rewritten text, or null where the file already uses the 26.4 forms. */
    static String tagBridge(String text) {
        String out = text.replaceAll("\\{[^{}]*?\"id\"\\s*:\\s*\"([^\"]*)\"[^{}]*?\\}", "\"$1\"");
        out = out.replaceAll("\\{[^{}]*?\"id\"\\s*:\\s*\"([^\"]*)\"(?:[^{}]|\\{[^{}]*\\})*?\\}", "\"$1\"");
        out = out.replaceAll("\"replace\"\\s*:\\s*(?:true|false)\\s*,\\s*", "");
        out = out.replaceAll(",\\s*\"replace\"\\s*:\\s*(?:true|false)\\s*", "");
        return out.equals(text) ? null : out;
    }

    /** THE TAGS' CANONICAL PATH (0.1.20, Combo's tag FATAL): the exe reads every tag from
     *  data/minecraft/tags/<type>/ with the tag id as the file name - "data/minecraft/tags/item/acacia_logs.json"
     *  for minecraft:acacia_logs (the patch set's own tags, zero colons) and the id verbatim for a
     *  mod-namespace tag, "data/minecraft/tags/item/allthewizardgear:allthemodium_smithing.json" (the tag
     *  FATAL's own path). A mod tag file data/<ns>/tags/<type>/<rel>.json therefore also goes in at
     *  data/minecraft/tags/<type>/<ns>:<rel>.json - subdirectories kept (the patch set has 263 nested tag
     *  files of its own, e.g. tags/banner_pattern/pattern_item/creeper.json), ".json" at the end, so the
     *  id stays derivable from the path either way. Null for minecraft-namespace files (already canonical)
     *  and for paths that are not tags/<type>/<file>.json. */
    static String canonicalTagPath(String name) {
        if (!name.startsWith("data/")) return null;
        int nsEnd = name.indexOf('/', 5);
        if (nsEnd < 0) return null;
        String ns = name.substring(5, nsEnd);
        if (ns.equals("minecraft")) return null;
        String rest = name.substring(nsEnd + 1);
        if (!rest.startsWith("tags/")) return null;
        int typeEnd = rest.indexOf('/', 5);
        if (typeEnd < 0) return null;
        String type = rest.substring(5, typeEnd);
        String rel = rest.substring(typeEnd + 1);
        if (rel.isEmpty() || !rel.endsWith(".json")) return null;
        return "data/minecraft/tags/" + type + "/" + ns + ":" + rel;
    }

    /** The mod materials whose palette is known by name (probe_trim5: the four the Combo instance's mods inject into the
     *  minecraft namespace, each mapped onto the vanilla palette of the same colour family). */
    static final Map<String, String> TRIM_PALETTE_BY_NAME = Map.of(
            "allthemodium", "gold",        // #ffef0e bright yellow
            "unobtainium", "amethyst",     // #d152e3 purple
            "vibranium", "emerald",        // #26de88 spring green
            "demonite", "diamond");        // #3FC4CC cyan

    /** THE VANILLA PALETTES' HUES (degrees) and saturations, worked out from the 26.4 patch set's trim_material jsons'
     *  colours, for a material no name map knows: its description colour is matched to the nearest palette's, saturation
     *  distance counted at 100 per unit so a near-hue pale grey never beats a saturated near-match. */
    static final String[][] TRIM_PALETTE_HSV = {
            {"amethyst", "275.1", "0.535"}, {"copper", "15.7", "0.572"}, {"diamond", "167.6", "0.534"},
            {"emerald", "135.5", "0.894"}, {"gold", "44.7", "0.797"}, {"iron", "0.0", "0.0"},
            {"lapis", "208.6", "0.570"}, {"netherite", "354.0", "0.102"}, {"quartz", "31.0", "0.137"},
            {"redstone", "6.3", "0.954"}, {"resin", "26.2", "0.929"},
    };

    /** The palette whose hue is nearest the given #RRGGBB's (circular hue distance + 100 per unit of saturation distance). */
    static String nearestPalette(String hex) {
        int rgb = Integer.parseInt(hex, 16);
        double r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), delta = max - min;
        double sat = max == 0 ? 0 : delta / max;
        double hue = 0;
        if (delta > 0) {
            if (max == r) hue = 60 * (((g - b) / delta) % 6);
            else if (max == g) hue = 60 * ((b - r) / delta + 2);
            else hue = 60 * ((r - g) / delta + 4);
            if (hue < 0) hue += 360;
        }
        String best = null;
        double bestScore = Double.MAX_VALUE;
        for (String[] p : TRIM_PALETTE_HSV) {
            double ph = Double.parseDouble(p[1]), ps = Double.parseDouble(p[2]);
            double dh = Math.abs(hue - ph);
            dh = Math.min(dh, 360 - dh);
            double score = dh + 100 * Math.abs(sat - ps);
            if (score < bestScore) { bestScore = score; best = p[0]; }
        }
        return best;
    }

    /** A step the outside world may refuse. */
    interface Step<T> {
        T run() throws IOException;
    }

    /** A STEP THE OUTSIDE WORLD MAY REFUSE FOR A MOMENT: tried as the program's own save writes are (ten tries, the count of the game's
     *  Util.safeReplaceFile - and the wait between them 10, 20, 40, 80, 160 then 200 ms, some 1.1 s in all, as a scanner's hold on a file
     *  just written lasts tens to hundreds of milliseconds). A try past the first said in the log; the last refusal thrown where none took
     *  (the caller's plain failure, its box). An IOException alone is a refusal: anything else is ours, thrown at once. */
    static <T> T retried(String what, Step<T> step) throws IOException, InterruptedException {
        IOException first = null, last = null;
        long waitMs = 10;
        for (int attempt = 1; attempt <= 10; ++attempt) {
            try {
                T result = step.run();
                if (attempt > 1) log(what + ": done at its try " + attempt + " (the first refused: " + first + ")");
                return result;
            } catch (IOException e) {
                if (first == null) first = e;
                last = e;
                if (attempt == 10) break;
                Thread.sleep(waitMs);
                waitMs = Math.min(waitMs * 2, 200);
            }
        }
        log(what + ": refused ten times, the last: " + last);
        throw last;
    }

    static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0;) digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    static String readResource(String path) throws IOException {
        try (InputStream in = Launch.class.getResourceAsStream(path)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The same, but binary: the patch set is a zip, not text. */
    static byte[] resourceBytes(String path) throws IOException {
        try (InputStream in = Launch.class.getResourceAsStream(path)) {
            return in == null ? null : in.readAllBytes();
        }
    }

    /** The launch arguments' value after `key`, or null. */
    public static String argument(String[] args, String key) {
        for (int i = 0; i + 1 < args.length; ++i)
            if (args[i].equals(key)) return args[i + 1];
        return null;
    }

    /** A value-less switch among the launch arguments (the game's --disableMultiplayer, --disableChat: joptsimple flags). */
    public static boolean flag(String[] args, String key) {
        for (String a : args)
            if (a.equals(key)) return true;
        return false;
    }

    /** THE RENAME'S CARRY (0.1.12): when the mod's folder is new (not-a-mimic-engine/) and the old one (mimic-engine/) exists,
     *  copy the MOD-side records into the new one - render-settings.txt, the two translation stamps, the adopted noise.png -
     *  so the player's render settings and shader translations survive the rename. The exe-owned records (options.txt,
     *  account/, logs/) stay in the old folder BY DESIGN: the prebuilt exe hardcodes "mimic-engine/" under --game-dir.
     *  bin/ and the augmented jar regenerate fresh in the new folder. Idempotent: a no-op once the new folder exists. */
    static void migrateOldFolder(Path gameDir) {
        Path fresh = gameDir.resolve(MOD_ID);
        Path old = gameDir.resolve(ENGINE_DIR);
        if (Files.exists(fresh) || !Files.isDirectory(old)) return;
        List<String> carried = new ArrayList<>();
        for (String name : List.of("render-settings.txt", "translation.txt", "render-translation.txt", "noise.png")) {
            Path from = old.resolve(name), to = fresh.resolve(name);
            if (Files.isRegularFile(from)) {
                try {
                    Files.createDirectories(fresh);
                    Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
                    carried.add(name);
                } catch (Throwable ignored) {
                    // (a file that will not carry is re-made next launch: the stamps gate on content, the settings re-merge)
                }
            }
        }
        log(carried.isEmpty() ? "the rename's carry: " + ENGINE_DIR + "/ holds no mod-side records to carry"
                              : "the rename's carry: " + carried.size() + " record(s) (" + String.join(", ", carried)
                                + ") carried from " + ENGINE_DIR + "/ into " + MOD_ID + "/");
    }

    static void log(String message) {
        System.out.println("[Not-A-Mimic-Engine] " + message);
        System.out.flush();
    }

    /** A message where the player sees it: a message box when there is a screen. On macOS through its own alert (osascript): Swing there
     *  needs the main thread, which the game's -XstartOnFirstThread holds, and would wait for ever. The caller has logged it already. */
    static void show(String message, boolean error) {
        try {
            if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac")) {
                String text = message.replace("\\", "\\\\").replace("\"", "\\\"");
                new ProcessBuilder("osascript", "-e", "display alert \"Not-A-Mimic-Engine\" message \"" + text + "\" as " + (error ? "critical" : "warning"))
                    .inheritIO().start().waitFor();
            } else if (!java.awt.GraphicsEnvironment.isHeadless()) {
                javax.swing.JOptionPane.showMessageDialog(null, message, "Not-A-Mimic-Engine",
                                                          error ? javax.swing.JOptionPane.ERROR_MESSAGE : javax.swing.JOptionPane.WARNING_MESSAGE);
            }
        } catch (Throwable ignored) {
            // (no window system: the log has it)
        }
    }

    /** A failure of ours: said plainly (a message box when there is a screen), then a failure exit. Never returns. */
    public static void fail(String message) {
        System.err.println("[Not-A-Mimic-Engine] FAULT: " + message.replace("\n", "\n    "));
        System.err.flush();
        show(message, true);
        System.exit(1);
    }

    /** The command-line entry for the check: the same run with the paths given, without Fabric. */
    public static void main(String[] args) {
        String gameDir = argument(args, "--game-dir"), jar = argument(args, "--jar"), assets = argument(args, "--assets");
        String index = argument(args, "--asset-index"), username = argument(args, "--username"), test = argument(args, "--test");
        String version = argument(args, "--version"), uuid = argument(args, "--uuid");
        if (test == null) test = System.getProperty("mimic.engine.test");
        if (!platform(test)) {
            System.out.println("[Not-A-Mimic-Engine] (would start vanilla now)");
            return;
        }
        if (gameDir == null || jar == null || assets == null || index == null || version == null) {
            System.err.println("usage: Launch --game-dir DIR --jar JAR --assets DIR --asset-index ID --version V [--username NAME] [--uuid ID] [--test MODE]"
                               + " [--disableMultiplayer] [--disableChat] (the access token, where one is wanted, in the environment's " + TOKEN_ENV + ")");
            System.exit(2);
        }
        run(new Paths(Path.of(gameDir), Path.of(jar), Path.of(assets), index, username == null ? "" : username, uuid == null ? "" : uuid, version,
                      flag(args, "--disableMultiplayer"), flag(args, "--disableChat")),
            System.getenv(TOKEN_ENV), test);
        System.out.println("[Not-A-Mimic-Engine] (would start vanilla now)");
    }
}
