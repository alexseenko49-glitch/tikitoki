package ahb.payload;

import android.app.Application;
import android.content.Context;
import android.os.Build;

final class Boot {
    private static boolean done;
    static synchronized void init(Context c) {
        if (done || c == null) return;
        Application app = c instanceof Application ? (Application) c : (Application) c.getApplicationContext();
        if (app == null) return;
        if (Build.VERSION.SDK_INT >= 28 && !app.getPackageName().equals(Application.getProcessName())) return; // только главный процесс
        done = true;
        Cfg.init(app);
        Lg.add("boot ok, sdk " + Build.VERSION.SDK_INT + ", abi " + Build.SUPPORTED_ABIS[0]);
        Ui.install(app);
        Asr.start(app);
    }
}
