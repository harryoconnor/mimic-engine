// WHICH COPY OF THE GAME IS PLAYED ON. The player's own, always tried first. But this mod is let into every hotpatch of its game version, those that come out after it among
// them, and one may change something the program reads. Then the launch is not lost: the program ends with UNREAD before anything is played, and is started a second time -
//
//   on a hotpatch       on the very copy it was built for, whose every file it knows: the one in the launcher's own folder, where the player has it. Where that plays, it
//                       is remembered (plays_on.txt), and later launches go straight to it, till another version of the mod is here to try the hotpatch again. Where
//                       the player has no such copy the mod says so, with what to do, and the normal game starts: no file of the game's is ever fetched
//                       (getting the game's files is a launcher's work, not a mod's);
//   on that very copy   on it again, its tables made afresh by a Java with none of our settings: a table damaged on the disk, or a PC those settings do not suit.
//
// The second try has no third: what stops it is shown to the player.
package mimicengine;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

final class GameCopy {
    static final int UNREAD = 77;   // the program's exit code where the game's files were not read (engine/fatal.h's kUnread), once told --another-way
    private static final String NOTE = "plays_on.txt", BUILT_FOR = "mimicengine/tables/built_for.txt";
    private static boolean second;   // this launch's second try is on

    /** The copy of the game the program and its tables were built with: its version, its jar's size and SHA-1. */
    record BuiltFor(String version, long size, String sha1) {
        /** Whether that jar is this very one - by its size and the version it says it is, a moment's reading. */
        boolean is(Path jar) throws IOException {
            return Files.size(jar) == size && version.equals(versionOf(jar));
        }

        /** ...and by its every byte: one not from the player's own launch. */
        boolean surely(Path jar) throws Exception {
            if (!Files.isRegularFile(jar) || Files.size(jar) != size) return false;
            final MessageDigest digest = MessageDigest.getInstance("SHA-1");
            try (InputStream in = Files.newInputStream(jar)) {
                final byte[] buffer = new byte[1 << 16];
                for (int n; (n = in.read(buffer)) > 0;) digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest()).equals(sha1);
        }
    }

    private GameCopy() {}

    static boolean second() {
        return second;
    }

    static BuiltFor builtFor() throws IOException {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(GameTables.program()))) {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                if (!e.getName().equals(BUILT_FOR)) continue;
                final String[] f = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim().split(" ");
                return new BuiltFor(f[0], Long.parseLong(f[1]), f[2]);
            }
        }
        throw new IOException(GameTables.JAR + " has no " + BUILT_FOR);
    }

    /** The version a jar of the game says it is (its version.json's id). */
    private static String versionOf(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            final ZipEntry e = zip.getEntry("version.json");
            if (e == null) return "";
            try (InputStream in = zip.getInputStream(e)) {
                final Matcher id = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                return id.find() ? id.group(1) : "";
            }
        }
    }

    /** The copy this launch plays on: the player's `own`, but where that one was not read before and the other was. */
    static Path of(Path bin, Path own) throws Exception {
        final Path note = bin.resolve(NOTE);
        if (!Files.isRegularFile(note)) return own;
        final List<String> said = Files.readAllLines(note);
        if (said.size() != 3 || !said.get(0).equals(program())) {   // (another version of the mod: the player's own is tried again)
            Files.deleteIfExists(note);
            return own;
        }
        final Path other = Path.of(said.get(2));
        if (!said.get(1).equals(copy(own)) || !Files.isRegularFile(other) || !builtFor().is(other)) return own;
        Launch.log("this copy of the game was not read by this version before: played on " + other);
        return other;
    }

    /** The program could not read `played`: whether there is a second try - none where a hotpatch was not read and the player has no copy of the version built for,
     *  which `said` is then given to tell (the launch's own: it knows whether a box may be shown). */
    static boolean another(Path own, Path played, java.util.function.Consumer<String> said) throws Exception {
        final BuiltFor built = builtFor();
        if (built.is(played)) {
            second = true;
            Launch.log("the game's files were not read: once more, the tables made afresh");
            return true;
        }
        final String version = versionOf(own);
        if (beside(own, version, built) == null) {
            said.accept("Minecraft " + version + " changed something this version of Mimic Engine reads, so Mimic Engine cannot play on it yet.\n"
                + "Two ways on:\n"
                + " - update Mimic Engine, if there is a newer one: " + Launch.RELEASES + "\n"
                + " - or play Minecraft " + built.version() + " once from your launcher, so its files are on this computer, then start this profile again:"
                + " Mimic Engine plays on those.\n"
                + "The normal game will start.");
            return false;
        }
        second = true;
        Launch.log("Minecraft " + version + " was not read (why is above): played on " + built.version() + "'s files, which this version of the mod was built with");
        return true;
    }

    /** The copy the second try plays on. */
    static Path secondOf(Path own) throws Exception {
        final BuiltFor built = builtFor();
        if (built.is(own)) return own;
        final Path theirs = beside(own, versionOf(own), built);
        return theirs != null ? theirs : own;   // (gone since it was looked for: the player's own again, and what stops it is shown)
    }

    /** The program ended as it should: where that was the second try on another copy, later launches start with it. */
    static void played(Path bin, Path own, Path played) throws Exception {
        if (second && !played.equals(own)) Files.writeString(bin.resolve(NOTE), program() + "\n" + copy(own) + "\n" + played + "\n");
    }

    /** This version of the mod, by all it ships. */
    private static String program() throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Launch.readResource(Launch.RESOURCE_ROOT + Launch.MANIFEST).getBytes(StandardCharsets.UTF_8)), 0, 12);
    }

    private static String copy(Path jar) throws IOException {
        return Files.size(jar) + "-" + Files.getLastModifiedTime(jar).toMillis() / 1000;
    }

    /** The launcher's own copy of the version built for, where the player has it: beside theirs, its folder and file named as theirs are. */
    private static Path beside(Path own, String version, BuiltFor built) throws Exception {
        final Path folder = own.toAbsolutePath().getParent();
        if (version.isEmpty() || folder == null || folder.getFileName() == null) return null;
        final Path theirs = folder.resolveSibling(folder.getFileName().toString().replace(version, built.version())).resolve(own.getFileName().toString().replace(version, built.version()));
        return built.surely(theirs) ? theirs : null;
    }
}
