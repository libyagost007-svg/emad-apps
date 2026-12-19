package ly.emad.directchat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import ly.emad.directchat.PhoneResolver.Match;
import ly.emad.directchat.WhatsAppFinder.Copy;

public class MainActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable resolveTask = this::resolve;

    private EditText number;
    private TextView country;
    private TextView full;
    private LinearLayout chips;
    private LinearLayout copies;
    private Match selected;
    private String picked; // دولة اختارها المستخدم من القائمة، حتى يضغط «مسح»
    private Copy second;
    private String lastClip = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        number = findViewById(R.id.number);
        country = findViewById(R.id.country);
        full = findViewById(R.id.full);
        chips = findViewById(R.id.chips);
        copies = findViewById(R.id.copies);

        // جملة الحقل أصغر قليلًا من الرقم حتى لا تُقطع مع الخط الكبير
        SpannableString hint = new SpannableString(getString(R.string.number_hint));
        hint.setSpan(new RelativeSizeSpan(0.85f), 0, hint.length(), 0);
        number.setHint(hint);

        // لوحة أرقام دون حذف الأرقام العربية عند اللصق اليدوي
        number.setRawInputType(InputType.TYPE_CLASS_PHONE);
        number.setOnClickListener(v -> fillFromClipboard());
        number.setOnFocusChangeListener((v, focused) -> {
            if (focused) fillFromClipboard();
        });
        number.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                String single = PhoneResolver.lastPasted(s);
                if (single != null) {
                    s.replace(0, s.length(), single); // يستدعي هذه الدالة من جديد بالرقم الواحد
                    return;
                }
                showClear();
                selected = null; // لا تُفتح محادثة برقم قديم أثناء التعديل
                handler.removeCallbacks(resolveTask);
                handler.postDelayed(resolveTask, 150);
            }
        });
        findViewById(R.id.clear).setOnClickListener(v -> {
            picked = null;
            number.setText("");
        });
        findViewById(R.id.other_country).setOnClickListener(v -> pickCountry());
        ((TextView) findViewById(R.id.version)).setText(
                getString(R.string.version, Version.of(this)));
        findViewById(R.id.system_list).setOnClickListener(v -> openSystemList());

        resolve();
        if (state == null) readIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showCopies();
        showReport();
    }

    /** إن توقف الفتح المباشر: تقرير تنسخه بنفسك، ولا يُرسل إلى أي مكان. */
    private void showReport() {
        SharedPreferences auto = getSharedPreferences("auto", MODE_PRIVATE);
        String report = auto.getString("report", null);
        if (report == null) return;
        auto.edit().remove("report").apply();
        new AlertDialog.Builder(this)
                .setTitle(R.string.report_title)
                .setMessage(R.string.report_message)
                .setPositiveButton(R.string.report_copy, (d, w) ->
                        getSystemService(ClipboardManager.class).setPrimaryClip(
                                ClipData.newPlainText("report", report)))
                .setNegativeButton(R.string.close, null)
                .show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(resolveTask);
        super.onDestroy();
    }

    /** رقم وصل من قائمة تحديد النص أو من «مشاركة». */
    private void readIntent(Intent intent) {
        CharSequence text = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
            text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        } else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        } else if ((Intent.ACTION_DIAL.equals(intent.getAction()) || Intent.ACTION_VIEW.equals(intent.getAction()))
                && intent.getData() != null && "tel".equalsIgnoreCase(intent.getData().getScheme())) {
            // رقم مضغوط عليه في فيسبوك أو انستغرام أو أي صفحة
            text = android.net.Uri.decode(intent.getData().getSchemeSpecificPart());
        } else {
            return;
        }
        String phone = PhoneResolver.extract(text);
        if (phone == null) toast(getString(R.string.no_number_in_text));
        else setNumber(phone);
    }

    private void fillFromClipboard() {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return;
        String phone = PhoneResolver.extract(clip.getItemAt(0).coerceToText(this));
        if (phone == null) return;
        // لا يستبدل ما كتبته إلا إذا نسخت رقمًا جديدًا
        if (number.length() > 0 && phone.equals(lastClip)) return;
        if (number.length() > 0) picked = null; // رقم جديد حلّ محل السابق
        lastClip = phone;
        setNumber(phone);
    }

    private void setNumber(String phone) {
        number.setText(phone);
        number.setSelection(number.length());
        handler.removeCallbacks(resolveTask);
        resolve();
    }

    /** «مسح» يظهر فقط حين يوجد ما يُمسح، فتبقى جملة الحقل الفارغ كاملة. */
    private void showClear() {
        findViewById(R.id.clear).setVisibility(
                number.length() > 0 || picked != null ? View.VISIBLE : View.GONE);
    }

    private void resolve() {
        showClear();
        chips.removeAllViews();
        if (picked != null) {
            if (number.length() == 0) {
                selected = null;
                country.setText(PhoneResolver.flag(picked) + "  " + PhoneResolver.countryName(picked));
                full.setText("+" + PhoneResolver.callingCode(picked));
                return;
            }
            Match m = PhoneResolver.hasCode(number.getText()) ? null
                    : PhoneResolver.forRegion(number.getText(), picked);
            if (m != null) {
                select(m);
                return;
            }
        }
        List<Match> matches = PhoneResolver.resolve(number.getText());
        if (matches.isEmpty()) {
            selected = null;
            boolean empty = number.length() == 0;
            country.setText(empty ? R.string.hint_paste : R.string.unknown_country);
            full.setText("");
        } else {
            select(matches.get(0));
            if (matches.size() > 1) {
                for (Match m : matches) addChip(m);
                markChips();
            }
        }
    }

    private void select(Match m) {
        selected = m;
        country.setText(PhoneResolver.flag(m.region) + "  " + PhoneResolver.countryName(m.region));
        full.setText(m.display);
        markChips();
    }

    private void addChip(Match m) {
        TextView chip = (TextView) LayoutInflater.from(this).inflate(R.layout.chip, chips, false);
        chip.setText(PhoneResolver.flag(m.region) + " " + PhoneResolver.countryName(m.region));
        chip.setTag(m);
        chip.setOnClickListener(v -> select(m));
        chips.addView(chip);
    }

    private void markChips() {
        for (int i = 0; i < chips.getChildCount(); i++) {
            View chip = chips.getChildAt(i);
            chip.setSelected(chip.getTag() == selected);
        }
    }

    private void pickCountry() {
        View view = LayoutInflater.from(this).inflate(R.layout.picker, null);
        EditText search = view.findViewById(R.id.search);
        ListView list = view.findViewById(R.id.countries);
        View none = view.findViewById(R.id.no_country);
        ArrayAdapter<Countries.Country> adapter = new ArrayAdapter<>(
                this, R.layout.row_country, Countries.search(""));
        list.setAdapter(adapter);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(view).create();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                adapter.clear();
                adapter.addAll(Countries.search(s));
                list.setSelection(0);
                boolean empty = adapter.isEmpty();
                list.setVisibility(empty ? View.GONE : View.VISIBLE);
                none.setVisibility(empty ? View.VISIBLE : View.GONE);
            }
        });
        list.setOnItemClickListener((parent, row, position, id) -> {
            Countries.Country c = adapter.getItem(position);
            dialog.dismiss();
            if (c != null) choose(c);
        });
        dialog.show();
    }

    private void choose(Countries.Country c) {
        picked = c.region;
        handler.removeCallbacks(resolveTask);
        if (number.length() > 0 && PhoneResolver.hasCode(number.getText())) {
            toast(getString(R.string.has_code));
        } else if (number.length() > 0
                && PhoneResolver.forRegion(number.getText(), picked) == null) {
            toast(getString(R.string.wrong_length));
        }
        resolve();
    }

    private void showCopies() {
        copies.removeAllViews();
        List<Copy> found = WhatsAppFinder.find(this);
        second = null;
        for (Copy copy : found) {
            if (copy.isClone() && (second == null
                    || (copy.packageName.equals("com.whatsapp")
                    && !second.packageName.equals("com.whatsapp")))) {
                second = copy;
            }
        }
        findViewById(R.id.no_whatsapp).setVisibility(found.isEmpty() ? View.VISIBLE : View.GONE);

        // الترتيب: الأصلي، ثم الأعمال، ثم المكرر، ثم أي نسخ أخرى
        Copy original = original(found, "com.whatsapp");
        Copy business = original(found, "com.whatsapp.w4b");
        if (original != null) {
            addRow(original.icon, getString(R.string.original), getString(R.string.original_note),
                    v -> open(original));
        }
        if (business != null) {
            addRow(business.icon, getString(R.string.business), getString(R.string.business_note),
                    v -> open(business));
        }
        if (second != null || original != null) {
            addRow(second != null ? second.icon : original.icon,
                    getString(R.string.dual),
                    getString(second == null ? R.string.dual_hidden
                            : AutoOpen.isOn() ? R.string.dual_auto : R.string.dual_note), v -> openSecond());
        }
        for (Copy copy : found) {
            if (copy == original || copy == business || copy == second) continue;
            addRow(copy.icon,
                    copy.isClone() ? getString(R.string.clone_label, copy.label) : copy.label,
                    copy.isClone() ? getString(R.string.clone_note) : copy.packageName,
                    v -> open(copy));
        }
    }

    private static Copy original(List<Copy> found, String packageName) {
        for (Copy copy : found) {
            if (!copy.isClone() && copy.packageName.equals(packageName)) return copy;
        }
        return null;
    }

    private void addRow(Drawable icon, String label, String note, View.OnClickListener click) {
        View row = LayoutInflater.from(this).inflate(R.layout.row_copy, copies, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageDrawable(icon);
        ((TextView) row.findViewById(R.id.label)).setText(label);
        ((TextView) row.findViewById(R.id.note)).setText(note);
        row.setOnClickListener(click);
        copies.addView(row);
    }

    /** يفتح النسخة المكررة نفسها. إن أخفاها الهاتف عنا فقائمة النظام هي البديل الوحيد. */
    private void openSecond() {
        if (second != null) {
            if (AutoOpen.isOn()) open(second);
            else if (ready()) offerAuto();
        } else {
            toast(getString(R.string.second_not_found));
            openSystemList();
        }
    }

    /** مرة واحدة: تفعيل المساعد، أو المتابعة باللصق اليدوي. */
    private void offerAuto() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.auto_title)
                .setMessage(R.string.auto_message)
                .setPositiveButton(R.string.auto_enable, (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (ActivityNotFoundException e) {
                        toast(getString(R.string.cannot_open));
                    }
                })
                .setNegativeButton(R.string.auto_manual, (d, w) -> {
                    if (second != null) open(second);
                })
                .show();
    }

    /** يمرّر الرقم دون لصق، إن كان الهاتف يعرض النسختين في القائمة. */
    private void openSystemList() {
        if (!ready()) return;
        startActivity(Intent.createChooser(
                WhatsAppFinder.chatIntent(selected.digits()), getString(R.string.choose_second)));
    }

    private void openCloneWithCopy(Copy copy) {
        // أندرويد لا يسمح بتمرير الرقم إلى ملف مستخدم آخر، فننسخه ونفتح النسخة
        boolean auto = AutoOpen.isOn();
        if (auto) {
            AutoOpen.start(copy.packageName, selected.e164); // يكتب الرقم بنفسه، فلا حاجة للنسخ
        } else {
            lastClip = selected.e164;
            getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("phone", selected.e164));
        }
        WhatsAppFinder.openClone(this, copy);
        if (!auto) toast(getString(R.string.clone_copied));
    }

    private boolean ready() {
        if (selected == null) {
            handler.removeCallbacks(resolveTask);
            resolve(); // الرقم كُتب للتو ولم يُحلَّل بعد
        }
        if (selected == null) toast(getString(R.string.enter_number));
        return selected != null;
    }

    private void open(Copy copy) {
        if (!ready()) return;
        try {
            if (copy.isClone()) {
                openCloneWithCopy(copy);
            } else {
                startActivity(WhatsAppFinder.chatIntent(selected.digits())
                        .setPackage(copy.packageName));
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            toast(getString(R.string.cannot_open));
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
