package android.print;

import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;

/** يكتب ناتج PrintDocumentAdapter في ملف PDF مباشرة، بلا نافذة طباعة. في هذه الحزمة لأن منشئات الردود هنا غير معلنة. */
public final class PdfPrint {
    public interface Done { void ok(); void fail(String why); }

    private PdfPrint() {}

    public static void print(final PrintDocumentAdapter a, PrintAttributes at, final ParcelFileDescriptor out, final CancellationSignal cs, final Done d) {
        a.onStart();
        a.onLayout(null, at, cs, new PrintDocumentAdapter.LayoutResultCallback() {
            @Override public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
                a.onWrite(new PageRange[]{PageRange.ALL_PAGES}, out, cs, new PrintDocumentAdapter.WriteResultCallback() {
                    @Override public void onWriteFinished(PageRange[] pages) { a.onFinish(); if (pages != null && pages.length > 0) d.ok(); else d.fail("no pages"); }
                    @Override public void onWriteFailed(CharSequence e) { a.onFinish(); d.fail("write " + e); }
                    @Override public void onWriteCancelled() { a.onFinish(); d.fail("cancelled"); }
                });
            }
            @Override public void onLayoutFailed(CharSequence e) { a.onFinish(); d.fail("layout " + e); }
            @Override public void onLayoutCancelled() { a.onFinish(); d.fail("cancelled"); }
        }, new Bundle());
    }
}
