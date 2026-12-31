// Fabric Loader's pre-launch entry point (fabric.mod.json "preLaunch"; Quilt Loader runs it too): run before the game's main class loads
// anything, so no Minecraft class is touched here - first the platform (64-bit Windows or Linux with that system's download, else vanilla), then
// only the loader's own API for the paths (Find.java), then Launch.run. Returning starts vanilla; Launch.run returns only for the Title screen button.
package mimicengine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

public final class PreLaunch implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        String test = System.getProperty("mimic.engine.test");
        if (!Launch.platform(test)) return;   // (another system, or the other system's download: said, and on into vanilla)
        Launch.Paths paths;
        String token;
        try {
            FabricLoader loader = FabricLoader.getInstance();
            String[] args = loader.getLaunchArguments(false);
            paths = Find.paths(loader.getGameDir().toAbsolutePath(), gameJar(loader), args);
            // THE ACCOUNT: the launcher's access token for the signed-in profile - handed to the program through its environment alone, never its
            // command line or a log (the program checks the account with Mojang's services: its shell/account.h)
            token = Launch.argument(args, "--accessToken");
        } catch (Throwable t) {
            Launch.fail("Mimic Engine could not find the game's paths:\n" + t);
            return;
        }
        Launch.run(paths, token, test);
    }

    /** The game jar the "minecraft" mod came from (a launcher's client jar), or null: Find.java looks for it then. */
    private static Path gameJar(FabricLoader loader) {
        Optional<ModContainer> minecraft = loader.getModContainer("minecraft");
        if (minecraft.isEmpty()) return null;
        try {
            for (Path p : minecraft.get().getOrigin().getPaths())
                if (Files.isRegularFile(p) && p.toString().toLowerCase().endsWith(".jar")) return p.toAbsolutePath();
        } catch (UnsupportedOperationException e) {
            // (an origin of no path: Find.java looks)
        }
        return null;
    }
}
