package ly.emad.explorer;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * مستكشف منصة حجز العملة: تتصفح المنصة عادي، ويسجل هيكل كل صفحة
 * (الحقول وعناوينها والأزرار ورسائل الخطأ) بدون أي قيمة تكتبها.
 */
public class MainActivity extends Activity {
    private static final String START = "https://fcms.cbl.gov.ly/";
    private WebView web;
    private TextView count;
    private final Map<String, String> log = new LinkedHashMap<>(); // مفتاح فريد ← سطر JSON
    private int events;

    // يُحقن في كل صفحة: يقرأ الهيكل فقط، ويخفي أي رقم طويل في النصوص
    private static final String JS = "(function(){if(window.__ex)return;window.__ex=1;"
            + "function red(s){return (s||'').replace(/\\s+/g,' ').trim().replace(/LY[0-9A-Z]{6,}/gi,'LY####').replace(/\\b(?=[A-Za-z0-9]*\\d)(?=[A-Za-z0-9]*[A-Za-z])[A-Za-z0-9]{6,}\\b/g,'#ID#').replace(/\\d{4,}/g,function(m){return '#'.repeat(m.length)}).slice(0,300)}"
            + "function lab(e){var l='';if(e.id){var x=document.querySelector('label[for=\"'+CSS.escape(e.id)+'\"]');if(x)l=x.innerText}"
            + "if(!l){var p=e.closest('label');if(p)l=p.innerText}if(!l)l=e.getAttribute('aria-label')||'';return red(l)}"
            + "function vis(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0&&getComputedStyle(e).visibility!='hidden'}"
            + "function snap(kind){try{var o={kind:kind,url:red(location.pathname+location.hash),captcha:[].map.call(document.querySelectorAll('iframe'),function(f){return f.src}).filter(function(u){return /turnstile|recaptcha|hcaptcha|captcha/i.test(u)}).map(function(u){return u.split('?')[0]}),title:red(document.title),"
            + "headings:[].map.call(document.querySelectorAll('h1,h2,h3,h4,legend,.card-title,.modal-title'),function(h){return red(h.innerText)}).filter(Boolean).slice(0,30),"
            + "fields:[].filter.call(document.querySelectorAll('input,select,textarea'),function(e){return e.type!='hidden'}).map(function(e){var f={tag:e.tagName.toLowerCase(),type:e.type||'',name:e.name||'',id:e.id||'',"
            + "label:lab(e),placeholder:red(e.placeholder),required:!!e.required,max:e.maxLength>0?e.maxLength:null,pattern:e.pattern||'',mode:e.inputMode||'',visible:vis(e),cls:red(e.className)};"
            + "if(e.tagName=='SELECT')f.options=[].map.call(e.options,function(op){return red(op.text)}).slice(0,60);"
            + "if(e.type=='checkbox'||e.type=='radio')f.text=lab(e);return f}),"
            + "buttons:[].filter.call(document.querySelectorAll('button,input[type=submit],a.btn,[role=button]'),vis).map(function(b){return red(b.innerText||b.value)}).filter(Boolean).slice(0,40),"
            + "messages:[].filter.call(document.querySelectorAll('.alert,.error,.invalid-feedback,.text-danger,.help-block,.toast,.swal2-popup,.notification,[role=alert],.validation-summary-errors,.field-validation-error,.is-invalid ~ *,[class*=text-red],[class*=bg-red],[class*=text-danger],[class*=border-red] ~ p'),vis).map(function(m){return red(m.innerText)}).filter(Boolean),"
            + "text:red(document.body?document.body.innerText:'').slice(0,300)};Ex.page(JSON.stringify(o))}catch(err){Ex.page(JSON.stringify({kind:'err',e:String(err)}))}}"
            + "snap('load');var t;new MutationObserver(function(){clearTimeout(t);t=setTimeout(function(){snap('change')},700)}).observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['class','style']});"
            + "document.addEventListener('submit',function(){setTimeout(function(){snap('after-submit')},1500)},true);"
            + "document.addEventListener('click',function(e){var b=e.target.closest('button,a,[role=button],input[type=submit]');if(b)setTimeout(function(){snap('after-click:'+red(b.innerText||b.value).slice(0,40))},1500)},true);"
            // ردود الخادم: الرابط والحالة ونص الرسالة فقط
            + "var of=window.fetch;if(of)window.fetch=function(){return of.apply(this,arguments).then(function(r){try{var c=r.clone();c.text().then(function(b){Ex.net(r.status,red(c.url.replace(location.origin,'')),pick(b))})}catch(x){}return r})};"
            + "var oo=XMLHttpRequest.prototype.open,os=XMLHttpRequest.prototype.send;XMLHttpRequest.prototype.open=function(m,u){this.__u=u;return oo.apply(this,arguments)};"
            + "XMLHttpRequest.prototype.send=function(){var x=this;x.addEventListener('loadend',function(){Ex.net(x.status,red(String(x.__u)),pick(x.responseText))});return os.apply(this,arguments)};"
            + "function pick(b){try{var j=JSON.parse(b);var out=[];(function w(o,d){if(d>4||!o)return;for(var k in o){var v=o[k];if(typeof v=='string'&&/(message|error|msg|title|detail|description|reason|status)/i.test(k))out.push(k+': '+red(v));else if(typeof v=='object')w(v,d+1)}})(j,0);return out.join(' | ').slice(0,600)}catch(e){return ''}}"
            + "})();";

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(Color.parseColor("#0B1B2D"));
        bar.setPadding(16, 16, 16, 16);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        count = btn("السجل: 0", null);
        count.setTextColor(Color.parseColor("#EBD8A6"));
        bar.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(btn("مشاركة السجل", v -> share()));
        bar.addView(btn("حفظ", v -> save()));
        bar.addView(btn("مسح", v -> { log.clear(); events = 0; update(); }));
        root.addView(bar);
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setSaveFormData(false);
        web.addJavascriptInterface(new Bridge(), "Ex");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(JS, null); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return false; }
        });
        Toast.makeText(this, "تصفح المنصة عادي، وجرّب الأخطاء. ما يتسجل شي من اللي تكتبه.", Toast.LENGTH_LONG).show();
        web.loadUrl(START);
    }

    private TextView btn(String t, android.view.View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(t);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setPadding(22, 10, 22, 10);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    private final class Bridge {
        @JavascriptInterface public void page(String json) { add("P" + json.hashCode(), json); }
        @JavascriptInterface public void net(int status, String url, String msg) {
            String j = "{\"kind\":\"net\",\"status\":" + status + ",\"url\":" + q(url) + ",\"msg\":" + q(msg) + "}";
            add("N" + j.hashCode(), j);
        }
    }

    private static String q(String s) { return "\"" + (s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")) + "\""; }

    private void add(String key, String json) {
        runOnUiThread(() -> {
            events++;
            if (!log.containsKey(key)) {
                String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
                log.put(key, "{\"t\":\"" + time + "\",\"d\":" + json + "}");
            }
            update();
        });
    }

    private void update() { count.setText("السجل: " + log.size()); }

    private String dump() {
        StringBuilder b = new StringBuilder("[\n");
        int i = 0;
        for (String v : log.values()) { if (i++ > 0) b.append(",\n"); b.append(v); }
        return b.append("\n]").toString();
    }

    private void share() {
        String d = dump();
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("log", d));
        Uri u = saveFile(d);
        Intent i = new Intent(Intent.ACTION_SEND);
        if (u != null) { i.setType("application/json"); i.putExtra(Intent.EXTRA_STREAM, u); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        else { i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, d); }
        startActivity(Intent.createChooser(i, "مشاركة السجل"));
    }

    private void save() {
        Toast.makeText(this, saveFile(dump()) != null ? "انحفظ في التنزيلات" : "تعذر الحفظ، استخدم المشاركة", Toast.LENGTH_SHORT).show();
    }

    private Uri saveFile(String d) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, "fcms-map-" + new SimpleDateFormat("HHmmss", Locale.US).format(new Date()) + ".json");
            cv.put(MediaStore.Downloads.MIME_TYPE, "application/json");
            Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(d.getBytes(StandardCharsets.UTF_8)); }
            return u;
        } catch (Exception e) { return null; }
    }

    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
}
