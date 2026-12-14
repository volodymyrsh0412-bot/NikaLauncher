package ua.nika.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.provider.CalendarContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Версія 8: свої віджети Ніка Лаунчера — погода, годинник і дата, стан телефона, календар,
 * курс валют НБУ, нотатка. Кожен — один рядок на першому екрані; подвійний дотик — подробиці.
 */
final class Widgets {
    static final String[] KEYS = {"clock", "weather", "battery", "calendar", "rates", "note"};
    static final String[] NAMES = {"Годинник і дата", "Погода", "Стан телефона", "Події з календаря", "Курс валют НБУ", "Нотатка"};

    static final String CITY = "w_city", LAT = "w_lat", LON = "w_lon";
    static final String NOTE = "w_note";
    private static final String W_NOW = "w_weather_now", W_DAYS = "w_weather_days", W_TIME = "w_weather_time";
    private static final String R_TEXT = "w_rates", R_TIME = "w_rates_time";

    private Widgets() { }

    static SharedPreferences p(Context c) {
        return Cfg.p(c);
    }

    static boolean on(Context c, String key) {
        return p(c).getBoolean("w_on_" + key, false);
    }

    static void set(Context c, String key, boolean v) {
        p(c).edit().putBoolean("w_on_" + key, v).apply();
    }

    static boolean any(Context c) {
        for (String k : KEYS) if (on(c, k)) return true;
        return false;
    }

    // ---------- Версія 9: екран і порядок віджетів ----------

    static final String ORDER = "w_order";

    /** Порядок віджетів: збережений, а нові додаються в кінець. */
    static List<String> order(Context c) {
        List<String> o = new ArrayList<>();
        List<String> all = java.util.Arrays.asList(KEYS);
        for (String s : p(c).getString(ORDER, "").split(",")) {
            s = s.trim();
            if (!s.isEmpty() && all.contains(s) && !o.contains(s)) o.add(s);
        }
        for (String k : KEYS) if (!o.contains(k)) o.add(k);
        return o;
    }

    static void saveOrder(Context c, List<String> o) {
        p(c).edit().putString(ORDER, String.join(",", o)).apply();
    }

    /** На якому екрані стоїть віджет (за замовчуванням на першому); якщо такого екрана вже немає, на останньому. */
    static int page(Context c, String key, int pageCount) {
        return Math.max(0, Math.min(p(c).getInt("w_page_" + key, 0), Math.max(0, pageCount - 1)));
    }

    static void setPage(Context c, String key, int page) {
        p(c).edit().putInt("w_page_" + key, page).apply();
    }

    /** Увімкнені віджети цього екрана, у порядку показу. */
    static List<String> onPage(Context c, int page, int pageCount) {
        List<String> r = new ArrayList<>();
        for (String k : order(c)) if (on(c, k) && page(c, k, pageCount) == page) r.add(k);
        return r;
    }

    /** Екран k видалено (pageCount: екранів було до видалення): його віджети йдуть на попередній екран. */
    static void pageRemoved(Context c, int k, int pageCount) {
        for (String key : KEYS) {
            int pg = page(c, key, pageCount);
            if (pg == k) pg = Math.max(0, k - 1);
            else if (pg > k) pg--;
            setPage(c, key, pg);
        }
    }

    /** Екрани a і b помінялися місцями: віджети йдуть разом з екраном. */
    static void pagesSwapped(Context c, int a, int b, int pageCount) {
        for (String key : KEYS) {
            int pg = page(c, key, pageCount);
            if (pg == a) setPage(c, key, b);
            else if (pg == b) setPage(c, key, a);
        }
    }

    // ---------- Мережа ----------

