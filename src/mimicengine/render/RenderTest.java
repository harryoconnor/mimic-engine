package mimicengine.render;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;

import static org.lwjgl.glfw.GLFW.*;

import static org.lwjgl.opengl.GL46C.*;

/**
 * Standalone synthetic-scene harness for the Not-A-Mimic-Engine render module.
 * Creates the GL context (hidden GLFW window, GL 4.6), then delegates the
 * scene to {@link EngineScene} and the effects to {@link PostChain}:
 * god rays, bloom, TAA, ACES, vignette, with PNG captures for regression.
 *
 * <p>System properties:
 * <ul>
 *   <li>{@code -Dmimic.render.test=synthetic-shot=PATH} (default:
 *       not-a-mimic-engine-test/synthetic.png)</li>
 *   <li>{@code -Dmimic.render.size=WxH} (default 1280x720)</li>
 *   <li>{@code -Dmimic.render.settings=PATH} load RenderSettings from file</li>
 *   <li>{@code -Dmimic.render.noise=PATH} adopted pack noise art
 *       (default: Complementary noise.png under build/)</li>
 *   <li>{@code -Dmimic.render.frames=N} (default 4, TAA convergence)</li>
 *   <li>{@code -Dmimic.render.pack=PATH} shader pack zip to load through
 *       {@link ShaderPack} (fallback: {@code shader_pack=} from the settings
 *       file); {@code -Dmimic.render.profile=NAME} overrides the profile</li>
 * </ul>
 */
public final class RenderTest {

    public static void main(String[] args) throws Exception {
        String spec = System.getProperty("mimic.render.test", "synthetic-shot=");
        String mode = spec, outPath = "";
        int eq = spec.indexOf('=');
        if (eq > 0) { mode = spec.substring(0, eq); outPath = spec.substring(eq + 1); }
        if (!mode.equals("synthetic-shot")) {
            System.err.println("[MimicRender] unknown test mode: " + mode);
            System.exit(2);
        }
        if (outPath.isEmpty()) outPath = "not-a-mimic-engine-test" + java.io.File.separator + "synthetic.png";
        Path out = Paths.get(outPath);

        int w = 1280, h = 720;
        String size = System.getProperty("mimic.render.size");
        if (size != null && size.matches("\\d+x\\d+")) {
            w = Integer.parseInt(size.substring(0, size.indexOf('x')));
            h = Integer.parseInt(size.substring(size.indexOf('x') + 1));
        }
        int frames = intProp("mimic.render.frames", 4);

        RenderSettings s = new RenderSettings();
        String settingsPath = System.getProperty("mimic.render.settings");
        if (settingsPath != null) {
            s = RenderSettings.load(Paths.get(settingsPath));
            System.out.println("[MimicRender] settings: " + s);
        }

        GLFW.glfwInit();
        GLFW.glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
        GLFW.glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 6);
        GLFW.glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
        GLFW.glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long win = GLFW.glfwCreateWindow(w, h, "MimicRenderTest", 0, 0);
        if (win == 0) { System.err.println("[MimicRender] window create failed"); System.exit(1); }
        GLFW.glfwMakeContextCurrent(win);
        GL.createCapabilities();
        System.out.println("[MimicRender] GL " + glGetString(GL_VERSION)
                + " | " + glGetString(GL_RENDERER)
                + " | HDR=" + (GLUtil.hasExtension("EXT_color_buffer_float")
                    || GLUtil.hasExtension("ARB_color_buffer_float")
                    || GLUtil.hasExtension("EXT_color_buffer_half_float") ? "yes" : "no"));

        EngineScene scene = new EngineScene(w, h, s, null);

        // 0.1.15: the pack loader - CLI property wins, then the settings file's shader_pack=
        ShaderPack pack = null;
        String packPath = System.getProperty("mimic.render.pack", "");
        if (packPath.isEmpty()) packPath = s.shaderPack;
        if (!packPath.isEmpty()) {
            Path p = Paths.get(packPath);
            if (!Files.isRegularFile(p)) p = Paths.get("").toAbsolutePath().resolve(packPath);
            String prof = System.getProperty("mimic.render.profile", "");
            if (prof.isEmpty()) prof = s.shaderProfile;
            try {
                pack = ShaderPack.load(p, prof);
            } catch (Exception e) {
                System.err.println("[MimicRender] pack load failed (" + packPath + "): " + e
                        + " - legacy display path stands");
            }
        }
        PostChain post = new PostChain(w, h, s, pack);
        System.out.println("[MimicRender] post chain built (" + w + "x" + h + ", hdr=" + post.isHdr()
                + ", pack=" + (pack != null ? pack.profile() : "none") + ")");

        float time = 3.7f; // fixed: TAA converges on a static scene, jitter-only AA
        float[] sunUv = scene.sunScreenUv();
        System.out.println("[MimicRender] sun at screen uv " + sunUv[0] + "," + sunUv[1]);

        for (int f = 0; f < frames; f++) {
            // spiral jitter pattern, radius 0.5 texel
            double a = f * 2.39996323;
            double r = 0.5 * Math.sqrt((f + 1.0) / frames);
            float[] jit = new float[]{
                    (float) (Math.cos(a) * r) * 2.0f / w,
                    (float) (Math.sin(a) * r) * 2.0f / h};
            scene.renderFrame(post, time, jit);
            post.process(scene.godrayParams(time));
            System.out.println("[MimicRender] frame " + f + " done");
        }

        post.capturePng(out);
        Path sceneShot = out.resolveSibling(out.getFileName() + ".scene.png");
        post.captureScenePng(sceneShot);
        // debug: linear composite (pre-TAA) so god ray / bloom contribution is visible
        Path preShot = out.resolveSibling(out.getFileName() + ".pre.png");
        glBindFramebuffer(GL_FRAMEBUFFER, post.taaInput().handle);
        GLUtil.writePng(GLUtil.readFramebuffer(w, h), preShot);
        System.out.println("[MimicRender] wrote " + out.toAbsolutePath());
        System.out.println("[MimicRender] wrote " + sceneShot.toAbsolutePath());
        System.out.println("[MimicRender] wrote " + preShot.toAbsolutePath());

        scene.close();
        post.close();
        if (pack != null) pack.close();
        GLFW.glfwDestroyWindow(win);
        GLFW.glfwTerminate();
        System.exit(0);
    }

    private static int intProp(String key, int dflt) {
        try { return Integer.parseInt(System.getProperty(key, String.valueOf(dflt))); }
        catch (Exception e) { return dflt; }
    }
}