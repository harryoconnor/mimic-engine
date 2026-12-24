package mimicengine.render;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import mimicengine.Launch;

/**
 * Not-A-Mimic-Engine render settings — the effect space our from-scratch renderer
 * exposes (god rays, bloom, water, particles, TAA, tonemap/vignette) plus
 * the vanilla/engine option keys we mirror.
 *
 * <p>Persistence: {@code <gameDir>/not-a-mimic-engine/render-settings.txt}, one
 * {@code key=value} per line (same style as the engine's own options.txt).
 * Shader-pack values can be funnelled in through {@link #applyPackValue},
 * which is how ShaderTranslation's parsed pack keys shrink KNOWN_UNMAPPED.
 */
public final class RenderSettings {

    // ---- god rays -------------------------------------------------------
    public boolean godrays = true;
    public float godrayStrength = 0.55f;
    public int   godraySamples = 64;
    public float godrayDensity = 0.85f;
    public float godrayWeight = 0.055f;
    public float godrayDecay = 0.965f;
    public float godrayExposure = 0.22f;
    public float godrayThreshold = 1.0f;
    // Complementary volumetricLight ports:
    public float godrayFogCurve = 0.9f;        // fogCurve (1.0 = linear)
    public float godrayIntensity = 1.0f;       // LIGHTSHAFT_*_I multipliers
    public float godrayMaxDistance = 220.0f;   // ray march end distance

    // ---- bloom ----------------------------------------------------------
    public boolean bloom = true;
    public float bloomStrength = 0.4f;
    public float bloomThreshold = 1.0f;
    public float bloomKnee = 0.6f;
    public float bloomRadius = 1.0f;
    public int   bloomIterations = 4;

    // ---- water ----------------------------------------------------------
    public boolean water = true;
    public float waterWaveStrength = 1.0f;
    public float waterTransparency = 0.82f;   // 0 = opaque, 1 = fully clear
    public float waterAbsorption = 0.45f;
    public float waterFresnelPower = 5.0f;
    public boolean waterReflection = true;
    public boolean waterRefraction = true;
    public boolean waterFoam = true;
    // Complementary water.glsl ports:
    public float waterBumpiness = 1.0f;            // WATER_BUMPINESS(1.25) * 0.8 = 1.0
    public float waterFoamI = 1.0f;                // WATER_FOAM_I * 0.01
    public float waterFogMult = 1.0f;              // WATER_FOG_MULT * 0.01
    public float waterAlphaMult = 1.0f;            // WATER_ALPHA_MULT * 0.01
    public float waterRefractionIntensity = 1.0f;  // WATER_REFRACTION_INTENSITY

    // ---- particles ------------------------------------------------------
    public float particleDensity = 1.0f;
    public boolean particleGpu = true;         // GPU particle mode: animated instanced drift (off = static sprites)

    // ---- SSAO (our depth-based pass; fed by pack SSAO_QUALI_DEFINE, the game's ao option, the menu) ----
    public boolean ssao = true;
    public float ssaoStrength = 0.85f;
    public float ssaoRadius = 0.55f;

    // ---- clouds (our sky cloud layer; fed by renderClouds in the game AND the engine menu, pack CLOUD_QUALITY/STYLE) ----
    public boolean clouds = true;
    public float cloudCoverage = 0.5f;         // 0 = clear sky, 1 = overcast
    public float cloudSpeed = 1.0f;            // drift speed multiplier

    // ---- post / TAA / display -------------------------------------------
    public boolean taa = true;
    public float taaStrength = 0.9f;          // higher = more history blend
    public float exposure = 1.0f;
    public boolean vignette = true;
    public float vignetteStrength = 0.35f;
    public int ssaa = 1;                      // 1..4 supersampling factor

    // ---- engine option mirrors (read-only info, set by translation) -----
    public boolean engineImprovedTransparency = false;
    public boolean engineImprovedFog = true;

