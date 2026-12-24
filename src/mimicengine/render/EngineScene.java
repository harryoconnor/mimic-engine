package mimicengine.render;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Random;

import mimicengine.Launch;

import static org.lwjgl.opengl.GL46C.*;

/**
 * The Not-A-Mimic-Engine production scene renderer: sky + sun disc, displaced
 * terrain with a lake, Complementary-grade water (noise normals from adopted
 * pack art, UNBOUND glitter, HZD GGX specular, foam, depth fog, transparency)
 * and additive GPU particles.
 *
 * <p>Everything is driven by {@link RenderSettings} so shader-pack values
 * funnelled in through {@link RenderSettings#applyPackValue} change the
 * scene directly. Validated standalone via {@link RenderTest} on RTX 5090
 * (GL 4.6, HDR RGBA16F chain, 6 frames, TAA convergence).
 *
 * <p>The caller owns the GL context and the {@link PostChain}; render order
 * is: {@code scene.renderFrame(post, time, jitterNdc)} then
 * {@code post.process(scene.godrayParams(time))}. The caller applies the
 * sub-pixel jitter (NDC units) to every vertex shader for TAA.
 */
public final class EngineScene implements AutoCloseable {

    // ------------------------------------------------------------------ GLSL

    /** Shared GLSL: terrain height, water waves, sky colour. */
    private static final String COMMON = """
            float terrainH(vec2 p) {
                float lake = smoothstep(-10.0, -22.0, p.y);
                float base = 1.6 + 1.1*sin(p.x*0.13)*cos(p.y*0.11)
                           + 0.6*sin(p.x*0.31+1.7)*sin(p.y*0.27)
                           + 0.25*sin(p.x*0.71)*cos(p.y*0.63+0.5);
                float bed = -1.7 + 0.4*sin(p.x*0.21)*sin(p.y*0.17);
                return mix(base, bed, lake);
            }
            float waveH(vec2 p, float t) {
                return 0.055*sin(p.x*1.3 + t*1.7)
                     + 0.045*sin(p.y*1.7 - t*1.3)
                     + 0.030*sin((p.x+p.y)*0.9 + t*2.3)
                     + 0.020*sin(length(p)*2.1 - t*2.9);
            }
            vec3 skyColor(vec3 rd, vec3 sunDir) {
                float h = clamp(rd.y, -1.0, 1.0);
                vec3 zenith = vec3(0.16, 0.30, 0.60);
                vec3 horizon = vec3(0.58, 0.66, 0.78);
                vec3 col = mix(horizon, zenith, clamp(h*1.4+0.08, 0.0, 1.0));
                if (h < 0.0) col = mix(col, vec3(0.42,0.48,0.55), clamp(-h*3.0, 0.0, 1.0));
                float sd = max(dot(rd, sunDir), 0.0);
                col += vec3(1.0,0.85,0.62) * pow(sd, 64.0) * 0.6;
                col += vec3(1.0,0.92,0.78) * smoothstep(0.99935, 0.99965, sd) * 40.0;
                return col;
            }
            """;

    private static final String SKY_VERT = """
            #version 460 core
            out vec2 vNdc;
            void main() {
                vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                vNdc = p * 2.0 - 1.0;
                gl_Position = vec4(vNdc, -1.0, 1.0);
            }
            """;

    private static final String SKY_FRAG = """
            #version 460 core
            in vec2 vNdc;
            out vec4 o;
            uniform vec3 uCamRight, uCamUp, uCamFwd, uCamPos, uSunDir;
            uniform float uTanHalf, uAspect, uTime, uCloudCoverage, uCloudSpeed;
            uniform int uClouds;
            uniform sampler2D uNoise;
            """ + COMMON + """
            void main() {
                vec3 rd = normalize(uCamFwd
                    + uCamRight * vNdc.x * uTanHalf * uAspect
                    + uCamUp * vNdc.y * uTanHalf);
                vec3 col = skyColor(rd, uSunDir);
                // ---- cloud layer (game renderClouds / pack CLOUD_QUALITY / CLOUD_STYLE) ----
                if (uClouds != 0 && rd.y > 0.015) {
                    float t = 90.0 / rd.y;
                    vec2 wp = uCamPos.xz + rd.xz * t;
                    vec2 cuv = wp * 0.0022
                             + vec2(uTime * 0.0035 * uCloudSpeed, uTime * 0.0011 * uCloudSpeed);
                    float n = texture(uNoise, cuv).g * 0.55
                            + texture(uNoise, cuv * 2.31 + 7.7).g * 0.30
                            + texture(uNoise, cuv * 5.7 - 3.1).g * 0.15;
                    float thr = 1.02 - uCloudCoverage * 0.85;
                    float d = smoothstep(thr, thr + 0.22, n);
                    float fade = smoothstep(0.015, 0.16, rd.y);
                    float sd = max(dot(rd, uSunDir), 0.0);
                    vec3 lit = mix(vec3(0.62, 0.66, 0.72), vec3(1.02, 1.0, 0.96),
                                   smoothstep(thr, thr + 0.3, n))
                             + vec3(1.0, 0.85, 0.62) * pow(sd, 6.0) * 0.30;
                    col = mix(col, lit, clamp(d * fade, 0.0, 1.0) * 0.92);
                }
                o = vec4(col, 1.0);
            }
            """;

