// MIMIC ENGINE's launcher, the mod's whole Java half: the program embedded in this jar is written out under the game directory -
// <gameDir>/mimic-engine/bin/, the one folder of ours, each file checked against the jar's manifest by size and SHA-256 and written again
// where it differs (a new version refreshes the files it changed, in the same folder: nothing piles up) - and started with the game's own
// paths (the jar, the asset store, the game directory, the player's name and profile id) and the launcher's session (its access token in the
// program's environment, never on a command line or in a log: the program checks the account with Mojang's services), then waited for:
//   exit 0  the window was closed: the JVM ends, and the launcher comes back;
//   exit 2  "Title screen": run() returns, and vanilla starts in its own window;
//   exit 77 the game's files were not read: started once more, another way (GameCopy.java) - or, where a later hotfix was not read and the launcher keeps no copy
//           of the version this was built for, said with what to do, and vanilla starts;
//   else    a failure of ours (or the exe missing, or not writable): a message box naming it, then a failure exit.
// Its files' copies and the exe's start are tried as the program's own save writes are (ten tries, waits between): a scanner holding the
// exe just written refuses its start a moment, and a launch must not fail for that. A file another running copy of the program holds (an
// older version's exe still open from another game) is refused all ten times: then the plain failure says so.
// Never vanilla on a failure of ours: an error is shown, not hidden.
// THE TWO PLATFORMS: the program is made for 64-bit Windows and 64-bit Linux (x64), each system's download holding its own (a release's files are
// named for their system: -windows.jar, -linux.jar, and each one's -older-cpus.jar); on any other system, or with the other system's download,
// platform() says so and vanilla starts.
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
    static final String WINDOWS_EXE = "MimicEngine.exe", LINUX_EXE = "MimicEngine";
    static final boolean LINUX = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("linux");
    public static final String EXE = LINUX ? LINUX_EXE : WINDOWS_EXE;
    static final int GLIBC = 34;   // (2.34: the oldest C library the Linux program starts on)
    static final String RESOURCE_ROOT = "/mimic-engine/bin/";   // the embedded files, under this path in the jar
    static final String MANIFEST = "files.txt";                 // "SHA256 SIZE PATH" a line, as the program's export writes it
    static final String STAMP = "version.txt";                  // the version the folder was last written for
    static final String RELEASES = "https://github.com/harryoconnor/mimic-engine/releases/latest";
    static final int EXIT_VANILLA = 2;

    static final String TOKEN_ENV = "MIMIC_ENGINE_ACCESS_TOKEN";   // THE ACCOUNT's token, the program's environment alone

    /** The game's paths and the profile's name and id, from Fabric Loader or the command line (never the access token: a record says all it holds); and the
     *  launcher's two switches the game obeys (its --disableMultiplayer and --disableChat, Main's flags): multiplayer off, chat off - handed on to the program
     *  as its --disable-multiplayer and --disable-chat, which it obeys as the game does. */
    public record Paths(Path gameDir, Path gameJar, Path assetsDir, String assetIndex, String username, String uuid, String version, boolean disableMultiplayer,
                        boolean disableChat) {}

    private Launch() {}

    /** THE TWO PLATFORMS: true on 64-bit Windows and 64-bit Linux (x64) with that system's own download. On any other system, or with the
     *  other's download, the player is told - the log always, a message box where there is a screen - and false: the caller returns and
     *  vanilla starts. The test mode os=NAME/ARCH pretends that system, says it in the log alone (a test shows no window) and ends the JVM,
     *  so no vanilla window opens from a test either. */
    public static boolean platform(String testMode) {
        String os = System.getProperty("os.name", ""), arch = System.getProperty("os.arch", "");
        boolean test = testMode != null && testMode.startsWith("os=");
        if (test) {
            String[] pretend = testMode.substring("os=".length()).split("/", 2);
            os = pretend[0];
            arch = pretend.length > 1 ? pretend[1] : arch;
            log("the test's system: " + os + " (" + arch + "), pretended");
        }
        String system = os.toLowerCase(Locale.ROOT);
        boolean windows = system.startsWith("windows"), linux = system.startsWith("linux");
        boolean made = (windows || linux) && (arch.equals("amd64") || arch.equals("x86_64"));
        // (the other system's download: it holds that one's program and not this one's. A jar with neither is a broken one, which extract() says)
        boolean other = made && !holds(windows ? WINDOWS_EXE : LINUX_EXE) && holds(windows ? LINUX_EXE : WINDOWS_EXE);
        boolean ok = made && !other;
        if (!ok) {
            String message = other
                ? "This is Mimic Engine's download for " + (windows ? "Linux" : "Windows") + ", and this computer runs " + (windows ? "Windows" : "Linux")
                  + ".\nPut the " + (windows ? "Windows" : "Linux") + " one in the mods folder instead - the same release's file with "
                  + (windows ? "-windows" : "-linux") + " in its name:\n" + RELEASES + "\nThe normal game will start."
                : "Mimic Engine runs on 64-bit Windows and 64-bit Linux only (this computer is " + os + ", " + arch + ").\nThe normal game will start.";
            log(message.replace("\n", " "));
            if (!test) show(message, false);
        }
        if (test) {
            log("the platform check's test: " + (ok ? "supported" : "not supported, vanilla would start") + "; the JVM ends here");
            System.exit(0);
        }
        return ok;
    }

    /** True where this jar holds the program file named. */
    static boolean holds(String file) { return Launch.class.getResource(RESOURCE_ROOT + file) != null; }

    /** A loader's early service's start (NeoForge's, Forge's): the paths from the launch's arguments alone, then the whole run. Returns where the
     *  loader's own game should start - the Title screen button, another system, or a game this mod is not for (the loader then says so). */
    static void fromArguments(Path gameDir, String[] args) {
        String test = System.getProperty("mimic.engine.test");
        if (!platform(test)) return;
        Paths paths;
        try {
            paths = Find.paths(gameDir.toAbsolutePath(), null, args);
            if (!Find.forThisGame(paths.gameJar())) {
                log(paths.gameJar() + " is not the game this mod is for: the program not started");
                return;
            }
        } catch (Throwable t) {
            fail("Mimic Engine could not find the game's paths:\n" + t);
            return;
        }
        run(paths, argument(args, "--accessToken"), test);
    }

    /** The whole run. Returns only when vanilla should start; otherwise the JVM ends here. `accessToken` the launcher's (null: none - the program
     *  then refuses play, and says why). */
    public static void run(Paths p, String accessToken, String testMode) {
        try {
            log("version " + p.version() + ", game directory " + p.gameDir() + ", jar " + p.gameJar() + ", assets " + p.assetsDir() + " index "
                + p.assetIndex());
            Path bin = p.gameDir().resolve(MOD_ID).resolve("bin");
            Path game = GameCopy.second() ? GameCopy.secondOf(p.gameJar()) : GameCopy.of(bin, p.gameJar());
            GameTables.Wanted tables = GameTables.begin(bin, game, p.gameJar());   // (first, so a first launch's are made while the rest is written out)
            extract(bin, p.version());
            List<String> command = new ArrayList<>();
            command.add(bin.resolve(EXE).toString());
            command.add("--from-mod");
            // THE LAUNCHER'S STOP: its button ends this Java alone - the program watches it, and then saves and quits as at its window's X
            command.add("--launcher-pid");
            command.add(Long.toString(ProcessHandle.current().pid()));
            command.add("--jar");
            command.add(game.toString());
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
            tables.tell(command);
            // THE LAUNCHER'S SWITCHES (a family's launcher, a server's own): never dropped - the program turns multiplayer or chat off as the game would
            if (p.disableMultiplayer()) command.add("--disable-multiplayer");
            if (p.disableChat()) command.add("--disable-chat");
            // THE LAUNCHER'S SERVICES (Find.java): a launcher that answers the game's requests itself (the Modrinth app's sandbox)
            String discovery = Find.discoveryUrl(), services = Find.servicesHost();
            if (!discovery.isEmpty()) {
                command.add("--discovery-url");
                command.add(discovery);
                if (!services.isEmpty()) {
                    command.add("--services-host");
                    command.add(services);
                }
            }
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
            Process process;
            try {
                process = retried("the start of " + EXE, builder::start);   // (a scanner still reading the exe just written refuses its start a moment)
            } catch (IOException refused) {
                if (LINUX) otherLibrary(true);
                throw refused;
            }
            int code = process.waitFor();
            log("the exe ended with exit code " + code + " after " + (System.nanoTime() - t0) / 1_000_000_000L + " s");
            if (code == GameCopy.UNREAD && !GameCopy.second()) {   // (the game's files not read: tried another way, once)
                tables.stop();
                boolean again = GameCopy.another(p.gameJar(), game, message -> {
                    log(message.replace("\n", " "));
                    if (!test) show(message, false);
                });
                if (!again) {   // (a hotfix not read, and no copy here of the version built for: told, and the normal game starts - never from a test)
                    if (test) System.exit(1);
                    return;
                }
                run(p, accessToken, testMode);
                return;
            }
            if (code == 0 || code == EXIT_VANILLA) GameCopy.played(bin, p.gameJar(), game);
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
                if (LINUX && (code == 1 || code == 127)) otherLibrary(code == 127);
                String why = meaning(code);
                if (!why.isEmpty()) logFolder(bin);
                fail("Mimic Engine ended with exit code " + code + (why.isEmpty() ? "" : " (0x" + Integer.toHexString(code).toUpperCase(Locale.ROOT) + ")") + ".\n" + why
                     + "Its output is in the game's log; its folder is\n" + bin);
            }
        } catch (Throwable t) {
            String why = refusal(t);
            if (!why.isEmpty()) log("the start refused: " + t);
            fail(why.isEmpty() ? "Mimic Engine could not start:\n" + t + "\n(the game's log has the details)" : "Mimic Engine could not start.\n" + why);
        }
    }

    /** What Windows means by refusing to start the program at all (Java's words hold its number: "CreateProcess error=4551, ..."), or empty. */
    static String refusal(Throwable t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("CreateProcess error=(\\d+)").matcher(String.valueOf(t.getMessage()));
        return switch (m.find() ? m.group(1) : "") {
            case "4551" -> "Windows blocked its program (" + EXE + "): Smart App Control, or another application control policy, is on for this PC,\n"
                           + "and it refuses a program that is neither code-signed nor known to it. Windows offers no way to allow just the one.\n"
                           + "Its setting is in Windows Security, under App & browser control. To play without Mimic Engine, take the mod out.";
            case "1260" -> "This PC's rules (a group policy, set by whoever looks after it) do not allow its program (" + EXE + ") to run.\n"
                           + "To play without Mimic Engine, take the mod out.";
            case "225", "226" -> "Your antivirus blocked its program (" + EXE + ") or took it away. The program is not code-signed, which some antiviruses distrust.";
            default -> "";
        };
    }

    /** What Windows means by an exit code of its own - the program refused before a line of it ran, so its log says nothing - or empty. */
    static String meaning(int code) {
        return switch (code) {
            case 0xC0000135 -> "Windows did not find a DLL the program needs: a file missing from its folder (an antivirus may have taken it), or from Windows.\n";
            case 0xC0000139 -> "A DLL the program needs is an older version than it was made for.\n";
            case 0xC000007B -> "A DLL the program loaded is damaged or not 64-bit.\n";
            case 0xC0000142 -> "A DLL the program needs could not start.\n";
            case 0xC0000022 -> "Windows refused the program access to one of its files (an antivirus, or the folder's permissions).\n";
            default -> "";
        };
    }

    /** The program's folder said in the log, each file and its size: which one is missing when Windows finds one missing. */
    static void logFolder(Path bin) {
        try (var files = Files.list(bin)) {
            for (Path f : (Iterable<Path>) files.sorted()::iterator) log("  " + f.getFileName() + (Files.isDirectory(f) ? "/" : " " + Files.size(f)));
        } catch (IOException e) {
            log("the program's folder was not listed: " + e);
        }
        // (Windows' own DLLs the program names: any not in its System32 is the one)
        String root = System.getenv("SystemRoot");
        if (root == null) root = "C:\\Windows";
        for (String dll : new String[] {"advapi32", "bcrypt", "d3d11", "dbghelp", "dxgi", "gdi32", "imm32", "iphlpapi", "kernel32", "ole32", "oleaut32", "rstrtmgr", "setupapi",
                                        "shell32", "ucrtbase", "user32", "version", "winhttp", "winmm", "ws2_32"})
            if (!Files.exists(Path.of(root, "System32", dll + ".dll"))) log("  Windows' own " + dll + ".dll is not in " + root + "\\System32");
        log("  SystemRoot " + System.getenv("SystemRoot") + ", PATH " + System.getenv("PATH"));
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
        Path exe = bin.resolve(EXE);
        if (!Files.isRegularFile(exe)) throw new IOException("the manifest names no " + EXE);
        // (Linux starts a file only where it is marked as a program, which one copied out of a jar is not: looked at every launch, as a backup or a sync of
        // the game folder may have dropped the mark)
        if (LINUX && !Files.isExecutable(exe) && !exe.toFile().setExecutable(true)) throw new IOException(exe + " could not be marked as a program");
        Files.createDirectories(bin);
        Files.writeString(bin.resolve(STAMP), version + "\n");
        GameTables.clearOld(bin, manifest);
        log("the program at " + bin + ": " + written + " files written, " + checked + " already there");
    }

    /** A LINUX WITH ANOTHER C LIBRARY, or an old one: its loader refuses the program before a line of it runs (exit code 1 or 127), or there is no such loader and the start
     *  itself is refused, "No such file" said of a file that is there. Told plainly, with what does work; returns where the library is not the reason (`refused`: it can
     *  be nothing else - NixOS, whose own is one a program from elsewhere does not find). */
    private static void otherLibrary(boolean refused) {
        String said = "";
        try {
            Process ldd = new ProcessBuilder("ldd", "--version").redirectErrorStream(true).start();
            said = new String(ldd.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException none) {
            // (no ldd: nothing known of it)
        }
        String first = said.lines().findFirst().orElse("").trim();
        java.util.regex.Matcher version = java.util.regex.Pattern.compile("(\\d+)\\.(\\d+)$").matcher(first);
        boolean musl = first.startsWith("musl"), old = !musl && version.find() && Integer.parseInt(version.group(1)) == 2 && Integer.parseInt(version.group(2)) < GLIBC;
        if (!musl && !old && !refused) return;
        fail("Mimic Engine's program could not start on this Linux. It needs the GNU C library (glibc) 2." + GLIBC + " or newer"
            + (musl ? ", and this system has musl instead" : old ? ", and this system has 2." + version.group(2) : " in its usual place")
            + ".\nA launcher installed from Flathub (Prism Launcher, for one) brings its own: Mimic Engine runs in it on any 64-bit Linux.");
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

    /** The launch arguments' value of `key`, written "KEY VALUE" or "KEY=VALUE" (the game takes both: ATLauncher and GDLauncher write some the second way), or null. */
    public static String argument(String[] args, String key) {
        for (int i = 0; i < args.length; ++i) {
            if (args[i].equals(key) && i + 1 < args.length) return args[i + 1];
            if (args[i].startsWith(key + "=")) return args[i].substring(key.length() + 1);
        }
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
