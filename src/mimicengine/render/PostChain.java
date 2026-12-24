package mimicengine.render;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import static org.lwjgl.opengl.GL46C.*;

/**
 * The Not-A-Mimic-Engine post-processing chain:
 *
 * <pre>
 * scene FBO (RGBA16F + depth, ssaa-scaled sw x sh)
 *   |-> SSAO: depth-based ambient occlusion           -> aoFbo (sw x sh)
 *   |-> godray ray march (depth-occluded, scene-gated) -> god rays (half res)
 *   |-> bloom chain (half res, N x separable Gaussian) -> bloom
 *   |-> composite: scene * AO + godrays + bloom * exposure (linear HDR, taaInFbo)
 *   |-> TAA: mix(current, history, keep) ping-pong histA/histB (sw x sh)
 *   |-> display: box-downsample to w x h + ACES + vignette -> outFbo -> blit
 * </pre>
 *
 * The caller applies sub-pixel jitter to its projection matrix; TAA only
 * blends against the previous frame's linear output.
 *
 * <p>0.1.15: with a {@link ShaderPack}, the display stage is replaced by the
 * pack's own final pass - Stage A renders the engine's tonemapped image (no
 * vignette) into packFinalIn, Stage B runs the pack's {@code final.glsl}
 * through a fixed-function vertex shim into packFinalOut, Stage C blits to the
 * screen. Without a pack (or when the pack's program fails to build) the
 * legacy display path stands.
 */
public final class PostChain implements AutoCloseable {

    // Fullscreen triangle: covers clip space, vUv in 0..1 across the screen.
    private static final String FS_QUAD_VERT = """
            #version 460 core
            out vec2 vUv;
            void main() {
                vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                vUv = p;
                gl_Position = vec4(p * 2.0 - 1.0, -1.0, 1.0);
            }
            """;

    private static final String BRIGHT_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uScene;
            uniform float uThreshold, uKnee;
            void main() {
                vec3 c = texture(uScene, vUv).rgb;
                float l = max(c.r, max(c.g, c.b));
                float w = clamp((l - uThreshold + uKnee) / (2.0 * uKnee + 1e-4), 0.0, 1.0);
                w = w * w * max(l - uThreshold, 0.0) / max(l, 1e-4);
                o = vec4(c * w, 1.0);
            }
            """;

    private static final String BLUR_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uSource;
            uniform vec2 uDirection;   // texel-scaled step
            void main() {
                // 9-tap Gaussian, sigma ~2
                vec3 sum = texture(uSource, vUv).rgb * 0.204164;
                sum += (texture(uSource, vUv + uDirection * 1.3846153846).rgb
                      + texture(uSource, vUv - uDirection * 1.3846153846).rgb) * 0.3040054945;
                sum += (texture(uSource, vUv + uDirection * 3.2307692308).rgb
                      + texture(uSource, vUv - uDirection * 3.2307692308).rgb) * 0.0939130435;
                o = vec4(sum, 1.0);
            }
            """;