    private static final String TERRAIN_VERT = """
            #version 460 core
            layout(location = 0) in vec2 aPos;
            uniform mat4 uViewProj;
            uniform vec2 uJitter;
            out vec3 vWorld;
            out vec3 vNormal;
            """ + COMMON + """
            void main() {
                vec2 p = aPos;
                float h = terrainH(p);
                float e = 0.15;
                vec3 n = normalize(vec3(
                    terrainH(p - vec2(e, 0.0)) - terrainH(p + vec2(e, 0.0)),
                    2.0 * e,
                    terrainH(p - vec2(0.0, e)) - terrainH(p + vec2(0.0, e))));
                vWorld = vec3(p.x, h, p.y);
                vNormal = n;
                vec4 cp = uViewProj * vec4(vWorld, 1.0);
                cp.xy += uJitter * cp.w;
                gl_Position = cp;
            }
            """;

    private static final String TERRAIN_FRAG = """
            #version 460 core
            in vec3 vWorld;
            in vec3 vNormal;
            out vec4 o;
            uniform vec3 uCamPos, uSunDir, uSunColor, uAmbient;
            """ + COMMON + """
            void main() {
                float h = vWorld.y;
                float slope = 1.0 - vNormal.y;
                vec3 grass = vec3(0.16, 0.34, 0.12);
                vec3 rock = vec3(0.38, 0.34, 0.30);
                vec3 snow = vec3(0.85, 0.88, 0.92);
                vec3 alb = mix(grass, rock, smoothstep(0.18, 0.45, slope));
                alb = mix(alb, snow, smoothstep(2.2, 3.0, h));
                if (h < 0.0) alb = mix(alb, vec3(0.10, 0.16, 0.18), clamp(-h, 0.0, 1.0));
                vec2 gg = abs(fract(vWorld.xz * 0.5) - 0.5) / max(fwidth(vWorld.xz * 0.5), vec2(1e-4));
                float line = 1.0 - min(min(gg.x, gg.y), 1.0);
                alb *= 1.0 - line * 0.15;
                float ndl = max(dot(vNormal, uSunDir), 0.0);
                vec3 lit = alb * (uSunColor * ndl + uAmbient);
                float dist = length(vWorld - uCamPos);
                float fog = 1.0 - exp(-dist * 0.010);
                lit = mix(lit, skyColor(normalize(vWorld - uCamPos), uSunDir), fog * 0.85);
                o = vec4(lit, 1.0);
            }
            """;

    private static final String WATER_VERT = """
            #version 460 core
            layout(location = 0) in vec2 aPos;
            uniform mat4 uViewProj;
            uniform vec2 uJitter;
            uniform float uTime, uWaveStrength;
            out vec3 vWorld;
            out vec3 vNormal;
            out float vShore;
            out float vWave;
            """ + COMMON + """
            void main() {
                vec2 p = aPos;
                float wr = waveH(p, uTime);
                float w0 = wr * uWaveStrength;
                float e = 0.12;
                vec3 n = normalize(vec3(
                    (waveH(p - vec2(e, 0.0), uTime) - wr) * uWaveStrength,
                    e,
                    (waveH(p - vec2(0.0, e), uTime) - wr) * uWaveStrength));
                vWorld = vec3(p.x, w0, p.y);
                vNormal = n;
                vShore = smoothstep(-0.45, 0.02, terrainH(p));
                vWave = w0;
                vec4 cp = uViewProj * vec4(vWorld, 1.0);
                cp.xy += uJitter * cp.w;
                gl_Position = cp;
            }
            """;

