package ly.emad.directchat;

import android.content.Context;
import android.content.pm.PackageManager;

final class Version {

    private Version() {}

    static String of(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }
}
