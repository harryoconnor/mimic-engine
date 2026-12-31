// WHAT THE PROGRAM IS STARTED WITH, whatever launcher and mod loader started the game: the game's jar, its assets, THE LAUNCHER'S SERVICES. No
// loader's class is touched here.
//
//   THE JAR      what the loader names (Fabric's and Quilt's "minecraft" mod), else the classpath's one that is Mojang's own (version.json and
//                Mojang's signature in it: NeoForge and Forge run a patched copy of theirs beside it), else the place each launcher keeps it, from
//                the folders the launch does name.
//   THE ASSETS   the launch's --assetsDir and --assetIndex where it names them (the official launcher, Prism, the Modrinth app...). Lunar Client
//                names neither: then the store beside the game's jar (versions/26.4/26.4.jar's ../../assets, or a libraries/ folder's), the game
//                directory's own assets (the game's default), then the stores of the launchers known, each held to have the index asked for.
//                The index: the json beside the jar's, else the one this mod was built with (assets.txt: tools/build.py).
//   SERVICES     the game takes the address of Mojang's services from two properties a launcher may set (authlib's EnvironmentParser:
//                minecraft.api.env, then minecraft.api.discovery.host); the Modrinth app's sandbox sets them to a service of its own, which
//                puts the real session in. Handed on to the program, which asks there as the game would.
package mimicengine;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

final class Find {
    /** The asset store and the index's id. */
    record Assets(Path dir, String index) {}

    private static final String STAGING = "https://discovery-staging.minecraftservices.com/minecraft/client";   // (authlib 13.0.85's)

    private Find() {}

    /** The program's paths and the profile from the launch's arguments; `gameJar` the loader's word for the game's jar, or null. */
    static Launch.Paths paths(Path gameDir, Path gameJar, String[] args) throws IOException {
        if (gameJar == null) gameJar = gameJar(args);
        Assets assets = assets(gameDir, gameJar, args);
        String username = Launch.argument(args, "--username"), uuid = Launch.argument(args, "--uuid");
        return new Launch.Paths(gameDir, gameJar, assets.dir(), assets.index(), username == null ? "" : username, uuid == null ? "" : uuid, modVersion(),
                                Launch.flag(args, "--disableMultiplayer"), Launch.flag(args, "--disableChat"));
    }

    /** The mod's version: the program's manifest's own line (tools/build.py stamps every loader's file from it). */
    static String modVersion() throws IOException {
        String manifest = Launch.readResource(Launch.RESOURCE_ROOT + Launch.MANIFEST);
        Matcher m = Pattern.compile("(?m)^# version (\\S+)").matcher(manifest == null ? "" : manifest);
        return m.find() ? m.group(1) : "unknown";
    }