    /**
     * Water fragment — exact port of Complementary Reimagined's water.glsl
     * (WATER_STYLE >= 2 / UNBOUND glitter path):
     *  - 3-scale noise normals from the pack's noise.png art with the pack's
     *    weights (BUMP_MED 1.70 / SMALL 0.75 / BIG 2.00, big = 2 octaves),
     *    wind-drifted UVs, z-reconstruction sqrt(1-x^2-y^2), and the pack's
     *    lightmap damp (0.03*lm+0.01) on the reflection normal,
     *  - UNBOUND glitter: lightNormal = M2*(nMed + 0.5*nSml),
     *    hl = (max0(dot(lightNormal,L)) / max(dot(N,L), 0.17) * 1.1)^4,
     *    distance-blended: highlightMult = 0.24 * mix(hl, 1, blend),
     *  - HZD area-light GGX specular (ggx.glsl, smoothnessG=1.0),
     *    highlightColor = normalize(pow(lightColor, 0.37)) * (0.3+1.5*sv^2),
     *  - noise colouring: color.rgb = pow(color, 1 + noise),
     *  - depth-difference fog alpha (WATER_FOG_MULT),
     *  - bed foam with noise-modulated threshold (WATER_FOAM_I),
     *  - refraction bed distortion (WATER_REFRACTION_INTENSITY),
     *  - fresnel4 alpha ramp: color.a = mix(a, 1, fresnel^4).
     */
    private static final String WATER_FRAG = """
            #version 460 core
            in vec3 vWorld;
            in vec3 vNormal;
            in float vShore;
            in float vWave;
            out vec4 o;
            uniform vec3 uCamPos, uSunDir, uSunColor;
            uniform float uTransparency, uAbsorption, uFresnelPower, uTime;
            uniform float uBumpiness, uFoamI, uFogMult, uAlphaMult, uRefractionI;
            uniform float uFovScale;   // gbufferProjection[1][1] = 1/tan(fovY/2)
            uniform float uSunVis;     // clamp(SdotU + 0.0625, 0, 0.125) / 0.125
            uniform int uFoamOn;
            uniform sampler2D uNoise;   // adopted pack art: rg = normals, g/b = noise
            """ + COMMON + """
            // HZD area-light NdotH^2 approximation (verbatim port of ggx.glsl)
            float getNoHSquared(float radiusTan, float NoL, float NoV, float VoL) {
                float radiusCos = 1.0 / sqrt(1.0 + radiusTan * radiusTan);
                float RoL = 2.0 * NoL * NoV - VoL;
                if (RoL >= radiusCos) return 1.0;
                float rOverLengthT = radiusCos * radiusTan / sqrt(1.0 - RoL * RoL);
                float NoTr = rOverLengthT * (NoV - RoL * NoL);
                float VoTr = rOverLengthT * (2.0 * NoV * NoV - 1.0 - RoL * VoL);
                float triple = sqrt(clamp(1.0 - NoL * NoL - NoV * NoV - VoL * VoL
                                           + 2.0 * NoL * NoV * VoL, 0.0, 1.0));
                float NoBr = rOverLengthT * triple, VoBr = rOverLengthT * (2.0 * triple * NoV);
                float NoLVTr = NoL * radiusCos + NoV + NoTr;
                float VoLVTr = VoL * radiusCos + 1.0 + VoTr;
                float p = NoBr * VoLVTr, q = NoLVTr * NoLVTr, s = VoBr * NoLVTr;
                float xNum = q * (-0.5 * p + 0.25 * VoBr * NoLVTr);
                float xDenom = p * p + s * ((s - 2.0 * p))
                             + NoLVTr * ((NoL * radiusCos + NoV) * VoLVTr * VoLVTr
                               + q * (-0.5 * (VoLVTr + VoL * radiusCos) - 0.5));
                float twoX1 = 2.0 * xNum / (xDenom * xDenom + xNum * xNum);
                float sinTheta = twoX1 * xDenom;
                float cosTheta = 1.0 - twoX1 * xNum;
                NoTr = cosTheta * NoTr + sinTheta * NoBr;
                VoTr = cosTheta * VoTr + sinTheta * VoBr;
                float newNoL = NoL * radiusCos + NoTr;
                float newVoL = VoL * radiusCos + VoTr;
                float NoH = NoV + newNoL;
                float HoH = 2.0 * newVoL + 2.0;
                return clamp(NoH * NoH / HoH, 0.0, 1.0);
            }
            // sqrt3 (commonFunctions.glsl): 1 - (1-x)^8
            float sqrt3(float x) { x = 1.0 - x; x *= x; x *= x; x *= x; return 1.0 - x; }
            void main() {
                vec3 V = normalize(uCamPos - vWorld);
                vec3 L = normalize(uSunDir);
                vec3 N0 = normalize(vNormal);
                float dist = length(vWorld - uCamPos);

                // fresnel from the GEOMETRIC normal (pack computes it pre-perturbation)
                float ndv0 = clamp(dot(N0, V), 0.0, 1.0);
                float fres = 0.02 + 0.98 * pow(1.0 - ndv0, uFresnelPower);
                float fres2 = fres * fres, fres4 = fres2 * fres2;

                // ---- Complementary normal pipeline (exact port) ----
                vec2 waterPos = 0.032 * (vWorld.xz + vec2(vWorld.y * 2.0, 0.0));
                vec2 wind = vec2(0.0, -uTime * 1.10 * 0.018 * 2.5); // SPEED_MULT 1.10, wind *2.5
                vec2 waterPosM = waterPos * 2.5;                    // SIZE_MULT 100, then *2.5
                vec2 nMed = texture(uNoise, waterPosM + wind).rg - 0.5;
                vec2 nSml = texture(uNoise, waterPosM * 4.0 - 2.0 * wind).rg - 0.5;
                vec2 nBig = texture(uNoise, waterPosM * 0.25 - 0.5 * wind).rg - 0.5
                           + texture(uNoise, waterPosM * 0.05 - 0.05 * wind).rg - 0.5;
                // reflection normal: pack bump weights, fresnel falloff, lm damp (0.03*lm+0.01)
                const float BUMP_MED = 1.70, BUMP_SMALL = 0.75, BUMP_BIG = 2.00;
                vec2 nMap = nMed * BUMP_MED + nSml * BUMP_SMALL + nBig * BUMP_BIG;
                nMap *= 6.0 * (1.0 - 0.7 * fres) * uBumpiness * 0.04;
                nMap = clamp(nMap, vec2(-0.95), vec2(0.95));
                float nZ = sqrt(1.0 - dot(nMap, nMap));   // tangent-space z reconstruction
                vec3 N = normalize(N0 + vec3(nMap.x, 0.0, nMap.y) * nZ);

                // ---- reflection (sky) ----
                vec3 R = reflect(-V, N);
                R.y = abs(R.y);
                vec3 refl = skyColor(R, uSunDir);

                // ---- refraction: bed with noise distortion ----
                vec2 refrOff = (texture(uNoise, waterPos * 1.5 + wind).rg - 0.5) * 0.5 * uRefractionI;
                float depth = max(0.0, -terrainH(vWorld.xz + refrOff));
                vec3 deep = vec3(0.012, 0.05, 0.10);
                vec3 shallow = vec3(0.08, 0.30, 0.36);
                vec3 body = mix(shallow, deep, 1.0 - exp(-depth * (1.0 + uAbsorption * 4.0)));
                vec3 bedCol = vec3(0.30, 0.28, 0.22) * exp(-depth * uAbsorption * 3.0);
                vec3 refr = mix(body, bedCol, exp(-depth * 2.5));

                // ---- noise colouring (pow(color, 1 + noise)) ----
                float nz = (texture(uNoise, (waterPos + wind) * 0.25).g - 0.5) * 0.25;
                refr = pow(max(refr, vec3(0.0)), vec3(1.0 + nz));

                // ---- UNBOUND sun glitter + GGX specular (exact port) ----
                // Smooth light normal from med + 0.5*small, M2 capped at 1.0
                const float M2 = min(BUMP_MED * BUMP_SMALL * 1.25 * 0.65, 1.0);
                vec2 lightNormalP = clamp(M2 * (nMed + 0.5 * nSml), vec2(-0.99), vec2(0.99));
                vec3 lightNormal = normalize(vec3(lightNormalP.x,
                        sqrt(1.0 - dot(lightNormalP, lightNormalP)), lightNormalP.y));
                float hl = max(dot(lightNormal, L), 0.0) / max(dot(N, L), 0.17);
                hl = pow(hl * 1.1, 4.0);
                float highlightBlend = 1.0 - min(1.0, uFovScale * 20.0 / max(dist, 1.0));
                float highlightMult = 0.24 * mix(hl, 1.0, highlightBlend);

                // GGX (ggx.glsl): water smoothnessG = 1.0 -> roughness = 0.35^4
                float roughness = 0.35 * 0.35; roughness = roughness * roughness;
                vec3 halfVec = normalize(L + V);
                float dotLH = clamp(dot(halfVec, L), 0.0, 1.0);
                float NoL = max(dot(N, L), 0.0);
                float NoV = dot(N, V);
                float VoL = dot(V, L);
                float NoHSq = getNoHSquared(0.01, NoL, NoV, VoL);
                float denom = NoHSq * roughness - NoHSq + 1.0;
                float D = roughness / (3.14159265 * denom * denom);
                float F = exp2((-5.55473 * dotLH - 6.98316) * dotLH) * 0.95 + 0.05;
                float NoLmax0M = sqrt3(NoL * NoL);
                float specular = max(NoLmax0M * D * F / max(dotLH * dotLH, 1e-4), 0.0);
                specular = specular / (0.125 * specular + 1.0);
                float sunVis2 = uSunVis * uSunVis;
                vec3 highlightColor = normalize(pow(max(uSunColor, vec3(0.01)), vec3(0.37)))
                                     * (0.3 + 1.5 * sunVis2);
                vec3 spec = specular * highlightMult * highlightColor;

                // ---- foam (noise-modulated shore threshold) ----
                float foam = 0.0;
                if (uFoamOn != 0) {
                    float foamNoise = texture(uNoise, waterPos * 4.0 + wind * 0.5).g;
                    float shoreFoam = (1.0 - smoothstep(0.0, 0.5, depth))
                                    * smoothstep(0.25, 0.85, foamNoise + vShore * 0.4 + vWave * 6.0);
                    float crestFoam = smoothstep(0.10, 0.16, vWave) * 0.3 * foamNoise;
                    foam = clamp((shoreFoam * 0.8 + crestFoam) * uFoamI, 0.0, 1.0);
                }

                vec3 col = mix(refr, refl, clamp(fres, 0.0, 1.0)) + spec + vec3(0.9, 0.95, 1.05) * foam;

                // ---- distance fog ----
                float fog = 1.0 - exp(-dist * 0.010);
                col = mix(col, skyColor(normalize(vWorld - uCamPos), uSunDir), fog * 0.85);

                // ---- depth-difference fog alpha (WATER_FOG_MULT) ----
                float lViewPos = dist;
                float lViewPosBed = length(vec3(vWorld.x, terrainH(vWorld.xz), vWorld.z) - uCamPos);
                float lViewPosDif = (lViewPos - lViewPosBed) * uFogMult;
                float waterFog = max(1.0 - exp(lViewPosDif * 0.075), 0.0);

                float alpha = clamp(mix(uTransparency, 1.0, fres), 0.0, 1.0);
                alpha *= 0.25 + 0.75 * waterFog;
                alpha = mix(alpha, 1.0, fres4);
                alpha = clamp(alpha * uAlphaMult + foam * 0.9, 0.0, 1.0);
                o = vec4(col, alpha);
            }
            """;

