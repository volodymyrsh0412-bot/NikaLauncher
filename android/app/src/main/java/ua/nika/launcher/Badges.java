package ua.nika.launcher;

import android.app.Notification;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Скільки сповіщень у кожної програми. Тексту сповіщень не читаємо й нікуди не записуємо — лише рахуємо. */
public class Badges extends NotificationListenerService {
    static final String ON = "badges";
    private static volatile Map<String, Integer> counts = Collections.emptyMap();
    /** Кого повідомити, коли кількість змінилася (робочий стіл на екрані). */
    static volatile Runnable changed;
    private static final Handler main = new Handler(Looper.getMainLooper());

    static boolean on(Context c) {
        return Cfg.p(c).getBoolean(ON, false);
    }

    static boolean allowed(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (s == null) return false;
        for (String x : s.split(":")) if (x.startsWith(c.getPackageName() + "/")) return true;
        return false;
    }

    static int of(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || !on(c)) return 0;
        Integer n = counts.get(pkg);
        return n == null ? 0 : n;
    }

    @Override
    public void onListenerConnected() {
        recount();
    }

    @Override
    public void onListenerDisconnected() {
        set(new HashMap<>());
    }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        main.removeCallbacks(later);
        main.postDelayed(later, 700);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification s) {
        main.removeCallbacks(later);
        main.postDelayed(later, 700);
    }

    private final Runnable later = this::recount;

    private void recount() {
        try {
            StatusBarNotification[] all = getActiveNotifications();
            Map<String, Integer> many = new HashMap<>(), number = new HashMap<>();
            if (all != null) {
                for (StatusBarNotification s : all) {
                    Notification n = s.getNotification();
                    if (n == null || !s.isClearable() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                    many.merge(s.getPackageName(), 1, Integer::sum);
                    number.merge(s.getPackageName(), n.number, Math::max);
                }
            }
            set(total(many, number));
        } catch (Throwable ignored) { }
    }

    /** Одне сповіщення з власним лічильником («5 повідомлень») — беремо його число, інакше — скільки сповіщень. */
    static Map<String, Integer> total(Map<String, Integer> many, Map<String, Integer> number) {
        Map<String, Integer> out = new HashMap<>();
        for (Map.Entry<String, Integer> e : many.entrySet()) {
            Integer n = number.get(e.getKey());
            out.put(e.getKey(), e.getValue() == 1 && n != null && n > 1 && n < 1000 ? n : e.getValue());
        }
        return out;
    }

    private static void set(Map<String, Integer> m) {
        if (m.equals(counts)) return;
        counts = m;
        Runnable r = changed;
        if (r != null) main.post(r);
    }
}
