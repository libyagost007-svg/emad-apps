package ly.emad.cards;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** تعديلات المستخدم وسجل الإرسال. الرقم السري لا يُحفظ هنا أبدًا. */
final class Store {

    private static final int KEEP = 30;
    private final SharedPreferences sp;
    private final Context ctx;

    Store(Context c) {
        ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        sp = c.getSharedPreferences("cards", Context.MODE_PRIVATE);
    }

    boolean safetySeen() {
        return sp.getBoolean("safety.seen", false);
    }

    void markSafetySeen() {
        sp.edit().putBoolean("safety.seen", true).apply();
    }

    String number(Banks.Bank b) {
        return sp.getString(b.id + ".number", b.number);
    }

    String command(Banks.Bank b, int operator) {
        return sp.getString(b.id + "." + operator, b.commands[operator]);
    }

    boolean edited(Banks.Bank b) {
        return sp.contains(b.id + ".number");
    }

    void edit(Banks.Bank b, String number, String[] commands) {
        SharedPreferences.Editor e = sp.edit().putString(b.id + ".number", number);
        for (int i = 0; i < commands.length; i++) e.putString(b.id + "." + i, commands[i]);
        e.apply();
    }

    void reset(Banks.Bank b) {
        SharedPreferences.Editor e = sp.edit().remove(b.id + ".number");
        for (int i = 0; i < Banks.OPERATORS.length; i++) e.remove(b.id + "." + i);
        e.apply();
    }

    boolean usable(Banks.Bank b) {
        if (!Order.validNumber(number(b))) return false;
        for (int i = 0; i < Banks.OPERATORS.length; i++) {
            if (Order.validCommand(command(b, i))) return true;
        }
        return false;
    }

    /** بعد كل تحديث (رقم إصدار جديد): يبدأ التطبيق بقائمة «اختر مصرفك» مرة واحدة، ثم يثبت على المختار. */
    void askBankAfterUpdate(long version) {
        if (sp.getLong("bank.asked.version", -1) == version) return;
        sp.edit().remove("last.bank").putLong("bank.asked.version", version).apply();
    }

    String lastBank() {
        return sp.getString("last.bank", "");
    }

    void setLastBank(String id) {
        sp.edit().putString("last.bank", id).apply();
    }

    /** لمنع الشراء المكرر بالخطأ. */
    long sinceSame(String key) {
        return System.currentTimeMillis() - sp.getLong("sent." + key, 0);
    }

    void sent(String key, String line) {
        List<String> all = log();
        all.add(0, line);
        if (all.size() > KEEP) all = all.subList(0, KEEP);
        sp.edit().putLong("sent." + key, System.currentTimeMillis())
                .putString("log", String.join("\n", all)).apply();
    }

