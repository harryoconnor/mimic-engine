// NeoForge's earliest entry point: an EarlyBootstrapper, a service its loader finds in the mods folder (META-INF/services) and runs before its
// loading window opens and before any mod is looked at, handing over the launch's arguments. Returning goes on into NeoForge's own game, as
// Launch.run does only for the Title screen button. The mod's version check comes later in the loader: Find.forThisGame stands in for it here.
package mimicengine;

import java.nio.file.Path;

import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.ProgramArgs;
import net.neoforged.neoforgespi.EarlyBootstrapper;

public final class NeoForgeStart implements EarlyBootstrapper {
    @Override
    public String name() {
        return "mimic_engine";
    }

    @Override
    public void bootstrap(ProgramArgs args) {
        if (FMLLoader.getCurrent().getDist().isDedicatedServer()) return;   // (a server with this jar in its mods folder: nothing of ours there)
        String[] given = args.getArguments();
        String dir = args.get("gameDir");
        Launch.fromArguments(dir != null ? Path.of(dir) : FMLPaths.GAMEDIR.get(), given);
    }
}