    /**
     * Scene-aware volumetric light shafts (port of Complementary's
     * volumetricLight.glsl): view-space ray march with
     *  - exponentially distributed samples (sampleDistribution ~2.0),
     *  - fog-curve slice weights (fogCurve ~0.9),
     *  - Henyey-Greenstein forward-scattering phase,
     *  - occlusion against the scene DEPTH buffer (LIGHTSHAFT_BEHAVIOUR=1),
     *  - sun-visibility modulation (SdotU-based vlTime factor).
     */
    private static final String GODRAY_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uDepth, uScene;
            uniform vec3 uSunDirView, uSunColor;
            uniform float uTanHalf, uAspect, uNear, uFar, uMaxDistance;
            uniform float uSunVisibility, uFogCurve, uIntensity, uExposure, uTime;
            uniform float uWeight, uDistExp, uThreshold;
            uniform int uSamples;
            float linDepth(float d) {
                float z = d * 2.0 - 1.0;
                return 2.0 * uNear * uFar / max(uFar + uNear - z * (uFar - uNear), 1e-4);
            }
            float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
            void main() {
                vec2 ndc = vUv * 2.0 - 1.0;
                vec3 rd = normalize(vec3(ndc.x * uTanHalf * uAspect, ndc.y * uTanHalf, -1.0));
                float sceneDist = linDepth(texture(uDepth, vUv).r);
                float rayEnd = min(sceneDist, uMaxDistance);
                float cosSun = dot(rd, uSunDirView);
                float g = 0.62;
                float phase = (1.0 - g * g) / pow(1.0 + g * g - 2.0 * g * cosSun, 1.5) * 0.0796;
                float dither = hash(vUv * 917.0 + fract(uTime));
                vec3 acc = vec3(0.0);
                float lastW = 0.0;
                for (int i = 0; i < 128; i++) {
                    if (i >= uSamples) break;
                    float t = (float(i) + dither) / float(uSamples);
                    float dist = pow(t, uDistExp) * rayEnd;
                    vec3 P = rd * dist;
                    vec2 suv = P.xy / (-P.z * vec2(uTanHalf * uAspect, uTanHalf)) * 0.5 + 0.5;
                    float inBounds = step(0.0, suv.x) * step(suv.x, 1.0)
                                   * step(0.0, suv.y) * step(suv.y, 1.0);
                    float linS = mix(uFar, linDepth(texture(uDepth, clamp(suv, vec2(0.0), vec2(1.0))).r), inBounds);
                    float occ = step(dist, linS);          // scene-aware occlusion
                    float wNext = pow(clamp(dist / uMaxDistance, 0.0, 1.0), uFogCurve);
                    float slice = max(wNext - lastW, 0.0);
                    lastW = wNext;
                    acc += uSunColor * occ * slice * phase;
                }
                // scene-luminance gate: shafts shine through bright pixels, dim over dark geometry
                vec3 sc = texture(uScene, vUv).rgb;
                float lum = max(max(sc.r, sc.g), sc.b);
                float gate = clamp(lum / max(uThreshold, 1e-4), 0.0, 1.0);
                o = vec4(acc * uSunVisibility * uIntensity * uExposure * uWeight * gate, 1.0);
            }
            """;

    /**
     * Depth-based SSAO (the effect the engine lacked; fed by pack
     * SSAO_QUALI_DEFINE, the game's "ao" option and the menu): reconstruct
     * view positions from the depth buffer, sample a 16-tap hemisphere
     * kernel rotated per-pixel, darken by occlusion. Sky (depth = 1.0) is
     * left untouched.
     */
    private static final String SSAO_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uDepth;
            uniform mat4 uProj;
            uniform vec3 uKernel[16];
            uniform vec2 uTexel;
            uniform float uTanHalf, uAspect, uNear, uFar, uRadius, uBias, uTime;
            float linDepth(float d) {
                float z = d * 2.0 - 1.0;
                return 2.0 * uNear * uFar / max(uFar + uNear - z * (uFar - uNear), 1e-4);
            }
            float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
            vec3 viewPos(vec2 uv) {
                vec2 ndc = uv * 2.0 - 1.0;
                vec3 rd = normalize(vec3(ndc.x * uTanHalf * uAspect, ndc.y * uTanHalf, -1.0));
                float d = linDepth(texture(uDepth, uv).r);
                return rd * (d / max(-rd.z, 1e-4));
            }
            mat3 rotAround(vec3 a, float ang) {
                float s = sin(ang), c = cos(ang), t = 1.0 - c;
                return mat3(
                    c + t * a.x * a.x,        t * a.x * a.y + s * a.z,  t * a.x * a.z - s * a.y,
                    t * a.x * a.y - s * a.z,  c + t * a.y * a.y,        t * a.y * a.z + s * a.x,
                    t * a.x * a.z + s * a.y,  t * a.y * a.z - s * a.x,  c + t * a.z * a.z);
            }
            void main() {
                if (texture(uDepth, vUv).r >= 0.99999) { o = vec4(1.0); return; }
                vec3 P = viewPos(vUv);
                vec3 Px = viewPos(vUv + vec2(uTexel.x, 0.0));
                vec3 Py = viewPos(vUv + vec2(0.0, uTexel.y));
                vec3 N = normalize(cross(Px - P, Py - P));
                if (dot(N, -P) < 0.0) N = -N;
                mat3 rot = rotAround(N, hash(vUv * 331.0 + fract(uTime)) * 6.2831853);
                float occ = 0.0;
                for (int k = 0; k < 16; k++) {
                    vec3 sp = P + (rot * uKernel[k]) * uRadius;
                    vec4 pr = uProj * vec4(sp, 1.0);
                    vec2 suv = pr.xy / max(pr.w, 1e-4) * 0.5 + 0.5;
                    float sd = linDepth(texture(uDepth, clamp(suv, vec2(0.0), vec2(1.0))).r);
                    float rangeCheck = smoothstep(0.0, 1.0, uRadius * 3.0 / max(abs(P.z - sd), 1e-4));
                    occ += step(sd, -sp.z - uBias) * rangeCheck;
                }
                o = vec4(vec3(1.0 - occ / 16.0), 1.0);
            }
            """;

