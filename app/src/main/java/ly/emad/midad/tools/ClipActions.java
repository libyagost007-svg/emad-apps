package ly.emad.midad.tools;

import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ly.emad.midad.core.Host;

/** Smart actions for copied text: call, WhatsApp, open link, link without tracking, e-mail, maps, copy number, unlock a secret message. */
final class ClipActions {
    private ClipActions() { }

    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9\\s\\-()]{7,20}$");
    private static final Pattern URL = Pattern.compile("^(https?://|www\\.)\\S+$", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    private static final Pattern COORD = Pattern.compile("^\\s*-?\\d{1,2}\\.\\d{3,}\\s*,\\s*-?\\d{1,3}\\.\\d{3,}\\s*$");
    private static final Pattern ADDRESS = Pattern.compile("(شارع|طريق|حي |منطقة|ميدان|بجانب|بالقرب|مقابل|عمارة|street|\\bst\\.|road|avenue|\\bave\\b|district)", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("[+]?[0-9٠-٩][0-9٠-٩\\s\\-]{3,}[0-9٠-٩]");
    static final Set<String> TRACKING = new HashSet<>(Arrays.asList("fbclid", "gclid", "dclid", "igshid", "igsh", "si", "mc_cid", "mc_eid", "ref_src", "_ga", "feature", "spm"));

    static String western(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '٠' && ch <= '٩') ch = (char) ('0' + ch - '٠');
            else if (ch >= '۰' && ch <= '۹') ch = (char) ('0' + ch - '۰');
            b.append(ch);
        }
        return b.toString();
    }

    static String[] forText(String text) {
        List<String> l = new ArrayList<>();
        if (text == null) return new String[0];
        String s = western(text.trim());
        if (s.isEmpty()) return new String[0];
        if (Secret.isSecret(text)) { l.add("unlock"); return l.toArray(new String[0]); }
        if (PHONE.matcher(s).matches() && digits(s).length() >= 7) { l.add("call"); l.add("whatsapp"); }
        else if (URL.matcher(s).matches()) {
            l.add("open");
            if (!clean(s).equals(s)) l.add("clean");
        } else if (EMAIL.matcher(s).matches()) l.add("mail");
        else {
            if (COORD.matcher(s).matches() || (s.length() <= 160 && ADDRESS.matcher(s).find())) l.add("map");
            Matcher m = NUMBER.matcher(s);
            if (m.find() && digits(m.group()).length() >= 4) l.add("number");
        }
        return l.toArray(new String[0]);
    }

    static String label(String a) {
        switch (a) {
            case "call": return "اتصال";
            case "whatsapp": return "واتساب";
            case "open": return "فتح الرابط";
            case "clean": return "لصق الرابط دون التتبع";
            case "mail": return "مراسلة";
            case "map": return "فتح في الخريطة";
            case "number": return "نسخ الرقم";
            case "unlock": return "فتح الرسالة السرية";
            default: return a;
        }
    }

    static String icon(String a) {
        switch (a) {
            case "call": return "phone";
            case "whatsapp": return "chat";
            case "open": return "open";
            case "clean": return "clean_link";
            case "mail": return "mail";
            case "map": return "map";
            case "number": return "hash";
            case "unlock": return "unlock";
            default: return "more";
        }
    }

    static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : western(s).toCharArray()) if (ch >= '0' && ch <= '9') b.append(ch);
        return b.toString();
    }

    /** Removes utm_* and known tracking parameters from a URL. */
    static String clean(String url) {
        int q = url.indexOf('?');
        if (q < 0) return url;
        int hash = url.indexOf('#', q);
        String frag = hash >= 0 ? url.substring(hash) : "";
        String query = hash >= 0 ? url.substring(q + 1, hash) : url.substring(q + 1);
        StringBuilder kept = new StringBuilder();
        for (String p : query.split("&")) {
            if (p.isEmpty()) continue;
            String k = p.split("=", 2)[0].toLowerCase(Locale.ROOT);
            if (k.startsWith("utm_") || TRACKING.contains(k)) continue;
            if (kept.length() > 0) kept.append('&');
            kept.append(p);
        }
        return url.substring(0, q) + (kept.length() > 0 ? "?" + kept : "") + frag;
    }

    static void run(String a, String text, Host h) {
        String s = western(text.trim());
        try {
            switch (a) {
                case "call":
                    h.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(s.replaceAll("[\\s\\-()]", "")))), true);
                    break;
                case "whatsapp": {
                    String d = digits(s);
                    if (d.startsWith("00")) d = d.substring(2);
                    h.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + d)), true);
                    break;
                }
                case "open": {
                    String u = s.toLowerCase(Locale.ROOT).startsWith("www.") ? "https://" + s : s;
                    h.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)), true);
                    break;
                }
                case "clean": h.commit(clean(s)); break;
                case "mail": h.startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + s)), true); break;
                case "map": h.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(text.trim()))), true); break;
                case "number": {
                    Matcher m = NUMBER.matcher(text);
                    if (m.find()) { Edit.setClip(h.ctx(), m.group().trim(), false); h.toast("نُسخ الرقم"); }
                    break;
                }
                case "unlock": SecretPanel.open(h, text); break;
                default: break;
            }
        } catch (Exception e) {
            h.toast("لا يوجد تطبيق يفتح هذا");
        }
    }
}
