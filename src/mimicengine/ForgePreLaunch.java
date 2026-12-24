// Forge's twin of PreLaunch: the same Launch.run, sourced without Fabric Loader.
//
// Forge has no pre-launch entry point and no getLaunchArguments: the @Mod constructor runs when ModLauncher constructs the
// mod - before any game window, the same moment Fabric's preLaunch runs - and everything the Fabric side reads from the
// loader is read from the JVM itself here:
//   launch arguments   sun.java.command (the main class + the launcher's whole argument list; the split is at every " --"
//                      boundary, so a value with spaces - a CurseForge game directory - stays whole);
//   game jar           java.class.path: Forge's BINPATCHed :client jar, which REPLACES the vanilla client jar on Forge
//                      (the launcher puts no jar under the Forge version dir), else any versions/ jar;
//   mod version        our own jar's fabric.mod.json - the same jar stamps both loaders (tools/build.py writes both);
//                      META-INF/mods.toml as the fallback;
//   access token       --accessToken among the launch arguments, handed to the program through its environment alone.
//
// The @Mod annotation needs Forge's jars on the compile classpath - the universal jar and javafmllanguage, where
// Forge 1.21+'s modular split moved the annotations (tools/build.py adds both when it finds them);
// every class here is referenced only from META-INF/mods.toml, so a Fabric game never loads it, and vice versa.
package mimicengine;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraftforge.fml.common.Mod;

@Mod(ForgePreLaunch.FORGE_MOD_ID)
public final class ForgePreLaunch {

    /** The id mods.toml stamps: not_a_mimic_engine, not Launch.MOD_ID's not-a-mimic-engine - Forge validates a modId against
     *  ^[a-z][a-z0-9_]{1,63}$ (no hyphens) and rejects the jar otherwise, while Fabric accepts either. The folder and
     *  resource root stay hyphenated (Launch.MOD_ID): only the metadata id differs. */
    public static final String FORGE_MOD_ID = "not_a_mimic_engine";

    public ForgePreLaunch() {
        boot();
    }

    /** The whole boot - the platform gate, the JVM-derived paths, the token, the run - shared with NeoForgePreLaunch:
     *  NeoForge 26.x's loader (fancymodloader) discovers @Mod via ITS OWN annotation (net.neoforged.fml.common.Mod,
     *  in the loader jar, never on a Forge classpath), so the NeoForge twin class carries that annotation and calls
     *  here; both twins do exactly this, and Launch.run's guard keeps a double-load (Sinytra Connector on a Forge
     *  profile) to one start. */
    static void boot() {
        String test = System.getProperty("mimic.engine.test");
        if (!Launch.platform(test)) return;   // (not 64-bit Windows: said, and on into the game)
        Launch.Paths paths;
        String token;
        try {
            String[] args = launchArgs();
            paths = fromJvm(args);
            // THE ACCOUNT: the launcher's access token for the signed-in profile - handed to the program through its
            // environment alone, never its command line or a log (the program checks the account with Mojang's services)
            token = Launch.argument(args, "--accessToken");
        } catch (Throwable t) {
            Launch.fail("Not-A-Mimic-Engine could not find the game's paths:\n" + t);
            return;
        }
        Launch.run(paths, token, test);
    }

    /** The launcher's argument list as [flag, value, flag, value, ...]: sun.java.command is "mainClass args...", split at
     *  every boundary where a " --" token starts, so each flag's value is the text up to the next flag - spaces inside a
     *  value (a game directory under a program name) stay whole. A value-less switch (--disableMultiplayer) simply has the
     *  next flag as its "value", which Launch.flag still sees. */
    static String[] launchArgs() {
        String cmd = System.getProperty("sun.java.command", "");
        Matcher m = Pattern.compile("(?<=\\s)--[A-Za-z]+(?=\\s|$)").matcher(cmd);
        List<int[]> flags = new ArrayList<>();
        List<String> names = new ArrayList<>();
        while (m.find()) {
            flags.add(new int[] { m.start(), m.end() });
            names.add(m.group());
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < names.size(); ++i) {
            out.add(names.get(i));
            int from = flags.get(i)[1];
            int to = i + 1 < names.size() ? flags.get(i + 1)[0] : cmd.length();
            String value = cmd.substring(from, to).trim();
            if (!value.isEmpty() && !value.startsWith("--")) out.add(value);
        }
        return out.toArray(new String[0]);
    }

    /** The game directory, the game jar, the asset store and the player's name and id, from the JVM and the launch. */
    static Launch.Paths fromJvm(String[] args) {
        String gameDirArg = Launch.argument(args, "--gameDir");
        Path gameDir = Path.of(gameDirArg == null ? "." : gameDirArg).toAbsolutePath();
        String version = modVersion();
        Path gameJar = gameJar();
        String assets = Launch.argument(args, "--assetsDir"), index = Launch.argument(args, "--assetIndex");
        String username = Launch.argument(args, "--username"), uuid = Launch.argument(args, "--uuid");
        if (assets == null || index == null) throw new IllegalStateException("the launch arguments name no --assetsDir and --assetIndex");
        return new Launch.Paths(gameDir, gameJar, Path.of(assets).toAbsolutePath(), index, username == null ? "" : username, uuid == null ? "" : uuid, version,
                                Launch.flag(args, "--disableMultiplayer"), Launch.flag(args, "--disableChat"));
    }

    /** The game jar: Forge's BINPATCHed :client jar on the classpath (it replaces the vanilla client jar - the Forge
     *  version dir holds no jar), else any versions/ jar as Fabric's fallback does. */
    static Path gameJar() {
        String[] entries = System.getProperty("java.class.path", "").split(File.pathSeparator);
        for (String entry : entries) {
            String normal = entry.replace('\\', '/');
            if (normal.contains("/minecraftforge/forge/") && normal.endsWith("-client.jar") && Files.isRegularFile(Path.of(entry)))
                return Path.of(entry).toAbsolutePath();
        }
        for (String entry : entries) {
            String normal = entry.replace('\\', '/');
            if (normal.contains("/versions/") && normal.toLowerCase().endsWith(".jar") && Files.isRegularFile(Path.of(entry)))
                return Path.of(entry).toAbsolutePath();
        }
        throw new IllegalStateException("no game jar: the classpath names neither Forge's :client jar nor a versions/ jar");
    }

    /** Our version, as the jar stamps it: fabric.mod.json first (the same jar serves both loaders), then mods.toml. */
    static String modVersion() {
        String json = resource("/fabric.mod.json");
        if (json != null) {
            Matcher m = Pattern.compile("\"version\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
            if (m.find()) return m.group(1);
        }
        String toml = resource("/META-INF/mods.toml");
        if (toml != null) {
            Matcher m = Pattern.compile("(?m)^version\\s*=\\s*\"([^\"]+)\"").matcher(toml);
            if (m.find()) return m.group(1);
        }
        return "unknown";
    }

    static String resource(String path) {
        try (InputStream in = ForgePreLaunch.class.getResourceAsStream(path)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}