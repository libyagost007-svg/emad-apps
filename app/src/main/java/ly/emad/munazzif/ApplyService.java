package ly.emad.munazzif;

import ly.emad.roam.R;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * يشتغل بس وقت التطبيق ولا التراجع (خدمة أمامية قصيرة باش النظام ما يقتلهاش في النص)، ويطفي روحه أول ما يكمل.
 * ما فيش أي شغل في الخلفية غير هذا.
 */
public class ApplyService extends Service {
    static volatile boolean running;
    static volatile boolean stop;
    static final String MODE = "mode";

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (running || intent == null) return START_NOT_STICKY;
        running = true; stop = false;
        String mode = intent.getStringExtra(MODE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("work", "ترتيب الأسماء", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "work").setSmallIcon(R.drawable.munazzif_stat)
                .setContentTitle("undo".equals(mode) ? "جارٍ استرجاع الأسماء" : "جارٍ ترتيب الأسماء")
                .setContentText("لن يطول الأمر، ويمكنك إغلاق التطبيق").setContentIntent(open).setOngoing(true).build();
        startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        State.Progress p = new State.Progress();
        State.progress = p;
        new Thread(() -> {
            try {
                if ("undo".equals(mode)) undo(p); else apply(p, "resume".equals(mode));
            } catch (Throwable t) {
                p.failed = true; p.error = String.valueOf(t.getMessage());
            } finally {
                p.finished = true;
                running = false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            }
        }, "munazzif-apply").start();
        return START_NOT_STICKY;
    }

    private void apply(State.Progress p, boolean resume) throws Exception {
        Prefs pf = new Prefs(this);
        List<Plan.Change> todo = State.chosen();
        if (!resume) {
            p.phase = "backup";
            List<Model.Contact> book = State.book;
            Backup.Made m = Backup.write(this, book, (d, t) -> { p.backupDone = d; p.backupTotal = t; });
            p.backupName = m.name;
            pf.addBackup(m.name, m.uri.toString(), m.count, System.currentTimeMillis());
            JSONArray des = new JSONArray(); for (Long id : State.deselected) des.put(id);
            JSONObject dec = new JSONObject();
            JSONArray any = new JSONArray(); for (Long id : State.decisions.processAnyway) any.put(id);
            JSONArray sim = new JSONArray(); for (Long id : State.decisions.copySim) sim.put(id);
            JSONObject names = new JSONObject(); for (java.util.Map.Entry<Long, String> e : State.decisions.names.entrySet()) names.put(String.valueOf(e.getKey()), e.getValue());
            dec.put("any", any).put("sim", sim).put("names", names);
            Journal.start(this, new JSONObject().put("at", System.currentTimeMillis()).put("backup", m.name)
                    .put("settings", pf.toJson()).put("deselected", des).put("decisions", dec).put("total", todo.size()));
        } else {
            Journal.mark(this, "resume");
            p.backupName = Journal.load(this).start.optString("backup");
        }
        p.phase = "apply";
        p.total = todo.size();
        String[] local = Book.localAccount(State.book);
        for (Plan.Change ch : todo) {
            if (stop) { Journal.mark(this, "stopped"); return; }
            try {
                Journal.pending(this, ch.contact.id);
                Journal.Entry e = Book.apply(this, ch, local);
                Journal.done(this, e);
                int nc = ch.newContacts();
                if (nc > 0) { p.splits++; p.created += nc; p.push(ch.contact.name.isEmpty() ? "بدون اسم" : ch.contact.name, "فُصل إلى " + (nc + 1) + " أسماء"); }
                else { p.pairs++; p.push(ch.contact.name.isEmpty() ? "بدون اسم" : ch.contact.name, ch.afterOriginal.isEmpty() ? "تم تصحيحه" : "أُضيف " + added(ch)); }
            } catch (Exception ex) {
                p.errors++;
                p.push(ch.contact.name, "لم يُصحَّح");
            }
            p.done++;
        }
        Journal.mark(this, "end");
    }

    static String added(Plan.Change ch) {
        for (Plan.Op o : ch.ops) if (o instanceof Plan.Insert) return ((Plan.Insert) o).number;
        for (Plan.Op o : ch.ops) if (o instanceof Plan.Update) return ((Plan.Update) o).to;
        return "";
    }

    private void undo(State.Progress p) throws Exception {
        p.phase = "undo";
        Journal.Run run = Journal.load(this);
        List<Journal.Entry> list = new ArrayList<>(run.done);
        p.total = list.size();
        for (int i = list.size() - 1; i >= 0; i--) {
            Journal.Entry e = list.get(i);
            if (Book.changedSince(getContentResolver(), e)) { p.skipped++; p.push(e.name, "عدّلته يدويًا، فلم يُمس"); }
            else {
                try { Book.undo(this, e); Journal.undone(this, e.contactId); p.push(e.name, "عاد كما كان"); }
                catch (Exception ex) { p.errors++; p.push(e.name, "لم يُسترجع"); }
            }
            p.done++;
        }
        Journal.mark(this, "undone");
    }
}
