// MIMIC ENGINE's launcher, the mod's whole Java half: the program embedded in this jar is written out under the game directory -
// <gameDir>/mimic-engine/bin/, the one folder of ours, each file checked against the jar's manifest by size and SHA-256 and written again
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
// THE PLATFORMS: the program is 64-bit Windows' (x64), and on 64-bit Linux it is started through Wine (override with -Dmimic.engine.wine
// or MIMIC_ENGINE_WINE); on any other system (or Linux without Wine) platform() says so and vanilla starts.
// Testable without Fabric: main(--game-dir DIR --jar JAR --assets DIR --asset-index ID --version V [--username NAME] [--test MODE])
// runs the same code with the paths given; -Dmimic.engine.test=MODE (or --test) - title-shot=PATH makes the exe draw its title screen
// hidden to PATH and exit, args=FLAGS starts it with its own flags, os=NAME/ARCH pretends another system - and the JVM ends whatever
// happens, never vanilla: the end-to-end check (tools/mod_test.py).
package mimicengine;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Launch {
    public static final String MOD_ID = "mimic-engine";
    public static final String EXE = "MimicEngine.exe";
    static final String RESOURCE_ROOT = "/mimic-engine/bin/";   // the embedded files, under this path in the jar
    static final String MANIFEST = "files.txt";                 // "SHA256 SIZE PATH" a line, as the program's export writes it
    static final String STAMP = "version.txt";                  // the version the folder was last written for
    static final int EXIT_VANILLA = 2;

    static final String TOKEN_ENV = "MIMIC_ENGINE_ACCESS_TOKEN";   // THE ACCOUNT's token, the program's environment alone
    static final String WINE_PROP = "mimic.engine.wine";           // optional Wine command override (system property)
    static final String WINE_ENV = "MIMIC_ENGINE_WINE";            // optional Wine command override (environment variable)

    /** The game's paths and the profile's name and id, from Fabric Loader or the command line (never the access token: a record says all it holds); and the
     *  launcher's two switches the game obeys (its --disableMultiplayer and --disableChat, Main's flags): multiplayer off, chat off - handed on to the program
     *  as its --disable-multiplayer and --disable-chat, which it obeys as the game does. */
    public record Paths(Path gameDir, Path gameJar, Path assetsDir, String assetIndex, String username, String uuid, String version, boolean disableMultiplayer,
                        boolean disableChat) {}

    private Launch() {}

    static boolean isWindows(String os) {
        return os.toLowerCase(Locale.ROOT).startsWith("windows");
    }

    static boolean isLinux(String os) {
        return os.toLowerCase(Locale.ROOT).startsWith("linux");
    }

    static boolean isX64(String arch) {
        return arch.equals("amd64") || arch.equals("x86_64");
    }

    /** Finds an executable by name on PATH, or null if not found. */
    static Path findOnPath(String name) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isEmpty()) return null;
        for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
            if (dir.isEmpty()) continue;
            Path candidate = Path.of(dir, name);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) return candidate;
        }
        return null;
    }

    /** Resolves the Wine command prefix on Linux, or null if Wine is unavailable.
     *  Checks -Dmimic.engine.wine, MIMIC_ENGINE_WINE, wine/wine64 on PATH, and flatpak-spawn --host wine inside Flatpak sandboxes. */
    static List<String> wineCommand() {
        String override = System.getProperty(WINE_PROP);
        if (override == null || override.isBlank()) override = System.getenv(WINE_ENV);
        if (override != null && !override.isBlank()) {
            List<String> parts = new ArrayList<>();
            for (String s : override.trim().split("\\s+"))
                if (!s.isEmpty()) parts.add(s);
            return parts.isEmpty() ? null : parts;
        }
        Path wine = findOnPath("wine");
        if (wine == null) wine = findOnPath("wine64");
        if (wine != null) return List.of(wine.toString());
        if (Files.exists(Path.of("/.flatpak-info")) && findOnPath("flatpak-spawn") != null) {
            try {
                Process p = new ProcessBuilder("flatpak-spawn", "--host", "wine", "--version").redirectErrorStream(true).start();
                if (p.waitFor() == 0) return List.of("flatpak-spawn", "--host", "wine");
            } catch (Throwable ignored) {
                // (flatpak-spawn unavailable or host wine missing)
            }
        }
        return null;
    }

    /** Converts a host path to the path format expected by MimicEngine.exe (unchanged on Windows; converted via winepath -w or Z:\ fallback on Linux). */
    static String targetPath(Path path, List<String> wineCmd) {
        Path abs = path.toAbsolutePath();
        if (wineCmd == null) return abs.toString();
        try {
            List<String> cmd = new ArrayList<>();
            if (wineCmd.size() >= 2 && wineCmd.get(0).equals("flatpak-spawn") && wineCmd.get(1).equals("--host")) {
                cmd.add("flatpak-spawn");
                cmd.add("--host");
                cmd.add("winepath");
            } else {
                Path wp = findOnPath("winepath");
                cmd.add(wp != null ? wp.toString() : "winepath");
            }
            cmd.add("-w");
            cmd.add(abs.toString());
            Process p = new ProcessBuilder(cmd).redirectErrorStream(false).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (p.waitFor() == 0 && !out.isEmpty()) return out;
        } catch (Throwable ignored) {
            // (fall back to Z:\ mapping below)
        }
        return "Z:" + abs.toString().replace('/', '\\');
    }

    /** Platform check: true on 64-bit Windows (x64) or 64-bit Linux (x64) with Wine available. On any other system the player is told - the log always,
     *  a message box where there is a screen - and false: the caller returns and vanilla starts. The test mode os=NAME/ARCH pretends that system,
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
        boolean ok;
        String message = null;
        if (isWindows(os) && isX64(arch)) {
            ok = true;
        } else if (isLinux(os) && isX64(arch)) {
            ok = wineCommand() != null;
            if (!ok) {
                message = "Mimic Engine on Linux requires Wine, which was not found on PATH.\n"
                          + "Install wine (or set " + WINE_ENV + " / -D" + WINE_PROP + ").\nThe normal game will start.";
            }
        } else {
            ok = false;
            message = "Mimic Engine runs on 64-bit Windows (or 64-bit Linux with Wine) only (this computer is " + os + ", " + arch + ").\nThe normal game will start.";
        }
        if (!ok) {
            log(message.replace("\n", " "));
            if (!test) show(message, false);
        }
        if (test) {
            log("the platform check's test: " + (ok ? "supported" : "not supported, vanilla would start") + "; the JVM ends here");
            System.exit(0);
        }
        return ok;
    }

    /** The whole run. Returns only when vanilla should start; otherwise the JVM ends here. `accessToken` the launcher's (null: none - the program
     *  then refuses play, and says why). */
    public static void run(Paths p, String accessToken, String testMode) {
        try {
            log("version " + p.version() + ", game directory " + p.gameDir() + ", jar " + p.gameJar() + ", assets " + p.assetsDir() + " index "
                + p.assetIndex());
            Path bin = p.gameDir().resolve(MOD_ID).resolve("bin");
            extract(bin, p.version());
            List<String> wineCmd = isLinux(System.getProperty("os.name", "")) ? wineCommand() : null;
            if (wineCmd != null) log("using Wine: " + String.join(" ", wineCmd));
            List<String> command = new ArrayList<>();
            if (wineCmd != null) command.addAll(wineCmd);
            command.add(targetPath(bin.resolve(EXE), wineCmd));
            command.add("--from-mod");
            command.add("--jar");
            command.add(targetPath(p.gameJar(), wineCmd));
            command.add("--assets");
            command.add(targetPath(p.assetsDir(), wineCmd));
            command.add("--asset-index");
            command.add(p.assetIndex());
            command.add("--game-dir");
            command.add(targetPath(p.gameDir(), wineCmd));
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
            boolean test = testMode != null && !testMode.isEmpty();
            if (test) {
                if (testMode.startsWith("title-shot=")) {
                    command.add("--title-shot");
                    command.add(targetPath(Path.of(testMode.substring("title-shot=".length())), wineCmd));
                } else if (testMode.startsWith("args=")) {
                    // the exe's own flags, as given (a hidden bench or test started the way the mod starts the exe)
                    for (String arg : testMode.substring("args=".length()).trim().split("\\s+")) {
                        if (!arg.isEmpty()) command.add(arg);
                    }
                } else {
                    fail("an unknown test mode: " + testMode);
                }
            }
            log("starting " + String.join(" ", command));
            List<String> execCommand = new ArrayList<>(command);
            // flatpak-spawn --host does not forward arbitrary environment variables unless passed via --env=
            boolean isFlatpakSpawn = wineCmd != null && wineCmd.size() >= 2 && wineCmd.get(0).equals("flatpak-spawn") && wineCmd.get(1).equals("--host");
            if (isFlatpakSpawn && accessToken != null && !accessToken.isEmpty()) {
                execCommand.add(2, "--env=" + TOKEN_ENV + "=" + accessToken);
            }
            ProcessBuilder builder = new ProcessBuilder(execCommand);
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
                log("Title screen: on into vanilla");
                return;
            } else {
                fail("Mimic Engine ended with exit code " + code + ".\nIts output is in the game's log; its folder is\n" + bin);
            }
        } catch (Throwable t) {
            fail("Mimic Engine could not start:\n" + t + "\n(the game's log has the details)");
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

    static void log(String message) {
        System.out.println("[Mimic Engine] " + message);
        System.out.flush();
    }

    /** A message where the player sees it: a message box when there is a screen. On macOS through its own alert (osascript): Swing there
     *  needs the main thread, which the game's -XstartOnFirstThread holds, and would wait for ever. The caller has logged it already. */
    static void show(String message, boolean error) {
        try {
            if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac")) {
                String text = message.replace("\\", "\\\\").replace("\"", "\\\"");
                new ProcessBuilder("osascript", "-e", "display alert \"Mimic Engine\" message \"" + text + "\" as " + (error ? "critical" : "warning"))
                    .inheritIO().start().waitFor();
            } else if (!java.awt.GraphicsEnvironment.isHeadless()) {
                javax.swing.JOptionPane.showMessageDialog(null, message, "Mimic Engine",
                                                          error ? javax.swing.JOptionPane.ERROR_MESSAGE : javax.swing.JOptionPane.WARNING_MESSAGE);
            }
        } catch (Throwable ignored) {
            // (no window system: the log has it)
        }
    }

    /** A failure of ours: said plainly (a message box when there is a screen), then a failure exit. Never returns. */
    public static void fail(String message) {
        System.err.println("[Mimic Engine] FAULT: " + message.replace("\n", "\n    "));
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
            System.out.println("[Mimic Engine] (would start vanilla now)");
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
        System.out.println("[Mimic Engine] (would start vanilla now)");
    }
}
