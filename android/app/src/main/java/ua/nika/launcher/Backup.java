package ua.nika.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Резервна копія робочого столу: екрани, папки, панель, швидкі контакти, групи, значки, налаштування. */
final class Backup {
    private Backup() { }

    static String fileName() {
        return "NikaLauncher-copy-" + new java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(new java.util.Date()) + ".json";
    }

    /** Тимчасове і те, що стосується саме цього телефона, у копію не йде. */
    private static boolean skip(String k) {
        return k.startsWith("w_weather_") && !k.equals("w_weather_view") || k.equals("w_rates") || k.equals("w_rates_time") || k.startsWith("upd")
                || k.equals("journal") || k.equals("incoming_shortcuts") || k.equals("incoming_widgets") || k.equals("lock_home") || k.equals(Badges.ON) || k.startsWith("last_");
    }

    static void write(Context c, Uri to) throws Exception {
        JSONObject p = new JSONObject();
        for (Map.Entry<String, ?> e : Cfg.p(c).getAll().entrySet()) {
            Object v = e.getValue();
            if (skip(e.getKey()) || v == null) continue;
            JSONArray a = new JSONArray();
            if (v instanceof Boolean) a.put("b").put(v);
            else if (v instanceof Integer) a.put("i").put(v);
            else if (v instanceof Long) a.put("l").put(v);
            else if (v instanceof String) a.put("s").put(v);
            else continue;
            p.put(e.getKey(), a);
        }
        List<List<Store.Entry>> pages = Store.pages(c);
        JSONObject icons = new JSONObject();
        java.util.Set<String> ids = Store.icons(pages);
        ids.addAll(Store.icons(java.util.Collections.singletonList(Cfg.dock(c))));
        for (String id : ids) {
            File f = Shorts.iconFile(c, id);
            if (!f.exists()) continue;
            try (InputStream in = new FileInputStream(f)) {
                icons.put(id, Base64.encodeToString(read(in, 4 << 20), Base64.NO_WRAP));
            }
        }
        JSONObject o = new JSONObject().put("nika_launcher", 1).put("ver", BuildConfig.VERSION_CODE).put("prefs", p)
                .put("pages", new JSONArray(Store.toJson(pages))).put("contacts", Store.contactsJson(c)).put("icons", icons);
        try (OutputStream out = c.getContentResolver().openOutputStream(to, "w")) {
            if (out == null) throw new IOException("open");
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    static void restore(Context c, Uri from) throws Exception {
        JSONObject o;
        try (InputStream in = c.getContentResolver().openInputStream(from)) {
            if (in == null) throw new IOException("open");
            o = new JSONObject(new String(read(in, 64 << 20), StandardCharsets.UTF_8));
        }
        if (o.optInt("nika_launcher", 0) < 1) throw new IllegalArgumentException("not a backup");
        JSONArray pages = o.getJSONArray("pages");
        JSONObject icons = o.optJSONObject("icons");
        if (icons != null) {
            for (Iterator<String> i = icons.keys(); i.hasNext(); ) {
                String id = i.next();
                if (!id.matches("[a-z0-9]{2,40}")) continue;
                try (FileOutputStream f = new FileOutputStream(Shorts.iconFile(c, id))) {
                    f.write(Base64.decode(icons.getString(id), Base64.NO_WRAP));
                }
            }
        }
        JSONObject p = o.getJSONObject("prefs");
        SharedPreferences.Editor ed = Cfg.p(c).edit();
        // У копії зі старішої збірки цих налаштувань немає: тоді сітка має бути такою, як була там.
        ed.remove(Cfg.ROWS).remove(Cfg.ICONS).remove(Cfg.LINES);
        for (Iterator<String> i = p.keys(); i.hasNext(); ) {
            String k = i.next();
            if (skip(k)) continue;
            JSONArray a = p.getJSONArray(k);
            switch (a.getString(0)) {
                case "b": ed.putBoolean(k, a.getBoolean(1)); break;
                case "i": ed.putInt(k, a.getInt(1)); break;
                case "l": ed.putLong(k, a.getLong(1)); break;
                case "s": ed.putString(k, a.getString(1)); break;
                default: break;
            }
        }
        ed.putBoolean(Cfg.SETUP_DONE, true).commit();
        if (o.optJSONArray("contacts") != null) Store.saveContactsJson(c, o.getJSONArray("contacts"));
        List<List<Store.Entry>> now = Store.fromJson(pages.toString());
        // Номер віджета діє лише на своєму телефоні: чужий або вже видалений треба додати знову, місце й розмір лишаються.
        android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(c);
        java.util.Set<Integer> had = Store.deskIds(Store.pages(c));
        for (List<Store.Entry> l : now) for (Store.Entry e : Store.widgets(l)) {
            android.appwidget.AppWidgetProviderInfo i = e.wid == 0 ? null : m.getAppWidgetInfo(e.wid);
            if (i == null || !had.contains(e.wid) || !i.provider.flattenToString().equals(e.comp)) e.wid = 0;
        }
        had.removeAll(Store.deskIds(now));
        for (int id : had) trash(c, id);
        Store.savePages(c, now);
        Shorts.forget();
    }

    /** Прибраний віджет зітремо, коли «Повернути останню зміну» вже не зможе його повернути. */
    static void trash(Context c, int id) {
        Cfg.put(c, "last_trash", (Cfg.p(c).getString("last_trash", "") + " " + id).trim());
    }

    private static byte[] read(InputStream in, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) {
            o.write(b, 0, n);
            if (o.size() > max) throw new IOException("too big");
        }
        return o.toByteArray();
    }
}
