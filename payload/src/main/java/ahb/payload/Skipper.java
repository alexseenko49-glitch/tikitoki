package ahb.payload;

import android.app.Activity;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

/** Пропуск = свайп вверх на текущем экране (следующее видео). */
final class Skipper {
    private static volatile long last;
    static void trigger(String why) {
        if (!Cfg.skip()) return;
        long now = SystemClock.uptimeMillis();
        if (now - last < 4000) return;
        final Activity a = Ui.cur;
        if (a == null) return;
        last = now;
        Lg.add("SKIP (" + why + ")");
        Ui.H.post(new Runnable() { public void run() { try { swipe(a); } catch (Throwable t) { Lg.add("swipe: " + t); } } });
    }
    private static void swipe(final Activity a) {
        View d = a.getWindow().getDecorView();
        final float w = d.getWidth(), h = d.getHeight();
        if (w <= 0) return;
        final float x = w * 0.5f, y0 = h * 0.7f, y1 = h * 0.3f;
        final int steps = 10;
        final long t0 = SystemClock.uptimeMillis();
        send(a, t0, t0, MotionEvent.ACTION_DOWN, x, y0);
        for (int i = 1; i <= steps; i++) {
            final int k = i;
            Ui.H.postDelayed(new Runnable() { public void run() {
                send(a, t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x, y0 + (y1 - y0) * k / steps); } }, 15L * i);
        }
        Ui.H.postDelayed(new Runnable() { public void run() {
            send(a, t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y1); } }, 15L * steps + 15);
    }
    private static void send(Activity a, long down, long now, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, now, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        a.dispatchTouchEvent(e);
        e.recycle();
    }
}
