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

/**
 * Що лежить на робочих столах (програми, папки, швидкі контакти), швидкі контакти і віджети Android. Усе в JSON на телефоні.
 * Версія 3: кілька робочих столів (екранів); файл pages — масив екранів, кожен — масив пунктів.
 */
final class Store {
    /** Пункт робочого столу: програма, папка або швидкий контакт (за id). */
    static final class Entry {
        boolean folder;
        String comp = "";
        /** Версія 3: id швидкого контакту, якщо це ярлик контакту. */
        String contact = "";
        String name = "";
        final List<Entry> items = new ArrayList<>();

        static Entry app(String comp) {
            Entry e = new Entry();
            e.comp = comp;
            return e;
        }

        static Entry contact(String id) {
            Entry e = new Entry();
            e.contact = id;
            return e;
        }

        boolean isContact() {
            return !folder && !contact.isEmpty();
        }

        static Entry folder(String name) {
            Entry e = new Entry();
            e.folder = true;
            e.name = name;
            return e;
        }

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("t", folder ? "folder" : isContact() ? "contact" : "app");
            if (isContact()) {
                o.put("id", contact);
            } else if (folder) {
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
            if ("contact".equals(o.optString("t"))) e.contact = o.optString("id", "");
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
        /** Версія 3: незмінний id (для ярлика на робочому столі). */
        String id = "";
        String name = "";
        String number = "";
        /** call, sms, tg, tg_call, viber, viber_call, wa, wa_call */
        String action = "call";
        /** ask, 0, 1 — питати (з галочкою «завжди з цієї»), SIM 1, SIM 2 */
        String sim = "ask";
        long contactId = -1;
        /** Цифра швидкого набору (утримання), 0 — немає. */
        int key = 0;

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id);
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
            c.id = o.optString("id", "");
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

    /** Версія 3: усі екрани. Якщо є лише старий файл home — він стає екраном 1. */
    static List<List<Entry>> pages(Context c) {
        List<List<Entry>> out = new ArrayList<>();
        if (file(c, "pages").exists()) {
            JSONArray a = read(c, "pages");
            for (int k = 0; k < a.length(); k++) {
                JSONArray p = a.optJSONArray(k);
                List<Entry> l = new ArrayList<>();
                if (p != null) for (int j = 0; j < p.length(); j++) {
                    JSONObject o = p.optJSONObject(j);
                    if (o != null) l.add(Entry.of(o));
                }
                out.add(l);
            }
        } else {
            out.add(home(c));
        }
        if (out.isEmpty()) out.add(new ArrayList<>());
        return out;
    }

    static void savePages(Context c, List<List<Entry>> pages) {
        JSONArray a = new JSONArray();
        try {
            for (List<Entry> l : pages) {
                JSONArray p = new JSONArray();
                for (Entry e : l) p.put(e.json());
                a.put(p);
            }
        } catch (Exception ignored) { }
        write(c, "pages", a);
    }

    static boolean onAnyPage(List<List<Entry>> pages, String comp) {
        for (List<Entry> l : pages) if (onHome(l, comp)) return true;
        return false;
    }

    static boolean contactOnAnyPage(List<List<Entry>> pages, String id) {
        for (List<Entry> l : pages) for (Entry e : l) if (e.isContact() && e.contact.equals(id)) return true;
        return false;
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
            if (!e.folder && !e.isContact() && e.comp.equals(comp)) return true;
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
            } else if (e.isContact()) {
                if (contact(c, e.contact) == null) {
                    l.remove(k);
                    changed = true;
                }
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
        boolean fixed = false;
        for (int k = 0; k < a.length(); k++) {
            JSONObject o = a.optJSONObject(k);
            if (o == null) continue;
            Contact x = Contact.of(o);
            if (x.id.isEmpty()) {
                x.id = newId();
                fixed = true;
            }
            l.add(x);
        }
        if (fixed) saveContacts(c, l);
        return l;
    }

    static String newId() {
        return Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 46656), 36);
    }

    static Contact contact(Context c, String id) {
        for (Contact x : contacts(c)) if (x.id.equals(id)) return x;
        return null;
    }

    /** Зберегти змінений контакт (за id). */
    static void updateContact(Context c, Contact changed) {
        List<Contact> l = contacts(c);
        for (int k = 0; k < l.size(); k++) {
            if (l.get(k).id.equals(changed.id)) {
                l.set(k, changed);
                saveContacts(c, l);
                return;
            }
        }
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
