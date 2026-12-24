package ly.emad.midad;

import android.os.Bundle;

import androidx.autofill.inline.UiVersions;
import androidx.autofill.inline.common.TextViewStyle;
import androidx.autofill.inline.v1.InlineSuggestionUi;

/** 3.1.6: the look the phone's autofill service draws its suggestions in (title colour and size); only androidx.autofill
 *  knows the format. Loaded by name from {@link MidadIME}, so the rest compiles without androidx on the local check. */
public final class AfStyle {
    private AfStyle() { }

    public static Bundle style(int textColor) {
        InlineSuggestionUi.Style s = InlineSuggestionUi.newStyleBuilder()
                .setTitleStyle(new TextViewStyle.Builder().setTextColor(textColor).setTextSize(14).build())
                .setSubtitleStyle(new TextViewStyle.Builder().setTextColor(textColor).setTextSize(12).build())
                .build();
        return UiVersions.newStylesBuilder().addStyle(s).build();
    }
}
