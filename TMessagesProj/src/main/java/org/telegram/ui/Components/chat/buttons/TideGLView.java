package org.telegram.ui.Components.chat.buttons;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.util.Log;
import android.view.TextureView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * OpenGL ES 3.0 renderer for the Tide flask. It only draws: the physics lives in {@link TideView}, which pushes a
 * snapshot of the state (surface heights, spray particles, the pulled column, colours) every frame.
 * The shader (assets/tide.frag) traces rays through a hollow glass sphere with water, refracting a snapshot of the
 * chat behind the button, and draws the liquid outside the glass as a metaball field, so the column, its neck, the
 * blob and every flying droplet merge into one body of liquid with lit normals.
 *
 * If EGL, the context or the shader fail for any reason, {@link #isReady()} stays false (or turns false) and
 * {@link TideView} keeps drawing with the Canvas.
 */
public class TideGLView extends TextureView implements TextureView.SurfaceTextureListener {
    public static final int N1 = 37;   // surface nodes (TideView.N + 1)
    public static final int MP = 96;   // max particles
    public static final int MC = 10;   // column nodes
    public static final int MB = 6;    // bubbles
    // misc layout
    public static final int M_GEO = 0, M_LIGHT = 4, M_BASE = 7, M_DEEP = 10, M_FX = 13, M_BLOB = 17, M_LEVEL = 21, M_BBOX = 22, M_DP = 26, M_SLOPE = 27, M_IDLE = 28, M_SIZE = 32;

    private static final String TAG = "TideGL";

    /** Shared state, written by the UI thread under {@link #lock}. */
    public final Object lock = new Object();
    public final float[] ys = new float[N1];
    public final float[] yb = new float[N1];
    public final float[] pp = new float[MP * 3];
    public final float[] cc = new float[MC * 3];
    public final float[] bb = new float[MB * 3];
    public final float[] misc = new float[M_SIZE];
    public int pn, cn;
    /** Snapshot of the chat under this view; swapped in by the UI thread under {@link #lock}. */
    public Bitmap background;
    public boolean backgroundDirty;

    private boolean dirty;
    private volatile boolean running;
    private volatile boolean ready;
    private volatile boolean failed;
    private Thread thread;

    public TideGLView(Context context) {
        super(context);
        setOpaque(false);
        setSurfaceTextureListener(this);
    }

    public boolean isReady() {
        return ready && !failed;
    }

    public boolean hasFailed() {
        return failed;
    }

    /** Call after filling the shared arrays (inside synchronized(lock) or right after). */
    public void commit() {
        synchronized (lock) {
            dirty = true;
            lock.notifyAll();
        }
    }

    // ---------------------------------------------------------------- surface lifecycle

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        if (failed) {
            return;
        }
        stopThread();
        running = true;
        final SurfaceTexture surface = st;
        final int w = width, h = height;
        thread = new Thread(() -> renderLoop(surface, w, h), "TideGL");
        thread.start();
        commit();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {}

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        stopThread();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {}

    private void stopThread() {
        running = false;
        ready = false;
        synchronized (lock) {
            lock.notifyAll();
        }
        Thread t = thread;
        thread = null;
        if (t != null) {
            try {
                t.join(800);
            } catch (InterruptedException ignore) {}
        }
    }

    // ---------------------------------------------------------------- render thread

    private static int compile(int type, String src) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, src);
        GLES30.glCompileShader(s);
        int[] ok = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES30.glGetShaderInfoLog(s);
            GLES30.glDeleteShader(s);
            throw new RuntimeException("shader: " + log);
        }
        return s;
    }

    private String readShader() throws Exception {
        try (InputStream in = getContext().getAssets().open("tide.frag")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    private void renderLoop(SurfaceTexture st, int w, int h) {
        EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
        EGLContext ctx = EGL14.EGL_NO_CONTEXT;
        EGLSurface surf = EGL14.EGL_NO_SURFACE;
        int prog = 0;
        try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] ver = new int[2];
            if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) {
                throw new RuntimeException("eglInitialize");
            }
            int[] cfgAttr = {
                EGL14.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT_KHR
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            };
            EGLConfig[] cfgs = new EGLConfig[1];
            int[] num = new int[1];
            if (!EGL14.eglChooseConfig(dpy, cfgAttr, 0, cfgs, 0, 1, num, 0) || num[0] < 1) {
                throw new RuntimeException("eglChooseConfig");
            }
            int[] ctxAttr = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE};
            ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, ctxAttr, 0);
            if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
                throw new RuntimeException("eglCreateContext");
            }
            surf = EGL14.eglCreateWindowSurface(dpy, cfgs[0], st, new int[]{EGL14.EGL_NONE}, 0);
            if (surf == null || surf == EGL14.EGL_NO_SURFACE) {
                throw new RuntimeException("eglCreateWindowSurface");
            }
            if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) {
                throw new RuntimeException("eglMakeCurrent");
            }

            int vs = compile(GLES30.GL_VERTEX_SHADER, VERTEX);
            int fs = compile(GLES30.GL_FRAGMENT_SHADER, readShader());
            prog = GLES30.glCreateProgram();
            GLES30.glAttachShader(prog, vs);
            GLES30.glAttachShader(prog, fs);
            GLES30.glLinkProgram(prog);
            int[] ok = new int[1];
            GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, ok, 0);
            if (ok[0] == 0) {
                throw new RuntimeException("link: " + GLES30.glGetProgramInfoLog(prog));
            }
            GLES30.glDeleteShader(vs);
            GLES30.glDeleteShader(fs);

            int uRes = GLES30.glGetUniformLocation(prog, "u_res");
            int uGeo = GLES30.glGetUniformLocation(prog, "u_geo");
            int uLight = GLES30.glGetUniformLocation(prog, "u_light");
            int uBase = GLES30.glGetUniformLocation(prog, "u_base");
            int uDeep = GLES30.glGetUniformLocation(prog, "u_deep");
            int uFx = GLES30.glGetUniformLocation(prog, "u_fx");
            int uBlob = GLES30.glGetUniformLocation(prog, "u_blob");
            int uBbox = GLES30.glGetUniformLocation(prog, "u_bbox");
            int uLevel = GLES30.glGetUniformLocation(prog, "u_level");
            int uDp = GLES30.glGetUniformLocation(prog, "u_dp");
            int uPn = GLES30.glGetUniformLocation(prog, "u_pn");
            int uCn = GLES30.glGetUniformLocation(prog, "u_cn");
            int uYs = GLES30.glGetUniformLocation(prog, "u_ys");
            int uYb = GLES30.glGetUniformLocation(prog, "u_yb");
            int uP = GLES30.glGetUniformLocation(prog, "u_p");
            int uC = GLES30.glGetUniformLocation(prog, "u_c");
            int uB = GLES30.glGetUniformLocation(prog, "u_b");
            int uSlope = GLES30.glGetUniformLocation(prog, "u_slope");
            int uIdle = GLES30.glGetUniformLocation(prog, "u_idle");
            int uHasBg = GLES30.glGetUniformLocation(prog, "u_hasBg");
            int uBg = GLES30.glGetUniformLocation(prog, "u_bg");

            int[] tex = new int[1];
            GLES30.glGenTextures(1, tex, 0);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0]);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            boolean hasBg = false;

            float[] lys = new float[N1], lyb = new float[N1], lpp = new float[MP * 3], lcc = new float[MC * 3], lbb = new float[MB * 3], lm = new float[M_SIZE];
            int lpn, lcn;

            while (running) {
                synchronized (lock) {
                    while (!dirty && running) {
                        lock.wait();
                    }
                    if (!running) {
                        break;
                    }
                    dirty = false;
                    System.arraycopy(ys, 0, lys, 0, N1);
                    System.arraycopy(yb, 0, lyb, 0, N1);
                    System.arraycopy(pp, 0, lpp, 0, MP * 3);
                    System.arraycopy(cc, 0, lcc, 0, MC * 3);
                    System.arraycopy(bb, 0, lbb, 0, MB * 3);
                    System.arraycopy(misc, 0, lm, 0, M_SIZE);
                    lpn = pn;
                    lcn = cn;
                    if (background != null && (backgroundDirty || !hasBg)) {
                        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, background, 0);
                        backgroundDirty = false;
                        hasBg = true;
                    }
                }
                GLES30.glViewport(0, 0, w, h);
                GLES30.glClearColor(0f, 0f, 0f, 0f);
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
                GLES30.glUseProgram(prog);
                GLES30.glUniform2f(uRes, w, h);
                GLES30.glUniform4f(uGeo, lm[M_GEO], lm[M_GEO + 1], lm[M_GEO + 2], lm[M_GEO + 3]);
                GLES30.glUniform3f(uLight, lm[M_LIGHT], lm[M_LIGHT + 1], lm[M_LIGHT + 2]);
                GLES30.glUniform3f(uBase, lm[M_BASE], lm[M_BASE + 1], lm[M_BASE + 2]);
                GLES30.glUniform3f(uDeep, lm[M_DEEP], lm[M_DEEP + 1], lm[M_DEEP + 2]);
                GLES30.glUniform4f(uFx, lm[M_FX], lm[M_FX + 1], lm[M_FX + 2], lm[M_FX + 3]);
                GLES30.glUniform4f(uBlob, lm[M_BLOB], lm[M_BLOB + 1], lm[M_BLOB + 2], lm[M_BLOB + 3]);
                GLES30.glUniform4f(uBbox, lm[M_BBOX], lm[M_BBOX + 1], lm[M_BBOX + 2], lm[M_BBOX + 3]);
                GLES30.glUniform1f(uLevel, lm[M_LEVEL]);
                GLES30.glUniform1f(uDp, lm[M_DP]);
                GLES30.glUniform1i(uPn, lpn);
                GLES30.glUniform1i(uCn, lcn);
                GLES30.glUniform1fv(uYs, N1, lys, 0);
                GLES30.glUniform1fv(uYb, N1, lyb, 0);
                GLES30.glUniform3fv(uP, MP, lpp, 0);
                GLES30.glUniform3fv(uC, MC, lcc, 0);
                GLES30.glUniform3fv(uB, MB, lbb, 0);
                GLES30.glUniform1f(uSlope, lm[M_SLOPE]);
                GLES30.glUniform1f(uIdle, lm[M_IDLE]);
                GLES30.glUniform1f(uHasBg, hasBg ? 1f : 0f);
                GLES30.glUniform1i(uBg, 0);
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
                if (!EGL14.eglSwapBuffers(dpy, surf)) {
                    throw new RuntimeException("eglSwapBuffers");
                }
                int err = GLES30.glGetError();
                if (err != GLES30.GL_NO_ERROR) {
                    throw new RuntimeException("GL error " + err);
                }
                ready = true;
            }
        } catch (Throwable t) {
            Log.e(TAG, "Tide GL renderer disabled, falling back to Canvas", t);
            failed = true;
            ready = false;
        } finally {
            try {
                if (dpy != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (prog != 0) {
                        GLES30.glDeleteProgram(prog);
                    }
                    if (surf != EGL14.EGL_NO_SURFACE) {
                        EGL14.eglDestroySurface(dpy, surf);
                    }
                    if (ctx != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(dpy, ctx);
                    }
                    EGL14.eglTerminate(dpy);
                }
            } catch (Throwable ignore) {}
        }
    }

    // ---------------------------------------------------------------- shaders

    private static final String VERTEX =
        "#version 300 es\n" +
        "void main(){\n" +
        "  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));\n" +
        "  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n" +
        "}\n";
}
