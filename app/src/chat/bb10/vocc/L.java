package chat.bb10.vocc;

import java.util.Locale;

/** Tiny runtime string table: English on English devices, Chinese otherwise. */
final class L {
    private static final boolean EN;

    static {
        String lang = Locale.getDefault().getLanguage();
        EN = lang != null && lang.toLowerCase(Locale.US).startsWith("en");
    }

    private L() {
    }

    static String t(String zh, String en) {
        return EN ? en : zh;
    }
}
