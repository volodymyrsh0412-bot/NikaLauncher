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
    /** Версія 6: стовпців у сітці значків, від 3 до 7. */
    static final String COLS = "grid_cols";
    static int cols(Context c) { return Math.max(3, Math.min(7, p(c).getInt(COLS, 3))); }
    /** Версія 7: панель швидкого запуску внизу. */
    static final String DOCK_ON = "dock_on", DOCK = "dock", DOCK_VIS = "dock_vis";
    static boolean dockOn(Context c) { return p(c).getBoolean(DOCK_ON, false); }
    static int dockVisible(Context c) { return Math.max(3, Math.min(6, p(c).getInt(DOCK_VIS, 4))); }
    static java.util.List<String> dock(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>();
        for (String s : p(c).getString(DOCK, "").split("\n")) if (!s.trim().isEmpty()) l.add(s.trim());
        return l;
    }
    static void setDock(Context c, java.util.List<String> l) { p(c).edit().putString(DOCK, String.join("\n", l)).apply(); }
    static int font(Context c) { return p(c).getInt(FONT, 0); }
    static boolean on(Context c, String k, boolean def) { return p(c).getBoolean(k, def); }

    static void put(Context c, String k, String v) { p(c).edit().putString(k, v).apply(); }
    static void put(Context c, String k, int v) { p(c).edit().putInt(k, v).apply(); }
    static void put(Context c, String k, boolean v) { p(c).edit().putBoolean(k, v).apply(); }
    static void put(Context c, String k, long v) { p(c).edit().putLong(k, v).apply(); }
}
