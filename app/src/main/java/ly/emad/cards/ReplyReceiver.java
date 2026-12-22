package ly.emad.cards;

import android.content.Context;
import android.content.Intent;

/**
 * يلتقط رد المصرف فقط أثناء انتظار طلب شراء. يقبل المرسِل إذا كان رقم الخدمة،
 * أو اسمًا/رقمًا مختصرًا (مرسِل تجاري)، أو احتوت الرسالة على رقم كرت.
 * لا يقرأ رسائل الأرقام الشخصية العادية، ولا يخزّن أي رسالة أخرى.
 */
final class ReplyReceiver {

    static final String ACTION_REPLY = "ly.emad.cards.REPLY";

    private ReplyReceiver() {}

    /**
     * نوع الرد من محتواه، مش من آخر طلب بس: لو طلبت كرت ثم استعلام ووصل رد الكرت متأخر،
     * يتعرف عليه ككرت (برقمه وشركته)، والعكس. latest = نوع آخر طلب.
     */
    static int kindOf(String text, int latest, boolean cardRequested, boolean infoRequested) {
        java.util.List<TxList.Tx> txs = TxList.parse(text);
        boolean statement = txs != null && txs.size() >= 2;
        boolean cardLike = !statement && Order.mentionsCard(text) && Order.cardCode(text) != null;
        if (latest != Store.WAIT_CARD && cardLike && cardRequested) return Store.WAIT_CARD;
        if (latest == Store.WAIT_CARD && infoRequested
                && (statement || (!cardLike && !Order.failure(text)))) return Store.WAIT_INFO;
        return latest;
    }

    /** رسالة وافق المستخدم إن جسر يقراها. يرجع true لو كانت رد الطلب المنتظر. */
    static boolean handle(Context context, String text) {
        Store store = new Store(context);
        if (!store.waiting() || text == null) return false;
        text = text.trim();
        if (text.isEmpty()) return false;
        String pending = Order.digits(store.waitingNumber());
        int latest = store.waitingKind();
        int kind = kindOf(text, latest, store.cardRequested(), store.infoRequested());
        int op = store.waitingOperator();
        String label = store.waitingLabel();
        if (kind != latest && kind == Store.WAIT_CARD) {
            op = store.cardRequestOp();
            label = "";
        } else if (kind != latest && kind == Store.WAIT_INFO) {
            op = -1;
            label = store.infoRequestLabel();
        }
        String code = kind == Store.WAIT_PIN ? Order.pinCode(text, pending)
                : kind == Store.WAIT_INFO || Order.failure(text) ? null : Order.cardCode(text);
        // نفس الرسالة وصلت مرتين (الاستقبال التلقائي + نافذة السماح): ما نكرروهاش
        if (store.sameAsLast(text)) return true;
        if (kind == Store.WAIT_INFO) store.infoAnswered();
        else if (kind == Store.WAIT_CARD && code != null) store.cardAnswered();
        // المستخدم نفسه اختار الرسالة، فنقبلها كرد المصرف
        store.saveReply(code, text, op, kind, label);
        if (Store.MOBI_LABEL.equals(label) && !text.matches("(?s).*(عذر|فشل|خطأ|غير صحيح|غير مشترك|لا يمكن|مرفوض|error|fail|invalid).*"))
            store.setMobi(text);
        if (kind == Store.WAIT_CARD && code != null) {
            String when = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm",
                    java.util.Locale.ENGLISH).format(new java.util.Date());
            String operator = op >= 0 && op < Banks.OPERATORS.length ? Banks.OPERATORS[op] : "";
            store.addCard(code, when + "  " + operator);
        }
        // لا نوقف الانتظار: تبقى النافذة مفتوحة لالتقاط بقية الردود المتأخرة وعرضها
        context.sendBroadcast(new Intent(ACTION_REPLY).setPackage(context.getPackageName()));
        return true;
    }
}
