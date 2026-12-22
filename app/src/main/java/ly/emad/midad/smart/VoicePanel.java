package ly.emad.midad.smart;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** In-keyboard voice typing: phone speech engine (SpeechRecognizer) or AI voice (record + provider transcription). */
public class VoicePanel extends FrameLayout implements TypeSink.Target {
    final Host h;
    final KTheme t;
    final Context c;
    final boolean ai;
    /** «إبقاء الأزرار أثناء الكتابة بالصوت»: a short strip with the mic above the keys; the keys keep typing into the app,
     *  and any key press stops listening and keeps what was said. */
    final boolean inline;
    TextView status, partial, langChip;
    MicView mic;
    SpeechRecognizer sr;
    AiVoice rec;
    boolean listening, busy;
    String lang;
    final List<ComponentName> engines = new ArrayList<>();
    int engineIdx;

    public VoicePanel(Host h) {
        super(h.ctx());
        this.h = h;
        this.c = h.ctx();
        this.t = h.theme();
        this.ai = Prefs.b(c, "ai_voice", false) && Ai.hasKey(c) && !h.incognito();
        this.inline = Prefs.b(c, "voice_keep_keys", false);
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        lang = h.lang() == null || h.lang().isEmpty() ? "ar" : h.lang();
        build();
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.setText("اسمح بالميكروفون أولاً");
            partial.setText("اضغط المايك ليظهر طلب السماح");
        } else post(this::toggle);
    }

    void build() {
        if (inline) { buildInline(); return; }
        LinearLayout col = PanelUi.col(c);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(PanelUi.dp(c, 10), PanelUi.dp(c, 8), PanelUi.dp(c, 10), PanelUi.dp(c, 8));
        partial = PanelUi.text(c, t, "", 16, t.text, false);
        partial.setGravity(Gravity.CENTER);
        partial.setMaxLines(3);
        col.addView(partial, new LinearLayout.LayoutParams(-1, 0, 1));
        mic = new MicView(c);
        mic.setOnClickListener(v -> toggle());
        col.addView(mic, PanelUi.lp(PanelUi.dp(c, 140), PanelUi.dp(c, 140)));
        status = PanelUi.text(c, t, ai ? "اضغط المايك وتكلّم (بالذكاء الاصطناعي)" : "اضغط المايك وتكلّم", 13.5f, t.hint, false);
        status.setGravity(Gravity.CENTER);
        col.addView(status, PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 4, 0, 0));
        LinearLayout bottom = PanelUi.row(c);
        bottom.addView(PanelUi.iconButton(c, t, "keyboard", false, v -> h.closePanel()), PanelUi.lp(PanelUi.dp(c, 42), PanelUi.dp(c, 42)));
        View sp = new View(c);
        bottom.addView(sp, PanelUi.lpw(1));
        langChip = PanelUi.chip(c, t, langLabel(), false, v -> {
            lang = lang.startsWith("ar") ? "en" : "ar";
            langChip.setText(langLabel());
            if (listening && !ai) { stopSystem(); startSystem(); }
        });
        bottom.addView(langChip);
        View sp2 = new View(c);
        bottom.addView(sp2, PanelUi.lpw(1));
        bottom.addView(PanelUi.iconButton(c, t, "undo", false, v -> h.deleteBefore(1)), PanelUi.lp(PanelUi.dp(c, 42), PanelUi.dp(c, 42)));
        col.addView(bottom, PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 8, 0, 0));
        addView(col, new LayoutParams(-1, -1));
    }

    /** Keep-keys layout: [keyboard] [mic] partial text / status [language]. The keys stay under it (TypeSink layout). */
    void buildInline() {
        LinearLayout row = PanelUi.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(PanelUi.dp(c, 8), PanelUi.dp(c, 6), PanelUi.dp(c, 8), PanelUi.dp(c, 6));
        row.addView(PanelUi.iconButton(c, t, "keyboard", false, v -> h.closePanel()), PanelUi.lp(PanelUi.dp(c, 42), PanelUi.dp(c, 42)));
        mic = new MicView(c);
        mic.small = true;
        mic.setOnClickListener(v -> toggle());
        row.addView(mic, PanelUi.lp(PanelUi.dp(c, 96), PanelUi.dp(c, 96)));
        LinearLayout tx = PanelUi.col(c);
        partial = PanelUi.text(c, t, "", 15, t.text, false);
        partial.setMaxLines(3);
        tx.addView(partial);
        status = PanelUi.text(c, t, "", 12.5f, t.hint, false);
        tx.addView(status);
        row.addView(tx, PanelUi.lpw(1));
        langChip = PanelUi.chip(c, t, langLabel(), false, v -> {
            lang = lang.startsWith("ar") ? "en" : "ar";
            langChip.setText(langLabel());
            if (listening && !ai) { stopSystem(); startSystem(); }
        });
        row.addView(langChip);
        addView(row, new LayoutParams(-1, -1));
        status.setText(ai ? "اضغط المايك وتكلّم (بالذكاء الاصطناعي)" : "اضغط المايك وتكلّم");
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (inline) TypeSink.set(this); }

    /** A key press while listening: stop and keep what was said, then the key goes to the app as usual. */
    void stopKeeping() {
        if (ai) { if (rec != null && rec.recording()) stopAi(); return; }
        if (listening) {
            String p = partial.getText().toString();
            stopSystem();
            if (sr != null) try { sr.cancel(); } catch (Exception ignored) { }
            partial.setText("");
            if (!p.trim().isEmpty()) commit(p);
            status.setText("اضغط المايك لتكمل");
        }
    }

    @Override public void type(CharSequence s) { stopKeeping(); h.commit(s); }
    @Override public void delete() {
        stopKeeping();
        android.view.inputmethod.InputConnection ic = h.ic();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) ic.commitText("", 1); else h.deleteBefore(1);
    }
    @Override public boolean enter() { stopKeeping(); return false; }

    String langLabel() { return ai && Prefs.b(c, "ai_voice_auto_lang", false) ? "تلقائي" : lang.startsWith("ar") ? "العربية" : "English"; }

    void toggle() {
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            h.startActivity(new Intent(c, VoicePermissionActivity.class), false);
            return;
        }
        if (busy) return;
        if (ai) { if (rec != null && rec.recording()) stopAi(); else startAi(); }
        else { if (listening) stopSystem(); else startSystem(); }
    }

    void tone(boolean start) {
        if (!Prefs.b(c, "voice_tones", false)) return;
        try {
            ToneGenerator g = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60);
            g.startTone(start ? ToneGenerator.TONE_PROP_BEEP : ToneGenerator.TONE_PROP_ACK, 120);
            Net.uiLater(g::release, 400);
        } catch (Exception ignored) { }
    }

    void commit(String s) {
        if (s == null || s.trim().isEmpty()) return;
        String before = h.textBefore(1);
        String out = s.trim();
        if (before != null && !before.isEmpty() && !Character.isWhitespace(before.charAt(0))) out = " " + out;
        h.commit(out);
    }

    // ---------------------------------------------------------------- phone engine
    void findEngines() {
        engines.clear();
        String chosen = Prefs.s(c, "voice_service", "");
        if (chosen != null && !chosen.isEmpty()) {
            ComponentName cn = ComponentName.unflattenFromString(chosen);
            if (cn != null) engines.add(cn);
        }
        engines.add(null); // phone default
        List<ResolveInfo> l = c.getPackageManager().queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), 0);
        for (ResolveInfo r : l) {
            ComponentName cn = new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name);
            if (!engines.contains(cn)) engines.add(cn);
        }
    }

    void startSystem() {
        if (engines.isEmpty()) findEngines();
        if (!SpeechRecognizer.isRecognitionAvailable(c) && engines.size() <= 1) { status.setText("لا يوجد محرك تعرّف على الكلام في جوالك"); return; }
        if (sr == null) {
            ComponentName cn = engines.get(Math.min(engineIdx, engines.size() - 1));
            sr = cn == null ? SpeechRecognizer.createSpeechRecognizer(c) : SpeechRecognizer.createSpeechRecognizer(c, cn);
            sr.setRecognitionListener(listener);
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.startsWith("ar") ? "ar-SA" : "en-US");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.getPackageName());
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        listening = true;
        mic.on = true;
        mic.invalidate();
        status.setText("…");
        try { sr.startListening(i); } catch (Exception e) { listening = false; mic.on = false; status.setText("المايك مشغول الآن"); }
    }

    void stopSystem() {
        listening = false;
        mic.on = false;
        mic.level = 0;
        mic.invalidate();
        if (sr != null) try { sr.stopListening(); } catch (Exception ignored) { }
    }

    final RecognitionListener listener = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle b) { status.setText("تكلّم الآن…"); tone(true); }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float db) { mic.level = Math.max(0, Math.min(1, (db + 2) / 12f)); mic.invalidate(); }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { status.setText("…"); }
        @Override public void onError(int e) {
            listening = false;
            mic.on = false;
            mic.level = 0;
            mic.invalidate();
            tone(false);
            switch (e) {
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: status.setText("اسمح بالميكروفون أولاً"); h.startActivity(new Intent(c, VoicePermissionActivity.class), false); break;
                case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: status.setText("المايك مشغول الآن، حاول بعد قليل"); break;
                case SpeechRecognizer.ERROR_NO_MATCH:
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: status.setText("لم أسمع شيئاً… اضغط المايك وتكلّم"); break;
                case SpeechRecognizer.ERROR_NETWORK:
                case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                case SpeechRecognizer.ERROR_SERVER: status.setText("محرك التعرّف يحتاج الإنترنت لهذه اللغة"); break;
                case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE: status.setText("هذه اللغة غير مدعومة في محرك الكلام"); break;
                default:
                    if (engineIdx + 1 < engines.size()) {
                        engineIdx++;
                        if (sr != null) sr.destroy();
                        sr = null;
                        startSystem();
                        return;
                    }
                    status.setText("تعذّر تشغيل الكتابة بالصوت");
            }
        }
        @Override public void onResults(Bundle r) {
            listening = false;
            mic.on = false;
            mic.level = 0;
            mic.invalidate();
            tone(false);
            ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            partial.setText("");
            if (l != null && !l.isEmpty()) commit(l.get(0));
            status.setText("اضغط المايك وتكلّم");
        }
        @Override public void onPartialResults(Bundle r) {
            ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (l != null && !l.isEmpty()) partial.setText(l.get(0));
        }
        @Override public void onEvent(int type, Bundle b) { }
    };

    // ---------------------------------------------------------------- AI voice
    void startAi() {
        rec = new AiVoice();
        if (!rec.start(lv -> { mic.level = lv; mic.invalidate(); })) { status.setText("المايك مشغول الآن، حاول بعد قليل"); rec = null; return; }
        tone(true);
        mic.on = true;
        mic.invalidate();
        status.setText("تكلّم الآن… اضغط المايك عند الانتهاء");
        partial.setText("");
    }

    void stopAi() {
        final byte[] wav = rec.stop();
        tone(false);
        mic.on = false;
        mic.level = 0;
        mic.invalidate();
        if (wav == null) { status.setText("لم أسمع شيئاً… اضغط المايك وتكلّم"); return; }
        busy = true;
        status.setText("جارٍ تحويل الكلام إلى نص…");
        final String l = Prefs.b(c, "ai_voice_auto_lang", false) ? null : (lang.startsWith("ar") ? "ar" : "en");
        final Context ac = c.getApplicationContext();
        Net.io(() -> {
            try {
                String text = AiVoice.transcribe(ac, wav, l);
                Net.ui(() -> {
                    busy = false;
                    if (text.isEmpty()) status.setText("لم أسمع شيئاً… اضغط المايك وتكلّم");
                    else { commit(text); status.setText("اضغط المايك وتكلّم"); }
                });
            } catch (Ai.AiError e) {
                String m = e.kind == Ai.E_OTHER && e.getMessage() != null && e.getMessage().contains("لا يحوّل") ? e.getMessage() : e.arabic();
                Net.ui(() -> { busy = false; status.setText(m); });
            }
        });
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        TypeSink.clear(this);
        if (sr != null) { try { sr.cancel(); } catch (Exception ignored) { } sr.destroy(); sr = null; }
        if (rec != null) { rec.cancel(); rec = null; }
    }

    /** Round mic with a ring that follows the voice level. */
    class MicView extends View {
        boolean on, small;
        float level, shown;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        MicView(Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = PanelUi.dp(getContext(), small ? 26 : 36);
            shown += (level - shown) * 0.35f;
            if (on) {
                p.setColor(PanelUi.a(t.accent, 0.16f));
                cv.drawCircle(cx, cy, r + PanelUi.dp(getContext(), 8) + shown * PanelUi.dp(getContext(), 24), p);
                p.setColor(PanelUi.a(t.accent, 0.28f));
                cv.drawCircle(cx, cy, r + PanelUi.dp(getContext(), 4) + shown * PanelUi.dp(getContext(), 12), p);
            }
            p.setColor(on ? t.accent : t.key);
            cv.drawCircle(cx, cy, r, p);
            ly.emad.midad.core.AppIcons.draw(cv, "mic", cx, cy, PanelUi.dp(getContext(), small ? 22 : 30), on ? t.accentText : t.accent);
            if (on && Math.abs(level - shown) > 0.01f) postInvalidateOnAnimation();
        }
    }
}
