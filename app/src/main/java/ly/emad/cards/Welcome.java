package ly.emad.cards;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

/** شاشة الافتتاح: شعار على أسود، ثم يصعد ويظهر المشهد والكروت والزران. */
final class Welcome {

    private static final long HOLD = 900;
    private static final long RISE = 700;
    private static final long LOOP = 9000;
    private static final PathInterpolator SMOOTH = new PathInterpolator(0.3f, 0f, 0.1f, 1f);

    // لكل كرت: مركزه أفقيًا ورأسيًا وعرضه نسبةً إلى الشاشة
    private static final float[][] PLACE = {
            {0.52f, 0.500f, 0.98f},   // كشف الحساب والرصيد (في الأمام)
            {0.70f, 0.355f, 0.74f},   // ليبيانا
            {0.30f, 0.330f, 0.74f},   // المدار
            {0.52f, 0.215f, 0.62f}};  // ليبيا للاتصالات (في الخلف)
    private static final float MARK_Y = 0.085f;
    private static final float ENTER_Y = 0.735f; // مركز بنر الدخول نسبةً إلى الشاشة
    private static final float RATIO = 760f / 1000f;

    private final View root;
    private final View page;
    private final View scene;
    private final View mark;
    private final View buttons;
    private final View[] cards;
    private final CubeShow cube;
    private final Runnable opened;
    private final Runnable reveal = this::reveal;
    private final float dp;
    private ValueAnimator drift;
    private boolean dragging;
    private boolean revealed;
    private boolean leaving;
    private boolean active;

    Welcome(View root, View page, Runnable opened, Runnable history) {
        this.root = root;
        this.page = page;
        this.opened = opened;
        dp = root.getResources().getDisplayMetrics().density;
        scene = root.findViewById(R.id.scene);
        mark = root.findViewById(R.id.mark);
        buttons = root.findViewById(R.id.buttons);
        cards = new View[]{root.findViewById(R.id.card_a), root.findViewById(R.id.card_b),
                root.findViewById(R.id.card_c), root.findViewById(R.id.card_d)};
        cube = root.findViewById(R.id.cube);
        setupSwipe();
        buttons.setVisibility(View.INVISIBLE);
    }

    boolean showing() {
        return root.getVisibility() == View.VISIBLE && !leaving;
    }

    void play() { play(false); }

    /** again: رجوع للتطبيق بدون شاشة النظام الافتتاحية، فالشعار يظهر بحركته هنا. */
    void play(boolean again) { play(again, false); }

    /** afterIntro: بعد فيديو الافتتاح الشعار ظاهر من قبل، فنكمل مباشرة بدون تجميع الزجاج. */
    void play(boolean again, boolean afterIntro) {
        page.setVisibility(View.INVISIBLE);
        if (afterIntro) {
            root.setOnClickListener(v -> reveal());
            root.postDelayed(reveal, 200);
            return;
        }
        // لمسة واحدة تتجاوز الانتظار
        root.setOnClickListener(v -> reveal());
        // الشعار يتجمع من قطع زجاج في النص، وبعدها يطلع لفوق
        boolean anim = ValueAnimator.areAnimatorsEnabled();
        if (anim) ((GlassMark) mark).play();
        if (anim) IntroSound.play(root.getContext());
        root.postDelayed(reveal, anim ? GlassMark.duration() + 150 : 0);
    }

    /** قبل الفيديو: الواجهة مخفية تحت شاشة الدخول. */
    void hold() {
        page.setVisibility(View.INVISIBLE);
    }

    void skip() {
        root.setVisibility(View.GONE);
        opened.run();
    }

