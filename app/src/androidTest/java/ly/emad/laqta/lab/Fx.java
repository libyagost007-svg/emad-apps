package ly.emad.laqta.lab;

import android.content.Context;
import android.opengl.GLES20;
import androidx.annotation.OptIn;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.*;
import androidx.media3.effect.*;

/** One of our own shaders as a Media3 effect. Times are seconds on the effect's own clock. */
@OptIn(markerClass = UnstableApi.class)
final class Fx implements GlEffect {
    interface Args { /** t, k, b, p, s */ float[] at(double sec); }
    static final String VERT = "attribute vec4 aFramePosition; varying vec2 v; void main(){ v = aFramePosition.xy*0.5+0.5; gl_Position = aFramePosition; }";
    final String frag; final Args args; static volatile long firstUs = -1, lastUs = -1; static volatile int frames;
    Fx(String frag, Args args) { this.frag = frag; this.args = args; }

    static void draw(GlProgram g, int tex, int w, int h, float[] a) throws GlUtil.GlException {
        g.use();
        g.setSamplerTexIdUniform("T", tex, 0);
        g.setFloatsUniformIfPresent("R", new float[]{w, h});
        String[] n = {"t", "k", "b", "p", "s"};
        for (int i = 0; i < 5; i++) g.setFloatsUniformIfPresent(n[i], new float[]{a[i]});
        g.bindAttributesAndUniforms();
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GlUtil.checkGlError();
    }
    static GlProgram program(String frag) throws GlUtil.GlException {
        GlProgram g = new GlProgram(VERT, frag);
        g.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE);
        return g;
    }
    @Override public GlShaderProgram toGlShaderProgram(Context c, boolean hdr) throws VideoFrameProcessingException {
        try {
            GlProgram g = program(frag);
            return new BaseGlShaderProgram(hdr, 1) {
                int w, h;
                @Override public Size configure(int a, int b) { w = a; h = b; return new Size(a, b); }
                @Override public void drawFrame(int tex, long us) throws VideoFrameProcessingException {
                    if (firstUs < 0) firstUs = us; lastUs = us; frames++;
                    try { draw(g, tex, w, h, args.at(us / 1e6)); } catch (GlUtil.GlException e) { throw new VideoFrameProcessingException(e, us); }
                }
                @Override public void release() throws VideoFrameProcessingException { super.release(); try { g.delete(); } catch (GlUtil.GlException e) { throw new VideoFrameProcessingException(e); } }
            };
        } catch (GlUtil.GlException e) { throw new VideoFrameProcessingException(e); }
    }
}
