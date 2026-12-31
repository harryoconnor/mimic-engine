// Forge's earliest entry point a mod's jar may have: a ModLauncher transformation service (META-INF/services), found in the mods folder and
// initialized before any mod or Minecraft class is looked at. It transforms nothing. Returning goes on into Forge's own game, as Launch.run does
// only for the Title screen button.
//   THE ARGUMENTS   ModLauncher gives a service the folders but not the launch's arguments (the account's token among them): they are read from
//                   its own argument handler, whose field no interface gives out.
//   ITS WINDOW      Forge's loading window is open by then: hidden while the program runs, shown again for Forge's own game.
package mimicengine;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import cpw.mods.modlauncher.ArgumentHandler;
import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;

public final class ForgeStart implements ITransformationService {
    @Override
    public String name() {
        return "mimic_engine";
    }

    @Override
    public void onLoad(IEnvironment environment, Set<String> otherServices) {}

    @Override
    @SuppressWarnings("rawtypes")
    public List<ITransformer> transformers() {
        return List.of();
    }

    @Override
    public void initialize(IEnvironment environment) {
        // (a dedicated server with this jar in its mods folder, "forge_server": nothing of ours there)
        if (environment.getProperty(IEnvironment.Keys.LAUNCHTARGET.get()).orElse("").contains("server")) return;
        String[] args;
        try {
            args = arguments();
        } catch (Throwable t) {
            Launch.fail("Mimic Engine could not read the launch's arguments from this version of Forge:\n" + t);
            return;
        }
        Path gameDir = environment.getProperty(IEnvironment.Keys.GAMEDIR.get()).orElse(Path.of("."));
        window(false);
        Launch.fromArguments(gameDir, args);
        window(true);
    }

    @SuppressWarnings({"deprecation", "removal"})
    private static String[] arguments() throws ReflectiveOperationException {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        ArgumentHandler handler = (ArgumentHandler) unsafe.getObject(Launcher.INSTANCE, unsafe.objectFieldOffset(Launcher.class.getDeclaredField("argumentHandler")));
        return (String[]) unsafe.getObject(handler, unsafe.objectFieldOffset(ArgumentHandler.class.getDeclaredField("args")));
    }

    /** Forge's loading window shown or hidden (SDL's, on the thread that made it); where this Forge's has none we know, left as it is. */
    private static void window(boolean show) {
        try {
            Field providerField = Class.forName("net.minecraftforge.fml.loading.ImmediateWindowHandler").getDeclaredField("provider");
            providerField.setAccessible(true);
            Object provider = providerField.get(null);
            if (provider == null || provider.getClass().getSimpleName().equals("DummyProvider")) return;   // (no window: Forge opens one on OpenGL alone)
            Field windowField = provider.getClass().getDeclaredField("window");
            windowField.setAccessible(true);
            long window = windowField.getLong(provider);
            if (window == 0) return;
            Class<?> video = Class.forName("org.lwjgl.sdl.SDLVideo", true, provider.getClass().getClassLoader());
            video.getMethod(show ? "SDL_ShowWindow" : "SDL_HideWindow", long.class).invoke(null, window);
        } catch (Throwable t) {
            Launch.log("Forge's loading window was left as it is: " + t);
        }
    }
}