    // ---- shader pack (0.1.15: the render module's own pack loader) ----------
    /** Path to the shader pack zip (relative to gameDir, or absolute); "" = none. */
    public String shaderPack = "";
    /**
     * The pack profile to activate (HIGH/ULTRA/...). "" = let the pack pick its
     * OWN best tier: ShaderPack.defaultProfile is quality-ranked since 0.1.16
     * (ULTRA > VERYHIGH > ... > POTATO), so the empty default hands every pack
     * its richest profile. ShaderTranslation.recordRenderPack writes the ranked
     * pick here at translation time; this default only matters when no settings
     * file exists yet.
     */
    public String shaderProfile = "";

    private Path file;

    public static Path defaultFile(Path gameDir) {
        return gameDir.resolve(Launch.MOD_ID).resolve("render-settings.txt");
    }

    public static RenderSettings load(Path path) {
        RenderSettings s = new RenderSettings();
        s.file = path;
        if (path != null && Files.isRegularFile(path)) {
            try {
                for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                    s.applyLine(line);
                }
            } catch (IOException e) {
                System.err.println("[MimicRender] failed to read " + path + ": " + e);
            }
        }
        return s;
    }

    public void save() {
        if (file == null) return;
        List<String> lines = new ArrayList<>();
        lines.add("# Not-A-Mimic-Engine render settings (not-a-mimic-engine/render-settings.txt)");
        lines.add("# god rays");
        lines.add("godrays=" + godrays);
        lines.add("godray_strength=" + godrayStrength);
        lines.add("godray_samples=" + godraySamples);
        lines.add("godray_density=" + godrayDensity);
        lines.add("godray_weight=" + godrayWeight);
        lines.add("godray_decay=" + godrayDecay);
        lines.add("godray_exposure=" + godrayExposure);
        lines.add("godray_threshold=" + godrayThreshold);
        lines.add("godray_fog_curve=" + godrayFogCurve);
        lines.add("godray_intensity=" + godrayIntensity);
        lines.add("godray_max_distance=" + godrayMaxDistance);
        lines.add("# bloom");
        lines.add("bloom=" + bloom);
        lines.add("bloom_strength=" + bloomStrength);
        lines.add("bloom_threshold=" + bloomThreshold);
        lines.add("bloom_knee=" + bloomKnee);
        lines.add("bloom_radius=" + bloomRadius);
        lines.add("bloom_iterations=" + bloomIterations);
        lines.add("# water");
        lines.add("water=" + water);
        lines.add("water_wave_strength=" + waterWaveStrength);
        lines.add("water_transparency=" + waterTransparency);
        lines.add("water_absorption=" + waterAbsorption);
        lines.add("water_fresnel_power=" + waterFresnelPower);
        lines.add("water_reflection=" + waterReflection);
        lines.add("water_refraction=" + waterRefraction);
        lines.add("water_foam=" + waterFoam);
        lines.add("water_bumpiness=" + waterBumpiness);
        lines.add("water_foam_i=" + waterFoamI);
        lines.add("water_fog_mult=" + waterFogMult);
        lines.add("water_alpha_mult=" + waterAlphaMult);
        lines.add("water_refraction_intensity=" + waterRefractionIntensity);
        lines.add("# particles");
        lines.add("particle_density=" + particleDensity);
        lines.add("particle_gpu=" + particleGpu);
        lines.add("# ssao (depth-based ambient occlusion)");
        lines.add("ssao=" + ssao);
        lines.add("ssao_strength=" + ssaoStrength);
        lines.add("ssao_radius=" + ssaoRadius);
        lines.add("# clouds (sky cloud layer)");
        lines.add("clouds=" + clouds);
        lines.add("cloud_coverage=" + cloudCoverage);
        lines.add("cloud_speed=" + cloudSpeed);
        lines.add("# post");
        lines.add("taa=" + taa);
        lines.add("taa_strength=" + taaStrength);
        lines.add("exposure=" + exposure);
        lines.add("vignette=" + vignette);
        lines.add("vignette_strength=" + vignetteStrength);
        lines.add("ssaa=" + ssaa);
        lines.add("# shader pack (0.1.15: loaded by the render module's own pack loader)");
        lines.add("shader_pack=" + shaderPack);
        lines.add("shader_profile=" + shaderProfile);
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[MimicRender] failed to write " + file + ": " + e);
        }
    }

    private void applyLine(String line) {
        String l = line.trim();
        if (l.isEmpty() || l.startsWith("#")) return;
        int eq = l.indexOf('=');
        if (eq <= 0) return;
        applyPair(l.substring(0, eq).trim(), l.substring(eq + 1).trim());
    }

    private void applyPair(String k, String v) {
        switch (k) {
            case "godrays": godrays = bool(v); break;
            case "godray_strength": godrayStrength = f(v, godrayStrength); break;
            case "godray_samples": godraySamples = i(v, godraySamples); break;
            case "godray_density": godrayDensity = f(v, godrayDensity); break;
            case "godray_weight": godrayWeight = f(v, godrayWeight); break;
            case "godray_decay": godrayDecay = f(v, godrayDecay); break;
            case "godray_exposure": godrayExposure = f(v, godrayExposure); break;
            case "godray_threshold": godrayThreshold = f(v, godrayThreshold); break;
            case "godray_fog_curve": godrayFogCurve = f(v, godrayFogCurve); break;
            case "godray_intensity": godrayIntensity = f(v, godrayIntensity); break;
            case "godray_max_distance": godrayMaxDistance = f(v, godrayMaxDistance); break;
            case "bloom": bloom = bool(v); break;
            case "bloom_strength": bloomStrength = f(v, bloomStrength); break;
            case "bloom_threshold": bloomThreshold = f(v, bloomThreshold); break;
            case "bloom_knee": bloomKnee = f(v, bloomKnee); break;
            case "bloom_radius": bloomRadius = f(v, bloomRadius); break;
            case "bloom_iterations": bloomIterations = i(v, bloomIterations); break;
            case "water": water = bool(v); break;
            case "water_wave_strength": waterWaveStrength = f(v, waterWaveStrength); break;
            case "water_transparency": waterTransparency = f(v, waterTransparency); break;
            case "water_absorption": waterAbsorption = f(v, waterAbsorption); break;
            case "water_fresnel_power": waterFresnelPower = f(v, waterFresnelPower); break;
            case "water_reflection": waterReflection = bool(v); break;
            case "water_refraction": waterRefraction = bool(v); break;
            case "water_foam": waterFoam = bool(v); break;
            case "water_bumpiness": waterBumpiness = f(v, waterBumpiness); break;
            case "water_foam_i": waterFoamI = f(v, waterFoamI); break;
            case "water_fog_mult": waterFogMult = f(v, waterFogMult); break;
            case "water_alpha_mult": waterAlphaMult = f(v, waterAlphaMult); break;
            case "water_refraction_intensity": waterRefractionIntensity = f(v, waterRefractionIntensity); break;
            case "particle_density": particleDensity = f(v, particleDensity); break;
            case "particle_gpu": particleGpu = bool(v); break;
            case "ssao": ssao = bool(v); break;
            case "ssao_strength": ssaoStrength = f(v, ssaoStrength); break;
            case "ssao_radius": ssaoRadius = f(v, ssaoRadius); break;
            case "clouds": clouds = bool(v); break;
            case "cloud_coverage": cloudCoverage = f(v, cloudCoverage); break;
            case "cloud_speed": cloudSpeed = f(v, cloudSpeed); break;
            case "taa": taa = bool(v); break;
            case "taa_strength": taaStrength = f(v, taaStrength); break;
            case "exposure": exposure = f(v, exposure); break;
            case "vignette": vignette = bool(v); break;
            case "vignette_strength": vignetteStrength = f(v, vignetteStrength); break;
            case "ssaa": ssaa = i(v, ssaa); break;
            case "shader_pack": shaderPack = v; break;
            case "shader_profile": shaderProfile = v; break;
            default: /* ignore unknown keys */ break;
        }
    }

    /**
     * Feed a shader-pack setting (as parsed by ShaderTranslation) so pack
     * values preconfigure our effects. Returns a human-readable log line if
     * the key is now handled here, else null.
     */
    public String applyPackValue(String key, String value) {
        if (key == null) return null;
        switch (key.toUpperCase(java.util.Locale.ROOT)) {
            case "LIGHTSHAFT_QUALI_DEFINE": {
                int q = intAt(value);
                if (q >= 1) { godrays = true; godrayStrength = 0.35f + 0.25f * q; }
                else if (q == 0) godrays = false;
                return "godrays=" + godrays + " strength=" + godrayStrength;
            }
            case "LIGHTSHAFT_STRENGTH":
                godrayStrength = f(value, godrayStrength);
                return "godray_strength=" + godrayStrength;
            case "BLOOM_ENABLED":
                bloom = bool(value);
                return "bloom=" + bloom;
            case "BLOOM_STRENGTH":
                bloomStrength = f(value, bloomStrength);
                return "bloom_strength=" + bloomStrength;
            case "WATER_REFLECT_QUALITY": {
                int q = intAt(value);
                water = q >= 1;
                waterReflection = q >= 2;
                waterRefraction = q >= 2;
                waterFoam = q >= 3;
                waterWaveStrength = q >= 1 ? 1.0f + 0.5f * (q - 1) : 0.0f;
                return "water q=" + q + " reflect=" + waterReflection + " refract=" + waterRefraction + " foam=" + waterFoam;
            }
            case "WATER_WAVE_STRENGTH":
                waterWaveStrength = f(value, waterWaveStrength);
                return "water_wave_strength=" + waterWaveStrength;
            case "WATER_FOAM_I":
                waterFoamI = intAt(value) / 100.0f;
                waterFoam = waterFoamI > 0.001f;
                return "water_foam_i=" + waterFoamI;
            case "WATER_ALPHA_MULT":
                waterAlphaMult = intAt(value) / 100.0f;
                return "water_alpha_mult=" + waterAlphaMult;
            case "WATER_FOG_MULT":
                waterFogMult = intAt(value) / 100.0f;
                return "water_fog_mult=" + waterFogMult;
            case "WATER_REFRACTION_INTENSITY":
                waterRefractionIntensity = intAt(value) / 100.0f;
                return "water_refraction_intensity=" + waterRefractionIntensity;
            case "WATER_BUMPINESS":
                // pack: normalMap.xy *= 6*(1-0.7*fresnel) * WATER_BUMPINESS * 0.8
                waterBumpiness = Math.max(0.0f, Math.min(2.0f, f(value, waterBumpiness) * 0.8f));
                return "water_bumpiness=" + waterBumpiness;
            case "WATER_BUMP_MED":
            case "WATER_BUMP_SMALL":
            case "WATER_BUMP_BIG":
                // weights are baked in the shader (1.70/0.75/2.00); log pack overrides
                return key + " pack override noted (" + value + ")";
            case "WATER_STYLE_DEFINE": {
                int st = intAt(value);
                // 1 = Reimagined, 2 = +Waves (noise normals), 3 = Unbound (SSR)
                return "water style=" + st + (st >= 2 ? " (noise normals on)" : "");
            }
            case "WATERCOLOR_MODE":
            case "WATERCOLOR_RM":
            case "WATERCOLOR_GM":
            case "WATERCOLOR_BM":
                return "watercolor noted (" + key + "=" + value + ")";
            case "LIGHTSHAFT_BEHAVIOUR":
                // 1 = Scene Aware (our ray march is always scene aware)
                return "lightshaft behaviour=" + intAt(value) + " (scene-aware march)";
            case "LIGHTSHAFT_NOON_I":
            case "LIGHTSHAFT_SUNSET_I":
            case "LIGHTSHAFT_RAIN_I":
                godrayIntensity = Math.max(0.0f, intAt(value) / 100.0f);
                return "godray_intensity=" + godrayIntensity;
            case "LIGHTSHAFT_NIGHT_I":
                return "godray night intensity noted (" + value + ")";
            case "LIGHTSHAFT_SUNSET_SATURATION":
            case "LIGHTSHAFT_SMOKE":
                return key + " noted (pending pass)";
            case "UNDERWATER_CAUSTICS":
            case "WATER_TILING":
            case "WATER_WAVE_SPEED":
                // parsed but not yet mapped to a distinct engine effect
                return "water param noted (" + key + "=" + value + ")";
            case "SSAO_QUALI_DEFINE": {
                int q = intAt(value);
                if (q >= 1) {
                    ssao = true;
                    ssaoStrength = Math.min(1.0f, 0.35f + 0.25f * q);
                } else if (q == 0) {
                    ssao = false;
                }
                return "ssao=" + ssao + " strength=" + ssaoStrength;
            }
            // ---- ShaderTranslation's MAPPED names (0.1.10: the render module
            // now honours the same pack values the options.txt merge honours) ----
            case "FXAA_DEFINE":
            case "TAA_DEFINE":
                if (onAt(value)) { taa = true; return "taa=true (pack's " + key + ")"; }
                return key + " off noted (our TAA default stands)";
            case "TAA_SMOOTHING": {
                double n = dbl(value);
                if (n > 0) {
                    taa = true;
                    taaStrength = Math.max(0.0f, Math.min(1.0f, (float) (n / 4.0)));
                    return "taa_strength=" + taaStrength;
                }
                return null;
            }
            case "TAA_JITTER":
                return "taa jitter noted (" + value + ")";
            case "VIGNETTE_R":
                if (onAt(value)) { vignette = true; return "vignette=true"; }
                return null;
            case "CAVE_FOG":
            case "BORDER_FOG":
                if (onAt(value)) { engineImprovedFog = true; return "engineImprovedFog=true"; }
                return null;
            case "ENTITY_SHADOW":
            case "PLAYER_SHADOW":
                return "entity shadows noted (" + key + "=" + (value == null || value.isEmpty() ? "on" : value) + ")";
            case "CLOUD_QUALITY": {
                int q = intAt(value);
                clouds = q >= 1;
                return "clouds=" + clouds + " (pack CLOUD_QUALITY=" + q + ")";
            }
            case "CLOUD_STYLE_DEFINE": {
                int st = intAt(value);
                if (st == 0) clouds = false;
                else if (st >= 1) clouds = true;
                return "clouds=" + clouds + " (pack CLOUD_STYLE=" + st + ")";
            }
            case "ANISOTROPIC_FILTER":
                return "aniso noted (" + value + ")";
            case "shadowDistance":
                return "shadow distance noted (" + value + " blocks; exe-side --render-distance governs)";
            case "MOTION_BLUR":
            case "MOTION_BLUR_EFFECT":
            case "CHROMA_ABERRATION":
            case "WORLD_SPACE_REFLECTIONS":
            case "BLOCK_REFLECT_QUALITY":
            case "RAIN_PUDDLES":
            case "COLORED_LIGHTING":
            case "CLOUD_STYLE":
            case "SHADOW_QUALITY":
            case "shadowMapResolution":
            case "FXAA_STRENGTH":
                return key + " noted (pending pass)";
            default:
                // 0.1.16: keyword-based fallback so ANY pack's options drive engine effects
                return keywordFallback(key, value);
        }
    }

    /**
     * 0.1.16: keyword fallback for pack options whose exact names are not among
     * the MAPPED/known switch cases above. Any key CONTAINING a feature token
     * (BLOOM, LIGHTSHAFT, WATER, SSAO, ...) now drives the matching engine
     * effect, so all 16 instance shaderpack folders (BSL, photon, MakeUp, Bliss,
     * Mellow, Noble, Reverie, Solas, AstraLex, I Like Vanilla, ...) preconfigure
     * the engine without enumerating every pack's exact option names. Token
     * priority is specific-before-generic: WATER_FOG hits WATER (not FOG),
     * SSAO precedes the bare _AO check, SHADOW lands after the effect families
     * so shadow-distance keys note rather than toggle anything. Returns a
     * human-readable note; never null.
     */
    private String keywordFallback(String key, String value) {
        String k = key.toUpperCase(java.util.Locale.ROOT);
        String v = value == null ? "" : value.trim();
        boolean on = onAt(v);
        // ---- bloom ----
        if (k.contains("BLOOM")) {
            if (k.contains("STRENGTH") || k.contains("INTENSITY")) {
                bloomStrength = Math.max(0.0f, f(v, bloomStrength));
                bloom = bloomStrength > 0.0001f;
                return "bloom_strength=" + bloomStrength + " bloom=" + bloom + " (keyword: " + key + ")";
            }
            if (k.contains("THRESHOLD") || k.contains("CUTOFF") || k.contains("LUMA")) {
                bloomThreshold = Math.max(0.0f, f(v, bloomThreshold));
                return "bloom_threshold=" + bloomThreshold + " (keyword: " + key + ")";
            }
            if (k.contains("KNEE") || k.contains("SOFT")) {
                bloomKnee = Math.max(0.01f, f(v, bloomKnee));
                return "bloom_knee=" + bloomKnee + " (keyword: " + key + ")";
            }
            if (k.contains("RADIUS") || k.contains("BLUR") || k.contains("SIZE")) {
                bloomRadius = Math.max(0.5f, f(v, bloomRadius));
                return "bloom_radius=" + bloomRadius + " (keyword: " + key + ")";
            }
            if (k.contains("ITERATION") || k.contains("PASS") || k.contains("LEVEL") || k.contains("SAMPLE")) {
                bloomIterations = Math.max(1, Math.min(16, i(v, bloomIterations)));
                return "bloom_iterations=" + bloomIterations + " (keyword: " + key + ")";
            }
            bloom = on;
            return "bloom=" + bloom + " (keyword: " + key + ")";
        }
        // ---- god rays / light shafts ----
        if (k.contains("GODRAY") || k.contains("GOD_RAY") || k.contains("LIGHTSHAFT")
                || k.contains("LIGHT_RAY") || k.contains("SHAFT") || k.contains("VOLUMETRIC")
                || k.contains("SUNRAY") || k.contains("SUN_RAY")) {
            if (k.contains("STRENGTH") || k.contains("INTENSITY") || k.contains("WEIGHT")) {
                godrayStrength = Math.max(0.0f, f(v, godrayStrength));
                return "godray_strength=" + godrayStrength + " (keyword: " + key + ")";
            }
            godrays = on;
            return "godrays=" + godrays + " (keyword: " + key + ")";
        }
        // ---- clouds ----
        if (k.contains("CLOUD")) {
            if (k.contains("COVERAGE") || k.contains("DENSITY") || k.contains("AMOUNT")) {
                cloudCoverage = Math.max(0.0f, Math.min(1.0f, f(v, cloudCoverage)));
                return "cloud_coverage=" + cloudCoverage + " (keyword: " + key + ")";
            }
            if (k.contains("SPEED") || k.contains("DRIFT")) {
                cloudSpeed = Math.max(0.0f, f(v, cloudSpeed));
                return "cloud_speed=" + cloudSpeed + " (keyword: " + key + ")";
            }
            clouds = on;
            return "clouds=" + clouds + " (keyword: " + key + ")";
        }
        // ---- water (BEFORE generic FOG, so WATER_FOG_* lands here) ----
        if (k.contains("WATER")) {
            if (k.contains("WAVE") || k.contains("BUMP") || k.contains("NORMAL")) {
                waterWaveStrength = Math.max(0.0f, f(v, waterWaveStrength));
                return "water_wave_strength=" + waterWaveStrength + " (keyword: " + key + ")";
            }
            if (k.contains("REFLECT")) { waterReflection = on; return "water_reflection=" + waterReflection + " (keyword: " + key + ")"; }
            if (k.contains("REFRACT")) { waterRefraction = on; return "water_refraction=" + waterRefraction + " (keyword: " + key + ")"; }
            if (k.contains("FOAM")) { waterFoam = on; return "water_foam=" + waterFoam + " (keyword: " + key + ")"; }
            if (k.contains("FOG")) { waterFogMult = Math.max(0.0f, f(v, waterFogMult)); return "water_fog_mult=" + waterFogMult + " (keyword: " + key + ")"; }
            if (k.contains("TRANSPAREN") || k.contains("ALPHA") || k.contains("OPACIT")) {
                waterTransparency = Math.max(0.0f, Math.min(1.0f, f(v, waterTransparency)));
                return "water_transparency=" + waterTransparency + " (keyword: " + key + ")";
            }
            water = on;
            return "water=" + water + " (keyword: " + key + ")";
        }
        // ---- supersampling / AA ----
        if (k.contains("SSAA") || k.contains("SUPERSAMPLE")) {
            ssaa = Math.max(1, Math.min(4, i(v, ssaa)));
            return "ssaa=" + ssaa + " (keyword: " + key + ")";
        }
        if (k.contains("TAA") || k.contains("FXAA") || k.contains("MSAA")) {
            taa = on;
            return "taa=" + taa + " (keyword: " + key + ")";
        }
        // ---- SSAO / ambient occlusion ----
        if (k.contains("SSAO") || k.contains("AMBIENT") || k.contains("HBAO") || k.contains("_AO")) {
            if (k.contains("STRENGTH") || k.contains("INTENSITY")) {
                ssaoStrength = Math.max(0.0f, f(v, ssaoStrength));
                return "ssao_strength=" + ssaoStrength + " (keyword: " + key + ")";
            }
            if (k.contains("RADIUS") || k.contains("RANGE") || k.contains("DISTANCE")) {
                ssaoRadius = Math.max(0.05f, f(v, ssaoRadius));
                return "ssao_radius=" + ssaoRadius + " (keyword: " + key + ")";
            }
            ssao = on;
            return "ssao=" + ssao + " (keyword: " + key + ")";
        }
        // ---- particles ----
        if (k.contains("PARTICLE")) {
            if (k.contains("DENSITY") || k.contains("COUNT") || k.contains("AMOUNT")) {
                particleDensity = Math.max(0.0f, f(v, particleDensity));
                return "particle_density=" + particleDensity + " (keyword: " + key + ")";
            }
            particleGpu = on;
            return "particle_gpu=" + particleGpu + " (keyword: " + key + ")";
        }
        // ---- exposure / tonemap ----
        if (k.contains("EXPOSURE")) {
            exposure = Math.max(0.0f, f(v, exposure));
            return "exposure=" + exposure + " (keyword: " + key + ")";
        }
        // ---- fog (generic; WATER_FOG already claimed above) ----
        if (k.contains("FOG")) {
            engineImprovedFog = on;
            return "engineImprovedFog=" + engineImprovedFog + " (keyword: " + key + ")";
        }
        // ---- shadows: exe-side territory, note only ----
        if (k.contains("SHADOW")) {
            return "shadow param noted (" + key + "=" + (v.isEmpty() ? "on" : v)
                    + "; exe-side shadow options govern)";
        }
        // ---- vignette ----
        if (k.contains("VIGNETTE")) {
            vignette = on;
            return "vignette=" + vignette + " (keyword: " + key + ")";
        }
        // ---- noted-only families (no engine pass yet) ----
        if (k.contains("MOTION_BLUR") || k.contains("MOTIONBLUR") || k.contains("CHROMA")
                || k.contains("WSR") || k.contains("DITHER") || k.contains("SHARPEN")
                || k.contains("BORDER") || k.contains("TONEMAP")) {
            return key + " noted (keyword fallback: no engine effect for " + key + ")";
        }
        return key + " noted (keyword fallback: no engine effect for " + key + ")";
    }

    private static boolean bool(String v) {
        return "true".equalsIgnoreCase(v) || "1".equals(v) || "on".equalsIgnoreCase(v);
    }

    /** A bare GLSL define is "yes": empty/null counts as on; otherwise numeric > 0. */
    private static boolean onAt(String v) {
        if (v == null || v.trim().isEmpty()) return true;
        return dbl(v) > 0;
    }

    private static double dbl(String v) {
        try { return Double.parseDouble(v.trim()); } catch (Exception e) { return Double.NaN; }
    }

    private static int intAt(String v) {
        try { return (int) Float.parseFloat(v.trim()); } catch (Exception e) { return -99; }
    }

    private static float f(String v, float dflt) {
        try { return Float.parseFloat(v.trim()); } catch (Exception e) { return dflt; }
    }

    private static int i(String v, int dflt) {
        try { return Integer.parseInt(v.trim()); } catch (Exception e) { return dflt; }
    }

    @Override public String toString() {
        return "RenderSettings[godrays=" + godrays + "@" + godrayStrength
                + " bloom=" + bloom + "@" + bloomStrength
                + " water=" + water + "(wave=" + waterWaveStrength + ",transp=" + waterTransparency + ")"
                + " particles=" + particleDensity + " ssao=" + ssao + "@" + ssaoStrength
                + " clouds=" + clouds + "@" + cloudCoverage
                + " taa=" + taa + "@" + taaStrength
                + " pack=" + (shaderPack.isEmpty() ? "none" : shaderPack + "@" + shaderProfile) + "]";
    }
}