    private void reveal() {
        int w = root.getWidth();
        int h = root.getHeight();
        if (revealed) return;
        if (w == 0 || h == 0) {
            root.postDelayed(reveal, 50);
            return;
        }
        revealed = true;
        root.removeCallbacks(reveal);

        mark.animate().translationY(h * (MARK_Y - 0.5f)).alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(0).setDuration(RISE).setInterpolator(SMOOTH);
        scene.setScaleX(1.08f);
        scene.setScaleY(1.08f);
        scene.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(1100)
                .setInterpolator(new DecelerateInterpolator(1.6f));

        // على الشاشات القصيرة يصغر الكرت بدل أن يغطي الشعار أو الأزرار
        float unit = Math.min(w, h * 0.42f);
        for (int i = 0; i < cards.length; i++) {
            View c = cards[i];
            int cw = Math.round(unit * PLACE[i][2]);
            int ch = Math.round(cw * RATIO);
            ViewGroup.LayoutParams p = c.getLayoutParams();
            p.width = cw;
            p.height = ch;
            c.setLayoutParams(p);
            c.setX(w / 2f + (PLACE[i][0] - 0.5f) * unit - cw / 2f);
            float y = h * PLACE[i][1] - ch / 2f;
            c.setTag(y);
            c.setY(y + 90 * dp);
            // دخول ثلاثي الأبعاد: كل كرت ينقلب إلى مكانه، من الخلف إلى الأمام
            c.setCameraDistance(9000 * dp);
            c.setRotation(i % 2 == 0 ? 8 : -8);
            c.setRotationY(i % 2 == 0 ? -65 : 65);
            c.setRotationX(18);
            c.setScaleX(0.86f);
            c.setScaleY(0.86f);
            c.animate().alpha(1f).setStartDelay(250 + 140L * (cards.length - 1 - i)).setDuration(1000)
                    .y(y).rotation(0).rotationY(0).rotationX(0).scaleX(1f).scaleY(1f)
                    .setInterpolator(new DecelerateInterpolator(2.2f));
        }
        // المكعب وفقاعات الخدمات بدل الكروت
        cube.setRunning(true);
        cube.animate().alpha(1f).setStartDelay(300).setDuration(900);
        float base = h * (ENTER_Y - 0.5f);
        buttons.setVisibility(View.VISIBLE);
        buttons.setTranslationY(base + 40 * dp);
        buttons.setScaleX(0.94f);
        buttons.setScaleY(0.94f);
        buttons.animate().alpha(1f).translationY(base).scaleX(1f).scaleY(1f).setStartDelay(450)
                .setDuration(700).setInterpolator(new DecelerateInterpolator(1.8f))
                .withEndAction(this::shine);
        root.postDelayed(this::drift, 1450);
    }

    /** طفو هادئ ما دامت شاشة الافتتاح ظاهرة فقط، حتى لا يستهلك بطارية بعدها. */
    void resume() {
        active = true;
        if (revealed && !leaving) cube.setRunning(true);
        drift();
    }

    private void drift() {
        if (!active || !revealed || leaving || drift != null || !showing()
                || cards[0].getAlpha() < 1f) return;
        drift = ValueAnimator.ofFloat(0f, 1f);
        drift.setDuration(LOOP);
        drift.setRepeatCount(ValueAnimator.INFINITE);
        drift.setInterpolator(new LinearInterpolator());
        drift.addUpdateListener(a -> {
            double t = 2 * Math.PI * (float) a.getAnimatedValue();
            for (int i = 0; i < cards.length; i++) {
                double ph = t + i * 1.3;
                double s = Math.sin(ph * (i % 2 == 0 ? 1 : 2)) * (i % 2 == 0 ? 1 : -1);
                cards[i].setY((float) cards[i].getTag() + (float) s * (9 - 2 * i) * dp);
                cards[i].setRotation((float) Math.sin(ph) * (i % 2 == 0 ? 1.1f : -1.3f));
                // ميلان ثلاثي الأبعاد هادئ يعطي إحساس الزجاج والعمق
                cards[i].setRotationY((float) Math.sin(ph) * 6f);
                cards[i].setRotationX((float) Math.cos(ph * 0.5) * 4f);
            }
        });
        drift.start();
    }

    void pause() {
        active = false;
        cube.setRunning(false);
        if (drift != null) drift.cancel();
        drift = null;
    }

