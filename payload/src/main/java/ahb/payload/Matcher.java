package ahb.payload;

final class Matcher {
    // Всё приводим к упрощённой латинской фонетике, чтобы "Natria VPN" совпадало с распознанным "натрия впн".
    private static final String CYR = "абвгдеёжзийклмнопрстуфхцчшщъыьэюяіїєґ";
    private static final String[] LAT = {"a","b","v","g","d","e","e","z","z","i","i","k","l","m","n","o","p","r","s","t","u","f","h","c","c","s","s","","i","","e","u","a","i","i","e","g"};
    static String norm(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            int k = CYR.indexOf(c);
            if (k >= 0) b.append(LAT[k]);
            else if (c == 'y' || c == 'j') b.append('i');
            else if (c == 'w') b.append('v');
            else if (Character.isLetterOrDigit(c)) b.append(c);
        }
        return b.toString();
    }
    static int lev(String a, String b) {
        int[] p = new int[b.length() + 1], q = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            q[0] = i;
            for (int j = 1; j <= b.length(); j++)
                q[j] = Math.min(Math.min(q[j - 1], p[j]) + 1, p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = p; p = q; q = t;
        }
        return p[b.length()];
    }
    /** true, если фраза (нормализованная) встречается в тексте; fuzzy допускает ошибки распознавания речи. */
    static boolean has(String textNorm, String phraseNorm, boolean fuzzy) {
        if (phraseNorm.length() < 3 || textNorm.length() == 0) return false;
        if (textNorm.contains(phraseNorm)) return true;
        if (!fuzzy) return false;
        if (textNorm.length() > 400) textNorm = textNorm.substring(textNorm.length() - 400);
        int P = phraseNorm.length();
        double need = P < 8 ? 0.85 : 0.72;
        for (int len = Math.max(3, P - 2); len <= P + 2; len++)
            for (int i = 0; i + len <= textNorm.length(); i++)
                if (1.0 - (double) lev(textNorm.substring(i, i + len), phraseNorm) / P >= need) return true;
        return false;
    }
    /** Возвращает сработавшую фразу из настроек или null. */
    static String any(String text, String phrases, boolean fuzzy) {
        String t = norm(text);
        for (String line : phrases.split("\n")) {
            String l = line.trim();
            if (l.length() > 0 && has(t, norm(l), fuzzy)) return l;
        }
        return null;
    }
}
