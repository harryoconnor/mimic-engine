package mimicengine;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mimicengine.render.RenderSettings;

/**
 * THE SETTINGS BRIDGE (0.1.11): the effects the render module draws are already
 * configurable three ways - shader packs (ShaderTranslation), the engine menu's
 * options (mimic-engine/options.txt) and the game's own video options (the game
 * directory's options.txt). This bridge is the third way: the choices the player
 * makes in MINECRAFT's own settings menus feed render-settings.txt, so the
 * render module works WITH Minecraft's systems instead of beside them.
 *
 * <p>Game options.txt (the video screen the player already knows):
 * <pre>
 *   particles:0/1/2 (All/Decreased/Minimal) -&gt; particle_density: 1.0 / 0.5 / 0.25
 *   ao:true/false                            -&gt; ssao
 *   renderClouds:"true"/"false"              -&gt; clouds
 * </pre>
 *
 * <p>Engine menu options.txt (the closer surface - it wins where both speak):
 * <pre>
 *   vignette                 -&gt; vignette
 *   mimic_taa                -&gt; taa
 *   mimic_taa_strength       -&gt; taa_strength
 *   mimic_ssaa (1..4)        -&gt; ssaa
 *   improvedFog              -&gt; engine_improved_fog mirror (the exe draws it)
 *   improvedTransparency     -&gt; engine_improved_transparency mirror (the exe draws it)
 *   renderClouds             -&gt; clouds
 * </pre>
 *
 * <p>Keys with no render-module equivalent (graphicsPreset, mimic_msaa, cloudRange,
 * entityShadows, ...) are logged as notes only - the exe's own renderers own them.
 * The file is saved only when something was applied, and a failure never costs the
 * launch its render module settings.
 */
final class SettingsBridge {

    private SettingsBridge() {}