    static String get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(15000);
            h.setReadTimeout(20000);
            h.setRequestProperty("User-Agent", "NikaLauncher");
            if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            h.disconnect();
        }
    }

    // ---------- Годинник і дата ----------

    private static final String[][] HOLIDAYS = {
            {"1.1", "Новий рік"}, {"8.3", "Міжнародний жіночий день"}, {"8.5", "День пам'яті та перемоги над нацизмом"},
            {"28.6", "День Конституції України"}, {"15.7", "День Української Державності"},
            {"24.8", "День Незалежності України"}, {"1.10", "День захисників і захисниць України"},
            {"25.12", "Різдво Христове"}, {"6.12", "День Збройних Сил України"}, {"9.11", "День української писемності та мови"},
    };

    static String clock(Context c) {
        Calendar now = Calendar.getInstance();
        Locale loc = new Locale(L.lang());
        String s = new SimpleDateFormat("EEEE, d MMMM, HH:mm", loc).format(now.getTime());
        String key = now.get(Calendar.DAY_OF_MONTH) + "." + (now.get(Calendar.MONTH) + 1);
        for (String[] h : HOLIDAYS) if (h[0].equals(key)) return s + ". " + L.t("Сьогодні: ") + L.t(h[1]);
        return s;
    }

    static String clockMore(Context c) {
        Calendar now = Calendar.getInstance();
        StringBuilder b = new StringBuilder(clock(c)).append("\n\n");
        b.append(L.t("Тиждень року: ")).append(now.get(Calendar.WEEK_OF_YEAR)).append("\n");
        b.append(L.t("День року: ")).append(now.get(Calendar.DAY_OF_YEAR)).append("\n\n");
        b.append(L.t("Найближчі свята:")).append("\n");
        int y = now.get(Calendar.YEAR);
        List<long[]> list = new ArrayList<>();
        for (int k = 0; k < HOLIDAYS.length; k++) {
            String[] dm = HOLIDAYS[k][0].split("\\.");
            Calendar h = Calendar.getInstance();
            h.set(y, Integer.parseInt(dm[1]) - 1, Integer.parseInt(dm[0]), 0, 0, 0);
            if (h.before(now) && !(h.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR))) h.add(Calendar.YEAR, 1);
            list.add(new long[]{h.getTimeInMillis(), k});
        }
        list.sort((a, bb) -> Long.compare(a[0], bb[0]));
        SimpleDateFormat f = new SimpleDateFormat("d MMMM", new Locale(L.lang()));
        for (int k = 0; k < Math.min(4, list.size()); k++) {
            b.append(f.format(new Date(list.get(k)[0]))).append(" — ").append(L.t(HOLIDAYS[(int) list.get(k)[1]][1])).append("\n");
        }
        return b.toString().trim();
    }

    // ---------- Погода (Open-Meteo, без ключа) ----------

    static String weatherWord(int code) {
        if (code == 0) return L.t("ясно");
        if (code == 1) return L.t("переважно ясно");
        if (code == 2) return L.t("мінлива хмарність");
        if (code == 3) return L.t("хмарно");
        if (code == 45 || code == 48) return L.t("туман");
        if (code >= 51 && code <= 57) return L.t("мряка");
        if (code == 61 || code == 80) return L.t("невеликий дощ");
        if (code == 63 || code == 81) return L.t("дощ");
        if (code == 65 || code == 82) return L.t("сильний дощ");
        if (code == 66 || code == 67) return L.t("крижаний дощ");
        if (code == 71 || code == 85) return L.t("невеликий сніг");
        if (code == 73 || code == 75 || code == 77 || code == 86) return L.t("сніг");
        if (code == 95) return L.t("гроза");
        if (code == 96 || code == 99) return L.t("гроза з градом");
        return "";
    }

    /** Знайти місто: повертає список [назва, область/країна, широта, довгота]. */
    static List<String[]> findCity(String name) throws Exception {
        String j = get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=" + L.lang()
                + "&name=" + URLEncoder.encode(name, "UTF-8"));
        List<String[]> out = new ArrayList<>();
        JSONArray a = new JSONObject(j).optJSONArray("results");
        if (a == null) return out;
        for (int k = 0; k < a.length(); k++) {
            JSONObject o = a.getJSONObject(k);
            String where = o.optString("admin1", "");
            String country = o.optString("country", "");
            if (!country.isEmpty()) where = where.isEmpty() ? country : where + ", " + country;
            out.add(new String[]{o.optString("name", ""), where, String.valueOf(o.optDouble("latitude")), String.valueOf(o.optDouble("longitude"))});
        }
        return out;
    }

    static boolean weatherStale(Context c) {
        return System.currentTimeMillis() - p(c).getLong(W_TIME, 0) > 30 * 60 * 1000L;
    }

    /** Оновити погоду (у фоновому потоці). */
    static void loadWeather(Context c) throws Exception {
        String lat = p(c).getString(LAT, ""), lon = p(c).getString(LON, "");
        if (lat.isEmpty()) return;
        String j = get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,relative_humidity_2m"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&timezone=auto&forecast_days=7&wind_speed_unit=ms");
        JSONObject o = new JSONObject(j);
        JSONObject cur = o.getJSONObject("current");
        String now = Math.round(cur.optDouble("temperature_2m")) + "°, " + weatherWord(cur.optInt("weather_code"))
                + L.t(", відчувається як ") + Math.round(cur.optDouble("apparent_temperature")) + "°"
                + L.t(", вітер ") + Math.round(cur.optDouble("wind_speed_10m")) + L.t(" м/с")
                + L.t(", вологість ") + cur.optInt("relative_humidity_2m") + "%";
        JSONObject d = o.getJSONObject("daily");
        JSONArray days = d.getJSONArray("time");
        StringBuilder b = new StringBuilder();
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat outF = new SimpleDateFormat("EEEE, d MMMM", new Locale(L.lang()));
        for (int k = 0; k < days.length(); k++) {
            String day;
            try {
                day = outF.format(in.parse(days.getString(k)));
            } catch (Exception e) {
                day = days.getString(k);
            }
            if (k == 0) day = L.t("Сьогодні");
            else if (k == 1) day = L.t("Завтра");
            b.append(day).append(": ").append(weatherWord(d.getJSONArray("weather_code").optInt(k)))
                    .append(", ").append(Math.round(d.getJSONArray("temperature_2m_min").optDouble(k)))
                    .append(L.t(" … ")).append(Math.round(d.getJSONArray("temperature_2m_max").optDouble(k))).append("°");
            int pr = d.getJSONArray("precipitation_probability_max").optInt(k, -1);
            if (pr > 0) b.append(L.t(", опади ")).append(pr).append("%");
            b.append("\n");
        }
        p(c).edit().putString(W_NOW, now).putString(W_DAYS, b.toString().trim()).putLong(W_TIME, System.currentTimeMillis()).apply();
    }

    static String weather(Context c) {
        String city = p(c).getString(CITY, "");
        if (city.isEmpty()) return L.t("Погода: натисніть, щоб вибрати місто");
        String now = p(c).getString(W_NOW, "");
        return L.t("Погода, ") + city + ": " + (now.isEmpty() ? L.t("оновлюється…") : now);
    }

    static String weatherMore(Context c) {
        return weather(c) + "\n\n" + L.t("На 7 днів:") + "\n" + p(c).getString(W_DAYS, "");
    }

    // ---------- Стан телефона ----------

    static String battery(Context c) {
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = -1;
        boolean charging = false;
        if (b != null) {
            int l = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), s = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (l >= 0 && s > 0) level = l * 100 / s;
            int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        }
        String out = L.t("Батарея ") + level + "%" + (charging ? L.t(", заряджається") : "");
        try {
            StatFs f = new StatFs(Environment.getDataDirectory().getPath());
            long free = f.getAvailableBytes() / (1024L * 1024 * 1024);
            long all = f.getTotalBytes() / (1024L * 1024 * 1024);
            out += L.t(". Вільно пам'яті ") + free + L.t(" з ") + all + L.t(" ГБ");
        } catch (Throwable ignored) { }
        return out;
    }

    // ---------- Календар ----------

    static boolean calendarAllowed(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** Події на 7 днів наперед (до max штук). */
    static List<String> events(Context c, int max) {
        List<String> out = new ArrayList<>();
        if (!calendarAllowed(c)) return out;
        long now = System.currentTimeMillis();
        android.net.Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
        android.content.ContentUris.appendId(u, now);
        android.content.ContentUris.appendId(u, now + 7L * 24 * 3600 * 1000);
        SimpleDateFormat f = new SimpleDateFormat("EEEE, d MMMM, HH:mm", new Locale(L.lang()));
        SimpleDateFormat fd = new SimpleDateFormat("EEEE, d MMMM", new Locale(L.lang()));
        try (Cursor cur = c.getContentResolver().query(u.build(),
                new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY},
                null, null, CalendarContract.Instances.BEGIN + " ASC")) {
            while (cur != null && cur.moveToNext() && out.size() < max) {
                String t = cur.getString(0);
                long begin = cur.getLong(1);
                boolean allDay = cur.getInt(2) == 1;
                out.add((allDay ? fd.format(new Date(begin)) : f.format(new Date(begin))) + " — " + (t == null ? "" : t));
            }
        } catch (Throwable e) {
            Journal.add(c, "календар: " + e);
        }
        return out;
    }

    static String calendar(Context c) {
        if (!calendarAllowed(c)) return L.t("Календар: натисніть, щоб дозволити доступ");
        List<String> e = events(c, 1);
        return e.isEmpty() ? L.t("Календар: подій на тиждень немає") : L.t("Найближча подія: ") + e.get(0);
    }

    static String calendarMore(Context c) {
        List<String> e = events(c, 15);
        if (e.isEmpty()) return L.t("Подій на тиждень немає");
        StringBuilder b = new StringBuilder(L.t("Події на 7 днів:")).append("\n");
        for (String s : e) b.append(s).append("\n");
        return b.toString().trim();
    }

    // ---------- Курс валют НБУ ----------

    static boolean ratesStale(Context c) {
        return System.currentTimeMillis() - p(c).getLong(R_TIME, 0) > 3 * 3600 * 1000L;
    }

    static void loadRates(Context c) throws Exception {
        JSONArray a = new JSONArray(get("https://bank.gov.ua/NBUStatService/v1/statdirectory/exchange?json"));
        String[] want = {"USD", "EUR", "PLN"};
        StringBuilder b = new StringBuilder();
        String date = "";
        for (String w : want) {
            for (int k = 0; k < a.length(); k++) {
                JSONObject o = a.getJSONObject(k);
                if (!w.equals(o.optString("cc"))) continue;
                if (b.length() > 0) b.append(", ");
                b.append(w).append(" ").append(String.format(Locale.US, "%.2f", o.optDouble("rate")).replace('.', ','));
                date = o.optString("exchangedate", date);
            }
        }
        if (b.length() == 0) return;
        p(c).edit().putString(R_TEXT, b + (date.isEmpty() ? "" : L.t(", на ") + date)).putLong(R_TIME, System.currentTimeMillis()).apply();
    }

    static String rates(Context c) {
        String r = p(c).getString(R_TEXT, "");
        return L.t("Курс НБУ: ") + (r.isEmpty() ? L.t("оновлюється…") : r);
    }

    // ---------- Нотатка ----------

    static String note(Context c) {
        String n = p(c).getString(NOTE, "");
        return n.isEmpty() ? L.t("Нотатка: натисніть, щоб написати") : L.t("Нотатка: ") + n;
    }

    /** Текст рядка віджета. */
    static String line(Context c, String key) {
        switch (key) {
            case "clock": return clock(c);
            case "weather": return weather(c);
            case "battery": return battery(c);
            case "calendar": return calendar(c);
            case "rates": return rates(c);
            default: return note(c);
        }
    }
}