    List<String> log() {
        String s = sp.getString("log", "");
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    void clearLog() {
        sp.edit().remove("log").apply();
    }

    // ------- انتظار رد المصرف بعد الإرسال (نافذة 15 دقيقة) -------

    static final int WAIT_CARD = 0;
    static final int WAIT_PIN = 1;
    static final int WAIT_INFO = 2;

    private static final long WAIT_MS = 30 * 60 * 1000;

    void startWaiting(String serviceNumber, int operator) {
        long now = System.currentTimeMillis();
        sp.edit().putString("wait.num", serviceNumber).putInt("wait.op", operator)
                .putInt("wait.kind", WAIT_CARD).putString("wait.label", "")
                .putLong("wait.until", now + WAIT_MS)
                // آخر طلب كرت بشركته: لو وصل ردّه بعد طلب استعلام، يتعرف عليه ككرت
                .putLong("wait.card.at", now).putInt("wait.card.op", operator)
                .remove("wait.hidden").apply();
        addPending();
        listenForReply();
    }

    void startWaitingPin(String serviceNumber, String label) {
        startWaitingKind(serviceNumber, WAIT_PIN, label);
    }

    void startWaitingKind(String serviceNumber, int kind, String label) {
        long now = System.currentTimeMillis();
        SharedPreferences.Editor e = sp.edit().putString("wait.num", serviceNumber).putInt("wait.op", -1)
                .putInt("wait.kind", kind).putString("wait.label", label == null ? "" : label)
                .putLong("wait.until", now + WAIT_MS)
                .remove("wait.hidden");
        // آخر استعلام (رصيد/حركات): لو وصل ردّه بعد طلب كرت، يتعرف عليه كاستعلام
        if (kind == WAIT_INFO) e.putLong("wait.info.at", now).putString("wait.info.label", label == null ? "" : label);
        e.apply();
        addPending();
        listenForReply();
    }

    /**
     * لو إذن استقبال الرسائل ممنوح، الرد يتقرا تلقائيًا (AutoSms) وما نطلبوش «سماح» زيادة؛
     * وإلا نستعمل طريقة Google (المستخدم يسمح بالرسالة). وما نسرقوش الاستماع من شاشة رمز المنصة.
     */
    void listenForReply() {
        if (ctx.checkSelfPermission(android.Manifest.permission.RECEIVE_SMS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        if (Consent.forFx && FxActivity.foreground) return;
        Consent.start(ctx, false);
    }

    /** فيه طلب كرت لسه ممكن يوصل ردّه؟ */
    boolean cardRequested() { return waiting() && System.currentTimeMillis() - sp.getLong("wait.card.at", 0) < WAIT_MS; }
    int cardRequestOp() { return sp.getInt("wait.card.op", -1); }
    /** فيه استعلام لسه ممكن يوصل ردّه؟ */
    boolean infoRequested() { return waiting() && System.currentTimeMillis() - sp.getLong("wait.info.at", 0) < WAIT_MS; }
    String infoRequestLabel() { return sp.getString("wait.info.label", ""); }
    /** وصل رد الطلب: ما عادش معلّق، فما يأثرش على تصنيف الردود الجاية. */
    void cardAnswered() { sp.edit().remove("wait.card.at").apply(); }
    void infoAnswered() { sp.edit().remove("wait.info.at").apply(); }

    /** أثناء شحن الكرت: الردود الجديدة تنتظر بدل ما تحل محل الكرت المعروض. */
    void setHold(boolean on) { sp.edit().putBoolean("reply.hold", on).apply(); }

    // إخفاء شاشة الانتظار يدويًا دون إيقاف التقاط الرد (يظل يصل ويُعرض إجباريًا)
    void hideWaiting() { sp.edit().putBoolean("wait.hidden", true).apply(); }
    boolean waitHidden() { return sp.getBoolean("wait.hidden", false); }
    void stopWaiting() { clearWaiting(); sp.edit().remove("wait.hidden").apply(); }

    /** اسم المصرف الذي أُرسل إليه الطلب، لعرض الرد باسمه حتى لو تغيّر المصرف المختار. */
    void waitBank(String name) {
        sp.edit().putString("wait.bank", name == null ? "" : name).apply();
    }

    long waitingSince() {
        return sp.getLong("wait.until", 0) - WAIT_MS;
    }

    String replyBank() {
        return sp.getString("reply.bank", "");
    }

    int waitingOperator() {
        return sp.getInt("wait.op", -1);
    }

    int waitingKind() {
        return sp.getInt("wait.kind", WAIT_CARD);
    }

    String waitingLabel() {
        return sp.getString("wait.label", "");
    }

    boolean waiting() {
        return System.currentTimeMillis() < sp.getLong("wait.until", 0);
    }

    String waitingNumber() {
        return sp.getString("wait.num", "");
    }

    void clearWaiting() {
        sp.edit().remove("wait.num").remove("wait.op").remove("wait.kind")
                .remove("wait.label").remove("wait.until").remove("wait.bank")
                .remove("wait.pending").remove("wait.card.at").remove("wait.card.op")
                .remove("wait.info.at").remove("wait.info.label").apply();
    }

    /** عدد الطلبات التي أُرسلت ولم يصلها رد بعد — لإبقاء الالتقاط مفتوحًا للردود المتأخرة. */
    void addPending() { sp.edit().putInt("wait.pending", pending() + 1).apply(); }

    int pending() { return sp.getInt("wait.pending", 0); }

    private void decPending() { sp.edit().putInt("wait.pending", Math.max(0, pending() - 1)).apply(); }

    /**
     * يمنع تكرار نفس الرد إذا وصل بطريقتين (الاستقبال التلقائي + نافذة السماح) خلال دقيقتين،
     * بشرط ما فيش طلب جديد انبعت بعده (رد طلب جديد بنفس النص، مثل «رصيد غير كاف»، لازم يظهر).
     */
    boolean sameAsLast(String text) {
        long now = System.currentTimeMillis();
        String h = Integer.toHexString(text.hashCode());
        long lastAt = sp.getLong("last.reply.at", 0);
        boolean dup = h.equals(sp.getString("last.reply.h", "")) && now - lastAt < 120_000L
                && waitingSince() < lastAt;
        sp.edit().putString("last.reply.h", h).putLong("last.reply.at", now).apply();
        return dup;
    }

    // ------- الرقم السري استُخدم مرة: نخفي «ما عندكش رقم سري؟» -------
    boolean pinUsed() { return sp.getBoolean("pin.used", false); }
    void markPinUsed() { sp.edit().putBoolean("pin.used", true).apply(); }

    // ------- بطاقة موبي كاش (الوحدة): تنحفظ في الجوال فقط -------
    static final String MOBI_LABEL = "إصدار بطاقة موبي كاش";
    String mobiText() { return sp.getString("mobi.text", null); }
    long mobiAt() { return sp.getLong("mobi.at", 0); }
    void setMobi(String text) { sp.edit().putString("mobi.text", text).putLong("mobi.at", System.currentTimeMillis()).apply(); }
    void clearMobi() { sp.edit().remove("mobi.text").remove("mobi.at").apply(); }

    // ------- آخر رد وصل: رقم الكرت ونص الرسالة -------

    void saveReply(String code, String text, int operator) {
        saveReply(code, text, operator, WAIT_CARD, "");
    }

    /**
     * يحفظ الرد ويعرضه فورًا: الرد الجديد يحل محل المعروض ويلغيه (بدون تداخل).
     * استثناءان ينتظر فيهما بعد «تم»: أثناء شحن كرت، ورسالة إضافية بلا رقم كرت لنفس الشراء
     * (مثل إشعار الخصم) عشان ما تمسحش رقم الكرت من الشاشة.
     */
    void saveReply(String code, String text, int operator, int kind, String label) {
        try {
            JSONObject o = new JSONObject();
            o.put("code", code == null ? "" : code);
            o.put("text", text);
            o.put("op", operator);
            o.put("kind", kind);
            o.put("label", label == null ? "" : label);
            o.put("bank", sp.getString("wait.bank", ""));
            o.put("at", System.currentTimeMillis());
            decPending(); // وصل رد لأحد الطلبات المعلّقة
            boolean extraForShownCard = kind == WAIT_CARD && (code == null || code.isEmpty())
                    && replyKind() == WAIT_CARD && replyCode() != null;
            if (!hasReply()) {
                applyCurrent(o);
            } else if (sp.getBoolean("reply.hold", false) || extraForShownCard) {
                JSONArray q = replyQueue();
                q.put(o);
                sp.edit().putString("reply.q", q.toString()).apply();
            } else {
                sp.edit().remove("reply.q").apply();
                applyCurrent(o);
            }
        } catch (Exception ignored) { }
    }

    private void applyCurrent(JSONObject o) {
        sp.edit().putString("reply.code", o.optString("code"))
                .putString("reply.text", o.optString("text")).putInt("reply.op", o.optInt("op", -1))
                .putInt("reply.kind", o.optInt("kind", WAIT_CARD))
                .putString("reply.label", o.optString("label"))
                .putString("reply.bank", o.optString("bank"))
                .putLong("reply.at", o.optLong("at", System.currentTimeMillis()))
                .putBoolean("reply.seen", false).apply();
    }

    private JSONArray replyQueue() {
        try { return new JSONArray(sp.getString("reply.q", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    /** عدد الردود المنتظرة في الطابور بعد الرد المعروض حاليًا. */
    int pendingReplies() { return replyQueue().length(); }

    int replyOperator() {
        return sp.getInt("reply.op", -1);
    }

    int replyKind() {
        return sp.getInt("reply.kind", WAIT_CARD);
    }

    String replyLabel() {
        return sp.getString("reply.label", "");
    }

    // أكواد شحن الرصيد الرسمية (المدار الجديد، ليبيانا، ليبيا للاتصالات LTT)
    private static final String[] RECHARGE = {"*112*V#", "*120*V#", "*116*V#"};

    String rechargeCode(int op) {
        String def = op >= 0 && op < RECHARGE.length ? RECHARGE[op] : "";
        String saved = sp.getString("recharge.v2." + op, "");
        return Order.validRecharge(saved) ? saved : def;
    }

    void setRecharge(int op, String code) {
        sp.edit().putString("recharge.v2." + op, code).apply();
    }

    void resetRecharge(int op) {
        sp.edit().remove("recharge.v2." + op).remove("recharge." + op).apply();
    }

    boolean hasReply() {
        return sp.contains("reply.text");
    }

    String replyCode() {
        String c = sp.getString("reply.code", "");
        return c.isEmpty() ? null : c;
    }

    String replyText() {
        return sp.getString("reply.text", "");
    }

    long replyAt() {
        return sp.getLong("reply.at", 0);
    }

    void markReplySeen() {
        sp.edit().putBoolean("reply.seen", true).apply();
    }

    boolean replySeen() {
        return sp.getBoolean("reply.seen", true);
    }

    // سجل أرقام الكروت المستلمة: كل سطر = الرقم \u0001 وصفه (التاريخ والشركة)
    void addCard(String code, String label) {
        if (code == null) return;
        List<String> all = cards();
        all.add(0, code + "\u0001" + label);
        if (all.size() > KEEP) all = all.subList(0, KEEP);
        sp.edit().putString("cards", String.join("\n", all)).apply();
    }

    List<String> cards() {
        String s = sp.getString("cards", "");
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    void clearCards() {
        sp.edit().remove("cards").apply();
    }

    /** يُنهي الرد المعروض؛ إن كان في الطابور رد تالٍ، يصير هو المعروض. */
    void clearReply() {
        JSONArray q = replyQueue();
        if (q.length() > 0) {
            try {
                JSONObject next = q.getJSONObject(0);
                JSONArray rest = new JSONArray();
                for (int i = 1; i < q.length(); i++) rest.put(q.get(i));
                sp.edit().putString("reply.q", rest.toString()).apply();
                applyCurrent(next);
                return;
            } catch (Exception ignored) { }
        }
        sp.edit().remove("reply.code").remove("reply.text")
                .remove("reply.op").remove("reply.kind").remove("reply.label")
                .remove("reply.at").remove("reply.seen").remove("reply.bank").remove("reply.q").apply();
    }

    boolean flag(String k) {
        return sp.getBoolean("flag." + k, false);
    }

    void setFlag(String k) {
        sp.edit().putBoolean("flag." + k, true).apply();
    }
}