    /** Feed the render module from the game's options.txt and the engine menu's options.txt. Returns how many settings were applied. */
    static int apply(Path gameDir) {
        try {
            Path rsPath = RenderSettings.defaultFile(gameDir);
            RenderSettings rs = RenderSettings.load(rsPath);
            Map<String, String> game = readOptions(gameDir.resolve("options.txt"));
            Map<String, String> menu = readOptions(gameDir.resolve(Launch.ENGINE_DIR).resolve("options.txt"));
            List<String> notes = new ArrayList<>();
            int applied = 0;

            // ---- 1. THE GAME'S OWN VIDEO OPTIONS (options.txt in the game directory) ----
            String particles = game.get("particles");
            if ("0".equals(particles)) {
                rs.particleDensity = 1.0f;
                ++applied;
                notes.add("particles:0 (All) -> particle_density=1.0");
            } else if ("1".equals(particles)) {
                rs.particleDensity = 0.5f;
                ++applied;
                notes.add("particles:1 (Decreased) -> particle_density=0.5");
            } else if ("2".equals(particles)) {
                rs.particleDensity = 0.25f;
                ++applied;
                notes.add("particles:2 (Minimal) -> particle_density=0.25");
            } else if (particles != null) {
                notes.add("particles:" + particles + " (unknown level, left alone)");
            }
            String ao = game.get("ao");
            if (ao != null) {
                rs.ssao = isOn(ao);
                ++applied;
                notes.add("ao:" + ao + " -> ssao=" + rs.ssao);
            }
            String gameClouds = game.get("renderClouds");
            if (gameClouds != null) {
                rs.clouds = isOn(gameClouds);
                ++applied;
                notes.add("game renderClouds:" + gameClouds + " -> clouds=" + rs.clouds);
            }

            // ---- 2. THE ENGINE MENU'S OPTIONS (mimic-engine/options.txt) - the closer surface, it wins ----
            String vignette = menu.get("vignette");
            if (vignette != null) {
                rs.vignette = isOn(vignette);
                ++applied;
                notes.add("menu vignette:" + vignette + " -> vignette=" + rs.vignette);
            }
            String taa = menu.get("mimic_taa");
            if (taa != null) {
                rs.taa = isOn(taa);
                ++applied;
                notes.add("menu mimic_taa:" + taa + " -> taa=" + rs.taa);
            }
            String taaStrength = menu.get("mimic_taa_strength");
            if (taaStrength != null) {
                try {
                    rs.taaStrength = Math.max(0.0f, Math.min(1.0f, Float.parseFloat(taaStrength.trim())));
                    ++applied;
                    notes.add("menu mimic_taa_strength:" + taaStrength + " -> taa_strength=" + rs.taaStrength);
                } catch (NumberFormatException ignored) {
                    notes.add("menu mimic_taa_strength:" + taaStrength + " (unreadable, left alone)");
                }
            }
            String ssaa = menu.get("mimic_ssaa");
            if (ssaa != null) {
                try {
                    rs.ssaa = Math.max(1, Math.min(4, Integer.parseInt(ssaa.trim())));
                    ++applied;
                    notes.add("menu mimic_ssaa:" + ssaa + " -> ssaa=" + rs.ssaa);
                } catch (NumberFormatException ignored) {
                    notes.add("menu mimic_ssaa:" + ssaa + " (unreadable, left alone)");
                }
            }
            String menuClouds = menu.get("renderClouds");
            if (menuClouds != null) {
                rs.clouds = isOn(menuClouds);
                ++applied;
                notes.add("menu renderClouds:" + menuClouds + " -> clouds=" + rs.clouds);
            }
            String improvedFog = menu.get("improvedFog");
            if (improvedFog != null) {
                rs.engineImprovedFog = isOn(improvedFog);
                notes.add("menu improvedFog:" + improvedFog + " -> engine mirror (the exe draws it)");
            }
            String improvedTransparency = menu.get("improvedTransparency");
            if (improvedTransparency != null) {
                rs.engineImprovedTransparency = isOn(improvedTransparency);
                notes.add("menu improvedTransparency:" + improvedTransparency + " -> engine mirror (the exe draws it)");
            }

            // ---- 3. THE REST: notes only - the exe's own renderers and systems own these ----
            for (String k : List.of("graphicsMode", "renderDistance", "simulationDistance", "entityDistanceScaling",
                                    "entityShadows", "gamma", "fov", "maxFps", "enableVsync", "guiScale", "bobView")) {
                String v = game.get(k);
                if (v != null) notes.add("game " + k + ":" + v + " (the program's own systems own it)");
            }
            for (String k : List.of("graphicsPreset", "cutoutLeaves", "textureFiltering", "maxAnisotropyBit", "cloudRange",
                                    "mimic_msaa", "mimic_taa_start", "mimic_taa_full", "mimic_taa_water", "mimic_taa_motion",
                                    "mimic_taa_jitter", "mimic_taa_clip_near", "mimic_taa_clip_far", "mimic_taa_guard",
                                    "mimic_taa_luma", "mimic_horizon", "mimic_far_lands", "mimic_generated_land",
                                    "mimic_weather_rain", "mimic_weather_snow", "mimic_weather_thunder", "mimic_multiplier",
                                    "chunkSectionFadeInTime", "weatherRadius", "inactivityFpsLimit")) {
                String v = menu.get(k);
                if (v != null) notes.add("menu " + k + ":" + v + " (the program's own systems own it)");
            }

            if (applied > 0) {
                rs.save();
                Launch.log("the settings bridge: " + applied + " setting" + (applied == 1 ? "" : "s") + " bridged from Minecraft's own"
                           + " options into " + rsPath.getFileName() + " (" + String.join("; ", notes) + ")");
            } else {
                Launch.log("the settings bridge: neither options.txt spoke to the render module - its settings stand as they are ("
                           + String.join("; ", notes) + ")");
            }
            return applied;
        } catch (Exception e) {
            Launch.log("the settings bridge failed (" + e + ") - the render module's settings stand as they are");
            return 0;
        }
    }

    /** A colon-separated options file (both the game's and the engine menu's) into a key->value map; quotes stripped, comments skipped. */
    private static Map<String, String> readOptions(Path path) {
        Map<String, String> out = new LinkedHashMap<>();
        if (path == null || !Files.isRegularFile(path)) return out;
        try {
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                String l = line.trim();
                if (l.isEmpty() || l.startsWith("#")) continue;
                int colon = l.indexOf(':');
                if (colon <= 0) continue;
                String k = l.substring(0, colon).trim(); // the file's own case: vanilla writes camelCase, the engine menu snake_case
                String v = l.substring(colon + 1).trim();
                if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
                out.put(k, v);
            }
        } catch (Exception e) {
            // (unreadable: reads as empty - every mapping below simply skips)
        }
        return out;
    }

    private static boolean isOn(String v) {
        return "true".equalsIgnoreCase(v) || "1".equals(v) || "on".equalsIgnoreCase(v);
    }
}