package ly.emad.midad.smart;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLException;

/** Small HTTP helper. Network runs only on user action. */
public final class Net {
    private Net() { }
    public static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final Handler H = new Handler(Looper.getMainLooper());

    public static void ui(Runnable r) { H.post(r); }
    public static void uiLater(Runnable r, long ms) { H.postDelayed(r, ms); }
    public static void cancel(Runnable r) { H.removeCallbacks(r); }
    public static void io(Runnable r) { IO.execute(r); }

    public static final class Resp {
        public int code;
        public String body = "";
        public Map<String, List<String>> headers;
        public boolean ok() { return code >= 200 && code < 300; }
        public String header(String name) {
            if (headers == null) return null;
            for (Map.Entry<String, List<String>> e : headers.entrySet())
                if (e.getKey() != null && e.getKey().equalsIgnoreCase(name) && e.getValue() != null && !e.getValue().isEmpty()) return e.getValue().get(0);
            return null;
        }
    }

    public interface Progress { void on(long done, long total); }

    public static Resp send(String method, String url, Map<String, String> hdr, byte[] body, String contentType, int connectMs, int readMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setUseCaches(false);
            c.setRequestProperty("Accept-Charset", "UTF-8");
            if (hdr != null) for (Map.Entry<String, String> e : hdr.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
            if (body != null) {
                c.setDoOutput(true);
                if (contentType != null) c.setRequestProperty("Content-Type", contentType);
                c.setFixedLengthStreamingMode(body.length);
                try (OutputStream o = c.getOutputStream()) { o.write(body); }
            }
            Resp r = new Resp();
            r.code = c.getResponseCode();
            r.headers = c.getHeaderFields();
            InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null) try (InputStream i = in) { r.body = new String(readAll(i), StandardCharsets.UTF_8); }
            return r;
        } finally { c.disconnect(); }
    }

    /** Downloads url into a file (written to file.tmp then renamed). */
    public static void download(String url, java.io.File out, Progress p) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        java.io.File tmp = new java.io.File(out.getPath() + ".tmp");
        try {
            int code = c.getResponseCode();
            if (code / 100 != 2) throw new IOException("HTTP " + code);
            long total = c.getContentLengthLong(), done = 0;
            out.getParentFile().mkdirs();
            try (InputStream in = c.getInputStream(); OutputStream o = new java.io.FileOutputStream(tmp)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) { o.write(buf, 0, n); done += n; if (p != null) p.on(done, total); }
            }
            if (!tmp.renameTo(out)) throw new IOException("rename");
        } finally { c.disconnect(); tmp.delete(); }
    }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    public static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    public static boolean noNet(Throwable e) {
        return e instanceof UnknownHostException || e instanceof ConnectException || e instanceof SocketTimeoutException || e instanceof SSLException;
    }
}
