package ly.emad.sada;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.text.TextUtils;

/** يحوّل رقم الهاتف إلى اسم جهة الاتصال المخزّنة إن وُجدت. */
public class Contacts {

    /** يُرجع اسم جهة الاتصال للرقم، أو الرقم نفسه إن لم يُعثر عليه. */
    public static String nameFor(Context ctx, String number) {
        if (TextUtils.isEmpty(number)) return number;
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            String[] proj = { ContactsContract.PhoneLookup.DISPLAY_NAME };
            try (Cursor c = ctx.getContentResolver().query(uri, proj, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String name = c.getString(0);
                    if (!TextUtils.isEmpty(name)) return name;
                }
            }
        } catch (Throwable ignore) {}
        return number;
    }
}
