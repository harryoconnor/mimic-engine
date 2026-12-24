package mimicengine.render;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

import static org.lwjgl.opengl.GL46C.*;

/**
 * Thin OpenGL 4.6 helper layer for the Not-A-Mimic-Engine render module.
 * Everything here runs against whatever GL context is current (the game's
 * LWJGL context in-game, a hidden GLFW window in the standalone test).
 */
public final class GLUtil {

    private GLUtil() {}

    public static String glError(String where) {
        StringBuilder sb = new StringBuilder();
        int err;
        while ((err = glGetError()) != GL_NO_ERROR) {
            sb.append(where).append(": 0x").append(Integer.toHexString(err)).append(' ');
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /**
     * Extension lookup that works on core-profile contexts, where
     * glGetString(GL_EXTENSIONS) may return NULL (observed on NVIDIA 4.6):
     * enumerate with glGetIntegerv(GL_NUM_EXTENSIONS) + glGetStringi.
     */
    public static boolean hasExtension(String name) {
        // glGetStringi returns the FULL registry name ("GL_ARB_color_buffer_float"),
        // callers pass the spec short name ("ARB_color_buffer_float").
        String full = name.startsWith("GL_") ? name : "GL_" + name;
        int[] nArr = new int[1];
        glGetIntegerv(GL_NUM_EXTENSIONS, nArr);
        int n = nArr[0];
        for (int i = 0; i < n; i++) {
            if (full.equals(glGetStringi(GL_EXTENSIONS, i))) return true;
        }
        String legacy = glGetString(GL_EXTENSIONS);
        return legacy != null && (" " + legacy + " ").contains(" " + full + " ");
    }

    public static int compileShader(int type, String src, String label) {
        int sh = glCreateShader(type);
        glShaderSource(sh, src);
        glCompileShader(sh);
        if (glGetShaderi(sh, GL_COMPILE_STATUS) == GL_FALSE) {
            String log = glGetShaderInfoLog(sh);
            System.err.println("[MimicRender] " + label + " compile FAILED:\n" + log);
            glDeleteShader(sh);
            return 0;
        }
        return sh;
    }

    /** Link a program from vertex + fragment (+ optional geometry) source. */
    public static int linkProgram(String label, String vertSrc, String fragSrc, String geomSrc) {
        int vs = compileShader(GL_VERTEX_SHADER, vertSrc, label + ".vert");
        int fs = compileShader(GL_FRAGMENT_SHADER, fragSrc, label + ".frag");
        int gs = 0;
        if (geomSrc != null) gs = compileShader(GL_GEOMETRY_SHADER, geomSrc, label + ".geom");
        if (vs == 0 || fs == 0 || (geomSrc != null && gs == 0)) return 0;
        int prog = glCreateProgram();
        glAttachShader(prog, vs);
        glAttachShader(prog, fs);
        if (gs != 0) glAttachShader(prog, gs);
        glLinkProgram(prog);
        if (glGetProgrami(prog, GL_LINK_STATUS) == GL_FALSE) {
            System.err.println("[MimicRender] " + label + " link FAILED:\n" + glGetProgramInfoLog(prog));
            glDeleteProgram(prog);
            return 0;
        }
        glDeleteShader(vs);
        glDeleteShader(fs);
        if (gs != 0) glDeleteShader(gs);
        return prog;
    }

    /** Program wrapper with cached uniform locations and typed setters. */
    public static final class Program {
        public final int id;
        public final String label;
        private final java.util.HashMap<String, Integer> locs = new java.util.HashMap<>();

        public Program(String label, String vertSrc, String fragSrc) {
            this(label, vertSrc, fragSrc, null);
        }

        public Program(String label, String vertSrc, String fragSrc, String geomSrc) {
            this.label = label;
            this.id = linkProgram(label, vertSrc, fragSrc, geomSrc);
            if (id == 0) throw new IllegalStateException("program link failed: " + label);
        }

        public void use() { glUseProgram(id); }

        public int u(String name) {
            Integer l = locs.get(name);
            if (l == null) {
                l = glGetUniformLocation(id, name);
                locs.put(name, l);
            }
            return l;
        }

        public void set(String name, int v) { glUniform1i(u(name), v); }
        public void set(String name, float v) { glUniform1f(u(name), v); }
        public void set(String name, float x, float y) { glUniform2f(u(name), x, y); }
        public void set(String name, float x, float y, float z) { glUniform3f(u(name), x, y, z); }
        /** Vector/matrix upload dispatched by array length (2/3/4/16, else 1fv). */
        public void set(String name, float[] v) {
            int loc = u(name);
            switch (v.length) {
                case 16 -> glUniformMatrix4fv(loc, false, v);
                case 4 -> glUniform4f(loc, v[0], v[1], v[2], v[3]);
                case 3 -> glUniform3f(loc, v[0], v[1], v[2]);
                case 2 -> glUniform2f(loc, v[0], v[1]);
                default -> glUniform1fv(loc, v);
            }
        }
        public void setSampler(String name, int unit) { glUniform1i(u(name), unit); }

        public void destroy() { if (id != 0) glDeleteProgram(id); }
    }

    // ---- textures ---------------------------------------------------------

    public static int createTexture2D(int w, int h, int internalFormat, boolean floatData) {
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        int type = floatData ? GL_HALF_FLOAT : GL_UNSIGNED_BYTE;
        glTexImage2D(GL_TEXTURE_2D, 0, internalFormat, w, h, 0,
                internalFormat == GL_RGBA ? GL_RGBA : GL_RED, type, (ByteBuffer) null);
        glBindTexture(GL_TEXTURE_2D, 0);
        return tex;
    }

    /**
     * Upload an RGBA texture from image data (flips to GL's bottom-up
     * origin). Used to adopt shader-pack art (e.g. Complementary's
     * noise.png) into engine-owned textures.
     */
    public static int createTextureFromImage(BufferedImage img, boolean repeat) {
        int w = img.getWidth(), h = img.getHeight();
        ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4);
        byte[] px = new byte[w * 4];
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int rgb = img.getRGB(x, y);
                px[x * 4] = (byte) ((rgb >> 16) & 0xFF);
                px[x * 4 + 1] = (byte) ((rgb >> 8) & 0xFF);
                px[x * 4 + 2] = (byte) (rgb & 0xFF);
                px[x * 4 + 3] = (byte) ((rgb >> 24) & 0xFF);
            }
            buf.put(px);
        }
        buf.flip();
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        int wrap = repeat ? GL_REPEAT : GL_CLAMP_TO_EDGE;
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        glBindTexture(GL_TEXTURE_2D, 0);
        return tex;
    }

    // ---- framebuffers -----------------------------------------------------

    public static final class Fbo implements AutoCloseable {
        public final int handle;
        public final int colorTex;
        public final int depthTex;   // sampleable depth texture; 0 when depth == false
        public final int w, h;
        public final int internalFormat;

        public Fbo(int w, int h, boolean hdr, boolean depth) {
            this.w = w;
            this.h = h;
            this.internalFormat = hdr ? GL_RGBA16F : GL_RGBA8;
            handle = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, handle);
            colorTex = createTexture2D(w, h, internalFormat, hdr);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTex, 0);
            if (depth) {
                // Depth as a TEXTURE (not a renderbuffer) so post passes can
                // sample it for scene-aware effects (Complementary-style
                // light shafts occlude against real geometry).
                depthTex = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, depthTex);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, w, h, 0,
                        GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, (ByteBuffer) null);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depthTex, 0);
            } else {
                depthTex = 0;
            }
            int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) {
                System.err.println("[MimicRender] FBO incomplete: 0x" + Integer.toHexString(status)
                        + " (" + w + "x" + h + (hdr ? " RGBA16F" : " RGBA8") + ")");
            }
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
        }

        public void bind() {
            glBindFramebuffer(GL_FRAMEBUFFER, handle);
            glViewport(0, 0, w, h);
        }

        @Override public void close() {
            glDeleteFramebuffers(handle);
            glDeleteTextures(colorTex);
            if (depthTex != 0) glDeleteTextures(depthTex);
        }
    }

    /** FBO with two color attachments (used by the TAA composite MRT pass). */
    public static final class Fbo2 implements AutoCloseable {
        public final int handle;
        public final int colorTex0, colorTex1;
        public final int w, h;

        public Fbo2(int w, int h, boolean hdr) {
            this.w = w;
            this.h = h;
            int fmt = hdr ? GL_RGBA16F : GL_RGBA8;
            handle = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, handle);
            colorTex0 = createTexture2D(w, h, fmt, hdr);
            colorTex1 = createTexture2D(w, h, fmt, hdr);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTex0, 0);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, colorTex1, 0);
            glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
            int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) {
                System.err.println("[MimicRender] Fbo2 incomplete: 0x" + Integer.toHexString(status));
            }
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
        }

        @Override public void close() {
            glDeleteFramebuffers(handle);
            glDeleteTextures(colorTex0);
            glDeleteTextures(colorTex1);
        }
    }

    // ---- pixel readback ---------------------------------------------------

    /** Read the bound framebuffer's color attachment 0 as a top-down PNG image. */
    public static BufferedImage readFramebuffer(int w, int h) {
        ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4);
        glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        byte[] row = new byte[w * 4];
        for (int y = 0; y < h; y++) {
            buf.position((h - 1 - y) * w * 4);
            buf.get(row);
            for (int x = 0; x < w; x++) {
                int r = row[x * 4] & 0xFF, g = row[x * 4 + 1] & 0xFF, b = row[x * 4 + 2] & 0xFF;
                img.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        return img;
    }

    public static void writePng(BufferedImage img, Path out) throws IOException {
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        ImageIO.write(img, "png", out.toFile());
    }

    // ---- minimal column-major mat4 (no JOML dependency) -------------------

    public static float[] perspective(float fovYRad, float aspect, float near, float far) {
        float f = 1.0f / (float) Math.tan(fovYRad * 0.5);
        float[] m = new float[16];
        m[0] = f / aspect;
        m[5] = f;
        m[10] = (far + near) / (near - far);
        m[11] = -1.0f;
        m[14] = (2.0f * far * near) / (near - far);
        return m;
    }

    public static float[] lookAt(float[] eye, float[] target, float[] up) {
        float[] f = norm3(sub3(target, eye));
        float[] s = norm3(cross3(f, up));
        float[] u = cross3(s, f);
        float[] m = new float[16];
        m[0] = s[0]; m[4] = s[1]; m[8] = s[2];
        m[1] = u[0]; m[5] = u[1]; m[9] = u[2];
        m[2] = -f[0]; m[6] = -f[1]; m[10] = -f[2];
        m[12] = -dot3(s, eye);
        m[13] = -dot3(u, eye);
        m[14] = dot3(f, eye);
        m[15] = 1.0f;
        return m;
    }

    /** out = a * b (column-major, GL order). */
    public static float[] multiply(float[] a, float[] b) {
        float[] o = new float[16];
        for (int col = 0; col < 4; col++) {
            for (int row = 0; row < 4; row++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += a[k * 4 + row] * b[col * 4 + k];
                o[col * 4 + row] = sum;
            }
        }
        return o;
    }

    /** Transform a point by m (w=1), returns clip-space xyzw. */
    public static float[] transform(float[] m, float x, float y, float z) {
        return new float[]{
                m[0] * x + m[4] * y + m[8] * z + m[12],
                m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14],
                m[3] * x + m[7] * y + m[11] * z + m[15]
        };
    }

    public static float[] sub3(float[] a, float[] b) { return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    public static float[] cross3(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    public static float dot3(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    public static float[] norm3(float[] a) {
        float l = (float) Math.sqrt(dot3(a, a));
        if (l < 1e-8f) return new float[]{0, 0, 1};
        return new float[]{a[0] / l, a[1] / l, a[2] / l};
    }
}