    /** الدخول بسحب الدائرة الذهبية لليمين حتى نهاية البنر، مع صوت السحب. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void setupSwipe() {
        View banner = root.findViewById(R.id.w_buy);
        View knob = root.findViewById(R.id.w_arrow);
        View label = root.findViewById(R.id.w_label);
        float[] down = new float[1];
        knob.setOnTouchListener((v, e) -> {
            float max = banner.getWidth() - knob.getWidth() - 16 * dp;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    dragging = true;
                    knob.animate().cancel();
                    down[0] = e.getRawX() - knob.getTranslationX();
                    knob.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120);
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float x = Math.max(0, Math.min(max, e.getRawX() - down[0]));
                    knob.setTranslationX(x);
                    label.setAlpha(1f - 0.9f * x / max);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    dragging = false;
                    knob.animate().scaleX(1f).scaleY(1f).setDuration(150);
                    if (knob.getTranslationX() > max * 0.7f && !leaving) {
                        knob.animate().translationX(max).setDuration(160).setInterpolator(SMOOTH);
                        label.animate().alpha(0f).setDuration(160);
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                        swoosh();
                        leave();
                    } else {
                        knob.animate().translationX(0).setDuration(380)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f));
                        label.animate().alpha(1f).setDuration(300);
                    }
                    return true;
                }
            }
            return false;
        });
    }

    private void swoosh() {
        try {
            android.media.MediaPlayer p = android.media.MediaPlayer.create(root.getContext(), R.raw.unlock);
            if (p == null) return;
            p.setOnCompletionListener(android.media.MediaPlayer::release);
            p.start();
        } catch (RuntimeException ignored) {
        }
    }

    /** لمعة ذهبية تعبر بنر الدخول كل بضع ثوانٍ. */
    private void shine() {
        View banner = root.findViewById(R.id.w_buy);
        View s = root.findViewById(R.id.w_shine);
        banner.setClipToOutline(true);
        if (leaving || !showing()) return;
        float from = -s.getWidth() * 1.5f;
        float to = banner.getWidth() + s.getWidth();
        s.setTranslationX(from);
        s.animate().translationX(to).setStartDelay(0).setDuration(1100)
                .setInterpolator(SMOOTH)
                .withEndAction(() -> root.postDelayed(this::shine, 2400));
        View arrow = root.findViewById(R.id.w_arrow);
        if (dragging || arrow.getTranslationX() != 0) return;
        // تلميح: الدائرة تتحرك قليلًا لليمين ثم ترجع
        arrow.animate().translationX(16 * dp).setDuration(420).setInterpolator(SMOOTH)
                .withEndAction(() -> arrow.animate().translationX(0).setDuration(520)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2f)));
    }

    /** دخول فخم: الكروت تتفرّق، المشهد يقترب، ثم تنفتح الواجهة دائرةً من بنر الدخول. */
    private void leave() {
        if (leaving) return;
        leaving = true;
        pause();
        int w = root.getWidth();
        int h = root.getHeight();
        View banner = root.findViewById(R.id.w_buy);
        root.findViewById(R.id.w_shine).animate().cancel();

        banner.animate().scaleX(1.04f).scaleY(1.04f).setDuration(160).withEndAction(() ->
                banner.animate().scaleX(1f).scaleY(1f).setDuration(220));
        // الكرت الذهبي يقترب، والآخران يتطايران للجانبين
        cards[0].animate().scaleX(1.5f).scaleY(1.5f).alpha(0f).rotation(-6).translationYBy(-40 * dp)
                .setStartDelay(60).setDuration(650).setInterpolator(SMOOTH);
        cards[1].animate().translationXBy(w * 0.8f).rotation(18).alpha(0f)
                .setStartDelay(0).setDuration(600).setInterpolator(SMOOTH);
        cards[3].animate().translationYBy(-h * 0.4f).rotationX(40).alpha(0f)
                .setStartDelay(0).setDuration(600).setInterpolator(SMOOTH);
        cards[2].animate().translationXBy(-w * 0.8f).rotation(-18).alpha(0f)
                .setStartDelay(40).setDuration(600).setInterpolator(SMOOTH);
        mark.animate().translationYBy(-60 * dp).alpha(0f).setStartDelay(0).setDuration(500).setInterpolator(SMOOTH);

        cube.animate().alpha(0f).scaleX(1.12f).scaleY(1.12f).setStartDelay(0).setDuration(500).withEndAction(() -> cube.setRunning(false));
        scene.animate().scaleX(1.18f).scaleY(1.18f).alpha(0.35f).setDuration(800).setInterpolator(SMOOTH);

        root.postDelayed(() -> {
            opened.run();
            page.setVisibility(View.VISIBLE);
            int[] at = new int[2];
            banner.getLocationInWindow(at);
            int[] pg = new int[2];
            page.getLocationInWindow(pg);
            int cx = at[0] - pg[0] + banner.getWidth() / 2;
            int cy = at[1] - pg[1] + banner.getHeight() / 2;
            float r = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy));
            try {
                android.animation.Animator a = android.view.ViewAnimationUtils
                        .createCircularReveal(page, cx, cy, 30 * dp, r);
                a.setDuration(620);
                a.setInterpolator(SMOOTH);
                a.start();
            } catch (IllegalStateException e) {
                enter(page, 0, 1f);
            }
            page.setScaleX(1.04f);
            page.setScaleY(1.04f);
            page.animate().scaleX(1f).scaleY(1f).setDuration(700).setInterpolator(SMOOTH);
            root.animate().alpha(0f).setStartDelay(0).setDuration(380).setInterpolator(SMOOTH)
                    .withEndAction(() -> root.setVisibility(View.GONE));
        }, ValueAnimator.areAnimatorsEnabled() ? 380 : 0);
    }

    static void enter(View v, long delay, float alpha) {
        v.setAlpha(0f);
        v.setTranslationY(28 * v.getResources().getDisplayMetrics().density);
        v.animate().alpha(alpha).translationY(0).setStartDelay(delay).setDuration(420)
                .setInterpolator(new DecelerateInterpolator(1.8f));
    }
}
