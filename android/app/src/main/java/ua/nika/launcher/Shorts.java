package ua.nika.launcher;

import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Process;

import org.json.JSONArray;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ярлики інших програм (завдання Tasker, чати, сайти) і швидкі дії програм. */
final class Shorts {
    private static final int SIZE = 192;
    private static final String INCOMING = "incoming_shortcuts";

    private Shorts() { }

    // ---------- Значки у файлах ----------

    static File iconFile(Context c, String id) {
        File d = new File(c.getApplicationContext().getFilesDir(), "icons");
        d.mkdirs();
        return new File(d, id + ".png");
    }

    private static final Map<String, Drawable> cache = new HashMap<>();

    static synchronized Drawable icon(Context c, String id) {
        if (id == null || id.isEmpty()) return null;
        Drawable d = cache.get(id);
        if (d != null) return d;
        Bitmap b = BitmapFactory.decodeFile(iconFile(c, id).getPath());
        if (b == null) return null;
        d = new BitmapDrawable(c.getResources(), b);
        cache.put(id, d);
        return d;
    }

    static synchronized void forget() {
        cache.clear();
    }

    /** Записати значок; повертає його номер або "". */
    static String saveIcon(Context c, Drawable d) {
        if (d == null) return "";
        try {
            Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
            if (w <= 0 || h <= 0) w = h = SIZE;
            float k = Math.min(SIZE / (float) w, SIZE / (float) h);
            int nw = Math.round(w * k), nh = Math.round(h * k);
            d.setBounds((SIZE - nw) / 2, (SIZE - nh) / 2, (SIZE + nw) / 2, (SIZE + nh) / 2);
            d.draw(cv);
            String id = "i" + Store.newId();
            try (FileOutputStream o = new FileOutputStream(iconFile(c, id))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            return id;
        } catch (Throwable e) {
            Journal.add(c, "значок не збережено: " + e);
            return "";
        }
    }

    // ---------- Ярлик від іншої програми ----------

    /** Відповідь програми на «Додати ярлик» (Tasker та інші). null — ярлика немає. */
    @SuppressWarnings("deprecation")
    static Store.Entry fromResult(Context c, Intent data) {
        if (data == null) return null;
        if (Build.VERSION.SDK_INT >= 26) {
            Store.Entry p = pinFrom(c, data);
            if (p != null) return p;
        }
        try {
            Intent i = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT);
            if (i == null) return null;
            Drawable d = null;
            Object bmp = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);
            if (bmp instanceof Bitmap) d = new BitmapDrawable(c.getResources(), (Bitmap) bmp);
            Object res = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE);
            if (d == null && res instanceof Intent.ShortcutIconResource) {
                Intent.ShortcutIconResource r = (Intent.ShortcutIconResource) res;
                try {
                    android.content.res.Resources rs = c.getPackageManager().getResourcesForApplication(r.packageName);
                    d = rs.getDrawable(rs.getIdentifier(r.resourceName, null, null), null);
                } catch (Exception ignored) { }
            }
            String name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME);
            return legacy(c, i, name, d);
        } catch (Exception e) {
            Journal.add(c, "ярлик: " + e);
            return null;
        }
    }

    private static Store.Entry legacy(Context c, Intent i, String name, Drawable d) {
        Intent k = new Intent(i);
        // Чужий ярлик не повинен роздавати доступ від нашого імені.
        k.setFlags(k.getFlags() & ~(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION));
        Store.Entry e = new Store.Entry();
        e.shortcut = true;
        e.uri = k.toUri(Intent.URI_INTENT_SCHEME);
        ComponentName cn = k.getComponent();
        e.sp = cn != null ? cn.getPackageName() : k.getPackage() == null ? "" : k.getPackage();
        e.name = name == null || name.trim().isEmpty() ? L.t("Ярлик") : name.trim();
        if (d == null && !e.sp.isEmpty()) {
            try {
                d = c.getPackageManager().getApplicationIcon(e.sp);
            } catch (Exception ignored) { }
        }
        e.icon = saveIcon(c, d);
        return e;
    }

    private static LauncherApps apps(Context c) {
        return (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
    }

    /** Чи дозволено нам швидкі дії: Android дає їх лише головному лаунчеру. */
    static boolean host(Context c) {
        try {
            LauncherApps a = apps(c);
            return a != null && a.hasShortcutHostPermission();
        } catch (Exception e) {
            return false;
        }
    }

    @TargetApi(26)
    private static Store.Entry pinFrom(Context c, Intent data) {
        try {
            LauncherApps.PinItemRequest r = apps(c).getPinItemRequest(data);
            if (r == null || r.getRequestType() != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || !r.isValid()) return null;
            Store.Entry e = of(c, r.getShortcutInfo());
            return e != null && r.accept() ? e : null;
        } catch (Exception e) {
            Journal.add(c, "закріплений ярлик: " + e);
            return null;
        }
    }

    static String name(ShortcutInfo s) {
        CharSequence n = s.getShortLabel();
        if (n == null || n.length() == 0) n = s.getLongLabel();
        return n == null || n.length() == 0 ? L.t("Ярлик") : n.toString();
    }

    static Store.Entry of(Context c, ShortcutInfo s) {
        if (s == null) return null;
        Store.Entry e = new Store.Entry();
        e.shortcut = true;
        e.sp = s.getPackage();
        e.sid = s.getId();
        e.name = name(s);
        Drawable d = null;
        try {
            d = apps(c).getShortcutIconDrawable(s, 480);
        } catch (Exception ignored) { }
        if (d == null) {
            try {
                d = c.getPackageManager().getApplicationIcon(e.sp);
            } catch (Exception ignored) { }
        }
        e.icon = saveIcon(c, d);
        return e;
    }

    static boolean launch(Context c, Store.Entry e) {
        try {
            if (!e.sid.isEmpty()) {
                apps(c).startShortcut(e.sp, e.sid, null, null, Process.myUserHandle());
                return true;
            }
            Intent i = Intent.parseUri(e.uri, Intent.URI_INTENT_SCHEME);
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Throwable x) {
            Journal.add(c, "ярлик «" + e.name + "»: " + x);
            return false;
        }
    }

    // ---------- Швидкі дії програм ----------

    static List<ShortcutInfo> quick(Context c, String pkg) {
        List<ShortcutInfo> out = new ArrayList<>();
        if (!host(c)) return out;
        try {
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery().setPackage(pkg)
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST);
            List<ShortcutInfo> l = apps(c).getShortcuts(q, Process.myUserHandle());
            if (l != null) for (ShortcutInfo s : l) if (s.isEnabled()) out.add(s);
            out.sort((a, b) -> a.isDeclaredInManifest() != b.isDeclaredInManifest() ? (a.isDeclaredInManifest() ? -1 : 1)
                    : Integer.compare(a.getRank(), b.getRank()));
        } catch (Exception e) {
            Journal.add(c, "швидкі дії " + pkg + ": " + e);
        }
        return out;
    }

    static void start(Context c, ShortcutInfo s) {
        try {
            apps(c).startShortcut(s, null, null);
        } catch (Exception e) {
            Journal.add(c, "швидка дія: " + e);
        }
    }

    /** Закріпити швидку дію, щоб програма не прибрала її, поки ярлик на столі. */
    static Store.Entry pin(Context c, ShortcutInfo s) {
        Store.Entry e = of(c, s);
        try {
            List<String> ids = new ArrayList<>(pinned(c, s.getPackage()));
            if (!ids.contains(s.getId())) ids.add(s.getId());
            apps(c).pinShortcuts(s.getPackage(), ids, Process.myUserHandle());
        } catch (Exception x) {
            Journal.add(c, "закріпити дію: " + x);
        }
        return e;
    }

    private static Set<String> pinned(Context c, String pkg) {
        Set<String> ids = new HashSet<>();
        LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED).setPackage(pkg);
        List<ShortcutInfo> l = apps(c).getShortcuts(q, Process.myUserHandle());
        if (l != null) for (ShortcutInfo s : l) ids.add(s.getId());
        return ids;
    }

    /** При запуску: значки, яких уже ніде немає, прибрати. used — усі ярлики на столі й панелі. */
    static void cleanIcons(Context c, Set<String> used) {
        File[] l = new File(c.getApplicationContext().getFilesDir(), "icons").listFiles();
        if (l == null) return;
        long old = System.currentTimeMillis() - 24L * 3600 * 1000;
        for (File f : l) {
            String id = f.getName().replace(".png", "");
            if (!used.contains(id) && f.lastModified() < old) f.delete();
        }
    }

    // ---------- Ярлики, які програма просить додати сама ----------

    static synchronized void incoming(Context c, Store.Entry e) {
        try {
            JSONArray a = new JSONArray(Cfg.p(c).getString(INCOMING, "[]"));
            if (a.length() >= 20) return;
            a.put(e.json());
            Cfg.put(c, INCOMING, a.toString());
        } catch (Exception ignored) { }
    }

    static synchronized List<Store.Entry> takeIncoming(Context c) {
        List<Store.Entry> out = new ArrayList<>();
        String s = Cfg.p(c).getString(INCOMING, "");
        if (s.isEmpty() || "[]".equals(s)) return out;
        try {
            JSONArray a = new JSONArray(s);
            for (int k = 0; k < a.length(); k++) out.add(Store.Entry.of(a.getJSONObject(k)));
        } catch (Exception ignored) { }
        Cfg.put(c, INCOMING, "[]");
        return out;
    }

    /** Старий спосіб (до Android 8): програма надсилає ярлик повідомленням. Дзвінки так додавати не можна. */
    static Store.Entry fromBroadcast(Context c, Intent data) {
        Store.Entry e = fromResult(c, data);
        if (e == null) return null;
        try {
            Intent i = Intent.parseUri(e.uri, Intent.URI_INTENT_SCHEME);
            String a = String.valueOf(i.getAction());
            if (a.contains("CALL") || c.getPackageName().equals(e.sp)) return null;
            return e;
        } catch (Exception x) {
            return null;
        }
    }
}