    private static final String PARTICLE_VERT = """
            #version 460 core
            layout(location = 0) in vec2 aCorner;
            layout(location = 1) in vec3 aOffset;
            layout(location = 2) in float aSeed;
            uniform mat4 uViewProj;
            uniform vec3 uCamRight, uCamUp;
            uniform vec2 uJitter;
            uniform float uTime;
            uniform float uDrift;    // particle_gpu: 1 = animated instanced drift, 0 = static sprites
            out vec2 vUv;
            out vec3 vColor;
            void main() {
                vec3 wp = aOffset;
                wp.x += sin(uTime * 0.7 + aSeed * 17.0) * 0.9 * uDrift;
                wp.y += sin(uTime * 0.5 + aSeed * 29.0) * 0.6 * uDrift;
                wp.z += cos(uTime * 0.6 + aSeed * 23.0) * 0.9 * uDrift;
                float size = 0.09 + 0.16 * fract(aSeed * 7.13);
                vec3 pos = wp + uCamRight * aCorner.x * size + uCamUp * aCorner.y * size;
                vec4 cp = uViewProj * vec4(pos, 1.0);
                cp.xy += uJitter * cp.w;
                gl_Position = cp;
                vUv = aCorner * 0.5 + 0.5;
                float warm = fract(aSeed * 3.7);
                vColor = mix(vec3(1.0, 0.75, 0.35), vec3(0.55, 0.80, 1.0), warm) * 2.2;
            }
            """;

