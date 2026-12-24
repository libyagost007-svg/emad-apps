package ly.emad.midad.kb;

import static org.junit.Assert.*;

import android.text.InputType;

import org.junit.Test;

/** 3.1.6: smart touch stays off in password, number, e-mail and web fields. */
public class SmartFieldTest {
    static final int T = InputType.TYPE_CLASS_TEXT;

    @Test public void plainTextOnly() {
        assertTrue(SmartTouch.fieldAllows(T));
        assertTrue(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        assertTrue(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE));
        assertTrue(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_PERSON_NAME));
        assertFalse(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        assertFalse(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
        assertFalse(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD));
        assertFalse(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
        assertFalse(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS));
        assertFalse(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_VARIATION_URI));
        assertFalse(SmartTouch.fieldAllows(T | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        assertFalse(SmartTouch.fieldAllows(InputType.TYPE_CLASS_NUMBER));
        assertFalse(SmartTouch.fieldAllows(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD));
        assertFalse(SmartTouch.fieldAllows(InputType.TYPE_CLASS_PHONE));
        assertFalse(SmartTouch.fieldAllows(InputType.TYPE_CLASS_DATETIME));
    }
}
