package ua.nika.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Набори значків з інших програм (ті самі, що підходять до Nova та інших лаунчерів). */
final class IconPack {
    static final String PREF = "icon_pack";
    private static volatile Map<String, String> map = Collections.emptyMap();
    private static volatile Resources res;
    private static volatile String pkg = "";

    private IconPack() { }

    /** Встановлені набори: пакет → назва. */
    static Map<String, String> installed(Context c) {
        Map<String, String> out = new LinkedHashMap<>();
        PackageManager pm = c.getPackageManager();
        for (String a : new String[]{"org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme"}) {
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(a), 0)) {
                if (r.activityInfo == null) continue;
                String p = r.activityInfo.packageName;
                if (!out.containsKey(p)) out.put(p, String.valueOf(r.activityInfo.applicationInfo.loadLabel(pm)));
            }
        }
        return out;
    }

    /** Прочитати вибраний набір (у фоні: це великий файл). */
    static void load(Context c) {
        String p = Cfg.p(c).getString(PREF, "");
        Map<String, String> m = new HashMap<>();
        Resources r = null;
        if (!p.isEmpty()) {
            try {
                r = c.getPackageManager().getResourcesForApplication(p);
                int id = r.getIdentifier("appfilter", "xml", p);
                if (id != 0) {
                    parse(r.getXml(id), m);
                } else {
                    try (InputStream in = r.getAssets().open("appfilter.xml")) {
                        XmlPullParser x = Xml.newPullParser();
                        x.setInput(in, "UTF-8");
                        parse(x, m);
                    }
                }
            } catch (Exception e) {
                Journal.add(c, "набір значків " + p + ": " + e);
            }
        }
        res = r;
        pkg = p;
        map = m;
    }

    private static void parse(XmlPullParser x, Map<String, String> m) throws Exception {
        for (int t = x.getEventType(); t != XmlPullParser.END_DOCUMENT; t = x.next()) {
            if (t != XmlPullParser.START_TAG || !"item".equals(x.getName())) continue;
            String k = key(x.getAttributeValue(null, "component")), d = x.getAttributeValue(null, "drawable");
            if (k != null && d != null && !m.containsKey(k)) m.put(k, d);
        }
    }

    /** «ComponentInfo{пакет/клас}» → «пакет/клас» (коротке «.клас» дописується). */
    static String key(String s) {
        if (s == null) return null;
        int a = s.indexOf('{'), b = s.indexOf('}'), k = s.indexOf('/');
        if (a < 0 || b < a || k < a || k > b) return null;
        String p = s.substring(a + 1, k), cls = s.substring(k + 1, b);
        return p + "/" + (cls.startsWith(".") ? p + cls : cls);
    }

    static Drawable icon(String comp) {
        String d = map.get(comp);
        Resources r = res;
        if (d == null || r == null) return null;
        try {
            int id = r.getIdentifier(d, "drawable", pkg);
            return id == 0 ? null : r.getDrawable(id, null);
        } catch (Throwable e) {
            return null;
        }
    }
}
