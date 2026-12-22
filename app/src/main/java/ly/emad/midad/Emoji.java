package ly.emad.midad;

/** Emoji suggestions for typed words (the emoji panel itself belongs to tools). Owner: kb. */
public final class Emoji {
    private Emoji() { }

    /** اقتراح إيموجي لكلمة. */
    public static String forWord(String w) {
        switch (Dict.loose(w)) {
            case "حب": case "احبك": case "نحبك": case "love": return "❤️";
            case "ضحك": case "هههه": case "ههههه": case "lol": return "😂";
            case "شكرا": case "مشكور": case "thanks": return "🙏";
            case "تمام": case "باهي": case "ok": case "okay": return "👍";
            case "هلا": case "مرحبا": case "hi": case "hello": return "👋";
            case "الحمدلله": case "الحمد": return "🤲";
            case "عيد": return "🌙";
            case "قلب": case "heart": return "❤️";
            case "ورد": case "وردة": return "🌹";
            case "قهوه": case "coffee": return "☕";
            case "زعلان": case "sad": return "😢";
            case "مبروك": case "congrats": return "🎉";
            case "نار": case "fire": return "🔥";
            case "ليبيا": return "🇱🇾";
            case "صباح": return "☀️";
            case "تصبح": case "ليله": return "🌙";
            default: return null;
        }
    }
}
