// THE GAME'S TABLES, MADE HERE: what the program must know of the game's blocks, items, models and mobs that no file of the game's jar says. This jar holds none of it: a
// small Java program beside ours (tables.jar) asks the game's own classes, from the player's own copy, once - at the first launch, and again only where the game's jar or
// that program is another. It runs in a Java of its own, the one that runs the game: no other mod's change to a class is in what it reads, and nothing of the game is
// started in this one, which may go on to vanilla. It is started before anything else is written out, beside the program's own start, and the program reads each table behind
// its title screen as soon as it is made.
//
// <gameDir>/mimic-engine/bin/tables/ holds them, made.txt - written last - the key they were made by and each file's size; what it says as it works goes to
// mimic-engine/logs/tables.txt.
package mimicengine;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class GameTables {
    static final String JAR = "tables.jar", DIR = "tables", MADE = "made.txt", MAKING = "making.txt", MAIN = "mimicengine.tables.Tables";

    /** The tables wanted, by their key, and the process making them now (null: they are there). */
    record Wanted(String key, Process maker) {
        void tell(List<String> command) {
            if (!GameCopy.second()) command.add("--another-way");   // (GameCopy: what stops the first try is not the player's to read yet)
            command.add("--tables-key");
            command.add(key);
            if (maker == null) return;
            command.add("--tables-maker");
            command.add(Long.toString(maker.pid()));
        }

        /** The making stopped: the program would not read them. */
        void stop() {
            if (maker != null) maker.destroyForcibly();
        }
    }

    private GameTables() {}

    /** The program that makes them, as this jar holds it. */
    static byte[] program() throws IOException {
        try (InputStream in = GameTables.class.getResourceAsStream(Launch.RESOURCE_ROOT + JAR)) {
            if (in == null) throw new IOException("the mod jar has no " + Launch.RESOURCE_ROOT + JAR);
            return in.readAllBytes();
        }
    }

    /** The tables looked for, and begun where they are not there whole: `bin` the program's folder, `gameJar` the copy of the game played on (GameCopy), `own` the player's. A
     *  launch's second try makes them afresh whatever is there, with none of our settings of its Java. */
    static Wanted begin(Path bin, Path gameJar, Path own) throws Exception {
        final byte[] program = program();
        final String key = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(program), 0, 12) + "-" + Files.size(gameJar) + "-"
            + Files.getLastModifiedTime(gameJar).toMillis() / 1000;
        final Path tables = bin.resolve(DIR), jar = bin.resolve(JAR);
        if (GameCopy.second()) {
            if (Files.isRegularFile(tables.resolve(MADE))) Launch.retried("the old tables' mark", () -> Files.move(tables.resolve(MADE), tables.resolve(MAKING), StandardCopyOption.REPLACE_EXISTING));
        } else if (whole(tables, key)) {
            return new Wanted(key, null);
        }
        Files.createDirectories(bin);
        if (!Files.isRegularFile(jar) || !java.util.Arrays.equals(Files.readAllBytes(jar), program)) Launch.retried("the copy of " + JAR, () -> Files.write(jar, program));

        final Path log = bin.resolveSibling("logs").resolve("tables.txt");
        Files.createDirectories(log.getParent());
        final List<String> command = new ArrayList<>(List.of(java(), "-Dslf4j.provider=mimicengine.tables.Log", "-Dslf4j.internal.verbosity=ERROR", "--enable-native-access=ALL-UNNAMED"));
        if (!GameCopy.second()) {
            command.addAll(List.of("-XX:+IgnoreUnrecognizedVMOptions", "-XX:TieredStopAtLevel=1", "-XX:+UseParallelGC", "-Xms512m", "-Xmn400m", "-Xmx1g"));
            // (the classes not verified as they load, a tenth of the time - only with the very jar that program was compiled against. With any other, a hotpatch of the game's,
            // each is, so a change it would trip on stops it, with its name, and is never read wrong)
            if (GameCopy.builtFor().is(gameJar)) command.addAll(List.of("-XX:+UnlockDiagnosticVMOptions", "-XX:-BytecodeVerificationRemote"));
        }
        // (where the launcher keeps the game's own libraries, and where they may be unpacked: LWJGL's reads the pictures' sizes. Not all launchers have them on the class path)
        // (none with a quote in it: Windows' whole PATH stands for the library path where the launcher names none, and a quote there would cut the command in two)
        for (String name : System.getProperties().stringPropertyNames())
            if ((name.startsWith("org.lwjgl.") || name.equals("java.library.path") || name.equals("java.io.tmpdir")) && System.getProperty(name).indexOf('"') < 0)
                command.add("-D" + name + "=" + System.getProperty(name));
        command.addAll(List.of(MAIN, tables.toString(), key));
        final ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(bin.toFile());
        builder.redirectErrorStream(true).redirectOutput(log.toFile());
        final Map<String, String> environment = builder.environment();
        // (the options a player or a launcher gives every Java are the game's: a collector named there would stop one that names its own)
        for (String theirs : List.of("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", Launch.TOKEN_ENV)) environment.remove(theirs);
        environment.put("CLASSPATH", classPath(jar, gameJar, own));
        final Process maker = Launch.retried("the start of the tables' Java", builder::start);
        Launch.log("the game's tables are not there for this copy of the game: made now (process " + maker.pid() + ", " + log + ")");
        return new Wanted(key, maker);
    }

    /** Every table there: made by this key, each file the size it was written. */
    static boolean whole(Path tables, String key) throws IOException {
        final Path made = tables.resolve(MADE);
        if (!Files.isRegularFile(made)) return false;
        final List<String> lines = Files.readAllLines(made);
        if (lines.isEmpty() || !lines.get(0).equals(key)) return false;
        for (String line : lines.subList(1, lines.size())) {
            final String[] f = line.split(" ", 2);
            final Path file = tables.resolve(f[1]);
            if (!Files.isRegularFile(file) || Files.size(file) != Long.parseLong(f[0])) return false;
        }
        return lines.size() > 1;
    }

    /** The Java that runs the game. */
    private static String java() {
        for (String name : List.of("java.exe", "java")) {
            final Path here = Path.of(System.getProperty("java.home"), "bin", name);
            if (Files.isRegularFile(here)) return here.toString();
        }
        return ProcessHandle.current().info().command().orElseThrow(() -> new IllegalStateException("no Java under " + System.getProperty("java.home")));
    }

    /** The tables' program, the game's own jar, then all the launcher gave the game (its libraries among them; a loader's changed copy of the game comes after the game's) but
     *  the player's own jar where another is played on. */
    private static String classPath(Path jar, Path gameJar, Path own) {
        final List<String> all = new ArrayList<>(List.of(jar.toString(), gameJar.toString()));
        for (String given : List.of("java.class.path", "jdk.module.path"))   // (a loader started as modules has its libraries on the second)
            for (String entry : System.getProperty(given, "").split(File.pathSeparator))
                if (!entry.isBlank() && !all.contains(entry) && !Path.of(entry).toAbsolutePath().equals(own.toAbsolutePath())) all.add(entry);
        return String.join(File.pathSeparator, all);
    }

    /** The data an earlier version wrote out and this one does not have (the tables that were shipped before they were made here), taken away. */
    static void clearOld(Path bin, String manifest) throws IOException {
        final Path data = bin.resolve("data");
        if (!Files.isDirectory(data)) return;
        final Set<String> ours = manifest.lines().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).map(l -> l.split(" ", 3)[2]).collect(Collectors.toSet());
        int gone = 0;
        try (Stream<Path> files = Files.list(data)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (ours.contains("data/" + file.getFileName())) continue;
                try {
                    Files.delete(file);
                    ++gone;
                } catch (IOException held) {
                    Launch.log("an earlier version's " + file.getFileName() + " was not taken away (" + held + "): it is not read");
                }
            }
        }
        if (gone > 0) Launch.log(gone + " files of an earlier version's data taken away");
    }
}
