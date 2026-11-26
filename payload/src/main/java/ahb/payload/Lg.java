package ahb.payload;

import java.util.ArrayDeque;

final class Lg {
    private static final ArrayDeque<String> L = new ArrayDeque<>();
    static synchronized void add(String s) {
        L.addLast(android.text.format.DateFormat.format("HH:mm:ss ", System.currentTimeMillis()) + s);
        while (L.size() > 300) L.removeFirst();
    }
    static synchronized String dump() {
        StringBuilder b = new StringBuilder();
        for (String s : L) b.append(s).append('\n');
        return b.toString();
    }
}
