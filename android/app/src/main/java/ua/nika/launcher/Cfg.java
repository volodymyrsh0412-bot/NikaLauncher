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
    /** Швидкий набір утриманням цифр (вимкнено спочатку). */
    static final String QUICK_KEYS = "quick_keys";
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

    static boolean grid(Context c) { return "grid".equals(p(c).getString(VIEW, "list")); }
    static int font(Context c) { return p(c).getInt(FONT, 0); }
    static boolean on(Context c, String k, boolean def) { return p(c).getBoolean(k, def); }

    static void put(Context c, String k, String v) { p(c).edit().putString(k, v).apply(); }
    static void put(Context c, String k, int v) { p(c).edit().putInt(k, v).apply(); }
    static void put(Context c, String k, boolean v) { p(c).edit().putBoolean(k, v).apply(); }
    static void put(Context c, String k, long v) { p(c).edit().putLong(k, v).apply(); }
}
