package ly.emad.sada;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** ترتيب التبويبات: اسحب من ≡ أو بالأسهم، والعين تخفي/تظهر. ينحفظ على طول. */
final class TabOrderView {
    private TabOrderView() {}

    static View create(Context c, Store store) {
        final List<Integer> order = Tabs.fullOrder(store.tabOrder());
        final Set<Integer> hidden = new HashSet<>(store.hiddenTabs());
        RecyclerView rv = new RecyclerView(c);
        // القائمة ما تسحبش اللمسة لروحها: صفحة الإعدادات تقعد تنزل عادي لما تمرّر فوقها
        rv.setLayoutManager(new LinearLayoutManager(c) {
            @Override public boolean canScrollVertically() { return false; }
        });
        rv.setNestedScrollingEnabled(false);
        rv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final Adapter[] ad = new Adapter[1];
        ItemTouchHelper ith = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override public boolean onMove(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder a, @NonNull RecyclerView.ViewHolder b) {
                int from = a.getBindingAdapterPosition(), to = b.getBindingAdapterPosition();
                if (from < 0 || to < 0) return false;
                Collections.swap(order, from, to);
                ad[0].notifyItemMoved(from, to);
                store.setTabOrder(order);
                return true;
            }
            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int dir) {}
            @Override public boolean isLongPressDragEnabled() { return true; }
            @Override public void clearView(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(r, vh);
                ad[0].notifyDataSetChanged();
            }
        });
        ad[0] = new Adapter(c, store, order, hidden, ith);
        rv.setAdapter(ad[0]);
        ith.attachToRecyclerView(rv);
        return rv;
    }

    private static final class Adapter extends RecyclerView.Adapter<Adapter.H> {
        final Context c; final Store store; final List<Integer> order; final Set<Integer> hidden; final ItemTouchHelper ith;
        Adapter(Context c, Store s, List<Integer> o, Set<Integer> h, ItemTouchHelper i) { this.c = c; store = s; order = o; hidden = h; ith = i; }

        int dp(int v) { return (int) (v * c.getResources().getDisplayMetrics().density); }

        TextView btn(String t) {
            TextView b = new TextView(c);
            b.setText(t);
            b.setTextSize(18);
            b.setGravity(Gravity.CENTER);
            b.setTextColor(ContextCompat.getColor(c, R.color.gold));
            b.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
            return b;
        }

        @NonNull @Override public H onCreateViewHolder(@NonNull ViewGroup p, int t) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            row.setPadding(0, dp(2), 0, dp(2));
            return new H(row);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public void onBindViewHolder(@NonNull H h, int pos) {
            int tab = order.get(pos);
            boolean hid = hidden.contains(tab);
            h.num.setText(String.valueOf(pos + 1));
            h.name.setText(Tabs.NAMES[tab]);
            h.name.setAlpha(hid ? 0.4f : 1f);
            h.row.setContentDescription("tabRow:" + Tabs.NAMES[tab]);
            h.eye.setText(hid ? "◌" : "◉");
            h.eye.setContentDescription("tabEye:" + tab + ":" + (hid ? "hidden" : "shown"));
            h.up.setContentDescription("tabUp:" + tab);
            h.down.setContentDescription("tabDown:" + tab);
            h.up.setAlpha(pos == 0 ? 0.25f : 1f);
            h.down.setAlpha(pos == order.size() - 1 ? 0.25f : 1f);
            h.up.setOnClickListener(v -> move(h.getBindingAdapterPosition(), -1));
            h.down.setOnClickListener(v -> move(h.getBindingAdapterPosition(), 1));
            h.eye.setOnClickListener(v -> {
                if (hidden.contains(tab)) hidden.remove(tab);
                else if (hidden.size() < Tabs.COUNT - 1) hidden.add(tab);
                store.setHiddenTabs(hidden);
                notifyItemChanged(h.getBindingAdapterPosition());
            });
            h.grip.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) ith.startDrag(h);
                return false;
            });
        }

        void move(int pos, int d) {
            int to = pos + d;
            if (pos < 0 || to < 0 || to >= order.size()) return;
            Collections.swap(order, pos, to);
            store.setTabOrder(order);
            notifyItemMoved(pos, to);
            notifyItemChanged(pos);
            notifyItemChanged(to);
        }

        @Override public int getItemCount() { return order.size(); }

        final class H extends RecyclerView.ViewHolder {
            final LinearLayout row; final TextView grip, num, name, up, down, eye;
            H(LinearLayout r) {
                super(r);
                row = r;
                grip = btn("≡");
                grip.setTextColor(ContextCompat.getColor(c, R.color.sub));
                num = new TextView(c);
                num.setTextColor(ContextCompat.getColor(c, R.color.sub));
                num.setTextSize(12);
                num.setLayoutParams(new LinearLayout.LayoutParams(dp(22), -2));
                name = new TextView(c);
                name.setTextColor(ContextCompat.getColor(c, R.color.ink));
                name.setTextSize(15);
                name.setTypeface(name.getTypeface(), Typeface.BOLD);
                name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                up = btn("▲");
                down = btn("▼");
                eye = btn("◉");
                r.addView(grip); r.addView(num); r.addView(name); r.addView(eye); r.addView(up); r.addView(down);
            }
        }
    }
}
