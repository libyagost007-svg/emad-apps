package ly.emad.midad.smart;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import ly.emad.midad.core.AppIcons;

/** Draws one of the shared line icons (core.AppIcons). */
public class IconView extends View {
    String name;
    int color;
    float sizePx;

    public IconView(Context c, String name, int color, float sizePx) {
        super(c);
        this.name = name;
        this.color = color;
        this.sizePx = sizePx;
    }

    public void set(String name, int color) { this.name = name; this.color = color; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        AppIcons.draw(c, name, getWidth() / 2f, getHeight() / 2f, sizePx, color);
    }
}