    /** The "id" of a jar's version.json where the jar is Mojang's client as Mojang signed it, or null. */
    private static String mojangs(Path jar) {
        try {
            if (!Files.isRegularFile(jar) || Files.size(jar) < 5_000_000) return null;
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                var version = zip.getEntry("version.json");
                if (version == null || zip.getEntry("META-INF/MOJANGCS.RSA") == null || zip.getEntry("net/minecraft/client/main/Main.class") == null) return null;
                Matcher id = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(new String(zip.getInputStream(version).readAllBytes(), StandardCharsets.UTF_8));
                return id.find() ? id.group(1) : null;
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static Path gameJar(String[] args) throws IOException {
        Set<Path> jars = new LinkedHashSet<>();
        Set<Path> roots = new LinkedHashSet<>();   // (the folders that hold versions/ or libraries/)
        String classpath = System.getProperty("java.class.path", "") + File.pathSeparator + System.getProperty("legacyClassPath", "");
        for (String entry : classpath.split(Pattern.quote(File.pathSeparator))) {
            if (!entry.toLowerCase().endsWith(".jar")) continue;
            Path p = Path.of(entry).toAbsolutePath();
            jars.add(p);
            roots.addAll(roots(p));
        }
        String libraries = System.getProperty("libraryDirectory"), assets = Launch.argument(args, "--assetsDir");
        if (libraries != null && Path.of(libraries).toAbsolutePath().getParent() != null) roots.add(Path.of(libraries).toAbsolutePath().getParent());
        if (assets != null && Path.of(assets).toAbsolutePath().getParent() != null) roots.add(Path.of(assets).toAbsolutePath().getParent());
        String version = Launch.argument(args, "--fml.mcVersion");
        if (version == null) version = gameVersion();
        for (Path root : roots) {
            jars.add(root.resolve("versions").resolve(version).resolve(version + ".jar"));
            jars.add(root.resolve("libraries").resolve("com").resolve("mojang").resolve("minecraft").resolve(version).resolve("minecraft-" + version + "-client.jar"));
        }
        for (Path jar : jars)
            if (mojangs(jar) != null) return jar;
        throw new IllegalStateException("Minecraft's own jar was not found: not on the classpath, nor as versions/" + version + "/" + version + ".jar or in libraries/ under\n"
                                        + String.join("\n", roots.stream().map(Path::toString).toList()));
    }

    /** Whether the game's jar is of the game this mod is for (26.4, or a hotfix of it): a loader's early service runs before its own check of that. */
    static boolean forThisGame(Path gameJar) throws IOException {
        String id = mojangs(gameJar), mine = gameVersion();
        return id != null && (id.equals(mine) || id.startsWith(mine + "."));
    }

    /** The folders holding a versions/ or a libraries/ that `p` lies under. */
    private static List<Path> roots(Path p) {
        List<Path> found = new ArrayList<>();
        for (Path up = p.getParent(); up != null; up = up.getParent()) {
            Path name = up.getFileName();
            if (name != null && (name.toString().equalsIgnoreCase("versions") || name.toString().equalsIgnoreCase("libraries")) && up.getParent() != null)
                found.add(up.getParent());
        }
        return found;
    }

    private static Assets assets(Path gameDir, Path gameJar, String[] args) throws IOException {
        String dirArg = Launch.argument(args, "--assetsDir"), index = Launch.argument(args, "--assetIndex");
        if (dirArg != null && index != null) return new Assets(Path.of(dirArg).toAbsolutePath(), index);
        if (index == null) index = indexBeside(gameJar);
        if (index == null) index = builtWith();
        if (index == null) throw new IllegalStateException("the launch arguments name no --assetIndex, and no version's json beside " + gameJar + " does");
        Set<Path> places = new LinkedHashSet<>();
        if (dirArg != null) places.add(Path.of(dirArg).toAbsolutePath());
        for (Path root : roots(gameJar)) places.add(root.resolve("assets"));
        places.add(gameDir.resolve("assets"));
        String appData = System.getenv("APPDATA"), home = System.getProperty("user.home", "");
        if (appData != null && !appData.isEmpty()) {
            Path a = Path.of(appData);
            places.add(a.resolve(".minecraft").resolve("assets"));
            places.add(a.resolve("PrismLauncher").resolve("assets"));
            places.add(a.resolve("ModrinthApp").resolve("meta").resolve("assets"));
            places.add(a.resolve("ATLauncher").resolve("assets"));
            places.add(a.resolve("gdlauncher_carbon").resolve("data").resolve("assets"));
        }
        if (!home.isEmpty()) {
            places.add(Path.of(home).resolve("curseforge").resolve("minecraft").resolve("Install").resolve("assets"));
            places.add(Path.of(home).resolve(".lunarclient").resolve("shared").resolve("assets"));
        }
        for (Path p : places) {
            if (Files.isRegularFile(p.resolve("indexes").resolve(index + ".json")) && Files.isDirectory(p.resolve("objects"))) {
                Launch.log("the launch names no " + (dirArg == null ? "--assetsDir" : "--assetIndex") + ": the assets found at " + p + ", index " + index);
                return new Assets(p, index);
            }
        }
        throw new IllegalStateException("the game's assets (index " + index + ") were not found. Starting Minecraft " + gameVersion()
                                        + " once from the official launcher downloads them.\nLooked in:\n"
                                        + String.join("\n", places.stream().map(Path::toString).toList()));
    }

    /** The asset index's id named by the version's json beside the jar (any json there with an assetIndex), or null. */
    private static String indexBeside(Path gameJar) {
        Path dir = gameJar.getParent();
        if (dir == null) return null;
        try (var files = Files.newDirectoryStream(dir, "*.json")) {
            for (Path json : files) {
                Matcher block = Pattern.compile("\"assetIndex\"\\s*:\\s*\\{([^}]*)\\}").matcher(Files.readString(json));
                if (!block.find()) continue;
                Matcher id = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(block.group(1));
                if (id.find()) return id.group(1);
            }
        } catch (IOException e) {
            Launch.log("no version's json read beside " + gameJar + ": " + e);
        }
        return null;
    }

    /** assets.txt, "GAME INDEX": the game this mod was built for and its asset index. */
    private static String[] built() throws IOException {
        String text = Launch.readResource("/mimic-engine/assets.txt");
        return text == null ? new String[0] : text.trim().split(" ");
    }

    private static String builtWith() throws IOException {
        String[] b = built();
        return b.length == 2 ? b[1] : null;
    }

    private static String gameVersion() throws IOException {
        String[] b = built();
        if (b.length != 2) throw new IOException("the mod jar has no mimic-engine/assets.txt: not built by tools/build.py");
        return b[0];
    }

    /** The address of the services' list the game would ask (authlib's EnvironmentParser), or empty where it is Mojang's usual one. */
    static String discoveryUrl() {
        String env = System.getProperty("minecraft.api.env");
        if ("prod".equalsIgnoreCase(env)) return "";
        if ("staging".equalsIgnoreCase(env)) return STAGING;
        String host = System.getProperty("minecraft.api.discovery.host");
        return host == null ? "" : host;
    }

    static String servicesHost() {
        String host = System.getProperty("minecraft.api.services.host");
        return host == null ? "" : host;
    }
}
