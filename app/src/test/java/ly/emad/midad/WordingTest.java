package ly.emad.midad;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/** 3.1.5 his words «خليها مصطلحاتك ف تطبيقات كلهم لغو عربية» and «شيل اي كلمة مش عربيه فصحة»: every word the app
 *  shows is proper Arabic. This reads every string in the app's code and the theme names and fails on a dialect or
 *  borrowed word. Left alone, because they are his own words or the words he types: the typing dictionary and
 *  autocorrect (text/Correct.java, assets/dict_*.txt), the default letter layout (kb/Defaults.java) and his sample
 *  sentence (text/Phrases.java). Words that are also proper Arabic in some sentences («ولا» = "and not») are not listed. */
public class WordingTest {
    static final String[] DIALECT = {
            "بعدين", "توا", "توّا", "باش", "مافيش", "فيش", "متاع", "متاعها", "متاعه", "شن", "زي", "بس", "اللي", "هني", "هذي",
            "مش", "يبي", "تبي", "نبي", "يبيله", "قداش", "لين", "شوية", "ديما", "فاضي", "فاضية", "كيبورد", "الكيبورد", "تليفون",
            "تليفونك", "التليفون", "يبان", "تبان", "يبانش", "زيد", "زيده", "شيل", "شيله", "هالنسخة", "خلاص", "قدرتش", "قدرناش",
            "نقدروش", "ينكتب", "تنكتب", "سكّر", "إيموجي", "الإيموجي", "ثيم", "الثيمات", "ثيمات", "طفى", "انمسح", "انمسحت", "تمسح",
            "تزاد", "يتزاد", "تحفظش", "يتحفظش", "يمشيش", "يخدمش", "ما يخدمش", "عايم", "العايمة", "صبعك", "يرجّعه", "يرجّعها",
            "نحمّلوا", "نترجموا", "لقيتش", "لقيناش", "نزلش", "تحمّلش", "خربان", "قعد", "يقعد", "تقعد", "لورا", "لقدّام", "انحذف",
            "انحذفت", "انعمل", "بيه", "بيك", "زيدها", "تبعتت", "تكتبت", "تلصّق", "تنسخت", "انشال",
    };

    static final Pattern LIT = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");
    static final Pattern AR_WORD = Pattern.compile("[\\u0600-\\u06FF]+");

    static boolean skipped(String rel) {
        return rel.endsWith("text/Correct.java") || rel.endsWith("kb/Defaults.java") || rel.endsWith("text/Phrases.java")
                || rel.endsWith("clip/ClipActs.java");   // words looked for in a copied text, never shown
    }

    static void scanJava(File f, String rel, List<String> bad) throws Exception {
        boolean inBlock = false;
        int n = 0;
        for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            n++;
            String t = line.trim();
            if (inBlock) { if (t.contains("*/")) inBlock = false; continue; }
            if (t.startsWith("/*")) { if (!t.contains("*/")) inBlock = true; continue; }
            if (t.startsWith("//") || t.startsWith("*")) continue;
            Matcher m = LIT.matcher(line);
            while (m.find()) check(m.group(1), rel + ":" + n, bad);
        }
    }

    static void check(String s, String where, List<String> bad) {
        if (s.contains("السلام عليكم")) return;     // his sample sentence
        Matcher w = AR_WORD.matcher(s);
        while (w.find()) {
            String word = w.group().replace("\u0640", "");
            // a word with «و» or «ف» joined in front («وبعدين») is checked without it too
            String bare = word.length() > 3 && (word.startsWith("و") || word.startsWith("ف")) ? word.substring(1) : word;
            for (String d : DIALECT) if (word.equals(d) || bare.equals(d)) { bad.add(where + " «" + d + "» in: " + s); break; }
        }
    }

    static void walk(File dir, File root, List<String> bad) throws Exception {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) walk(f, root, bad);
            else if (f.getName().endsWith(".java")) {
                String rel = root.toURI().relativize(f.toURI()).getPath();
                if (!skipped(rel)) scanJava(f, rel, bad);
            }
        }
    }

    static File appDir() {
        File here = new File("src/main/java");
        if (here.isDirectory()) return new File(".");
        File up = new File("app/src/main/java");
        if (up.isDirectory()) return new File("app");
        return null;
    }

    @Test public void theAppShowsNoDialectOrBorrowedWord() throws Exception {
        File app = appDir();
        assertNotNull("app sources not found from " + new File(".").getAbsolutePath(), app);
        List<String> bad = new ArrayList<>();
        File root = new File(app, "src/main/java");
        walk(root, root, bad);
        File themes = new File(app, "src/main/assets/themes/builtin.json");
        if (themes.isFile()) {
            String j = new String(Files.readAllBytes(themes.toPath()), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]*)\"").matcher(j);
            while (m.find()) check(m.group(1), "builtin.json", bad);
        }
        assertTrue(bad.size() + " dialect word(s):\n" + String.join("\n", bad), bad.isEmpty());
    }

    @Test public void theCheckCatchesDialectAndLeavesProperArabic() {
        List<String> bad = new ArrayList<>();
        check("اكتب ولا حدد نص، وبعدين اضغط", "t", bad);
        assertEquals("«وبعدين»", 1, bad.size());
        bad.clear();
        check("ما فيش منسوخ لين توا", "t", bad);
        assertEquals("«فيش», «لين», «توا»", 3, bad.size());
        bad.clear();
        check("اكتب أو حدّد نصًا، ثم اضغط", "t", bad);
        check("يبقى الحرف على الزر ولا يتغير", "t", bad);
        check("بسم الله", "t", bad);
        assertTrue(bad.toString(), bad.isEmpty());
    }
}
