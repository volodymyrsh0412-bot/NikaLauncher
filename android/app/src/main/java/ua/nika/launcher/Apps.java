package ua.nika.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.Settings;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Програми телефона: список, значки, запуск, відомості, видалення. */
final class Apps {
    static final class App {
        final String component;
        final String label;

        App(String component, String label) {
            this.component = component;
            this.label = label;
        }
    }

    private static List<App> cache;
    private static final Map<String, Drawable> icons = new HashMap<>();

    private Apps() { }

    static synchronized void invalidate() {
        cache = null;
        icons.clear();
    }

    /** Усі програми, які можна відкрити, за алфавітом (без самого лаунчера). */
    static synchronized List<App> all(Context c) {
        if (cache != null) return cache;
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<App> out = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            if (r.activityInfo == null) continue;
            // Сам лаунчер у списку не потрібен, а ярлик його налаштувань — так.
            if (c.getPackageName().equals(r.activityInfo.packageName) && r.activityInfo.name.endsWith(".MainActivity")) continue;
            String comp = r.activityInfo.packageName + "/" + r.activityInfo.name;
            CharSequence l = r.loadLabel(pm);
            out.add(new App(comp, l == null ? r.activityInfo.packageName : l.toString()));
        }
        Collator col = Collator.getInstance(new Locale("uk", "UA"));
        out.sort((a, b) -> col.compare(a.label, b.label));
        cache = out;
        return out;
    }

    static App find(Context c, String component) {
        for (App a : all(c)) if (a.component.equals(component)) return a;
        return null;
    }

    static String label(Context c, String component) {
        App a = find(c, component);
        return a == null ? "" : a.label;
    }

    static synchronized Drawable icon(Context c, String component) {
        Drawable d = icons.get(component);
        if (d != null) return d;
        d = IconPack.icon(component);
        if (d == null) try {
            d = c.getPackageManager().getActivityIcon(ComponentName.unflattenFromString(component));
        } catch (Exception e) {
            d = null;
        }
        if (d != null) icons.put(component, d);
        return d;
    }

    static boolean launch(Context c, String component) {
        try {
            ComponentName cn = ComponentName.unflattenFromString(component);
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            c.startActivity(i);
            Extra.used(c, component);
            return true;
        } catch (Exception e) {
            Journal.add(c, "не вдалося відкрити " + component + ": " + e);
            return false;
        }
    }

    static String pkg(String component) {
        int s = component.indexOf('/');
        return s > 0 ? component.substring(0, s) : component;
    }

    static void info(Context c, String component) {
        try {
            c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg(component)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
    }

    static void uninstall(Context c, String component) {
        try {
            c.startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg(component)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
    }

    static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
