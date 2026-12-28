package ua.nika.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Android 7.1: програма просить додати свій ярлик. Людина підтверджує це, коли відкриє робочий стіл. */
public class InstallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Build.VERSION.SDK_INT >= 26 || i == null) return;
        L.init(c);
        Store.Entry e = Shorts.fromBroadcast(c, i);
        if (e == null) return;
        e.ask = true;
        Shorts.incoming(c, e);
        Journal.add(c, "програма просить додати ярлик: " + e.name);
    }
}
