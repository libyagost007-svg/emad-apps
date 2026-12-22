package ly.emad.souq;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** قراية صفحات الويب: يشيل الوسوم، يقرا منشورات تيليجرام، ويلقط روابط القنوات والصفحات من نتايج البحث. */
final class Html {
    private Html() { }

    private static final Pattern SCRIPT = Pattern.compile("(?is)<(script|style|noscript)[^>]*>.*?</\\1>");
    private static final Pattern BR = Pattern.compile("(?i)<\\s*(br|/p|/div|/tr|/li|/h\\d|/td|/th)[^>]*>");
    private static final Pattern TAG = Pattern.compile("(?s)<[^>]+>");
    private static final Pattern ENT = Pattern.compile("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);");

    static String text(String html) {
        if (html == null) return "";
        String s = SCRIPT.matcher(html).replaceAll(" ");
        s = BR.matcher(s).replaceAll("\n");
        s = TAG.matcher(s).replaceAll(" ");
        s = entities(s);
        s = s.replaceAll("[ \\t\\x0B\\f\\r]+", " ").replaceAll("\\s*\\n\\s*", "\n").trim();
        return s;
    }

    static String entities(String s) {
        Matcher m = ENT.matcher(s);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            String e = m.group(1), r;
            try {
                if (e.startsWith("#x") || e.startsWith("#X")) r = new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
                else if (e.startsWith("#")) r = new String(Character.toChars(Integer.parseInt(e.substring(1))));
                else switch (e) {
                    case "amp": r = "&"; break;
                    case "lt": r = "<"; break;
                    case "gt": r = ">"; break;
                    case "quot": r = "\""; break;
                    case "apos": r = "'"; break;
                    case "nbsp": r = " "; break;
                    default: r = m.group();
                }
            } catch (RuntimeException ex) { r = " "; }
            m.appendReplacement(b, Matcher.quoteReplacement(r));
        }
        m.appendTail(b);
        return b.toString();
    }

    // ───────── تيليجرام: t.me/s/<channel> ─────────

    static final class Post {
        final String text; final long time; final String forwardedFrom;
        Post(String text, long time, String fwd) { this.text = text; this.time = time; this.forwardedFrom = fwd; }
    }

    private static final Pattern TG_TEXT = Pattern.compile("(?s)class=\"tgme_widget_message_text[^\"]*\"[^>]*>(.*?)</div>");
    private static final Pattern TG_TIME = Pattern.compile("<time[^>]*datetime=\"([^\"]+)\"");
    private static final Pattern TG_FWD = Pattern.compile("tgme_widget_message_forwarded_from_name\"[^>]*href=\"https?://t\\.me/([A-Za-z0-9_]{4,32})");
    private static final Pattern TG_TITLE = Pattern.compile("(?s)tgme_channel_info_header_title[^>]*>(?:\\s*<span[^>]*>)?(.*?)</");
    private static final Pattern OG_TITLE = Pattern.compile("<meta property=\"og:title\" content=\"([^\"]*)\"");

    static List<Post> telegramPosts(String html) {
        List<Post> out = new ArrayList<>();
        if (html == null) return out;
        String[] parts = html.split("tgme_widget_message_wrap");
        for (int i = 1; i < parts.length; i++) {
            String p = parts[i];
            Matcher mt = TG_TEXT.matcher(p);
            if (!mt.find()) continue;
            String txt = text(mt.group(1));
            long time = 0;
            Matcher tm = TG_TIME.matcher(p);
            String last = null;
            while (tm.find()) last = tm.group(1);
            if (last != null) time = parseTime(last);
            Matcher fm = TG_FWD.matcher(p);
            out.add(new Post(txt, time, fm.find() ? fm.group(1) : null));
        }
        return out;
    }

    static String telegramTitle(String html) {
        if (html == null) return null;
        Matcher m = TG_TITLE.matcher(html);
        if (m.find()) { String t = text(m.group(1)).trim(); if (!t.isEmpty()) return t; }
        m = OG_TITLE.matcher(html);
        if (m.find()) return entities(m.group(1)).trim();
        return null;
    }

    static long parseTime(String iso) {
        try { return OffsetDateTime.parse(iso).toInstant().toEpochMilli(); } catch (RuntimeException e) { return 0; }
    }

    // ───────── روابط القنوات والصفحات من نتايج البحث ─────────

    private static final Pattern HREF = Pattern.compile("href=\"([^\"]+)\"");
    private static final Pattern TME = Pattern.compile("^https?://(?:www\\.)?(?:t|telegram)\\.me/(?:s/)?([A-Za-z][A-Za-z0-9_]{3,31})(?:[/?#].*)?$");
    private static final Pattern FB = Pattern.compile("^https?://(?:www\\.|m\\.|ar-ar\\.|ar\\.)?facebook\\.com/([A-Za-z0-9.\\-]{3,60})/?(?:[?#].*)?$");
    private static final Set<String> TG_RESERVED = Set.of("joinchat", "share", "addstickers", "addemoji", "proxy", "socks", "iv", "login", "setlanguage", "contact", "addlist", "boost", "telegram", "durov", "username");
    private static final Set<String> FB_RESERVED = Set.of("sharer", "sharer.php", "login", "login.php", "watch", "photo", "photo.php", "story.php", "hashtag", "events", "pages", "groups", "profile.php", "help", "policies", "privacy", "marketplace", "gaming", "reel", "reels", "people", "public", "permalink.php", "home.php", "dialog", "plugins", "tr", "l.php", "business", "ads", "media");

    /** يفك روابط التحويل في DuckDuckGo (uddg=) و Bing (ck/a?...&u=a1...). */
    static String unwrap(String href) {
        String h = entities(href);
        if (h.startsWith("//")) h = "https:" + h;
        try {
            int i = h.indexOf("uddg=");
            if (i >= 0) {
                String v = h.substring(i + 5);
                int a = v.indexOf('&');
                if (a >= 0) v = v.substring(0, a);
                return URLDecoder.decode(v, StandardCharsets.UTF_8.name());
            }
            if (h.contains("bing.com/ck/a")) {
                int u = h.indexOf("&u=");
                if (u < 0) u = h.indexOf("?u=");
                if (u >= 0) {
                    String v = h.substring(u + 3);
                    int a = v.indexOf('&');
                    if (a >= 0) v = v.substring(0, a);
                    if (v.startsWith("a1")) v = v.substring(2);
                    return new String(Base64.getUrlDecoder().decode(pad(v)), StandardCharsets.UTF_8);
                }
            }
        } catch (Exception ignored) { }
        return h;
    }

    private static String pad(String v) {
        int m = v.length() % 4;
        return m == 0 ? v : v + "====".substring(m);
    }

    /** يرجع أسماء قنوات تيليجرام من صفحة نتايج بحث أو من منشورات قناة. */
    static List<String> telegramHandles(String html) {
        Set<String> out = new LinkedHashSet<>();
        if (html == null) return new ArrayList<>(out);
        Matcher m = HREF.matcher(html);
        while (m.find()) {
            String u = unwrap(m.group(1));
            Matcher t = TME.matcher(u);
            if (t.matches()) {
                String h = t.group(1);
                if (!TG_RESERVED.contains(h.toLowerCase(Locale.ROOT)) && !h.equalsIgnoreCase("s")) out.add(h);
            }
        }
        return new ArrayList<>(out);
    }

    /** يرجع روابط صفحات فيسبوك من صفحة نتايج بحث. */
    static List<String> facebookPages(String html) {
        Set<String> out = new LinkedHashSet<>();
        if (html == null) return new ArrayList<>(out);
        Matcher m = HREF.matcher(html);
        while (m.find()) {
            String u = unwrap(m.group(1));
            Matcher f = FB.matcher(u);
            if (f.matches()) {
                String p = f.group(1);
                if (!FB_RESERVED.contains(p.toLowerCase(Locale.ROOT))) out.add(p);
            }
        }
        return new ArrayList<>(out);
    }

    // ───────── بوابة الوسط: صفحة الوسم ─────────

    private static final Pattern WASAT = Pattern.compile("(?s)<a[^>]*href=\"((?:https?://(?:www\\.)?alwasat\\.ly)?/news/(\\d+))\"[^>]*>(.*?)</a>");

    /** يرجع رابط أحدث خبر في الصفحة عنوانه فيه الكلمة (الموازية أو الرسمية). */
    static String wasatLatest(String html, String word) {
        if (html == null) return null;
        Matcher m = WASAT.matcher(html);
        long best = -1;
        String url = null;
        String w = Parser.norm(word);
        while (m.find()) {
            String title = Parser.norm(text(m.group(3)));
            if (!title.contains(w) || !title.contains(Parser.norm("اسعار"))) continue;
            long id = Long.parseLong(m.group(2));
            if (id > best) { best = id; url = "https://alwasat.ly/news/" + m.group(2); }
        }
        return url;
    }
}
