package ly.emad.otphost;

import android.app.PendingIntent;
import android.app.assist.AssistStructure;
import android.content.Intent;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.Dataset;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.InlinePresentation;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveRequest;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;
import android.widget.inline.InlinePresentationSpec;

import androidx.autofill.inline.v1.InlineSuggestionUi;

import java.util.List;

/** Test-only autofill service: for a field whose autofill hint is «username», one suggestion «test-user», shown inline in the
 *  keyboard when the keyboard asks for inline suggestions (as Samsung's service does on his phone), and as a list otherwise. */
public class TestAutofill extends AutofillService {
    @Override public void onFillRequest(FillRequest req, CancellationSignal cancel, FillCallback cb) {
        List<FillContext> ctx = req.getFillContexts();
        AutofillId id = ctx.isEmpty() ? null : find(ctx.get(ctx.size() - 1).getStructure());
        if (id == null) { cb.onSuccess(null); return; }
        RemoteViews list = new RemoteViews(getPackageName(), android.R.layout.simple_list_item_1);
        list.setTextViewText(android.R.id.text1, "test-user");
        Dataset.Builder d = new Dataset.Builder();
        InlinePresentation inline = null;
        if (req.getInlineSuggestionsRequest() != null && !req.getInlineSuggestionsRequest().getInlinePresentationSpecs().isEmpty()) {
            InlinePresentationSpec spec = req.getInlineSuggestionsRequest().getInlinePresentationSpecs().get(0);
            PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, CodeActivity.class), PendingIntent.FLAG_IMMUTABLE);
            inline = new InlinePresentation(InlineSuggestionUi.newContentBuilder(pi).setTitle("test-user").build().getSlice(), spec, false);
        }
        if (inline != null) d.setValue(id, AutofillValue.forText("test-user"), list, inline);
        else d.setValue(id, AutofillValue.forText("test-user"), list);
        cb.onSuccess(new FillResponse.Builder().addDataset(d.build()).build());
    }

    private static AutofillId find(AssistStructure s) {
        for (int i = 0; i < s.getWindowNodeCount(); i++) {
            AutofillId id = find(s.getWindowNodeAt(i).getRootViewNode());
            if (id != null) return id;
        }
        return null;
    }

    private static AutofillId find(AssistStructure.ViewNode n) {
        String[] h = n.getAutofillHints();
        if (h != null) for (String x : h) if ("username".equals(x)) return n.getAutofillId();
        for (int i = 0; i < n.getChildCount(); i++) {
            AutofillId id = find(n.getChildAt(i));
            if (id != null) return id;
        }
        return null;
    }

    @Override public void onSaveRequest(SaveRequest req, SaveCallback cb) { cb.onSuccess(); }
}
