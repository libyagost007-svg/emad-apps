package ly.emad.midad.smart;

import android.app.PendingIntent;
import android.app.assist.AssistStructure;
import android.content.Intent;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveInfo;
import android.service.autofill.SaveRequest;
import android.view.autofill.AutofillId;
import android.widget.RemoteViews;

import java.util.List;

/** System autofill: offers "open passwords" on login and card forms; the fill happens after the fingerprint check. Offers to save new logins. */
public class VaultAutofillService extends AutofillService {

    static RemoteViews label(String pkg, String text) {
        RemoteViews rv = new RemoteViews(pkg, android.R.layout.simple_list_item_1);
        rv.setTextViewText(android.R.id.text1, text);
        return rv;
    }

    @Override public void onFillRequest(FillRequest req, CancellationSignal cancel, FillCallback cb) {
        List<FillContext> ctxs = req.getFillContexts();
        if (ctxs.isEmpty()) { cb.onSuccess(null); return; }
        AssistStructure s = ctxs.get(ctxs.size() - 1).getStructure();
        AutofillFields f = AutofillFields.parse(s);
        if (f.empty() || getPackageName().equals(f.pkg)) { cb.onSuccess(null); return; }
        Intent i = new Intent(this, VaultAutofillActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 1001, i, PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_MUTABLE);
        FillResponse.Builder b = new FillResponse.Builder();
        b.setAuthentication(f.ids(), pi.getIntentSender(), label(getPackageName(), "🔒  املأ من كلمات المرور في مِداد"));
        if (f.pass != null) {
            int type = SaveInfo.SAVE_DATA_TYPE_PASSWORD | (f.user != null ? SaveInfo.SAVE_DATA_TYPE_USERNAME : 0);
            SaveInfo.Builder sb = new SaveInfo.Builder(type, new AutofillId[]{f.pass});
            if (f.user != null) sb.setOptionalIds(new AutofillId[]{f.user});
            b.setSaveInfo(sb.build());
        }
        cb.onSuccess(b.build());
    }

    @Override public void onSaveRequest(SaveRequest req, SaveCallback cb) {
        List<FillContext> ctxs = req.getFillContexts();
        if (ctxs.isEmpty()) { cb.onSuccess(); return; }
        AutofillFields f = AutofillFields.parse(ctxs.get(ctxs.size() - 1).getStructure());
        if (f.passValue == null || f.passValue.isEmpty()) { cb.onSuccess(); return; }
        Intent i = new Intent(this, VaultAutofillActivity.class)
                .putExtra(VaultAutofillActivity.EXTRA_SAVE, true)
                .putExtra("user", f.userValue == null ? "" : f.userValue)
                .putExtra("pass", f.passValue)
                .putExtra("pkg", f.pkg)
                .putExtra("domain", f.webDomain);
        PendingIntent pi = PendingIntent.getActivity(this, 1002, i, PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        cb.onSuccess(pi.getIntentSender());
    }
}
