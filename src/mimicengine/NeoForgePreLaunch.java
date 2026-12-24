// NeoForge 26.x's twin of ForgePreLaunch: the same boot(), reached through the loader the 26.x game actually runs.
//
// NeoForge 26.2's loader is "fancymodloader" (net.neoforged:fancymodloader): it discovers mods by ITS OWN
// @net.neoforged.fml.common.Mod annotation - the loader jar ships no net.minecraftforge one, and the older
// fancy-mod-loader line (NeoForge 21.x) ships the same annotation - so a jar carrying only ForgePreLaunch's
// Forge annotation is invisible to it: the loader never constructs the class, and the boot never runs. This class
// carries the annotation fancymodloader looks for and calls ForgePreLaunch.boot(), the one boot both twins share.
//
// The compile classpath needs the fancymodloader loader jar (net.neoforged.fml.common.Mod) and mergetool's api
// jars (the Dist annotation's type, net.neoforged.api.distmarker.Dist) - tools/build.py adds them when it finds
// them; the class is referenced only from META-INF/neoforge.mods.toml, so a Forge 47/52 game (which reads
// mods.toml and loads ForgePreLaunch) never sees it, and a Fabric game never sees either.
package mimicengine;

import net.neoforged.fml.common.Mod;

@Mod(ForgePreLaunch.FORGE_MOD_ID)
public final class NeoForgePreLaunch {

    public NeoForgePreLaunch() {
        ForgePreLaunch.boot();
    }
}