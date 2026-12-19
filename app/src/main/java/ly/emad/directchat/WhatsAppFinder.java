package ly.emad.directchat;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Process;
import android.os.UserHandle;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** يجمع كل نسخ واتساب: الأصلية والأعمال والمعدّلة، ثم النسخ المكررة من النظام. */
final class WhatsAppFinder {

    static final class Copy {
        final String label;
        final String packageName;
        final Drawable icon;
        final UserHandle user;         // null للنسخة العادية
        final ComponentName launcher;  // للنسخة المكررة فقط

        Copy(String label, String packageName, Drawable icon, UserHandle user, ComponentName launcher) {
            this.label = label;
            this.packageName = packageName;
            this.icon = icon;
            this.user = user;
            this.launcher = launcher;
        }

        boolean isClone() {
            return user != null;
        }
    }

    private WhatsAppFinder() {}

    static Intent chatIntent(String digits) {
        Uri.Builder uri = new Uri.Builder().scheme("whatsapp").authority("send")
                .appendQueryParameter("phone", digits);
        return new Intent(Intent.ACTION_VIEW, uri.build());
    }

    static List<Copy> find(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> packages = new LinkedHashSet<>();
        List<Copy> copies = new ArrayList<>();

        for (ResolveInfo r : pm.queryIntentActivities(chatIntent("218910000000"), 0)) {
            if (packages.add(r.activityInfo.packageName)) {
                copies.add(new Copy(
                        r.activityInfo.applicationInfo.loadLabel(pm).toString(),
                        r.activityInfo.packageName,
                        r.activityInfo.applicationInfo.loadIcon(pm), null, null));
            }
        }

        // النسخ المكررة (التطبيق المزدوج / Dual Messenger) تعيش في ملف مستخدم منفصل
        packages.add("com.whatsapp");
        packages.add("com.whatsapp.w4b");
        try {
            LauncherApps la = c.getSystemService(LauncherApps.class);
            for (UserHandle user : la.getProfiles()) {
                if (user.equals(Process.myUserHandle())) continue;
                for (String p : packages) {
                    try {
                        for (LauncherActivityInfo a : la.getActivityList(p, user)) {
                            copies.add(new Copy(a.getLabel().toString(), p,
                                    a.getBadgedIcon(0), user, a.getComponentName()));
                        }
                    } catch (RuntimeException ignored) {
                        // الشركة المصنّعة تمنع قراءة هذا الملف
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // لا توجد ملفات أخرى متاحة
        }
        return copies;
    }

    static void openClone(Context c, Copy copy) {
        c.getSystemService(LauncherApps.class)
                .startMainActivity(copy.launcher, copy.user, null, null);
    }
}
