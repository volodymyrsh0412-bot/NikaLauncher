package ua.nika.launcher;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.pm.LauncherApps;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import java.util.List;

/** Інша програма просить додати ярлик або віджет: питаємо людину. Android 8 і новіші. */
public class PinActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.init(this);
        if (Build.VERSION.SDK_INT < 26) {
            finish();
            return;
        }
        ask();
    }

    @TargetApi(26)
    private void ask() {
        LauncherApps a = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        final LauncherApps.PinItemRequest r = a == null ? null : a.getPinItemRequest(getIntent());
        if (r == null || !r.isValid()) {
            finish();
            return;
        }
        final boolean widget = r.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET;
        String name = "";
        try {
            name = widget ? r.getAppWidgetProviderInfo(this).loadLabel(getPackageManager()) : Shorts.name(r.getShortcutInfo());
        } catch (Exception ignored) { }
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(widget ? L.t("Додати віджет?") : L.t("Додати ярлик на робочий стіл?"))
                .setMessage(name);
        if (widget) b.setNeutralButton(L.t("На окремий екран віджетів"), (d, w) -> {
            say(widget(r, false));
            finish();
        });
        b.setPositiveButton(widget ? L.t("На робочий стіл") : L.t("Додати"), (d, w) -> {
                    say(widget ? widget(r, true) : shortcut(r));
                    finish();
                })
                .setNegativeButton(L.t("Скасувати"), (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    @TargetApi(26)
    private String shortcut(LauncherApps.PinItemRequest r) {
        try {
            Store.Entry e = Shorts.of(this, r.getShortcutInfo());
            if (e == null || !r.accept()) return L.t("Не вдалося додати ярлик");
            Shorts.incoming(this, e);
            Journal.add(this, "додано ярлик на прохання програми: " + e.name);
            return L.t("Ярлик додано: ") + e.name;
        } catch (Exception e) {
            Journal.add(this, "ярлик на прохання: " + e);
            return L.t("Не вдалося додати ярлик");
        }
    }

    @TargetApi(26)
    private String widget(LauncherApps.PinItemRequest r, boolean desk) {
        AppWidgetHost h = new AppWidgetHost(this, MainActivity.HOST_ID);
        int id = h.allocateAppWidgetId();
        try {
            Bundle o = new Bundle();
            o.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            if (r.accept(o)) {
                if (desk) {
                    Shorts.incomingWidget(this, id);
                    return L.t("Віджет додано. Відкрийте робочий стіл, щоб побачити його.");
                }
                List<Integer> l = Store.widgets(this);
                l.add(id);
                Store.saveWidgets(this, l);
                return L.t("Віджет додано. Його видно в налаштуваннях: «Віджети», «Показати віджети».");
            }
        } catch (Exception e) {
            Journal.add(this, "віджет на прохання: " + e);
        }
        h.deleteAppWidgetId(id);
        return L.t("Не вдалося додати віджет");
    }

    private void say(String t) {
        Toast.makeText(getApplicationContext(), t, Toast.LENGTH_LONG).show();
    }
}
