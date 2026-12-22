package ly.emad.cards;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * خانات الرقم السري كعناصر واجهة حقيقية — تُرسم دائمًا عبر مسار التخطيط العادي،
 * فلا تعتمد على توقيت onDraw (الذي كان يفشل في عرضها قبل أول رقم).
 * الشكل: [عين] [خانة][خانة][خانة][خانة]، وفوق الكل حقل إدخال خفي يلتقط الكتابة.
 */
public final class PinBoxes extends FrameLayout {

    private static final int EMPTY_FILL = 0xFFF4F6FA, LINE = 0xFFB4BCC8, INK = 0xFF1B222B, RED = 0xFFD9534F;
    private int acc = 0xFF8C7446, light = 0xFFE6D6B0;
    private final float d;
    private final TextView[] box = new TextView[4];
    private final EditText input;
    private final ImageView eye;
    private boolean shown = false, error = false;
    private int lastN = 0;
    private Runnable onEdit;

    public PinBoxes(Context c) { this(c, null); }

    /** للاستعمال من ملف الواجهة (خانة الشراء) بنفس شكل خانات الاستعلام. */
    public PinBoxes(Context c, android.util.AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;

        LinearLayout rowWrap = new LinearLayout(c);
        rowWrap.setLayoutDirection(LAYOUT_DIRECTION_LTR); // ترتيب الخانات والعين ثابت
        rowWrap.setGravity(Gravity.CENTER_VERTICAL);

        eye = new ImageView(c);
        eye.setImageResource(R.drawable.ic_eye);
        eye.setColorFilter(acc);
        eye.setPadding((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
        LinearLayout.LayoutParams eyeLp = new LinearLayout.LayoutParams((int) (32 * d), (int) (32 * d));
        eyeLp.rightMargin = (int) (10 * d);
        rowWrap.addView(eye, eyeLp);
        eye.setOnClickListener(v -> toggleShown());

        for (int i = 0; i < 4; i++) {
            TextView b = new TextView(c);
            b.setGravity(Gravity.CENTER);
            b.setTextColor(acc);
            b.setTextSize(24);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (56 * d), (int) (58 * d));
            lp.leftMargin = i == 0 ? 0 : (int) (10 * d);
            rowWrap.addView(b, lp);
            box[i] = b;
        }

        addView(rowWrap, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        input = new EditText(c);
        input.setBackground(null);
        input.setTextColor(Color.TRANSPARENT);
        input.setHintTextColor(Color.TRANSPARENT);
        input.setHighlightColor(Color.TRANSPARENT);
        input.setCursorVisible(false);
        input.setLongClickable(false);
        input.setTextIsSelectable(false);
        input.setTextSize(1);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        input.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        input.setContentDescription(c.getString(R.string.pin_hint));
        addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // الخانات فوق الحقل الشفاف: ضغطة العين تفتح/تخفي، وضغطة الخانات تعدّي للحقل وتفتح لوحة المفاتيح
        rowWrap.bringToFront();
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (error) error = false;
                int n = getPin().length();
                render();
                if (n > lastN && n >= 1 && n <= 4) fadeStar(box[n - 1]); // تلاشٍ ناعم عند ظهور النجمة
                lastN = n;
                if (onEdit != null) onEdit.run();
            }
            public void afterTextChanged(Editable s) { }
        });
        input.setOnFocusChangeListener((v, f) -> render());
        render();
    }

    public void setColors(int acc, int light) {
        this.acc = acc;
        this.light = light;
        eye.setColorFilter(acc);
        render();
    }

    public void setOnEdit(Runnable r) { onEdit = r; }

    public String getPin() { return input.getText() == null ? "" : input.getText().toString(); }

    /** نفس واجهة الخانة القديمة عشان باقي الشاشة ما يتغيرش. */
    public CharSequence getText() { return getPin(); }

    public void setText(CharSequence t) { input.setText(t == null ? "" : t); input.setSelection(input.length()); }

    /** يركّز على الخانة ويفتح لوحة الأرقام. */
    public void focusAndShowKeyboard() {
        input.requestFocus();
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    }

    /** الحقل الخفي — لطلب التركيز وإظهار لوحة المفاتيح من الخارج. */
    public EditText field() { return input; }

    public void toggleShown() {
        shown = !shown;
        int sel = input.getSelectionEnd();
        input.setInputType(InputType.TYPE_CLASS_NUMBER
                | (shown ? InputType.TYPE_NUMBER_VARIATION_NORMAL : InputType.TYPE_NUMBER_VARIATION_PASSWORD));
        input.setTextColor(Color.TRANSPARENT);
        if (sel >= 0) input.setSelection(Math.min(sel, input.length()));
        eye.setImageResource(shown ? R.drawable.ic_eye_off : R.drawable.ic_eye);
        render();
    }

    /** رقم ناقص: اهتزاز وحواف حمراء. */
    public void error() {
        error = true;
        android.animation.ObjectAnimator.ofFloat(this, View.TRANSLATION_X,
                0, -9 * d, 8 * d, -5 * d, 3 * d, 0).setDuration(450).start();
        render();
    }

    private GradientDrawable bg(int stroke, int fill, float sw) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(13 * d);
        g.setStroke(Math.max(1, (int) (sw * d)), stroke);
        return g;
    }

    private void render() {
        String t = getPin();
        int n = t.length();
        boolean focused = input.isFocused();
        for (int i = 0; i < 4; i++) {
            boolean active = focused && !error && i == n;
            int stroke = error ? RED : (active ? acc : LINE);
            int fill = error ? 0xFFFFF4F4 : (active ? 0xFFFFFFFF : EMPTY_FILL);
            box[i].setBackground(bg(stroke, fill, active ? 2.5f : 2f));
            box[i].setTextColor(acc);
            box[i].setText(i < n ? (shown ? String.valueOf(t.charAt(i)) : "\u2731") : "");
        }
    }

    /** تلاشٍ ناعم للنجمة عند كتابة رقم — تتغير شفافية لون النص فقط دون حدود الخانة. */
    private void fadeStar(final TextView b) {
        b.setTextColor(acc & 0x00FFFFFF); // ابدأ شفافًا لتجنب أي وميض قبل أول إطار
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(0, 255);
        va.setDuration(220);
        va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                int al = (Integer) a.getAnimatedValue();
                b.setTextColor((acc & 0x00FFFFFF) | (al << 24));
            }
        });
        va.start();
    }
}
