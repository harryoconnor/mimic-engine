// Fabric Loader's pre-launch entry point (fabric.mod.json "preLaunch"): run before the game's main class loads anything,
// so no Minecraft class is touched here - first the platform (64-bit Windows, else vanilla), then only the loader's own API
// for the paths, then Launch.run. Returning starts vanilla; Launch.run returns only for the Title screen button.
package mimicengine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

public final class PreLaunch implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        String test = System.getProperty("mimic.engine.test");
        if (!Launch.platform(test)) return;   // (not 64-bit Windows: said, and on into vanilla)
        Launch.Paths paths;
        String token;
        try {
            FabricLoader loader = FabricLoader.getInstance();
            paths = fromLoader(loader);
            // THE ACCOUNT: the launcher's access token for the signed-in profile - handed to the program through its environment alone, never its
            // command line or a log (the program checks the account with Mojang's services: its shell/account.h)
            token = Launch.argument(loader.getLaunchArguments(false), "--accessToken");
        } catch (Throwable t) {
            Launch.fail("Not-A-Mimic-Engine could not find the game's paths:\n" + t);
            return;
        }
        Launch.run(paths, token, test);
    }

    /** The game directory, the game jar, the asset store and the player's name, as the loader and the launch have them. */
    static Launch.Paths fromLoader(FabricLoader loader) {
        Path gameDir = loader.getGameDir().toAbsolutePath();
        String version = loader.getModContainer(Launch.MOD_ID).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
        // the game jar: the "minecraft" mod's origin in a launcher's game (the client jar), else the classpath's versions/ jar
        Path gameJar = null;
        Optional<ModContainer> minecraft = loader.getModContainer("minecraft");
        if (minecraft.isPresent()) {
            List<Path> origin = minecraft.get().getOrigin().getPaths();
            for (Path p : origin)
                if (Files.isRegularFile(p) && p.toString().toLowerCase().endsWith(".jar")) gameJar = p.toAbsolutePath();
        }
        if (gameJar == null) {
            for (String entry : System.getProperty("java.class.path", "").split(java.io.File.pathSeparator)) {
                String normal = entry.replace('\\', '/');
                if (normal.contains("/versions/") && normal.toLowerCase().endsWith(".jar") && Files.isRegularFile(Path.of(entry))) gameJar = Path.of(entry).toAbsolutePath();
            }
        }
        if (gameJar == null) throw new IllegalStateException("no game jar: neither the minecraft mod's origin nor the classpath names one");
        // the launch arguments the launcher composed (--assetsDir, --assetIndex, --username, --uuid; the switches --disableMultiplayer and --disableChat)
        String[] args = loader.getLaunchArguments(false);
        String assets = Launch.argument(args, "--assetsDir"), index = Launch.argument(args, "--assetIndex"), username = Launch.argument(args, "--username");
        String uuid = Launch.argument(args, "--uuid");
        if (assets == null || index == null) throw new IllegalStateException("the launch arguments name no --assetsDir and --assetIndex");
        return new Launch.Paths(gameDir, gameJar, Path.of(assets).toAbsolutePath(), index, username == null ? "" : username, uuid == null ? "" : uuid, version,
                                Launch.flag(args, "--disableMultiplayer"), Launch.flag(args, "--disableChat"));
    }
}
