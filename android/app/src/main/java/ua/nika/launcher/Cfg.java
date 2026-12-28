package ua.nika.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/** Налаштування Ніка Лаунчера. */
final class Cfg {
    static final String PREFS = "launcher";

    /** Вигляд головного екрана: list або grid. */
    static final String VIEW = "view";
    /** Розмір шрифту: 0 звичайний, 1 великий, 2 дуже великий. */
    static final String FONT = "font";
    static final String BG = "bg";
    static final String SETUP_DONE = "setup_done";
    /** Версія 3: де показувати програми: menu — у меню (змах угору), desk — усі на робочих столах. */
    static final String APPS_WHERE = "apps_where";
    static final String W_TIME = "w_time", W_BATTERY = "w_battery", W_MISSED = "w_missed", W_SMS = "w_sms";
    static final String ZONE_LOCK = "zone_lock";
    /** Блокувати екран повторним «Додому» на головній; спочатку — так лише на кнопкових телефонах. */
    static final String LOCK_HOME = "lock_home";

    static boolean lockHome(Context c) {
        boolean keypad = c.getResources().getConfiguration().keyboard == android.content.res.Configuration.KEYBOARD_12KEY;
        return p(c).getBoolean(LOCK_HOME, keypad);
    }

    private Cfg() { }

    static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean desk(Context c) { return "desk".equals(p(c).getString(APPS_WHERE, "menu")); }
    static boolean grid(Context c) { return "grid".equals(p(c).getString(VIEW, "list")); }
    /** Версія 6: стовпців у сітці значків, від 3 до 8. */
    static final String COLS = "grid_cols";
    static int cols(Context c) { return Math.max(Grid.MIN_COLS, Math.min(Grid.MAX_COLS, p(c).getInt(COLS, 3))); }
    /** Збірка 25: рядів на робочому столі: 0 — як раніше, із прокруткою; -1 — автоматично; 4..12. */
    static final String ROWS = "grid_rows";
    static int rows(Context c) {
        int n = p(c).getInt(ROWS, 0);
        return n <= 0 ? Math.max(-1, n) : Math.max(Grid.MIN_ROWS, Math.min(Grid.MAX_ROWS, n));
    }
    /** Розмір значків: 0 автоматично, 1 менші, 2 звичайні, 3 більші. Стрічок назви під значком: 2, 1, 0. */
    static final String ICONS = "icon_size", LINES = "icon_lines";
    static int icons(Context c) { return Math.max(0, Math.min(3, p(c).getInt(ICONS, 0))); }
    static int lines(Context c) { return Math.max(0, Math.min(2, p(c).getInt(LINES, 2))); }
    /** Версія 7: панель швидкого запуску внизу. */
    static final String DOCK_ON = "dock_on", DOCK = "dock", DOCK_VIS = "dock_vis";
    static boolean dockOn(Context c) { return p(c).getBoolean(DOCK_ON, false); }
    static int dockVisible(Context c) { return Math.max(3, Math.min(6, p(c).getInt(DOCK_VIS, 4))); }
    /** Рядок панелі: програма (пакет/клас, як і раніше) або будь-який інший ярлик у JSON. */
    static java.util.List<Store.Entry> dock(Context c) {
        java.util.List<Store.Entry> l = new java.util.ArrayList<>();
        for (String s : p(c).getString(DOCK, "").split("\n")) {
            if (s.trim().isEmpty()) continue;
            if (!s.startsWith("{")) l.add(Store.Entry.app(s.trim()));
            else {
                try {
                    l.add(Store.Entry.of(new org.json.JSONObject(s)));
                } catch (Exception ignored) { }
            }
        }
        return l;
    }
    static void setDock(Context c, java.util.List<Store.Entry> l) {
        StringBuilder b = new StringBuilder();
        for (Store.Entry e : l) {
            if (b.length() > 0) b.append('\n');
            b.append(e.plainApp() ? e.comp : e.text());
        }
        p(c).edit().putString(DOCK, b.toString()).apply();
    }
    /** Порожні місця між ярликами в сітці; «звичайний» вигляд; замкнена розкладка. */
    static final String FREE = "free_cells", COMPACT = "compact", LOCK_DESK = "lock_desk";
    static int font(Context c) { return p(c).getInt(FONT, 0); }
    static boolean on(Context c, String k, boolean def) { return p(c).getBoolean(k, def); }

    static void put(Context c, String k, String v) { p(c).edit().putString(k, v).apply(); }
    static void put(Context c, String k, int v) { p(c).edit().putInt(k, v).apply(); }
    static void put(Context c, String k, boolean v) { p(c).edit().putBoolean(k, v).apply(); }
    static void put(Context c, String k, long v) { p(c).edit().putLong(k, v).apply(); }
}
