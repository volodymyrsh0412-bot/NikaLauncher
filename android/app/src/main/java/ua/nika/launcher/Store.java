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
        /** Порожнє місце в сітці. */
        boolean gap;
        /** Ярлик іншої програми: sp — пакет, sid — номер закріпленого ярлика або uri — що відкрити. */
        boolean shortcut;
        String sp = "", sid = "", uri = "";
        /** Своя назва, свій значок (файл) і друга дія. */
        String label = "", icon = "";
        Entry second;
        /** Старий спосіб (Android 7): спершу запитати людину. */
        boolean ask;
        /** Збірка 25: значок, який дала сама програма (якщо icon інший — його вибрала людина), і коли програма змінила ярлик. */
        String auto = "";
        long ts;
        /** Віджет Android: номер (0 — треба додати знову), клітинка, розмір; comp — чий він; at — місце в простому списку. */
        boolean widget;
        int wid, x = -1, y = -1, w = 1, h = 1, at = -1;

        static Entry gap() {
            Entry e = new Entry();
            e.gap = true;
            return e;
        }

        boolean isApp() {
            return !gap && !folder && !shortcut && !widget && contact.isEmpty();
        }

        /** Звичайна програма без власної назви, значка й другої дії. */
        boolean plainApp() {
            return isApp() && label.isEmpty() && icon.isEmpty() && second == null;
        }

        String text() {
            try {
                return json().toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        boolean same(Entry e) {
            return e != null && text().equals(e.text());
        }

        Entry copy() {
            try {
                return of(new JSONObject(text()));
            } catch (Exception e) {
                return this;
            }
        }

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
            return !gap && !folder && !contact.isEmpty();
        }

        static Entry folder(String name) {
            Entry e = new Entry();
            e.folder = true;
            e.name = name;
            return e;
        }

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("t", gap ? "gap" : widget ? "widget" : folder ? "folder" : shortcut ? "short" : isContact() ? "contact" : "app");
            if (gap) return o;
            if (widget) {
                o.put("n", name).put("c", comp).put("id", wid).put("x", x).put("y", y).put("w", w).put("h", h).put("at", at);
                return o;
            }
            if (!label.isEmpty()) o.put("l", label);
            if (!icon.isEmpty()) o.put("ic", icon);
            if (second != null) o.put("s2", second.json());
            if (ask) o.put("ask", true);
            if (shortcut) {
                o.put("n", name).put("sp", sp).put("sid", sid).put("u", uri);
                if (!auto.isEmpty()) o.put("ai", auto);
                if (ts != 0) o.put("ts", ts);
                return o;
            }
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
            e.gap = "gap".equals(o.optString("t"));
            e.shortcut = "short".equals(o.optString("t"));
            e.sp = o.optString("sp", "");
            e.sid = o.optString("sid", "");
            e.uri = o.optString("u", "");
            e.label = o.optString("l", "");
            e.icon = o.optString("ic", "");
            e.ask = o.optBoolean("ask", false);
            e.auto = o.optString("ai", "");
            e.ts = o.optLong("ts", 0);
            e.widget = "widget".equals(o.optString("t"));
            if (e.widget) {
                e.wid = o.optInt("id", 0);
                e.x = o.optInt("x", -1);
                e.y = o.optInt("y", -1);
                e.w = Math.max(1, o.optInt("w", 1));
                e.h = Math.max(1, o.optInt("h", 1));
                e.at = o.optInt("at", -1);
            }
            if (o.optJSONObject("s2") != null) e.second = of(o.optJSONObject("s2"));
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

    /** Збірка 25: екран. Сам список — ярлики, як і раніше; віджети окремо, бо стоять на своїх клітинках. */
    static final class Page extends ArrayList<Entry> {
        final List<Entry> widgets = new ArrayList<>();
        /** Скільки клітинок було зайнято після останнього збереження. */
        int was = 0;
    }

    /** Віджети екрана; у папки їх немає. */
    static List<Entry> widgets(List<Entry> l) {
        return l instanceof Page ? ((Page) l).widgets : new ArrayList<>();
    }

    static int was(List<Entry> l) {
        return l instanceof Page ? ((Page) l).was : 0;
    }

    private static Page page(JSONArray p) {
        Page l = new Page();
        if (p != null) for (int j = 0; j < p.length(); j++) {
            JSONObject o = p.optJSONObject(j);
            if (o == null) continue;
            Entry e = Entry.of(o);
            (e.widget ? l.widgets : l).add(e);
        }
        l.was = Grid.used(l);
        return l;
    }

    private static JSONArray json(List<Entry> l) throws Exception {
        JSONArray p = new JSONArray();
        for (Entry e : l) p.put(e.json());
        for (Entry e : widgets(l)) p.put(e.json());
        return p;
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
            for (int k = 0; k < a.length(); k++) out.add(page(a.optJSONArray(k)));
        } else {
            Page l = new Page();
            l.addAll(home(c));
            l.was = Grid.used(l);
            out.add(l);
        }
        if (out.isEmpty()) out.add(new Page());
        return out;
    }

    static void savePages(Context c, List<List<Entry>> pages) {
        JSONArray a = new JSONArray();
        try {
            for (List<Entry> l : pages) {
                a.put(json(l));
                if (l instanceof Page) ((Page) l).was = Grid.used(l);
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
            if (e.isApp() && e.comp.equals(comp)) return true;
            if (e.folder && onHome(e.items, comp)) return true;
        }
        return false;
    }

    /**
     * Прибрати видалені з телефона програми; free — лишити на їхньому місці порожнє. Тиждень після відновлення з копії
     * нічого не прибираємо: програми на новому телефоні ще встановлюються.
     */
    static boolean clean(Context c, List<Entry> l, boolean free) {
        if (System.currentTimeMillis() - Cfg.p(c).getLong("restored_at", 0) < 7L * 24 * 3600 * 1000) return false;
        boolean changed = false;
        for (int k = l.size() - 1; k >= 0; k--) {
            Entry e = l.get(k);
            boolean gone = false;
            if (e.gap) continue;
            if (e.folder) {
                if (clean(c, e.items, false)) changed = true;
            } else if (e.isContact()) {
                gone = contact(c, e.contact) == null;
            } else if (e.isApp()) {
                gone = Apps.find(c, e.comp) == null;
            } else {
                gone = !e.sid.isEmpty() && !Apps.installed(c, e.sp);
            }
            if (!gone) continue;
            if (free) l.set(k, Entry.gap());
            else l.remove(k);
            changed = true;
        }
        return changed;
    }

    // ---------- Розкладка: місця й порожні клітинки ----------

    /** Порожні місця в кінці екрана не зберігаємо. */
    static void trim(List<Entry> l) {
        while (!l.isEmpty() && l.get(l.size() - 1).gap) l.remove(l.size() - 1);
    }

    /**
     * Поставити e у список l. from — звідки забрати (null — нізвідки); keep — на старому місці лишити порожнє.
     * at — номер клітинки; how: 0 — перед тим, що там стоїть, 1 — після, 2 — поміняти місцями, 3 — у папку, 4 — нова папка
     * з обох. free — екран із порожніми місцями. Повертає те, що видно на екрані (сам ярлик або папку).
     */
    static Entry place(List<Entry> l, List<Entry> from, boolean keep, Entry e, int at, int how, String folderName, boolean free) {
        Entry target = at >= 0 && at < l.size() ? l.get(at) : null;
        if (target == e) return e;
        if (how == 2 && target != null && from != null && from.contains(e)) {
            int a = from.indexOf(e);
            from.set(a, target);
            l.set(at, e);
            return e;
        }
        if (from != null) {
            int a = from.indexOf(e);
            if (a >= 0) {
                if (keep) from.set(a, Entry.gap());
                else from.remove(a);
            }
        }
        if (how == 3 && target != null && target.folder) {
            target.items.add(e);
            return target;
        }
        if (how == 4 && target != null) {
            Entry f = Entry.folder(folderName);
            f.items.add(target);
            f.items.add(e);
            l.set(l.indexOf(target), f);
            return f;
        }
        if (target == null) {
            if (free && at < 10000) while (l.size() < at) l.add(Entry.gap());
            l.add(e);
            return e;
        }
        int k = l.indexOf(target);
        if (target.gap) {
            l.set(k, e);
            return e;
        }
        if (how == 1) k++;
        if (free && k < l.size() && l.get(k).gap) {
            l.set(k, e);
            return e;
        }
        l.add(k, e);
        // Зсуваються лише сусіди до найближчого порожнього місця, решта стоїть.
        if (free) {
            for (int j = k + 1; j < l.size(); j++) {
                if (l.get(j).gap) {
                    l.remove(j);
                    break;
                }
            }
        }
        return e;
    }

    static java.util.Set<String> icons(List<List<Entry>> pages) {
        java.util.Set<String> s = new java.util.HashSet<>();
        for (List<Entry> l : pages) for (Entry e : l) icons(e, s);
        return s;
    }

    private static void icons(Entry e, java.util.Set<String> s) {
        if (e == null) return;
        if (!e.icon.isEmpty()) s.add(e.icon);
        icons(e.second, s);
        for (Entry x : e.items) icons(x, s);
    }

    static String toJson(List<List<Entry>> pages) {
        JSONArray a = new JSONArray();
        try {
            for (List<Entry> l : pages) a.put(json(l));
        } catch (Exception ignored) { }
        return a.toString();
    }

    static List<List<Entry>> fromJson(String s) {
        List<List<Entry>> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(s);
            for (int k = 0; k < a.length(); k++) out.add(page(a.optJSONArray(k)));
        } catch (Exception ignored) { }
        if (out.isEmpty()) out.add(new Page());
        return out;
    }

    static JSONArray contactsJson(Context c) {
        return read(c, "contacts");
    }

    static void saveContactsJson(Context c, JSONArray a) {
        write(c, "contacts", a);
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

    /** Номери віджетів Android, які стоять на робочих столах. */
    static java.util.Set<Integer> deskIds(List<List<Entry>> pages) {
        java.util.Set<Integer> s = new java.util.TreeSet<>();
        for (List<Entry> l : pages) for (Entry e : widgets(l)) if (e.wid != 0) s.add(e.wid);
        return s;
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
