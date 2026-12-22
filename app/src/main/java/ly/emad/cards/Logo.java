package ly.emad.cards;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** يعرض assets/logos/<id>.png إن وُجد، وإلا الأحرف الأولى من الاسم. */
final class Logo {

    private static final int SIZE = 256;

    private Logo() {}

    static void show(View holder, String id, String name) {
        ImageView image = holder.findViewById(R.id.logo);
        TextView letters = holder.findViewById(R.id.letters);
        Bitmap b = load(holder.getContext(), id);
        image.setVisibility(b == null ? View.GONE : View.VISIBLE);
        letters.setVisibility(b == null ? View.VISIBLE : View.GONE);
        if (b != null) image.setImageBitmap(b);
        else letters.setText(initials(name));
    }

    static Bitmap load(Context c, String id) {
        File own = file(c, id);
        if (own.exists()) return BitmapFactory.decodeFile(own.getPath());
        try (InputStream in = c.getAssets().open("logos/" + id + ".png")) {
            return BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            return null; // لم يُضف شعاره بعد
        }
    }

    private static File file(Context c, String id) {
        return new File(c.getFilesDir(), "logo_" + id + ".png");
    }

    static boolean hasOwn(Context c, String id) {
        return file(c, id).exists();
    }

    static void remove(Context c, String id) {
        file(c, id).delete();
    }

    /** يحفظ صورة اختارها المستخدم، مصغّرة داخل مربع دون قص. */
    static boolean save(Context c, String id, Uri picture) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(picture)) {
            BitmapFactory.decodeStream(in, null, o);
        } catch (IOException | RuntimeException e) {
            return false;
        }
        if (o.outWidth <= 0 || o.outHeight <= 0) return false;
        int side = Math.max(o.outWidth, o.outHeight);
        o.inJustDecodeBounds = false;
        o.inSampleSize = Math.max(1, Integer.highestOneBit(side / SIZE));
        Bitmap source;
        try (InputStream in = c.getContentResolver().openInputStream(picture)) {
            source = BitmapFactory.decodeStream(in, null, o);
        } catch (IOException | RuntimeException e) {
            return false;
        }
        if (source == null) return false;
        float scale = (float) SIZE / Math.max(source.getWidth(), source.getHeight());
        float w = source.getWidth() * scale;
        float h = source.getHeight() * scale;
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(source, null, new RectF((SIZE - w) / 2, (SIZE - h) / 2,
                (SIZE + w) / 2, (SIZE + h) / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
        try (OutputStream to = new FileOutputStream(file(c, id))) {
            return out.compress(Bitmap.CompressFormat.PNG, 100, to);
        } catch (IOException e) {
            return false;
        }
    }

    static String initials(String name) {
        StringBuilder out = new StringBuilder();
        int words = 0;
        for (String w : name.split(" ")) {
            if (w.equals("مصرف") || w.equals("المصرف")) continue;
            String s = w.startsWith("وال") ? w.substring(3)
                    : w.startsWith("ال") || w.startsWith("لل") ? w.substring(2) : w;
            if (s.isEmpty() || words == 2) continue;
            if (words++ > 0) out.append(' ');
            out.append(s.charAt(0));
        }
        return out.toString();
    }
}
