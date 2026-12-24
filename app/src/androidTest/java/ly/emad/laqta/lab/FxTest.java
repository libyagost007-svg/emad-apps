package ly.emad.laqta.lab;

import static ly.emad.laqta.lab.Lab.*;
import static org.junit.Assert.*;
import android.graphics.*;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.GLES20;
import androidx.annotation.OptIn;
import androidx.media3.common.util.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.*;
import java.nio.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;

/** Compiles every shader on Android's own GL, draws it, checks for errors, times it, and keeps one picture of each. */
@RunWith(AndroidJUnit4.class)
@OptIn(markerClass = UnstableApi.class)
public class FxTest {
    @Test public void all() throws Exception {
        EGLDisplay d = GlUtil.getDefaultEglDisplay(); EGLContext c = GlUtil.createEglContext(d); GlUtil.createFocusedPlaceholderEglSurface(c, d);
        log("gl", "renderer", GLES20.glGetString(GLES20.GL_RENDERER), "version", GLES20.glGetString(GLES20.GL_VERSION));
        int W = 540, H = 960; Bitmap src = Bitmap.createScaledBitmap(BitmapFactory.decodeFile(IN + "photo.jpg"), W, H, true);
        Matrix fl = new Matrix(); fl.setScale(1, -1); int tex = GlUtil.createTexture(Bitmap.createBitmap(src, 0, 0, W, H, fl, true));
        int ot = GlUtil.createTexture(W, H, false), fb = GlUtil.createFboForTexture(ot);
        JSONArray a = fx(); int bad = 0; double base = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i); String n = x.getString("kind") + "_" + x.getString("id");
            try {
                GlProgram g = Fx.program(x.getString("frag")); GlUtil.focusFramebufferUsingCurrentContext(fb, W, H);
                float[] p = {1.3f, .9f, .85f, .5f, 1}; for (int j = 0; j < 3; j++) Fx.draw(g, tex, W, H, p); GLES20.glFinish();
                long t = System.nanoTime(); for (int j = 0; j < 12; j++) { p[0] += .033f; Fx.draw(g, tex, W, H, p); GLES20.glFinish(); } double ms = (System.nanoTime() - t) / 12e6;
                ByteBuffer b = ByteBuffer.allocateDirect(W * H * 4); GLES20.glReadPixels(0, 0, W, H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b); b.rewind(); Bitmap o = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); o.copyPixelsFromBuffer(b);
                try (OutputStream s = new FileOutputStream(out("fx_" + n + ".jpg"))) { Bitmap.createBitmap(o, 0, 0, W, H, fl, true).compress(Bitmap.CompressFormat.JPEG, 80, s); }
                g.delete(); log("fx", "id", n, "ms540x960", String.format(java.util.Locale.US, "%.2f", ms));
            } catch (Throwable e) { bad++; log("fx", "id", n, "FAILED", e); }
        }
        assertEquals(0, bad);
    }
}