    private static final String PARTICLE_FRAG = """
            #version 460 core
            in vec2 vUv;
            in vec3 vColor;
            out vec4 o;
            void main() {
                float d = length(vUv - 0.5);
                float a = smoothstep(0.5, 0.05, d);
                o = vec4(vColor * a, a);
            }
            """;

    // ------------------------------------------------------------------ scene

    private final RenderSettings s;
    private final int w, h;

    private final GLUtil.Program skyProg, terrainProg, waterProg, particleProg;
    private final int terrainVao, terrainCount;
    private final int waterVao, waterCount;
    private final int particleVao, particleCount;
    private final int triVao;
    /** Adopted pack art (Complementary noise.png) or procedural fallback. */
    private final int noiseTex;

    // camera
    private final float[] eye = {0.0f, 8.0f, 24.0f};
    private final float[] target = {0.0f, -0.5f, -16.0f};
    private final float[] up = {0.0f, 1.0f, 0.0f};
    private final float[] sunDir;
    private final float fovY = (float) Math.toRadians(62.0);

    private float[] view, viewProj;
    private float[] camRight, camUp, camFwd;

    /**
     * @param w, h       render size (pixels)
     * @param settings   effect settings (water/godray/particle/TAA knobs)
     * @param noiseArt   adopted pack art path (nullable; see {@link #resolveNoiseArt})
     */
    public EngineScene(int w, int h, RenderSettings settings, Path noiseArt) {
        this.w = w;
        this.h = h;
        this.s = settings;
        sunDir = GLUtil.norm3(new float[]{-0.45f, 0.24f, -1.0f});

        skyProg = new GLUtil.Program("sky", SKY_VERT, SKY_FRAG);
        terrainProg = new GLUtil.Program("terrain", TERRAIN_VERT, TERRAIN_FRAG);
        waterProg = new GLUtil.Program("water", WATER_VERT, WATER_FRAG);
        particleProg = new GLUtil.Program("particle", PARTICLE_VERT, PARTICLE_FRAG);

        // grid mesh (xz pairs), shared xz layout for terrain + water
        int seg = 192, range = 80;
        float[] xz = new float[(seg + 1) * (seg + 1) * 2];
        int vi = 0;
        for (int iz = 0; iz <= seg; iz++) {
            for (int ix = 0; ix <= seg; ix++) {
                xz[vi++] = -range + (2.0f * range) * ix / seg;
                xz[vi++] = -range + (2.0f * range) * iz / seg;
            }
        }
        int[] idx = new int[seg * seg * 6];
        int ii = 0;
        for (int iz = 0; iz < seg; iz++) {
            for (int ix = 0; ix < seg; ix++) {
                int a = iz * (seg + 1) + ix;
                int b = a + 1;
                int c = a + seg + 1;
                int d = c + 1;
                idx[ii++] = a; idx[ii++] = c; idx[ii++] = b;
                idx[ii++] = b; idx[ii++] = c; idx[ii++] = d;
            }
        }
        terrainCount = idx.length;
        waterCount = idx.length;

        terrainVao = buildMeshVao(xz, idx);
        waterVao = buildMeshVao(xz, idx);
        noiseTex = loadNoiseTexture(noiseArt);
        waterProg.setSampler("uNoise", 0);
        skyProg.setSampler("uNoise", 0);

        // particles: per-attribute buffers so the divisors are unambiguous
        // (an ELEMENT_ARRAY_BUFFER bound in a VAO would otherwise steal
        // glVertexAttribPointer(2)'s offset/stride interpretation)
        int pc = 420;
        particleCount = pc;
        // TRIANGLE_STRIP quad order: v0,v1,v2 = lower-left tri, v1,v2,v3 =
        // upper-right tri. (BL,BR,TR,TL instead would overlap the right half
        // and leave the left wedge {(0,0),(0,1),(0.5,0.5)} uncovered -> the
        // "Pac-Man" notch.)
        float[] corners = {-1, -1, 1, -1, -1, 1, 1, 1};
        Random rnd = new Random(12345);
        float[] offs = new float[pc * 3];
        float[] seeds = new float[pc];
        for (int i = 0; i < pc; i++) {
            offs[i * 3 + 0] = -40 + rnd.nextFloat() * 80;
            // keep particles above the terrain crests (max hill height ~2.5)
            // so depth clipping never slices the billboard sprites
            offs[i * 3 + 1] = 3.2f + rnd.nextFloat() * 8.0f;
            offs[i * 3 + 2] = -45 + rnd.nextFloat() * 70;
            seeds[i] = rnd.nextFloat() * 100.0f;
        }
        particleVao = glGenVertexArrays();
        glBindVertexArray(particleVao);
        int cornerBuf = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, cornerBuf);
        glBufferData(GL_ARRAY_BUFFER, corners, GL_STATIC_DRAW);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0);
        glEnableVertexAttribArray(0);
        glVertexAttribDivisor(0, 0);
        int offBuf = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, offBuf);
        glBufferData(GL_ARRAY_BUFFER, offs, GL_STATIC_DRAW);
        glVertexAttribPointer(1, 3, GL_FLOAT, false, 12, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribDivisor(1, 1);
        int seedBuf = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, seedBuf);
        glBufferData(GL_ARRAY_BUFFER, seeds, GL_STATIC_DRAW);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, 4, 0);
        glEnableVertexAttribArray(2);
        glVertexAttribDivisor(2, 1);
        glBindVertexArray(0);

        triVao = glGenVertexArrays(); // empty VAO for fullscreen triangles
        updateCamera();
    }

    /**
     * Locate the noise art to adopt. Order: explicit path, then the
     * {@code mimic.render.noise} system property, then common in-game
     * locations under gameDir, then the standalone dev default.
     */
    public static Path resolveNoiseArt(Path gameDir, Path explicit) {
        if (explicit != null && Files.isRegularFile(explicit)) return explicit;
        String p = System.getProperty("mimic.render.noise");
        if (p != null && !p.isEmpty()) {
            Path pp = Paths.get(p);
            if (Files.isRegularFile(pp)) return pp;
        }
        if (gameDir != null) {
            try (java.util.stream.Stream<Path> st = Files.list(gameDir.resolve("shaderpacks"))) {
                java.util.Optional<Path> hit = st
                        .filter(Files::isDirectory)
                        .map(d -> d.resolve("shaders/lib/textures/noise.png"))
                        .filter(Files::isRegularFile)
                        .findFirst();
                if (hit.isPresent()) return hit.get();
            } catch (Exception ignored) { /* no shaderpacks dir */ }
            Path engineNoise = gameDir.resolve(Launch.MOD_ID).resolve("noise.png");
            if (Files.isRegularFile(engineNoise)) return engineNoise;
            Path legacyNoise = gameDir.resolve(Launch.ENGINE_DIR).resolve("noise.png");   // (the pre-rename folder: still honoured)
            if (Files.isRegularFile(legacyNoise)) return legacyNoise;
        }
        return Paths.get("build/shaderpacks/comp/shaders/lib/textures/noise.png");
    }

    /**
     * Adopt the shader pack's own noise art (Complementary's noisetex:
     * rg = normal perturbations, g/b = noise/height). Falls back to a
     * procedural tileable value-noise texture when the pack is absent
     * (in-game without shader packs installed).
     */
    private static int loadNoiseTexture(Path explicit) {
        Path p = resolveNoiseArt(null, explicit);
        if (p == null) p = Paths.get("build/shaderpacks/comp/shaders/lib/textures/noise.png");
        try {
            File f = p.toFile();
            if (f.isFile()) {
                BufferedImage img = javax.imageio.ImageIO.read(f);
                System.out.println("[MimicRender] adopted pack noise art: " + f
                        + " (" + img.getWidth() + "x" + img.getHeight() + ")");
                return GLUtil.createTextureFromImage(img, true);
            }
        } catch (Exception e) {
            System.err.println("[MimicRender] noise art load failed: " + e);
        }
        System.out.println("[MimicRender] noise art not found — procedural fallback");
        return buildFallbackNoise();
    }

    /** 3-octave tileable value noise, RG/B channels decorrelated. */
    private static int buildFallbackNoise() {
        final int N = 256;
        Random r = new Random(777);
        float[][] ch = new float[3][N * N];
        for (int c = 0; c < 3; c++) {
            float[] out = ch[c];
            for (int o = 0; o < 3; o++) {
                int freq = 4 << o;
                float amp = 1.0f / (1 << o);
                float[] g = new float[freq * freq];
                for (int k = 0; k < g.length; k++) g[k] = r.nextFloat();
                for (int y = 0; y < N; y++) {
                    for (int x = 0; x < N; x++) {
                        float fx = x / (float) N * freq, fy = y / (float) N * freq;
                        int x0 = (int) fx, y0 = (int) fy;
                        float tx = fx - x0, ty = fy - y0;
                        tx = tx * tx * (3 - 2 * tx);
                        ty = ty * ty * (3 - 2 * ty);
                        int x1 = (x0 + 1) % freq, y1 = (y0 + 1) % freq;
                        float v00 = g[y0 * freq + x0], v10 = g[y0 * freq + x1];
                        float v01 = g[y1 * freq + x0], v11 = g[y1 * freq + x1];
                        out[y * N + x] += amp * ((v00 * (1 - tx) + v10 * tx) * (1 - ty)
                                + (v01 * (1 - tx) + v11 * tx) * ty);
                    }
                }
            }
            float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE;
            for (float v : out) { mn = Math.min(mn, v); mx = Math.max(mx, v); }
            for (int k = 0; k < out.length; k++) out[k] = (out[k] - mn) / (mx - mn);
        }
        ByteBuffer buf = ByteBuffer.allocateDirect(N * N * 4);
        for (int i = 0; i < N * N; i++) {
            buf.put((byte) (ch[0][i] * 255)).put((byte) (ch[1][i] * 255))
               .put((byte) (ch[2][i] * 255)).put((byte) 255);
        }
        buf.flip();
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, N, N, 0, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        glBindTexture(GL_TEXTURE_2D, 0);
        return tex;
    }

    private static int buildMeshVao(float[] xz, int[] idx) {
        int vao = glGenVertexArrays();
        glBindVertexArray(vao);
        int vbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, xz, GL_STATIC_DRAW);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0);
        glEnableVertexAttribArray(0);
        int ib = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ib);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, idx, GL_STATIC_DRAW);
        glBindVertexArray(0);
        return vao;
    }

    // ------------------------------------------------------------------ camera

    public void updateCamera() {
        view = GLUtil.lookAt(eye, target, up);
        viewProj = GLUtil.multiply(
                GLUtil.perspective(fovY, (float) w / h, 0.1f, 500.0f),
                view);
        camFwd = GLUtil.norm3(GLUtil.sub3(target, eye));
        camRight = GLUtil.norm3(GLUtil.cross3(camFwd, up));
        camUp = GLUtil.cross3(camRight, camFwd);
    }

    /** Vertical FOV in radians. */
    public float fovY() { return fovY; }

    /** Normalised sun direction (world space). */
    public float[] sunDir() { return sunDir; }

    public int width() { return w; }

    public int height() { return h; }

    /**
     * Scene-aware god ray parameters: sun direction rotated into view
     * space plus the Complementary sun-visibility factor
     * (vlTime = clamp((SdotU - 0.05) / 0.15, 0, 1), SdotU = sunDir.y).
     */
    public PostChain.GodrayParams godrayParams(float time) {
        float[] sd = sunDir;
        float[] sv = new float[3];
        // rotate by view mat3 (column-major: rows live at 0,4,8 / 1,5,9 / 2,6,10)
        for (int i = 0; i < 3; i++) {
            sv[i] = view[i] * sd[0] + view[4 + i] * sd[1] + view[8 + i] * sd[2];
        }
        float sunVis = Math.max(0.0f, Math.min(1.0f, (sd[1] - 0.05f) / 0.15f));
        return new PostChain.GodrayParams(
                sv,
                new float[]{1.0f, 0.92f, 0.78f},
                (float) Math.tan(fovY * 0.5),
                (float) w / h,
                0.1f, 500.0f,
                s.godrayMaxDistance,
                sunVis,
                time);
    }

    /** Sun position in screen space (0..1, y-up). */
    public float[] sunScreenUv() {
        float[] sw = new float[]{
                eye[0] + sunDir[0] * 400, eye[1] + sunDir[1] * 400, eye[2] + sunDir[2] * 400};
        float[] clip = GLUtil.transform(viewProj, sw[0], sw[1], sw[2]);
        float iw = Math.abs(clip[3]) < 1e-5f ? 1e-5f : clip[3];
        return new float[]{clip[0] / iw * 0.5f + 0.5f, clip[1] / iw * 0.5f + 0.5f};
    }

    // ------------------------------------------------------------------ frame

    /**
     * Draw the full scene into the post chain's scene FBO.
     *
     * @param post       the chain whose {@code beginScene} we honour
     * @param time       animation time (seconds)
     * @param jitterNdc  TAA sub-pixel jitter in NDC units (x, y)
     */
    public void renderFrame(PostChain post, float time, float[] jitterNdc) {
        float tanHalf = (float) Math.tan(fovY * 0.5);
        float aspect = (float) w / h;
        post.beginScene(0, 0, 0);

        // sky (no depth)
        glDisable(GL_DEPTH_TEST);
        skyProg.use();
        skyProg.set("uCamRight", camRight);
        skyProg.set("uCamUp", camUp);
        skyProg.set("uCamFwd", camFwd);
        skyProg.set("uSunDir", sunDir);
        skyProg.set("uTanHalf", tanHalf);
        skyProg.set("uAspect", aspect);
        skyProg.set("uCamPos", eye);
        skyProg.set("uTime", time);
        skyProg.set("uClouds", s.clouds ? 1 : 0);
        skyProg.set("uCloudCoverage", s.cloudCoverage);
        skyProg.set("uCloudSpeed", s.cloudSpeed);
        // cloud fbm samples the adopted pack noise art on unit 0
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, noiseTex);
        glBindVertexArray(triVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);

        glEnable(GL_DEPTH_TEST);

        // terrain
        terrainProg.use();
        terrainProg.set("uViewProj", viewProj);
        terrainProg.set("uJitter", jitterNdc[0], jitterNdc[1]);
        terrainProg.set("uCamPos", eye);
        terrainProg.set("uSunDir", sunDir);
        terrainProg.set("uSunColor", 2.6f, 2.2f, 1.7f);
        terrainProg.set("uAmbient", 0.30f, 0.38f, 0.52f);
        glBindVertexArray(terrainVao);
        glDrawElements(GL_TRIANGLES, terrainCount, GL_UNSIGNED_INT, 0L);

        // water (alpha blended, depth write off)
        if (s.water) {
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            waterProg.use();
            waterProg.set("uViewProj", viewProj);
            waterProg.set("uJitter", jitterNdc[0], jitterNdc[1]);
            waterProg.set("uTime", time);
            waterProg.set("uWaveStrength", s.waterWaveStrength);
            waterProg.set("uCamPos", eye);
            waterProg.set("uSunDir", sunDir);
            waterProg.set("uSunColor", 2.6f, 2.2f, 1.7f);
            waterProg.set("uTransparency", s.waterTransparency);
            waterProg.set("uAbsorption", s.waterAbsorption);
            waterProg.set("uFresnelPower", s.waterFresnelPower);
            waterProg.set("uFoamOn", s.waterFoam ? 1 : 0);
            // Complementary port uniforms (pack-configurable)
            waterProg.set("uBumpiness", s.waterBumpiness);
            waterProg.set("uFoamI", s.waterFoamI);
            waterProg.set("uFogMult", s.waterFogMult);
            waterProg.set("uAlphaMult", s.waterAlphaMult);
            waterProg.set("uRefractionI", s.waterRefractionIntensity);
            // UNBOUND glitter distance blend + highlightColor sun visibility
            waterProg.set("uFovScale", 1.0f / (float) Math.tan(fovY * 0.5));
            waterProg.set("uSunVis",
                    Math.max(0.0f, Math.min(0.125f, sunDir[1] + 0.0625f)) / 0.125f);
            // adopted pack art on unit 0 (uNoise sampler points there)
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, noiseTex);
            glBindVertexArray(waterVao);
            glDrawElements(GL_TRIANGLES, waterCount, GL_UNSIGNED_INT, 0L);
            glDepthMask(true);
            glDisable(GL_BLEND);
        }

        // particles (additive), count scaled by settings density
        int pcDraw = Math.max(1, (int) (particleCount * s.particleDensity));
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE);
        glDepthMask(false);
        particleProg.use();
        particleProg.set("uViewProj", viewProj);
        particleProg.set("uCamRight", camRight);
        particleProg.set("uCamUp", camUp);
        particleProg.set("uJitter", jitterNdc[0], jitterNdc[1]);
        particleProg.set("uTime", time);
        particleProg.set("uDrift", s.particleGpu ? 1.0f : 0.0f);
        glBindVertexArray(particleVao);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, pcDraw);
        glDepthMask(true);
        glDisable(GL_BLEND);
    }

    @Override public void close() {
        skyProg.destroy();
        terrainProg.destroy();
        waterProg.destroy();
        particleProg.destroy();
        glDeleteVertexArrays(terrainVao);
        glDeleteVertexArrays(waterVao);
        glDeleteVertexArrays(particleVao);
        glDeleteVertexArrays(triVao);
        glDeleteTextures(noiseTex);
    }
}