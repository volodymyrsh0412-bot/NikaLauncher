package ua.nika.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.provider.Telephony;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Приховані програми, групи програм, часто вживані, дії жестів. */
final class Extra {
    static final String HIDDEN = "hidden_apps", GROUPS = "app_groups", USED = "app_used", FREQ = "show_frequent";

    private Extra() { }

    // ---------- Приховані ----------

    static Set<String> hidden(Context c) {
        Set<String> s = new LinkedHashSet<>();
        for (String x : Cfg.p(c).getString(HIDDEN, "").split("\n")) if (!x.isEmpty()) s.add(x);
        return s;
    }

    static void saveHidden(Context c, Set<String> s) {
        Cfg.put(c, HIDDEN, String.join("\n", s));
    }

    // ---------- Групи ----------

    static final class Group {
        String id = "", name = "";
        final Set<String> apps = new LinkedHashSet<>();
    }

    static List<Group> groups(Context c) {
        List<Group> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Cfg.p(c).getString(GROUPS, "[]"));
            for (int k = 0; k < a.length(); k++) {
                JSONObject o = a.getJSONObject(k);
                Group g = new Group();
                g.id = o.getString("id");
                g.name = o.getString("n");
                JSONArray x = o.getJSONArray("c");
                for (int j = 0; j < x.length(); j++) g.apps.add(x.getString(j));
                l.add(g);
            }
        } catch (Exception ignored) { }
        return l;
    }

    static void saveGroups(Context c, List<Group> l) {
        JSONArray a = new JSONArray();
        try {
            for (Group g : l) a.put(new JSONObject().put("id", g.id).put("n", g.name).put("c", new JSONArray(g.apps)));
        } catch (Exception ignored) { }
        Cfg.put(c, GROUPS, a.toString());
    }

    static Group group(String name) {
        Group g = new Group();
        g.id = Store.newId();
        g.name = name;
        return g;
    }

    /** Розкласти програми за видом, який вказав їхній автор (Android 8+). Повертає, скільки груп додано. */
    static int autoGroups(Context c) {
        if (Build.VERSION.SDK_INT < 26) return 0;
        Map<Integer, String> names = new LinkedHashMap<>();
        names.put(ApplicationInfo.CATEGORY_SOCIAL, "Спілкування");
        names.put(ApplicationInfo.CATEGORY_AUDIO, "Музика й аудіо");
        names.put(ApplicationInfo.CATEGORY_VIDEO, "Відео");
        names.put(ApplicationInfo.CATEGORY_IMAGE, "Фото");
        names.put(ApplicationInfo.CATEGORY_NEWS, "Новини");
        names.put(ApplicationInfo.CATEGORY_MAPS, "Карти");
        names.put(ApplicationInfo.CATEGORY_PRODUCTIVITY, "Робота й документи");
        names.put(ApplicationInfo.CATEGORY_GAME, "Ігри");
        Map<Integer, Group> made = new HashMap<>();
        for (Apps.App a : Apps.all(c)) {
            try {
                int k = c.getPackageManager().getApplicationInfo(Apps.pkg(a.component), 0).category;
                if (!names.containsKey(k)) continue;
                if (!made.containsKey(k)) made.put(k, group(L.t(names.get(k))));
                made.get(k).apps.add(a.component);
            } catch (Exception ignored) { }
        }
        List<Group> l = groups(c);
        Set<String> have = new LinkedHashSet<>();
        for (Group g : l) have.add(g.name);
        int n = 0;
        for (Integer k : names.keySet()) {
            Group g = made.get(k);
            if (g == null || g.apps.size() < 2 || have.contains(g.name)) continue;
            l.add(g);
            n++;
        }
        saveGroups(c, l);
        return n;
    }

    // ---------- Часто вживані ----------

    /** Кожен запуск додає бал, а старі бали потроху тануть: список іде за звичками. */
    static void used(Context c, String comp) {
        try {
            JSONObject o = new JSONObject(Cfg.p(c).getString(USED, "{}")), n = new JSONObject();
            List<String> keys = new ArrayList<>();
            for (java.util.Iterator<String> i = o.keys(); i.hasNext(); ) keys.add(i.next());
            for (String k : keys) {
                double v = o.optDouble(k, 0) * 0.98;
                if (v > 0.05) n.put(k, v);
            }
            n.put(comp, n.optDouble(comp, 0) + 1);
            Cfg.put(c, USED, n.toString());
        } catch (Exception ignored) { }
    }

    static List<String> frequent(Context c, int max) {
        List<String> keys = new ArrayList<>();
        try {
            final JSONObject o = new JSONObject(Cfg.p(c).getString(USED, "{}"));
            for (java.util.Iterator<String> i = o.keys(); i.hasNext(); ) keys.add(i.next());
            keys.sort((a, b) -> Double.compare(o.optDouble(b, 0), o.optDouble(a, 0)));
        } catch (Exception ignored) { }
        Set<String> hid = hidden(c);
        List<String> out = new ArrayList<>();
        for (String k : keys) {
            if (out.size() >= max) break;
            if (!hid.contains(k) && Apps.find(c, k) != null) out.add(k);
        }
        return out;
    }

    // ---------- Жести ----------

    static final String G_UP = "g_up", G_DOWN = "g_down", G_DOUBLE = "g_double";
    static final String[] G_KEYS = {G_UP, G_DOWN, G_DOUBLE};
    static final String[] G_NAMES = {"Змах угору", "Змах униз", "Подвійний дотик до порожнього місця"};
    static final String[] A_KEYS = {"none", "all", "shade", "lock", "assist", "menu", "settings", "widgets", "app"};
    static final String[] A_NAMES = {"Нічого", "Усі програми", "Шторка сповіщень", "Заблокувати екран", "Голосовий помічник",
            "Меню екрана", "Налаштування Лаунчера", "Віджети", "Відкрити програму…"};

    static String gesture(Context c, String g) {
        return Cfg.p(c).getString(g, G_UP.equals(g) ? "all" : "none");
    }

    static String gestureName(Context c, String g) {
        String v = gesture(c, g);
        if (v.startsWith("app:")) return Apps.label(c, v.substring(4));
        for (int k = 0; k < A_KEYS.length; k++) if (A_KEYS[k].equals(v)) return L.t(A_NAMES[k]);
        return L.t(A_NAMES[0]);
    }

    @SuppressWarnings("JavaReflectionMemberAccess")
    static boolean shade(Context c) {
        try {
            Object s = c.getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(s);
            return true;
        } catch (Throwable e) {
            Journal.add(c, "шторка: " + e);
            return false;
        }
    }

    // ---------- Панель для вигляду «звичайний» ----------

    /** Телефон, повідомлення, інтернет, камера — що є на цьому телефоні. */
    static List<String> usualDock(Context c) {
        List<String> pk = new ArrayList<>();
        pk.add(pkgOf(c, new Intent(Intent.ACTION_DIAL)));
        try {
            pk.add(Telephony.Sms.getDefaultSmsPackage(c));
        } catch (Exception e) {
            pk.add(null);
        }
        pk.add(pkgOf(c, new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)));
        pk.add(pkgOf(c, new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)));
        List<String> out = new ArrayList<>();
        for (String p : pk) {
            if (p == null) continue;
            for (Apps.App a : Apps.all(c)) {
                if (Apps.pkg(a.component).equals(p) && !out.contains(a.component)) {
                    out.add(a.component);
                    break;
                }
            }
        }
        return out;
    }

    private static String pkgOf(Context c, Intent i) {
        try {
            android.content.pm.ResolveInfo r = c.getPackageManager().resolveActivity(i, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            return r == null || r.activityInfo == null || "android".equals(r.activityInfo.packageName) ? null : r.activityInfo.packageName;
        } catch (Exception e) {
            return null;
        }
    }
}