    private static final String COMPOSITE_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uScene, uGodrays, uBloom, uAo;
            uniform float uExposure, uGodrayStrength, uBloomStrength, uAoStrength;
            uniform int uUseGodrays, uUseBloom, uUseAo;
            void main() {
                vec3 col = texture(uScene, vUv).rgb;
                if (uUseAo != 0) col *= mix(1.0, texture(uAo, vUv).r, uAoStrength);
                if (uUseGodrays != 0) col += texture(uGodrays, vUv).rgb * uGodrayStrength;
                if (uUseBloom != 0)   col += texture(uBloom, vUv).rgb * uBloomStrength;
                o = vec4(col * uExposure, 1.0);
            }
            """;

    private static final String TAA_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uCurrent, uHistory;
            uniform float uHistKeep;   // 0 = current only, 1 = history only
            void main() {
                vec3 cur = texture(uCurrent, vUv).rgb;
                vec3 hist = texture(uHistory, vUv).rgb;
                o = vec4(mix(cur, hist, uHistKeep), 1.0);
            }
            """;

    private static final String DISPLAY_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uSource;
            uniform vec2 uSourceTexel;
            uniform int uDown;            // ssaa factor: box-average uDown x uDown source texels
            uniform float uVignetteStrength;
            uniform int uUseVignette;
            vec3 aces(vec3 x) {
                const float a = 2.51, b = 0.03, c = 2.43, d = 0.59, e = 0.14;
                return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
            }
            vec3 fetch() {
                vec3 sum = texture(uSource, vUv).rgb;
                if (uDown > 1) {
                    sum = vec3(0.0);
                    for (int y = 0; y < uDown; y++) {
                        for (int x = 0; x < uDown; x++) {
                            vec2 off = (vec2(float(x), float(y)) + 0.5 - float(uDown) * 0.5) * uSourceTexel;
                            sum += texture(uSource, vUv + off).rgb;
                        }
                    }
                    sum /= float(uDown * uDown);
                }
                return sum;
            }
            void main() {
                vec3 col = aces(fetch());
                if (uUseVignette != 0) {
                    vec2 d = vUv - 0.5;
                    col *= clamp(1.0 - dot(d, d) * uVignetteStrength * 4.0, 0.0, 1.0);
                }
                o = vec4(col, 1.0);
            }
            """;

    private static final String BLIT_FRAG = """
            #version 460 core
            in vec2 vUv;
            out vec4 o;
            uniform sampler2D uSource;
            void main() { o = vec4(texture(uSource, vUv).rgb, 1.0); }
            """;

    /** Per-frame data the scene-aware god ray pass needs from the renderer. */
    public record GodrayParams(float[] sunDirView, float[] sunColor,
                               float tanHalf, float aspect,
                               float near, float far, float maxDistance,
                               float sunVisibility, float time) {}

    /** 16-tap SSAO kernel: hemisphere samples, denser near the origin (Random(4242)). */
    private static final float[] SSAO_KERNEL = buildSsaoKernel();

    private static float[] buildSsaoKernel() {
        java.util.Random rnd = new java.util.Random(4242);
        float[] k = new float[48];
        for (int i = 0; i < 16; i++) {
            float x = rnd.nextFloat() * 2.0f - 1.0f;
            float y = rnd.nextFloat() * 2.0f - 1.0f;
            float z = rnd.nextFloat();
            float len = (float) Math.sqrt(x * x + y * y + z * z);
            if (len < 1e-4f) { x = 0.3f; y = 0.5f; z = 0.8f; len = (float) Math.sqrt(x * x + y * y + z * z); }
            x /= len; y /= len; z /= len;
            z = 0.1f + 0.9f * rnd.nextFloat();          // hemisphere bias
            float scale = 0.3f + 0.7f * ((i + 1.0f) / 16.0f);  // progressive radius reduces banding
            k[3 * i] = x * scale;
            k[3 * i + 1] = y * scale;
            k[3 * i + 2] = z * scale;
        }
        return k;
    }

    private final RenderSettings s;
    private final int w, h;
    private final int hw, hh;
    /** ssaa supersample factor (clamped 1..4): internal passes run at sw x sh. */
    private final int ss, sw, sh;
    private final boolean hdr;

    private final GLUtil.Fbo sceneFbo;
    private final GLUtil.Fbo aoFbo;
    private final GLUtil.Fbo godrayOutFbo;
    private final GLUtil.Fbo bloomA, bloomB;
    private final GLUtil.Fbo taaInFbo;
    private final GLUtil.Fbo histA, histB;
    private final GLUtil.Fbo outFbo;

    private final GLUtil.Program brightProg, blurProg, godrayProg, ssaoProg, compositeProg, taaProg, displayProg, blitProg;
    private final int emptyVao;
    private GLUtil.Fbo histRead, histWrite;
    private boolean firstFrame = true;

    // ---- 0.1.15: the shader pack's own final pass ------------------------------------
    /** The pack driving the final pass, or null for the legacy display path. */
    private final ShaderPack pack;
    private GLUtil.Program packFinalProg;
    private int packFinalVao;
    // Vertex/UV storage as real VBOs. Client-side glVertexAttribPointer with
    // direct ByteBuffers silently reads ZEROS on this driver (NVIDIA 610.88 +
    // LWJGL: readout program proved it), so the data must live in GL buffer
    // objects. Field-held so they survive for the chain's lifetime.
    private int packFinalVertVbo, packFinalUvVbo;
    private GLUtil.Fbo packFinalIn, packFinalOut;
    private int packNoiseTex;
    private boolean packFinalOk;

    public PostChain(int w, int h, RenderSettings s) {
        this(w, h, s, null);
    }

    public PostChain(int w, int h, RenderSettings s, ShaderPack pack) {
        this.s = s;
        this.pack = pack;
        this.w = w;
        this.h = h;
        this.hw = Math.max(1, w / 2);
        this.hh = Math.max(1, h / 2);
        this.ss = Math.max(1, Math.min(4, s.ssaa));
        this.sw = Math.max(1, w * ss);
        this.sh = Math.max(1, h * ss);
        this.hdr = GLUtil.hasExtension("EXT_color_buffer_float")
                || GLUtil.hasExtension("ARB_color_buffer_float")
                || GLUtil.hasExtension("EXT_color_buffer_half_float");

        sceneFbo = new GLUtil.Fbo(sw, sh, hdr, true);
        aoFbo = new GLUtil.Fbo(sw, sh, false, false);
        godrayOutFbo = new GLUtil.Fbo(hw, hh, hdr, false);
        bloomA = new GLUtil.Fbo(hw, hh, hdr, false);
        bloomB = new GLUtil.Fbo(hw, hh, hdr, false);
        taaInFbo = new GLUtil.Fbo(sw, sh, hdr, false);
        histA = new GLUtil.Fbo(sw, sh, hdr, false);
        histB = new GLUtil.Fbo(sw, sh, hdr, false);
        outFbo = new GLUtil.Fbo(w, h, false, false);
        histRead = histA;
        histWrite = histB;

        brightProg = new GLUtil.Program("bright", FS_QUAD_VERT, BRIGHT_FRAG);
        blurProg = new GLUtil.Program("blur", FS_QUAD_VERT, BLUR_FRAG);
        godrayProg = new GLUtil.Program("godray", FS_QUAD_VERT, GODRAY_FRAG);
        ssaoProg = new GLUtil.Program("ssao", FS_QUAD_VERT, SSAO_FRAG);
        compositeProg = new GLUtil.Program("composite", FS_QUAD_VERT, COMPOSITE_FRAG);
        taaProg = new GLUtil.Program("taa", FS_QUAD_VERT, TAA_FRAG);
        displayProg = new GLUtil.Program("display", FS_QUAD_VERT, DISPLAY_FRAG);
        blitProg = new GLUtil.Program("blit", FS_QUAD_VERT, BLIT_FRAG);
        emptyVao = glGenVertexArrays();

        brightProg.use(); brightProg.setSampler("uScene", 0);
        blurProg.use(); blurProg.setSampler("uSource", 0);
        godrayProg.use();
        godrayProg.setSampler("uDepth", 0);
        godrayProg.setSampler("uScene", 1);
        ssaoProg.use(); ssaoProg.setSampler("uDepth", 0);
        ssaoProg.set("uKernel", SSAO_KERNEL);
        compositeProg.use();
        compositeProg.setSampler("uScene", 0);
        compositeProg.setSampler("uGodrays", 1);
        compositeProg.setSampler("uBloom", 2);
        compositeProg.setSampler("uAo", 3);
        taaProg.use();
        taaProg.setSampler("uCurrent", 0);
        taaProg.setSampler("uHistory", 1);
        displayProg.use(); displayProg.setSampler("uSource", 0);
        blitProg.use(); blitProg.setSampler("uSource", 0);

        // clear history so frame 0 starts clean
        for (GLUtil.Fbo f : new GLUtil.Fbo[]{histA, histB}) {
            f.bind();
            glClearColor(0, 0, 0, 1);
            glClear(GL_COLOR_BUFFER_BIT);
        }

        if (pack != null) buildPackFinal();
    }

    /**
     * 0.1.15: build the pack's final pass. Stage A renders the engine's display
     * chain into {@code packFinalIn} (tonemapped, NO vignette - the pack owns
     * that), Stage B runs the pack's own {@code final.glsl} (Complementary:
     * vignette + sharpen + dither) through the fixed-function vertex shim,
     * Stage C blits to the screen. Any failure leaves {@code packFinalOk} false
     * and the legacy display path stands.
     *
     * <p>0.1.16: two portability upgrades. (1) Stage selection - packs that ship
     * {@code composite} but NO {@code final} (Skygleam-style) now run their
     * composite as the post stage; the chain is
     * {@code final > composite > highest numbered composite}; packs with none
     * of the three keep the legacy display path.
     * (2) Sampler binding is GENERIC - every active uniform named
     * {@code colortex*} binds to unit 0 (packFinalIn) and every {@code noise*}
     * to unit 1 (packNoiseTex), so BSL/photon/MakeUp/Bliss composite+final
     * variants (colortex1..8, colortex5, noisetex...) all bind without the
     * 0.1.15 hardcoded colortex3/noisetex pair (kept as fallback).
     */
    private void buildPackFinal() {
        try {
            // 0.1.16: final > composite > highest numbered composite; null = legacy path
            String stage = pack.hasProgram("final") ? "final"
                    : pack.hasProgram("composite") ? "composite"
                    : pack.bestNumberedComposite();
            if (stage == null) {
                System.out.println("[MimicRender] pack final pass: pack ships no final/composite program - legacy display path stands");
                return;   // packFinalOk stays false; nothing GL-allocated yet
            }
            System.out.println("[MimicRender] pack final pass: stage '" + stage + "'"
                    + (stage.startsWith("composite") ? " (pack ships no 'final' program)" : ""));
            String vert = pack.programSource(stage, false);
            String frag = pack.programSource(stage, true);
            packFinalProg = new GLUtil.Program("pack-final", vert, frag);
            // one oversized triangle: the two out-of-viewport vertices are clipped away
            packFinalVao = glGenVertexArrays();
            glBindVertexArray(packFinalVao);
            float[] verts = {-1, -1, 0, 1, 3, -1, 0, 1, -1, 3, 0, 1};
            float[] uvs = {0, 0, 2, 0, 0, 2};
            java.nio.ByteBuffer vb = java.nio.ByteBuffer.allocateDirect(verts.length * 4)
                    .order(java.nio.ByteOrder.nativeOrder());
            vb.asFloatBuffer().put(verts).flip();
            java.nio.ByteBuffer ub = java.nio.ByteBuffer.allocateDirect(uvs.length * 4)
                    .order(java.nio.ByteOrder.nativeOrder());
            ub.asFloatBuffer().put(uvs).flip();
            packFinalVertVbo = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, packFinalVertVbo);
            glBufferData(GL_ARRAY_BUFFER, vb, GL_STATIC_DRAW);
            packFinalUvVbo = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, packFinalUvVbo);
            glBufferData(GL_ARRAY_BUFFER, ub, GL_STATIC_DRAW);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            // Bind attrib buffers by CANONICAL shim declaration order. The
            // linker assigns locations by declaration order (proven by the
            // run23 probes: the first `in` lands at location 0), and SHADER_SHIM
            // declares nmvcVertex, nmvcTexCoord, nmvcTexCoord1 in that order:
            //   Vertex@0 (vec4/16B), TexCoord@1 (vec2/8B), TexCoord1@2 (vec2/8B).
            // This driver's name<->location reports LIE (glGetAttribLocation and
            // the active-attrib dump both claimed TexCoord@0/Vertex@1), which fed
            // the UV buffer to nmvcVertex -> w=0 -> degenerate triangle -> only
            // the top-right quadrant rendered. TexCoord1 (lightmap coords)
            // reuses the UV buffer; enabling an unused array is harmless.
            // Data lives in VBOs: client-side glVertexAttribPointer with direct
            // ByteBuffers silently reads ZEROS on NVIDIA 610.88 (bisect run19/20).
            // Pointer calls must happen WHILE the VBO is bound: the VAO records
            // (buffer, offset), and an unbound ARRAY_BUFFER makes the VAO
            // reference the empty default buffer (nvoglv64 null-deref crash).
            glEnableVertexAttribArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, packFinalVertVbo);
            glVertexAttribPointer(0, 4, GL_FLOAT, false, 16, 0L);
            glEnableVertexAttribArray(1);
            glBindBuffer(GL_ARRAY_BUFFER, packFinalUvVbo);
            glVertexAttribPointer(1, 2, GL_FLOAT, false, 8, 0L);
            glVertexAttribPointer(2, 2, GL_FLOAT, false, 8, 0L);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            glBindVertexArray(0);

            packFinalIn = new GLUtil.Fbo(w, h, false, false);
            packFinalOut = new GLUtil.Fbo(w, h, false, false);
            java.awt.image.BufferedImage noise = pack.noiseImage();
            packNoiseTex = noise != null ? GLUtil.createTextureFromImage(noise, true) : 1;

            packFinalProg.use();
            float[] ident = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
            packFinalProg.set("nmvcMvp", ident);
            // every texture-matrix slot the shim exposes: [0] is the UV matrix,
            // [1] the lightmap matrix (GetLightMapCoordinates), the rest cover
            // shadow/etc. helpers. Unused slots return -1 and are ignored.
            for (int i = 0; i < 8; i++) packFinalProg.set("nmvcTexMat[" + i + "]", ident);
            // static uniforms the pack's final pass reads (Iris supplies these per frame)
            packFinalProg.set("viewWidth", (float) w);
            packFinalProg.set("viewHeight", (float) h);
            packFinalProg.set("isEyeInWater", 0);
            packFinalProg.set("cameraPositionInt", 0f, 0f, 0f);   // glUniform3f on an ivec3 is legal
            packFinalProg.set("cameraPosition", 0f, 0f, 0f);
            packFinalProg.set("frameTimeCounter", 0f);            // refreshed per frame in process()
            packFinalProg.setSampler("colortex3", 0);
            packFinalProg.setSampler("noisetex", 1);

            // 0.1.16: generic sampler binding. Enumerate every active uniform;
            // colortex* -> unit 0 (packFinalIn, the engine's Stage A image),
            // noise* -> unit 1 (the pack's adopted noise art). The explicit
            // colortex3/noisetex sets above stay as the Complementary fallback.
            // Out-params are plain int[] arrays: this JDK build (Temurin
            // 21.0.12.1+) REMOVED Buffer.allocateDirect / IntBuffer.getInt from
            // java.nio, and the int[] overload is the only one that needs no
            // IntBuffer at all. NVIDIA writes glGet* out-param ints BIG-ENDIAN
            // on this driver, so decodeLeInt undoes the byte swap (helper below).
            int samplersBound = 0;
            int nUni = glGetProgrami(packFinalProg.id, GL_ACTIVE_UNIFORMS);
            final int MAX_NAME = 512;
            int[] uniLen = new int[1];
            int[] uniSize = new int[1];
            int[] uniType = new int[1];
            java.nio.ByteBuffer nameBuf = java.nio.ByteBuffer.allocateDirect(MAX_NAME);
            for (int u = 0; u < nUni; ++u) {
                nameBuf.clear();
                glGetActiveUniform(packFinalProg.id, u, uniLen, uniSize, uniType, nameBuf);
                int nlen = decodeLeInt(uniLen[0]);
                if (nlen <= 0 || nlen >= MAX_NAME) continue;   // bogus/oversized: skip
                byte[] nb = new byte[nlen];
                nameBuf.clear();
                nameBuf.get(nb, 0, nlen);                 // relative get from position 0
                String un = new String(nb, java.nio.charset.StandardCharsets.US_ASCII);
                int br = un.indexOf('[');
                if (br >= 0) un = un.substring(0, br);    // strip array suffix
                if (un.startsWith("colortex")) {
                    packFinalProg.setSampler(un, 0);
                    ++samplersBound;
                } else if (un.equals("noisetex") || un.startsWith("noise")) {
                    packFinalProg.setSampler(un, 1);
                }
            }
            if (samplersBound > 0) {
                System.out.println("[MimicRender] pack final pass: " + samplersBound
                        + " colortex sampler(s) bound to unit 0 (generic enumeration)");
            }

            packFinalOk = true;
            System.out.println("[MimicRender] pack final pass: built (profile " + pack.profile()
                    + ", noise " + (noise != null ? "adopted" : "absent") + ")");
        } catch (Throwable t) {
            packFinalOk = false;
            System.err.println("[MimicRender] pack final pass unavailable - legacy display path stands ("
                    + t.getClass().getSimpleName() + ": " + t.getMessage() + ")");
        }
    }

    /**
     * Decode an int that a glGet* out-parameter wrote (via an int[] scratch
     * buffer LWJGL fills from native memory). NVIDIA 610.88 writes these
     * BIG-ENDIAN (a length of 1 reads back as 0x01000000 = 16777216); genuine
     * values here are tiny (&lt; 512), so any read above 0x100000 must be
     * byte-swapped. Small reads (LE-written by other drivers) pass through
     * unchanged.
     */
    private static int decodeLeInt(int v) {
        return v > 0x100000 ? Integer.reverseBytes(v) : v;
    }

    public boolean isHdr() { return hdr; }
    public int width() { return w; }
    public int height() { return h; }
    /** The FBO the TAA pass currently reads history from (for debug captures). */
    public GLUtil.Fbo history() { return histRead; }
    /** The FBO holding the linear composite (pre-TAA) output. */
    public GLUtil.Fbo taaInput() { return taaInFbo; }

    /** Bind the scene FBO and clear it. The scene renderer draws into this. */
    public void beginScene(float r, float g, float b) {
        sceneFbo.bind();
        glBindVertexArray(emptyVao);
        glClearColor(r, g, b, 1.0f);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
    }

    private void bindTex(int unit, int tex) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, tex);
    }

    private void drawTri() {
        glBindVertexArray(emptyVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    /**
     * Run the full chain for this frame.
     *
     * @param gp scene-aware god ray parameters (sun in view space, camera
     *           basis, depth range, sun visibility, frame time)
     */
    public void process(GodrayParams gp) {
        // --- god rays: scene-aware volumetric ray march (depth-occluded) ---
        godrayOutFbo.bind();
        bindTex(0, sceneFbo.depthTex);
        bindTex(1, sceneFbo.colorTex);
        godrayProg.use();
        godrayProg.set("uSunDirView", gp.sunDirView());
        godrayProg.set("uSunColor", gp.sunColor());
        godrayProg.set("uTanHalf", gp.tanHalf());
        godrayProg.set("uAspect", gp.aspect());
        godrayProg.set("uNear", gp.near());
        godrayProg.set("uFar", gp.far());
        godrayProg.set("uMaxDistance", gp.maxDistance());
        godrayProg.set("uSunVisibility", gp.sunVisibility());
        godrayProg.set("uFogCurve", s.godrayFogCurve);
        godrayProg.set("uIntensity", s.godrayIntensity);
        godrayProg.set("uSamples", (int) Math.min(128.0, Math.max(8.0, s.godraySamples * s.godrayDensity)));
        godrayProg.set("uExposure", s.godrayExposure);
        godrayProg.set("uTime", gp.time());
        // godray_decay 0.965 (default) -> exponent exactly 2.0 = the historical pow(t, 2)
        godrayProg.set("uDistExp", Math.max(0.25f, Math.min(4.0f, (1.0f - s.godrayDecay) * 57.142857f)));
        // godray_weight normalized so the default 0.055 -> 1.0 (regression-safe)
        godrayProg.set("uWeight", s.godrayWeight / 0.055f);
        godrayProg.set("uThreshold", s.godrayThreshold);
        drawTri();

        // --- SSAO: depth-based ambient occlusion (gates composite's uAo) ---
        if (s.ssao) {
            float fovY = 2.0f * (float) Math.atan(gp.tanHalf());
            aoFbo.bind();
            bindTex(0, sceneFbo.depthTex);
            ssaoProg.use();
            ssaoProg.set("uProj", GLUtil.perspective(fovY, gp.aspect(), gp.near(), gp.far()));
            ssaoProg.set("uTexel", 1.0f / sw, 1.0f / sh);
            ssaoProg.set("uTanHalf", gp.tanHalf());
            ssaoProg.set("uAspect", gp.aspect());
            ssaoProg.set("uNear", gp.near());
            ssaoProg.set("uFar", gp.far());
            ssaoProg.set("uRadius", s.ssaoRadius);
            ssaoProg.set("uBias", 0.02f);
            ssaoProg.set("uTime", gp.time());
            drawTri();
        }

        // --- bloom: bright-pass at bloom threshold, then N separable blurs ---
        bloomA.bind();
        bindTex(0, sceneFbo.colorTex);
        brightProg.use();
        brightProg.set("uThreshold", s.bloomThreshold);
        brightProg.set("uKnee", s.bloomKnee);
        drawTri();

        blurProg.use();
        float radius = Math.max(0.5f, s.bloomRadius);
        for (int i = 0; i < s.bloomIterations; i++) {
            float scale = radius * (1.0f + i * 0.6f);
            bloomB.bind();
            bindTex(0, bloomA.colorTex);
            blurProg.set("uDirection", scale / hw, 0.0f);
            drawTri();

            bloomA.bind();
            bindTex(0, bloomB.colorTex);
            blurProg.set("uDirection", 0.0f, scale / hh);
            drawTri();
        }

        // --- composite (linear HDR) ---
        taaInFbo.bind();
        bindTex(0, sceneFbo.colorTex);
        bindTex(1, godrayOutFbo.colorTex);
        bindTex(2, bloomA.colorTex);
        bindTex(3, aoFbo.colorTex);
        compositeProg.use();
        compositeProg.set("uExposure", s.exposure);
        compositeProg.set("uGodrayStrength", s.godrays ? s.godrayStrength : 0.0f);
        compositeProg.set("uBloomStrength", s.bloom ? s.bloomStrength : 0.0f);
        compositeProg.set("uUseGodrays", s.godrays ? 1 : 0);
        compositeProg.set("uUseBloom", s.bloom ? 1 : 0);
        compositeProg.set("uAoStrength", s.ssaoStrength);
        compositeProg.set("uUseAo", s.ssao ? 1 : 0);
        drawTri();

        // --- TAA blend against history (ping-pong) ---
        float histKeep = (firstFrame || !s.taa) ? 0.0f
                : Math.min(0.95f, Math.max(0.0f, s.taaStrength));
        histWrite.bind();
        bindTex(0, taaInFbo.colorTex);
        bindTex(1, histRead.colorTex);
        taaProg.use();
        taaProg.set("uHistKeep", histKeep);
        drawTri();

        // --- display: (box-downsample if ssaa > 1) tonemap (+ vignette, legacy path only) ---
        if (packFinalOk) {
            // Stage A: engine display chain WITHOUT the vignette - the pack's final pass owns it
            packFinalIn.bind();
            bindTex(0, histWrite.colorTex);
            displayProg.use();
            displayProg.set("uVignetteStrength", 0.0f);
            displayProg.set("uUseVignette", 0);
            displayProg.set("uDown", ss);
            displayProg.set("uSourceTexel", 1.0f / sw, 1.0f / sh);
            drawTri();

            // Stage B: the pack's own final.glsl (vignette + sharpen + dither) via the vertex shim
            packFinalOut.bind();
            bindTex(0, packFinalIn.colorTex);
            bindTex(1, packNoiseTex);
            packFinalProg.use();
            packFinalProg.set("frameTimeCounter", gp.time());
            packFinalProg.set("near", gp.near());
            packFinalProg.set("far", gp.far());
            glBindVertexArray(packFinalVao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glBindVertexArray(0);

            // Stage C: blit to the default framebuffer
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glViewport(0, 0, w, h);
            bindTex(0, packFinalOut.colorTex);
            blitProg.use();
            drawTri();
        } else {
            outFbo.bind();
            bindTex(0, histWrite.colorTex);
            displayProg.use();
            displayProg.set("uVignetteStrength", s.vignette ? s.vignetteStrength : 0.0f);
            displayProg.set("uUseVignette", s.vignette ? 1 : 0);
            displayProg.set("uDown", ss);
            displayProg.set("uSourceTexel", 1.0f / sw, 1.0f / sh);
            drawTri();

            // --- blit to the default framebuffer ---
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glViewport(0, 0, w, h);
            bindTex(0, outFbo.colorTex);
            blitProg.use();
            drawTri();
        }

        // swap history
        GLUtil.Fbo t = histRead;
        histRead = histWrite;
        histWrite = t;
        firstFrame = false;
    }

    /** Read the final display output as an image (top-down). */
    public BufferedImage capture() {
        glBindFramebuffer(GL_FRAMEBUFFER, (packFinalOk ? packFinalOut : outFbo).handle);
        return GLUtil.readFramebuffer(w, h);
    }

    public void capturePng(Path out) throws IOException {
        GLUtil.writePng(capture(), out);
    }

    /** Read the raw scene buffer (pre-post) for debugging comparisons. */
    public BufferedImage captureScene() {
        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo.handle);
        return GLUtil.readFramebuffer(sceneFbo.w, sceneFbo.h);
    }

    public void captureScenePng(Path out) throws IOException {
        GLUtil.writePng(captureScene(), out);
    }

    @Override public void close() {
        sceneFbo.close();
        aoFbo.close();
        godrayOutFbo.close();
        bloomA.close();
        bloomB.close();
        taaInFbo.close();
        histA.close();
        histB.close();
        outFbo.close();
        brightProg.destroy();
        blurProg.destroy();
        godrayProg.destroy();
        ssaoProg.destroy();
        compositeProg.destroy();
        taaProg.destroy();
        displayProg.destroy();
        blitProg.destroy();
        glDeleteVertexArrays(emptyVao);
        if (packFinalOk) {
            packFinalIn.close();
            packFinalOut.close();
            packFinalProg.destroy();
            glDeleteVertexArrays(packFinalVao);
            glDeleteBuffers(packFinalVertVbo);
            glDeleteBuffers(packFinalUvVbo);
            if (packNoiseTex != 0) glDeleteTextures(packNoiseTex);
        }
    }
}