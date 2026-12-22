package ly.emad.sada;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** دمج تسجيلات (أي صيغة) في تسجيل واحد: ترتيب بالسحب، فاصل اختياري، اسم جديد. */
public class MergeActivity extends AppCompatActivity {

    private Store store;
    private final List<Rec> items = new ArrayList<>();
    private List<Rec> library = new ArrayList<>();
    private int gapMs = 0;
    private Ad ad;
    private ItemTouchHelper touch;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setContentView(R.layout.activity_merge);
        library = store.library();
        String first = getIntent().getStringExtra("file");
        for (Rec r : library) if (r.file != null && r.file.equals(first)) { items.add(r); break; }

        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        ad = new Ad();
        list.setAdapter(ad);
        touch = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder a, @NonNull RecyclerView.ViewHolder t) {
                int from = a.getBindingAdapterPosition(), to = t.getBindingAdapterPosition();
                Collections.swap(items, from, to);
                ad.notifyItemMoved(from, to);
                return true;
            }
            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder v, int d) {}
            @Override public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder v) {
                super.clearView(rv, v);
                ad.notifyDataSetChanged();
            }
        });
        touch.attachToRecyclerView(list);

        findViewById(R.id.close).setOnClickListener(v -> finish());
        findViewById(R.id.add).setOnClickListener(v -> pick());
        int[] ids = {R.id.gap0, R.id.gap1, R.id.gap2};
        int[] gaps = {0, 500, 1000};
        for (int i = 0; i < ids.length; i++) {
            final int g = gaps[i];
            findViewById(ids[i]).setOnClickListener(v -> { gapMs = g; paint(); });
        }
        EditText name = findViewById(R.id.outName);
        if (!items.isEmpty()) name.setText((TextUtils.isEmpty(items.get(0).name) ? "تسجيل" : items.get(0).name) + " — مدموج");
        findViewById(R.id.doMerge).setOnClickListener(v -> merge());
        paint();
        if (items.size() < 2) findViewById(R.id.add).post(this::pick);
    }

    private void paint() {
        int[] ids = {R.id.gap0, R.id.gap1, R.id.gap2};
        int[] gaps = {0, 500, 1000};
        for (int i = 0; i < ids.length; i++) {
            TextView t = findViewById(ids[i]);
            boolean on = gaps[i] == gapMs;
            t.setBackgroundResource(on ? R.drawable.bg_btn_gold : 0);
            t.setTextColor(ContextCompat.getColor(this, on ? R.color.bg : R.color.sub));
        }
        long sum = 0;
        for (Rec r : items) sum += r.durationMs;
        if (items.size() > 1) sum += (long) gapMs * (items.size() - 1);
        ((TextView) findViewById(R.id.count)).setText(items.size() + " مقاطع");
        ((TextView) findViewById(R.id.sum)).setText("المجموع " + MainActivity.fmtDur(sum));
    }

    private void pick() {
        final List<Rec> pool = new ArrayList<>();
        for (Rec r : library) if (!items.contains(r)) pool.add(r);
        if (pool.isEmpty()) { Toast.makeText(this, "ما فيش تسجيلات ثانية في المكتبة", Toast.LENGTH_SHORT).show(); return; }
        SimpleDateFormat df = new SimpleDateFormat("d MMM hh:mm a", new Locale("ar"));
        String[] labels = new String[pool.size()];
        for (int i = 0; i < pool.size(); i++) {
            Rec r = pool.get(i);
            labels[i] = (TextUtils.isEmpty(r.name) ? "مكالمة" : r.name) + " · " + Kind.label(r) + " · " + df.format(r.time) + " · " + MainActivity.fmtDur(r.durationMs);
        }
        final boolean[] chk = new boolean[pool.size()];
        new AlertDialog.Builder(this)
                .setTitle("اختار التسجيلات")
                .setMultiChoiceItems(labels, chk, (d, w, on) -> chk[w] = on)
                .setPositiveButton("إضافة", (d, w) -> {
                    for (int i = 0; i < chk.length; i++) if (chk[i]) items.add(pool.get(i));
                    ad.notifyDataSetChanged();
                    EditText name = findViewById(R.id.outName);
                    if (name.getText().length() == 0 && !items.isEmpty())
                        name.setText((TextUtils.isEmpty(items.get(0).name) ? "تسجيل" : items.get(0).name) + " — مدموج");
                    paint();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void merge() {
        if (items.size() < 2) { Toast.makeText(this, "اختار تسجيلين على الأقل", Toast.LENGTH_SHORT).show(); return; }
        findViewById(R.id.busy).setVisibility(View.VISIBLE);
        findViewById(R.id.doMerge).setEnabled(false);
        final String outName = ((EditText) findViewById(R.id.outName)).getText().toString().trim();
        final List<Rec> order = new ArrayList<>(items);
        final int gap = gapMs;
        new Thread(() -> {
            try {
                Rec r = mergeAndSave(this, store, order, gap, outName);
                runOnUiThread(() -> {
                    Toast.makeText(this, "انحفظ التسجيل المدموج في المكتبة", Toast.LENGTH_LONG).show();
                    Intent it = new Intent(this, PlayerActivity.class);
                    it.putExtra("file", r.file);
                    startActivity(it);
                    finish();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    findViewById(R.id.busy).setVisibility(View.GONE);
                    findViewById(R.id.doMerge).setEnabled(true);
                    Toast.makeText(this, "تعذّر الدمج: " + t.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    /** يفك كل تسجيل، يوصلهم بالترتيب ويحفظ واحد جديد. */
    static Rec mergeAndSave(android.content.Context c, Store store, List<Rec> order, int gapMs, String name) throws Exception {
        List<AudioEdit.Pcm> parts = new ArrayList<>();
        int rate = 8000;
        for (Rec r : order) {
            AudioEdit.Pcm p = AudioEdit.decode(c, r.file);
            parts.add(p);
            rate = Math.max(rate, Math.min(p.rate, 24000));
        }
        AudioEdit.Pcm all = AudioEdit.concat(parts, gapMs, rate);
        Rec first = order.get(0);
        Rec base = new Rec();
        base.name = TextUtils.isEmpty(name) ? (TextUtils.isEmpty(first.name) ? "تسجيل" : first.name) + " — مدموج" : name;
        base.number = first.number;
        base.source = first.source;
        base.line = first.line;
        base.incoming = first.incoming;
        Rec r = TrimActivity.saveEdited(c, store, base, all, "", false);
        r.name = base.name;
        store.update(r);
        return r;
    }

    private class Ad extends RecyclerView.Adapter<VH> {
        @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.row_merge, p, false));
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public void onBindViewHolder(@NonNull VH h, int i) {
            Rec r = items.get(i);
            h.num.setText(String.valueOf(i + 1));
            h.name.setText(TextUtils.isEmpty(r.name) ? "مكالمة" : r.name);
            h.meta.setText(Kind.label(r) + " · " + (r.incoming ? "وارد" : "صادر") + " · " + PlayerActivity.fmtName(r.file) + " · " + MainActivity.fmtDur(r.durationMs));
            Kind.bind(MergeActivity.this, h.kind, r);
            h.drag.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) touch.startDrag(h);
                return false;
            });
            h.remove.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0) { items.remove(p); notifyDataSetChanged(); paint(); }
            });
        }

        @Override public int getItemCount() { return items.size(); }
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView num, name, meta;
        ImageView kind, drag, remove;
        VH(View v) {
            super(v);
            num = v.findViewById(R.id.num);
            name = v.findViewById(R.id.name);
            meta = v.findViewById(R.id.meta);
            kind = v.findViewById(R.id.kind);
            drag = v.findViewById(R.id.drag);
            remove = v.findViewById(R.id.remove);
        }
    }
}
