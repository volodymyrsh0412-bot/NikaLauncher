package ua.nika.launcher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Що лежить на головному екрані (програми й папки), швидкі контакти і віджети Android. Усе в JSON на телефоні. */
final class Store {
    /** Пункт головного екрана: програма або папка. */
    static final class Entry {
        boolean folder;
        String comp = "";
        String name = "";
        final List<Entry> items = new ArrayList<>();

        static Entry app(String comp) {
            Entry e = new Entry();
            e.comp = comp;
            return e;
        }

        static Entry folder(String name) {
            Entry e = new Entry();
            e.folder = true;
            e.name = name;
            return e;
        }

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("t", folder ? "folder" : "app");
            if (folder) {
                o.put("n", name);
                JSONArray a = new JSONArray();
                for (Entry i : items) a.put(i.json());
                o.put("items", a);
            } else {
                o.put("c", comp);
            }
            return o;
        }

        static Entry of(JSONObject o) {
            Entry e = new Entry();
            e.folder = "folder".equals(o.optString("t"));
            e.comp = o.optString("c", "");
            e.name = o.optString("n", "");
            JSONArray a = o.optJSONArray("items");
            if (a != null) for (int k = 0; k < a.length(); k++) {
                JSONObject x = a.optJSONObject(k);
                if (x != null) e.items.add(of(x));
            }
            return e;
        }
    }

    /** Швидкий контакт: що робити з ним і з якої SIM-картки дзвонити. */
    static final class Contact {
        String name = "";
        String number = "";
        /** call, sms, tg, tg_call, viber, viber_call, wa, wa_call */
        String action = "call";
        /** ask, 0, 1 — питати щоразу, SIM 1, SIM 2 */
        String sim = "ask";
        long contactId = -1;
        /** Цифра швидкого набору (утримання), 0 — немає. */
        int key = 0;

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("n", name);
            o.put("num", number);
            o.put("a", action);
            o.put("sim", sim);
            o.put("cid", contactId);
            o.put("k", key);
            return o;
        }

        static Contact of(JSONObject o) {
            Contact c = new Contact();
            c.name = o.optString("n", "");
            c.number = o.optString("num", "");
            c.action = o.optString("a", "call");
            c.sim = o.optString("sim", "ask");
            c.contactId = o.optLong("cid", -1);
            c.key = o.optInt("k", 0);
            return c;
        }
    }

    private Store() { }

    private static File file(Context c, String name) {
        return new File(c.getApplicationContext().getFilesDir(), name + ".json");
    }

    private static synchronized JSONArray read(Context c, String name) {
        File f = file(c, name);
        if (!f.exists()) return new JSONArray();
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, r;
            while (off < b.length && (r = in.read(b, off, b.length - off)) > 0) off += r;
            return new JSONArray(new String(b, 0, off, StandardCharsets.UTF_8));
        } catch (Exception e) {
            Journal.add(c, "не прочитано " + name + ": " + e);
            return new JSONArray();
        }
    }

    private static synchronized void write(Context c, String name, JSONArray a) {
        File f = file(c, name);
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(a.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Journal.add(c, "не збережено " + name + ": " + e);
            return;
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            tmp.renameTo(f);
        }
    }

    static List<Entry> home(Context c) {
        List<Entry> l = new ArrayList<>();
        JSONArray a = read(c, "home");
        for (int k = 0; k < a.length(); k++) {
            JSONObject o = a.optJSONObject(k);
            if (o != null) l.add(Entry.of(o));
        }
        return l;
    }

    static void saveHome(Context c, List<Entry> l) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : l) a.put(e.json());
        } catch (Exception ignored) { }
        write(c, "home", a);
    }

    /** Чи є програма на головному (або в папці). */
    static boolean onHome(List<Entry> l, String comp) {
        for (Entry e : l) {
            if (!e.folder && e.comp.equals(comp)) return true;
            if (e.folder && onHome(e.items, comp)) return true;
        }
        return false;
    }

    /** Прибрати видалені з телефона програми. */
    static boolean clean(Context c, List<Entry> l) {
        boolean changed = false;
        for (int k = l.size() - 1; k >= 0; k--) {
            Entry e = l.get(k);
            if (e.folder) {
                if (clean(c, e.items)) changed = true;
            } else if (Apps.find(c, e.comp) == null) {
                l.remove(k);
                changed = true;
            }
        }
        return changed;
    }

    static List<Contact> contacts(Context c) {
        List<Contact> l = new ArrayList<>();
        JSONArray a = read(c, "contacts");
        for (int k = 0; k < a.length(); k++) {
            JSONObject o = a.optJSONObject(k);
            if (o != null) l.add(Contact.of(o));
        }
        return l;
    }

    static void saveContacts(Context c, List<Contact> l) {
        JSONArray a = new JSONArray();
        try {
            for (Contact x : l) a.put(x.json());
        } catch (Exception ignored) { }
        write(c, "contacts", a);
    }

    static List<Integer> widgets(Context c) {
        List<Integer> l = new ArrayList<>();
        JSONArray a = read(c, "widgets");
        for (int k = 0; k < a.length(); k++) l.add(a.optInt(k));
        return l;
    }

    static void saveWidgets(Context c, List<Integer> l) {
        JSONArray a = new JSONArray();
        for (int id : l) a.put(id);
        write(c, "widgets", a);
    }
}
