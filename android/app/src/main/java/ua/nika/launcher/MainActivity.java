package ua.nika.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.provider.Telephony;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Ніка Лаунчер. Версія 3: на робочому столі лише ярлики (програми, папки, швидкі контакти), кілька екранів з кнопками
 * «Екран 1, 2, 3» внизу; усі програми — змахом угору або ярликом «Усі програми»; налаштування (віджети, швидкі контакти
 * тощо) — ярликом «Налаштування Ніка Лаунчера».
 */
public class MainActivity extends Activity {
    interface Say {
        void say(String text);
    }

    static final int BLUE = Color.rgb(0, 87, 183), YELLOW = Color.rgb(255, 215, 0),
            BG = Color.rgb(10, 22, 40), BLUE_DARK = Color.rgb(0, 58, 122);

    private static final int M_HOME = 0, M_ALL = 1, M_SET = 2, M_WIDGETS = 3;
    private static final int HOST_ID = 1024;
    private static final int REQ_PICK_CONTACT = 31, REQ_PICK_WIDGET = 32, REQ_CONF_WIDGET = 33;
    /** Скільки ярликів розкладати на один екран, коли всі програми на робочих столах. */
    private static final int PAGE_FILL = 24;

    private final Handler main = new Handler(Looper.getMainLooper());
    private ImageView bgView;
    private TextView heading;
    private LinearLayout searchRow;
    private EditText searchEdit;
    private FrameLayout middle;
    private ListView listView;
    private GridView gridView;
    private ScrollView widgetScroll;
    private LinearLayout widgetBox;
    private HorizontalScrollView pagesScroll;
    private LinearLayout pagesRow;

    private int mode = M_HOME;
    /** Поточний екран робочого столу. */
    private int page = 0;
    /** Відкрита папка (індекс на поточному екрані) або -1. */
    private int folder = -1;

    private List<List<Store.Entry>> pages = new ArrayList<>();
    /** Що зараз у списку: елементи і що робити при натисканні. */
    private final List<Row> rows = new ArrayList<>();
    private ArrayAdapter<Row> adapter;

    private AppWidgetHost host;
    private AppWidgetManager awm;
    private int pendingWidget = -1;

    /** Рядок списку. */
    private static final class Row {
        String text = "";
        String comp = "";
        boolean folder;
        boolean contact;
        boolean group;
        boolean child;
        Runnable click;
        Runnable longClick;
    }

    // ---------- Створення ----------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.init(this);
        awm = AppWidgetManager.getInstance(this);
        host = new AppWidgetHost(this, HOST_ID);
        buildUi();
        pages = Store.pages(this);
        Updater.autoCheck(this, this::say);
        Intent i = getIntent();
        setMode(isSettingsShortcut(i) ? M_SET : isAllShortcut(i) ? M_ALL : M_HOME, false);
        if (!Cfg.on(this, Cfg.SETUP_DONE, false)) main.postDelayed(this::firstRun, 500);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private float textSize() {
        int f = Cfg.font(this);
        return f == 2 ? 26 : f == 1 ? 22 : 18;
    }

    private void style(Button b, boolean selected) {
        GradientDrawable normal = new GradientDrawable();
        normal.setCornerRadius(dp(12));
        normal.setColor(selected ? YELLOW : BLUE);
        normal.setStroke(dp(1), selected ? BLUE : Color.rgb(90, 140, 210));
        GradientDrawable focused = new GradientDrawable();
        focused.setCornerRadius(dp(12));
        focused.setColor(YELLOW);
        focused.setStroke(dp(3), Color.WHITE);
        GradientDrawable pressed = new GradientDrawable();
        pressed.setCornerRadius(dp(12));
        pressed.setColor(BLUE_DARK);
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, pressed);
        sl.addState(new int[]{android.R.attr.state_focused}, focused);
        sl.addState(new int[]{}, normal);
        b.setBackground(sl);
        int[][] states = {{android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}};
        int[] colors = {YELLOW, BLUE, selected ? BLUE : YELLOW};
        android.content.res.ColorStateList csl = new android.content.res.ColorStateList(states, colors);
        b.setTextColor(csl);
        b.setCompoundDrawableTintList(csl);
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setOnClickListener(l);
        style(b, false);
        b.setMinHeight(dp(48));
        return b;
    }

    private TextView headingView(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(YELLOW);
        t.setPadding(dp(10), dp(6), dp(10), dp(4));
        ViewCompat.setAccessibilityHeading(t, true);
        return t;
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        bgView = new ImageView(this);
        bgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bgView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(bgView, new FrameLayout.LayoutParams(-1, -1));
        applyBackground();

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        heading = headingView("");
        content.addView(heading);

        searchRow = new LinearLayout(this);
        searchEdit = new EditText(this);
        searchEdit.setHint(L.t("Пошук програми"));
        searchEdit.setContentDescription(L.t("Пошук програми"));
        searchEdit.setSingleLine(true);
        searchEdit.setInputType(InputType.TYPE_CLASS_TEXT);
        searchEdit.setTextColor(Color.WHITE);
        searchEdit.setHintTextColor(Color.rgb(170, 180, 200));
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                if (mode == M_ALL) showAll();
            }
        });
        searchRow.addView(searchEdit, new LinearLayout.LayoutParams(-1, -2));
        content.addView(searchRow);

        // Версія 8: свої віджети — рядки над списком на першому екрані.
        ownBox = new LinearLayout(this);
        ownBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(ownBox, new LinearLayout.LayoutParams(-1, -2));

        middle = new FrameLayout(this);
        content.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1));

        // Версія 3: внизу кнопки екранів «Екран 1», «Екран 2»…
        pagesScroll = new HorizontalScrollView(this);
        pagesRow = new LinearLayout(this);
        pagesScroll.addView(pagesRow);
        content.addView(pagesScroll, new LinearLayout.LayoutParams(-1, -2));

        // Версія 7: панель швидкого запуску внизу (до 10 ярликів, гортається).
        dockScroll = new HorizontalScrollView(this);
        dockRow = new LinearLayout(this);
        dockScroll.addView(dockRow);
        dockScroll.setBackgroundColor(Color.argb(150, 0, 0, 0));
        content.addView(dockScroll, new LinearLayout.LayoutParams(-1, -2));

        adapter = new ArrayAdapter<Row>(this, 0, rows) {
            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                Row r = getItem(position);
                boolean grid = parent instanceof GridView;
                TextView t = convert instanceof TextView ? (TextView) convert : new TextView(MainActivity.this);
                t.setText(r == null ? "" : r.text);
                t.setTextColor(r != null && r.group ? YELLOW : Color.WHITE);
                t.setTextSize(r != null && r.group ? textSize() + 1 : textSize());
                t.setTypeface(null, r != null && r.group ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                t.setMinHeight(dp(52));
                t.setGravity(grid ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
                t.setPadding(dp(r != null && r.child ? 28 : 12), dp(8), dp(12), dp(8));
                Drawable icon = null;
                if (r != null && !r.comp.isEmpty()) icon = Apps.icon(MainActivity.this, r.comp);
                else if (r != null && r.folder) icon = getDrawable(R.drawable.ic_folder);
                else if (r != null && r.contact) icon = getDrawable(R.drawable.ic_contact);
                if (icon != null) {
                    int s = grid ? dp(48) : dp(36);
                    icon = icon.getConstantState() != null ? icon.getConstantState().newDrawable().mutate() : icon;
                    icon.setBounds(0, 0, s, s);
                    if (grid) t.setCompoundDrawables(null, icon, null, null);
                    else t.setCompoundDrawables(icon, null, null, null);
                    t.setCompoundDrawablePadding(dp(10));
                } else {
                    t.setCompoundDrawables(null, null, null, null);
                }
                return t;
            }
        };

        listView = new ListView(this);
        listView.setDivider(new android.graphics.drawable.ColorDrawable(Color.rgb(30, 50, 80)));
        listView.setDividerHeight(dp(1));
        listView.setSelector(selector());
        listView.setAdapter(adapter);
        gridView = new GridView(this);
        gridView.setNumColumns(3);
        gridView.setSelector(selector());
        gridView.setVerticalSpacing(dp(6));
        gridView.setAdapter(adapter);
        AdapterView.OnItemClickListener click = (p, v, pos, id) -> {
            if (pos >= 0 && pos < rows.size() && rows.get(pos).click != null) rows.get(pos).click.run();
        };
        AdapterView.OnItemLongClickListener lclick = (p, v, pos, id) -> {
            if (pos >= 0 && pos < rows.size() && rows.get(pos).longClick != null) {
                rows.get(pos).longClick.run();
                return true;
            }
            return false;
        };
        listView.setOnItemClickListener(click);
        gridView.setOnItemClickListener(click);
        listView.setOnItemLongClickListener(lclick);
        gridView.setOnItemLongClickListener(lclick);
        // Змах угору на робочому столі — усі програми (з Нікою — двома пальцями); вліво/вправо — інший екран.
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (mode != M_HOME || folder >= 0 || e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX(), dy = e2.getY() - e1.getY();
                if (-dy > dp(100) && Math.abs(vy) > Math.abs(vx) * 1.5f) {
                    AbsListView v = Cfg.grid(MainActivity.this) ? gridView : listView;
                    if (!v.canScrollVertically(1)) {
                        Journal.add(MainActivity.this, "змах угору: усі програми");
                        setMode(M_ALL, true);
                        return true;
                    }
                } else if (Math.abs(dx) > dp(100) && Math.abs(vx) > Math.abs(vy) * 1.5f) {
                    goPage(page + (dx < 0 ? 1 : -1), true);
                    return true;
                }
                return false;
            }
        });
        View.OnTouchListener touch = (v, e) -> {
            gd.onTouchEvent(e);
            return false;
        };
        listView.setOnTouchListener(touch);
        gridView.setOnTouchListener(touch);

        widgetScroll = new ScrollView(this);
        widgetBox = new LinearLayout(this);
        widgetBox.setOrientation(LinearLayout.VERTICAL);
        widgetScroll.addView(widgetBox);

        middle.addView(listView, new FrameLayout.LayoutParams(-1, -1));
        middle.addView(gridView, new FrameLayout.LayoutParams(-1, -1));
        middle.addView(widgetScroll, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        Announce.view = listView;
    }

    private StateListDrawable selector() {
        StateListDrawable sel = new StateListDrawable();
        sel.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(BLUE_DARK));
        sel.addState(new int[]{android.R.attr.state_focused}, new android.graphics.drawable.ColorDrawable(BLUE));
        return sel;
    }

    private static final String[] BG_KEYS = {"none", "wheat", "carpathians", "flag"};
    private static final String[] BG_NAMES = {"Без фону", "Пшеничне поле", "Карпати", "Прапор з тризубом"};

    private void applyBackground() {
        String b = Cfg.p(this).getString(Cfg.BG, "carpathians");
        int res = "carpathians".equals(b) ? R.drawable.bg_carpathians : "flag".equals(b) ? R.drawable.bg_flag
                : "wheat".equals(b) ? R.drawable.bg_wheat : 0;
        if (res == 0) {
            bgView.setImageDrawable(null);
            bgView.setVisibility(View.GONE);
        } else {
            bgView.setImageResource(res);
            bgView.setAlpha(0.35f);
            bgView.setVisibility(View.VISIBLE);
        }
    }

    // ---------- Режими: робочий стіл, усі програми, налаштування, віджети ----------

    private void setMode(int m, boolean speak) {
        mode = m;
        folder = -1;
        openGroups.clear();
        searchRow.setVisibility(m == M_ALL ? View.VISIBLE : View.GONE);
        if (m == M_ALL) searchEdit.setText("");
        refresh();
        if (speak) say(heading.getText().toString());
    }

    private void refresh() {
        switch (mode) {
            case M_HOME: showHome(); break;
            case M_ALL: showAll(); break;
            case M_WIDGETS: showWidgets(); break;
            default: showSettings(); break;
        }
        pagesScroll.setVisibility(mode == M_HOME && folder < 0 ? View.VISIBLE : View.GONE);
        buildDock();
        buildOwn();
    }

    // ---------- Версія 8: свої віджети ----------

    private LinearLayout ownBox;
    private TextView clockView;
    private boolean ownLoading = false;
    private static final int REQ_CAL = 21;
    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            if (clockView != null && ownBox.getVisibility() == View.VISIBLE) clockView.setText(Widgets.clock(MainActivity.this));
            main.postDelayed(this, 30000);
        }
    };

    private void buildOwn() {
        boolean on = mode == M_HOME && folder < 0 && !Widgets.onPage(this, page, pages.size()).isEmpty();
        ownBox.setVisibility(on ? View.VISIBLE : View.GONE);
        main.removeCallbacks(clockTick);
        clockView = null;
        if (!on) return;
        ownBox.removeAllViews();
        for (String key : Widgets.onPage(this, page, pages.size())) {
            TextView t = new TextView(this);
            t.setText(Widgets.line(this, key));
            t.setTextColor(Color.WHITE);
            t.setTextSize(15);
            t.setPadding(dp(12), dp(8), dp(12), dp(8));
            t.setBackground(selector());
            t.setFocusable(true);
            t.setClickable(true);
            t.setOnClickListener(v -> widgetClick(key));
            t.setOnLongClickListener(v -> {
                widgetMenu(key, k2(key));
                return true;
            });
            ownBox.addView(t, new LinearLayout.LayoutParams(-1, -2));
            if ("clock".equals(key)) clockView = t;
        }
        if (clockView != null) main.postDelayed(clockTick, 30000);
        List<String> shown = Widgets.onPage(this, page, pages.size());
        boolean needW = shown.contains("weather") && Widgets.weatherStale(this) && !Cfg.p(this).getString(Widgets.LAT, "").isEmpty();
        boolean needR = shown.contains("rates") && Widgets.ratesStale(this);
        if ((needW || needR) && !ownLoading) {
            ownLoading = true;
            new Thread(() -> {
                try {
                    if (needW) Widgets.loadWeather(this);
                } catch (Throwable e) {
                    Journal.add(this, "погода: " + e);
                }
                try {
                    if (needR) Widgets.loadRates(this);
                } catch (Throwable e) {
                    Journal.add(this, "курс: " + e);
                }
                main.post(() -> {
                    ownLoading = false;
                    updateOwnTexts();
                });
            }).start();
        }
    }

    private int k2(String key) {
        return java.util.Arrays.asList(Widgets.KEYS).indexOf(key);
    }

    /** Оновити тексти, не перебудовуючи рядки (щоб Ніка не втратила фокус). */
    private void updateOwnTexts() {
        if (ownBox.getVisibility() != View.VISIBLE) return;
        int i = 0;
        for (String key : Widgets.onPage(this, page, pages.size())) {
            if (i < ownBox.getChildCount()) ((TextView) ownBox.getChildAt(i)).setText(Widgets.line(this, key));
            i++;
        }
    }

    private void info(String title, String text, String extraName, Runnable extra) {
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(title).setMessage(text)
                .setPositiveButton(L.t("Закрити"), null);
        if (extraName != null) b.setNeutralButton(extraName, (d, w) -> extra.run());
        b.show();
    }

    private void widgetClick(String key) {
        switch (key) {
            case "clock":
                info(L.t("Годинник і дата"), Widgets.clockMore(this), null, null);
                break;
            case "weather":
                if (Cfg.p(this).getString(Widgets.CITY, "").isEmpty()) askCity();
                else openWeather();
                break;
            case "battery":
                info(L.t("Стан телефона"), Widgets.battery(this), null, null);
                break;
            case "calendar":
                if (!Widgets.calendarAllowed(this)) requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, REQ_CAL);
                else info(L.t("Події з календаря"), Widgets.calendarMore(this), null, null);
                break;
            case "rates":
                info(L.t("Курс валют НБУ"), Widgets.rates(this), L.t("Оновити"), () -> {
                    Cfg.p(this).edit().putLong("w_rates_time", 0).apply();
                    buildOwn();
                });
                break;
            default:
                askText(L.t("Нотатка"), Cfg.p(this).getString(Widgets.NOTE, ""), n -> {
                    Cfg.put(this, Widgets.NOTE, n.trim());
                    updateOwnTexts();
                    say(n.trim().isEmpty() ? L.t("Нотатку очищено") : L.t("Нотатку збережено"));
                });
        }
    }

    private void widgetMenu(String key, int k) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> widgetClick(key));
        if ("weather".equals(key)) {
            names.add(L.t("Що показувати"));
            acts.add(this::chooseWeatherView);
            names.add(L.t("Міста"));
            acts.add(this::cityMenu);
        }
        // Версія 9: перенести віджет на інший екран і змінити порядок віджетів на екрані.
        List<String> here = Widgets.onPage(this, page, pages.size());
        int at = here.indexOf(key);
        if (pages.size() > 1 || Cfg.desk(this)) {
            names.add(L.t("Перенести на інший екран"));
            acts.add(() -> choosePage(L.t("На який екран?"), w -> {
                if (w == page) return;
                Widgets.setPage(this, key, w);
                refresh();
                say(L.t("Перенесено на") + " " + pageName(w));
            }));
        }
        if (at > 0) {
            names.add(L.t("Перемістити вище"));
            acts.add(() -> moveWidget(key, -1));
        }
        if (at >= 0 && at < here.size() - 1) {
            names.add(L.t("Перемістити нижче"));
            acts.add(() -> moveWidget(key, 1));
        }
        names.add(L.t("Прибрати віджет"));
        acts.add(() -> {
            Widgets.set(this, key, false);
            buildOwn();
            say(L.t("Віджет прибрано. Повернути можна в налаштуваннях, Мої віджети."));
        });
        menu(L.t(Widgets.NAMES[Math.max(0, k)]), names, acts);
    }

    /** Версія 9: віджет на цьому екрані вище або нижче. */
    private void moveWidget(String key, int dir) {
        List<String> here = Widgets.onPage(this, page, pages.size());
        int at = here.indexOf(key);
        int to = at + dir;
        if (at < 0 || to < 0 || to >= here.size()) return;
        List<String> o = Widgets.order(this);
        int a = o.indexOf(key);
        int b = o.indexOf(here.get(to));
        o.set(a, here.get(to));
        o.set(b, key);
        Widgets.saveOrder(this, o);
        buildOwn();
        say(dir < 0 ? L.t("Вище") : L.t("Нижче"));
    }

    // ---------- Версія 17: погода — що показувати і кілька міст ----------

    /** Показати погоду; якщо вона стара або її ще немає, спершу оновити. */
    private void openWeather() {
        if (!Widgets.weatherStale(this) && Widgets.weatherLoaded(this)) {
            showWeather();
            return;
        }
        say(L.t("Оновлюю погоду"));
        new Thread(() -> {
            boolean ok = true;
            try {
                Widgets.loadWeather(this);
            } catch (Throwable e) {
                ok = false;
                Journal.add(this, "погода: " + e);
            }
            boolean good = ok;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                updateOwnTexts();
                if (!good && !Widgets.weatherLoaded(this)) {
                    say(L.t("Немає зв'язку з інтернетом"));
                    return;
                }
                showWeather();
            });
        }).start();
    }

    private void showWeather() {
        new AlertDialog.Builder(this)
                .setTitle(L.t("Погода"))
                .setMessage(Widgets.weatherMore(this))
                .setPositiveButton(L.t("Закрити"), null)
                .setNeutralButton(L.t("Що показувати"), (d, w) -> chooseWeatherView())
                .setNegativeButton(L.t("Міста"), (d, w) -> cityMenu())
                .show();
    }

    /** Вибір запам'ятовується: погода й далі відкриватиметься так само. */
    private void chooseWeatherView() {
        new AlertDialog.Builder(this)
                .setTitle(L.t("Що показувати"))
                .setSingleChoiceItems(L.all(Widgets.W_VIEW_NAMES), Widgets.weatherView(this), (d, w) -> {
                    d.dismiss();
                    Cfg.put(this, Widgets.W_VIEW, Widgets.W_VIEWS[w]);
                    if (mode == M_SET) showSettings();
                    if (Cfg.p(this).getString(Widgets.CITY, "").isEmpty()) askCity();
                    else openWeather();
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    private void cityMenu() {
        List<String[]> list = Widgets.cities(this);
        if (list.isEmpty()) {
            askCity();
            return;
        }
        int cur = Widgets.currentCity(this, list);
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String[] c = list.get(i);
            names.add(c[0] + (i == cur ? L.t(", вибрано") : ""));
            acts.add(() -> {
                Widgets.useCity(this, c[0], c[1], c[2]);
                refresh();
                openWeather();
            });
        }
        names.add(L.t("Додати місто"));
        acts.add(this::askCity);
        names.add(L.t("Прибрати місто"));
        acts.add(() -> {
            String[] all = new String[list.size()];
            for (int i = 0; i < all.length; i++) all[i] = list.get(i)[0];
            new AlertDialog.Builder(this)
                    .setTitle(L.t("Прибрати місто"))
                    .setItems(all, (d, w) -> {
                        Widgets.removeCity(this, w);
                        say(L.t("Прибрано: ") + all[w]);
                        refresh();
                    })
                    .setNegativeButton(L.t("Скасувати"), null)
                    .show();
        });
        menu(L.t("Міста"), names, acts);
    }

    private void askCity() {
        askText(L.t("Назва міста"), "", n -> {
            if (n.trim().isEmpty()) return;
            say(L.t("Шукаю місто"));
            new Thread(() -> {
                List<String[]> found;
                try {
                    found = Widgets.findCity(n.trim());
                } catch (Throwable e) {
                    Journal.add(this, "місто: " + e);
                    main.post(() -> say(L.t("Немає зв'язку з інтернетом")));
                    return;
                }
                List<String[]> f = found;
                main.post(() -> {
                    if (f.isEmpty()) {
                        say(L.t("Місто не знайдено"));
                        return;
                    }
                    String[] names = new String[f.size()];
                    for (int i = 0; i < f.size(); i++) names[i] = f.get(i)[0] + (f.get(i)[1].isEmpty() ? "" : ", " + f.get(i)[1]);
                    new AlertDialog.Builder(this)
                            .setTitle(L.t("Виберіть місто"))
                            .setItems(names, (d, w) -> {
                                String[] c = f.get(w);
                                Widgets.useCity(this, c[0], c[2], c[3]);
                                Widgets.set(this, "weather", true);
                                say(L.t("Місто: ") + c[0]);
                                refresh();
                            })
                            .setNegativeButton(L.t("Скасувати"), null)
                            .show();
                });
            }).start();
        });
    }

    // ---------- Версія 7: панель швидкого запуску ----------

    private HorizontalScrollView dockScroll;
    private LinearLayout dockRow;
    static final int DOCK_MAX = 10;

    private void buildDock() {
        boolean on = mode == M_HOME && Cfg.dockOn(this);
        dockScroll.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) return;
        dockRow.removeAllViews();
        List<String> dock = Cfg.dock(this);
        int w = getResources().getDisplayMetrics().widthPixels / Cfg.dockVisible(this);
        for (int k = 0; k < dock.size(); k++) {
            final int idx = k;
            String comp = dock.get(k);
            String label = Apps.label(this, comp);
            if (label.isEmpty()) continue;
            Button b = button(label, v -> Apps.launch(this, comp));
            b.setTextSize(11);
            b.setMaxLines(2);
            b.setPadding(dp(2), dp(4), dp(2), dp(4));
            android.graphics.drawable.Drawable ic = Apps.icon(this, comp);
            if (ic != null) {
                ic = ic.mutate();
                ic.setBounds(0, 0, dp(36), dp(36));
                b.setCompoundDrawables(null, ic, null, null);
                b.setCompoundDrawableTintList(null);
            }
            b.setContentDescription(label);
            b.setOnLongClickListener(v -> {
                dockMenu(idx);
                return true;
            });
            dockRow.addView(b, new LinearLayout.LayoutParams(w, -2));
        }
        if (dock.size() < DOCK_MAX) {
            Button add = button(L.t("Додати на панель"), v -> dockPick(-1));
            add.setTextSize(11);
            add.setMaxLines(2);
            dockRow.addView(add, new LinearLayout.LayoutParams(w, -2));
        }
    }

    /** Вибрати програму для панелі: idx -1 — додати в кінець, інакше замінити. */
    private void dockPick(int idx) {
        List<String> dock = Cfg.dock(this);
        List<Apps.App> list = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Apps.App a : Apps.all(this)) {
            if (dock.contains(a.component)) continue;
            list.add(a);
            names.add(a.label);
        }
        new AlertDialog.Builder(this)
                .setTitle(idx < 0 ? L.t("Додати на панель") : L.t("Замінити програму"))
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    List<String> l = Cfg.dock(this);
                    String c = list.get(w).component;
                    if (idx >= 0 && idx < l.size()) l.set(idx, c);
                    else if (l.size() < DOCK_MAX) l.add(c);
                    Cfg.setDock(this, l);
                    buildDock();
                    say(L.t("На панелі: ") + list.get(w).label);
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    /** Додати програму на панель з меню програми. */
    private void dockAdd(String comp) {
        List<String> l = Cfg.dock(this);
        if (l.contains(comp)) {
            say(L.t("Вже на панелі"));
            return;
        }
        if (l.size() >= DOCK_MAX) {
            say(L.t("На панелі вже 10 ярликів"));
            return;
        }
        l.add(comp);
        Cfg.setDock(this, l);
        Cfg.put(this, Cfg.DOCK_ON, true);
        buildDock();
        say(L.t("Додано на панель знизу"));
    }

    private void dockMenu(int idx) {
        List<String> l = Cfg.dock(this);
        if (idx < 0 || idx >= l.size()) return;
        String comp = l.get(idx);
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> Apps.launch(this, comp));
        if (idx > 0) {
            names.add(L.t("Перемістити вліво"));
            acts.add(() -> dockMove(idx, -1));
        }
        if (idx < l.size() - 1) {
            names.add(L.t("Перемістити вправо"));
            acts.add(() -> dockMove(idx, 1));
        }
        names.add(L.t("Замінити програму"));
        acts.add(() -> dockPick(idx));
        names.add(L.t("Прибрати з панелі"));
        acts.add(() -> {
            List<String> m = Cfg.dock(this);
            m.remove(comp);
            Cfg.setDock(this, m);
            buildDock();
            say(L.t("Прибрано з панелі"));
        });
        menu(Apps.label(this, comp), names, acts);
    }

    private void dockMove(int idx, int d) {
        List<String> l = Cfg.dock(this);
        int to = idx + d;
        if (to < 0 || to >= l.size()) return;
        java.util.Collections.swap(l, idx, to);
        Cfg.setDock(this, l);
        buildDock();
        say(L.t("Позиція ") + (to + 1) + L.t(" з ") + l.size());
        int t = to;
        main.postDelayed(() -> {
            if (t < dockRow.getChildCount()) dockRow.getChildAt(t).performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }, 200);
    }

    private void showList(String title, boolean allowGrid) {
        heading.setText(title);
        boolean grid = allowGrid && Cfg.grid(this);
        if (grid) gridView.setNumColumns(Cfg.cols(this));
        listView.setVisibility(grid ? View.GONE : View.VISIBLE);
        gridView.setVisibility(grid ? View.VISIBLE : View.GONE);
        widgetScroll.setVisibility(View.GONE);
        adapter.notifyDataSetChanged();
    }

    private Row row(String text, Runnable click, Runnable longClick) {
        Row r = new Row();
        r.text = text;
        r.click = click;
        r.longClick = longClick;
        return r;
    }

    // ---------- Екрани ----------

    private List<Store.Entry> cur() {
        if (page < 0) page = 0;
        if (page >= pages.size()) page = pages.size() - 1;
        return pages.get(page);
    }

    private String pageName(int k) {
        return L.t("Екран") + " " + (k + 1);
    }

    private void savePages() {
        Store.savePages(this, pages);
    }

    /** Кнопки екранів унизу; поточний — жовтий і «вибрано». */
    private void buildPageButtons() {
        pagesRow.removeAllViews();
        for (int k = 0; k < pages.size(); k++) {
            final int idx = k;
            Button b = button(pageName(k), v -> goPage(idx, true));
            b.setTextSize(13);
            style(b, k == page);
            b.setContentDescription(pageName(k) + (k == page ? L.t(", вибрано") : ""));
            b.setOnLongClickListener(v -> {
                pageMenu(idx);
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            pagesRow.addView(b, lp);
        }
    }

    private void goPage(int k, boolean speak) {
        if (k < 0 || k >= pages.size()) {
            if (speak) say(k < 0 ? L.t("Це перший екран") : L.t("Це останній екран"));
            return;
        }
        page = k;
        folder = -1;
        if (mode != M_HOME) mode = M_HOME;
        refresh();
        if (speak) say(pageName(k) + " " + L.t("з") + " " + pages.size() + ", " + L.count(cur().size()));
    }

    private void addPage() {
        pages.add(new ArrayList<>());
        savePages();
        goPage(pages.size() - 1, false);
        say(L.t("Додано") + " " + pageName(pages.size() - 1));
    }

    private void removePage(int k) {
        if (pages.size() <= 1) {
            say(L.t("Це єдиний екран, його не можна видалити"));
            return;
        }
        Widgets.pageRemoved(this, k, pages.size());
        List<Store.Entry> gone = pages.remove(k);
        int to = Math.max(0, k - 1);
        pages.get(to).addAll(gone);
        savePages();
        page = to;
        refresh();
        say(L.t("Екран видалено") + (gone.isEmpty() ? "" : ", " + L.t("ярлики перенесено на") + " " + pageName(to)));
    }

    private void pageMenu(int k) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> goPage(k, true));
        names.add(L.t("Додати екран"));
        acts.add(this::addPage);
        if (pages.size() > 1) {
            names.add(L.t("Видалити цей екран"));
            acts.add(() -> removePage(k));
        }
        if (k > 0) {
            names.add(L.t("Перемістити екран лівіше"));
            acts.add(() -> swapPages(k, k - 1));
        }
        if (k < pages.size() - 1) {
            names.add(L.t("Перемістити екран правіше"));
            acts.add(() -> swapPages(k, k + 1));
        }
        menu(pageName(k), names, acts);
    }

    private void swapPages(int a, int b) {
        List<Store.Entry> x = pages.get(a);
        Widgets.pagesSwapped(this, a, b, pages.size());
        pages.set(a, pages.get(b));
        pages.set(b, x);
        savePages();
        page = b;
        refresh();
        say(pageName(b));
    }

    /** Вибрати екран (або новий) і виконати дію з його номером. */
    private void choosePage(String title, Pick p) {
        String[] names = new String[pages.size() + 1];
        for (int k = 0; k < pages.size(); k++) names[k] = pageName(k) + ", " + L.count(pages.get(k).size());
        names[pages.size()] = L.t("Новий екран");
        if (pages.size() == 1 && !Cfg.desk(this)) {
            p.pick(0);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(names, (d, w) -> {
                    if (w == pages.size()) {
                        pages.add(new ArrayList<>());
                        savePages();
                    }
                    p.pick(w);
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    /** Версія 3: «Усі програми на робочих столах» — програми, яких ще немає на жодному екрані, додаються самі. */
    private void syncDesk() {
        boolean changed = false;
        for (List<Store.Entry> l : pages) if (Store.clean(this, l)) changed = true;
        if (Cfg.desk(this)) {
            for (Apps.App a : Apps.all(this)) {
                if (Store.onAnyPage(pages, a.component)) continue;
                List<Store.Entry> last = pages.get(pages.size() - 1);
                if (last.size() >= PAGE_FILL) {
                    last = new ArrayList<>();
                    pages.add(last);
                }
                last.add(Store.Entry.app(a.component));
                changed = true;
            }
        }
        if (changed) savePages();
    }

    // ---------- Робочий стіл ----------

    private void showHome() {
        syncDesk();
        rows.clear();
        List<Store.Entry> home = cur();
        if (folder >= 0 && folder < home.size() && home.get(folder).folder) {
            Store.Entry f = home.get(folder);
            // Версія 6: прямо в папці — додати програму і перейменувати папку.
            rows.add(row(L.t("Додати застосунок"), () -> addToFolder(f), null));
            rows.add(row(L.t("Перейменувати папку"), () -> askText(L.t("Назва папки"), f.name, n -> {
                if (!n.isEmpty()) f.name = n;
                savePages();
                refresh();
                say(L.t("Папка: ") + f.name);
            }), null));
            for (int k = 0; k < f.items.size(); k++) {
                final int idx = k;
                Store.Entry e = f.items.get(k);
                Row r = row(Apps.label(this, e.comp), () -> Apps.launch(this, e.comp), () -> appMenu(f.items, idx, true));
                r.comp = e.comp;
                rows.add(r);
            }
            if (f.items.isEmpty()) rows.add(row(L.t("Папка порожня"), null, null));
            showList(L.t("Папка: ") + f.name, true);
            return;
        }
        folder = -1;
        for (int k = 0; k < home.size(); k++) {
            final int idx = k;
            Store.Entry e = home.get(k);
            if (e.folder) {
                Row r = row(L.t("Папка: ") + e.name + ", " + L.count(e.items.size()), () -> openFolder(idx), () -> folderMenu(idx));
                r.folder = true;
                rows.add(r);
            } else if (e.isContact()) {
                Store.Contact c = Store.contact(this, e.contact);
                if (c == null) continue;
                Row r = row(c.name, () -> Dial.run(this, c, this::say), () -> contactShortcutMenu(idx));
                r.contact = true;
                rows.add(r);
            } else {
                Row r = row(Apps.label(this, e.comp), () -> Apps.launch(this, e.comp), () -> appMenu(home, idx, false));
                r.comp = e.comp;
                rows.add(r);
            }
        }
        if (home.isEmpty()) {
            rows.add(row(page == 0 && pages.size() == 1
                    ? L.t("Тут поки порожньо. Натисніть, щоб вибрати програми.")
                    : L.t("Екран порожній. Натисніть, щоб вибрати програми."), this::chooseApps, null));
        }
        buildPageButtons();
        showList(pageName(page) + " " + L.t("з") + " " + pages.size(), true);
    }

    private void openFolder(int idx) {
        folder = idx;
        refresh();
        say(L.t("Папка: ") + cur().get(idx).name);
    }

    private void move(List<Store.Entry> list, int idx, int dir) {
        int n = idx + dir;
        if (n < 0 || n >= list.size()) return;
        Store.Entry e = list.remove(idx);
        list.add(n, e);
        savePages();
        refresh();
        say(dir < 0 ? L.t("Вище") : L.t("Нижче"));
    }

    /** Перенести пункт поточного екрана на інший екран. */
    private void moveToPage(int idx) {
        Store.Entry e = cur().get(idx);
        choosePage(L.t("На який екран?"), w -> {
            if (w == page) return;
            cur().remove(e);
            pages.get(w).add(e);
            savePages();
            refresh();
            say(L.t("Перенесено на") + " " + pageName(w));
        });
    }

    /** Меню програми на робочому столі або в папці. */
    private void appMenu(List<Store.Entry> list, int idx, boolean inFolder) {
        Store.Entry e = list.get(idx);
        String name = Apps.label(this, e.comp);
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> Apps.launch(this, e.comp));
        names.add(L.t("Додати на панель знизу"));
        acts.add(() -> dockAdd(e.comp));
        if (!inFolder) {
            names.add(L.t("Створити папку"));
            acts.add(() -> askText(L.t("Назва папки"), "", n -> {
                Store.Entry f = Store.Entry.folder(n.isEmpty() ? L.t("Папка") : n);
                f.items.add(e);
                list.set(idx, f);
                savePages();
                refresh();
                say(L.t("Створено папку ") + f.name);
            }));
            names.add(L.t("Додати в папку"));
            acts.add(() -> chooseFolder(e, () -> {
                list.remove(e);
                savePages();
                refresh();
            }));
            names.add(L.t("Перенести на інший екран"));
            acts.add(() -> moveToPage(idx));
        } else {
            names.add(L.t("Винести з папки"));
            acts.add(() -> {
                list.remove(idx);
                cur().add(Store.Entry.app(e.comp));
                savePages();
                refresh();
                say(L.t("Винесено на") + " " + pageName(page));
            });
        }
        names.add(L.t("Перемістити вище"));
        acts.add(() -> move(list, idx, -1));
        names.add(L.t("Перемістити нижче"));
        acts.add(() -> move(list, idx, 1));
        if (inFolder || !Cfg.desk(this)) {
            names.add(inFolder ? L.t("Прибрати з папки") : L.t("Прибрати з робочого столу"));
            acts.add(() -> {
                list.remove(idx);
                savePages();
                refresh();
                say(L.t("Прибрано"));
            });
        }
        names.add(L.t("Про програму"));
        acts.add(() -> Apps.info(this, e.comp));
        names.add(L.t("Видалити програму з телефона"));
        acts.add(() -> Apps.uninstall(this, e.comp));
        menu(name, names, acts);
    }

    private void folderMenu(int idx) {
        List<Store.Entry> home = cur();
        Store.Entry f = home.get(idx);
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> openFolder(idx));
        names.add(L.t("Перейменувати"));
        acts.add(() -> askText(L.t("Назва папки"), f.name, n -> {
            if (!n.isEmpty()) f.name = n;
            savePages();
            refresh();
        }));
        names.add(L.t("Перенести на інший екран"));
        acts.add(() -> moveToPage(idx));
        names.add(L.t("Перемістити вище"));
        acts.add(() -> move(home, idx, -1));
        names.add(L.t("Перемістити нижче"));
        acts.add(() -> move(home, idx, 1));
        names.add(L.t("Розібрати папку: програми на цей екран"));
        acts.add(() -> {
            home.remove(idx);
            home.addAll(idx, f.items);
            savePages();
            refresh();
            say(L.t("Папку розібрано"));
        });
        if (!Cfg.desk(this)) {
            names.add(L.t("Видалити папку разом з програмами з робочого столу"));
            acts.add(() -> {
                home.remove(idx);
                savePages();
                refresh();
                say(L.t("Папку прибрано"));
            });
        }
        menu(L.t("Папка: ") + f.name, names, acts);
    }

    /** Меню ярлика швидкого контакту на робочому столі. */
    private void contactShortcutMenu(int idx) {
        List<Store.Entry> home = cur();
        Store.Contact c = Store.contact(this, home.get(idx).contact);
        if (c == null) return;
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(Dial.actionName(c.action));
        acts.add(() -> Dial.run(this, c, this::say));
        names.add(L.t("Налаштувати контакт"));
        acts.add(() -> contactMenu(c.id));
        names.add(L.t("Перенести на інший екран"));
        acts.add(() -> moveToPage(idx));
        names.add(L.t("Перемістити вище"));
        acts.add(() -> move(home, idx, -1));
        names.add(L.t("Перемістити нижче"));
        acts.add(() -> move(home, idx, 1));
        names.add(L.t("Прибрати з робочого столу"));
        acts.add(() -> {
            home.remove(idx);
            savePages();
            refresh();
            say(L.t("Прибрано. Контакт лишився в налаштуваннях."));
        });
        menu(c.name, names, acts);
    }

    /** Версія 6: вибрати програму зі списку і додати її у відкриту папку. */
    private void addToFolder(Store.Entry f) {
        java.util.Set<String> inside = new java.util.HashSet<>();
        for (Store.Entry e : f.items) if (e.comp != null) inside.add(e.comp);
        List<Apps.App> list = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Apps.App a : Apps.all(this)) {
            if (inside.contains(a.component)) continue;
            list.add(a);
            names.add(a.label);
        }
        if (list.isEmpty()) {
            say(L.t("Усі програми вже в цій папці"));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(L.t("Додати в папку ") + f.name)
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    Apps.App a = list.get(w);
                    if (Cfg.desk(this)) removeEverywhere(a.component);
                    f.items.add(Store.Entry.app(a.component));
                    savePages();
                    refresh();
                    say(L.t("Додано в папку ") + f.name + ": " + a.label);
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    /** Вибрати папку на поточному екрані (або створити нову) і покласти туди програму. */
    private void chooseFolder(Store.Entry app, Runnable after) {
        List<Store.Entry> home = cur();
        List<Integer> idx = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int k = 0; k < home.size(); k++) {
            if (home.get(k).folder) {
                idx.add(k);
                names.add(home.get(k).name);
            }
        }
        names.add(L.t("Нова папка…"));
        new AlertDialog.Builder(this)
                .setTitle(L.t("В яку папку?"))
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w < idx.size()) {
                        Store.Entry f = home.get(idx.get(w));
                        if (Cfg.desk(this)) removeEverywhere(app.comp);
                        f.items.add(Store.Entry.app(app.comp));
                        if (after != null) after.run();
                        savePages();
                        refresh();
                        say(L.t("Додано в папку ") + f.name);
                    } else {
                        askText(L.t("Назва папки"), "", n -> {
                            Store.Entry f = Store.Entry.folder(n.isEmpty() ? L.t("Папка") : n);
                            if (Cfg.desk(this)) removeEverywhere(app.comp);
                            f.items.add(Store.Entry.app(app.comp));
                            home.add(f);
                            if (after != null) after.run();
                            savePages();
                            refresh();
                            say(L.t("Створено папку ") + f.name);
                        });
                    }
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    // ---------- Усі програми ----------

    private void showAll() {
        rows.clear();
        String q = searchEdit.getText().toString().trim().toLowerCase(Locale.ROOT);
        for (Apps.App a : Apps.all(this)) {
            if (!q.isEmpty() && !a.label.toLowerCase(Locale.ROOT).contains(q)) continue;
            Row r = row(a.label, () -> Apps.launch(this, a.component), () -> allMenu(a));
            r.comp = a.component;
            rows.add(r);
        }
        if (rows.isEmpty()) rows.add(row(L.t("Нічого не знайдено"), null, null));
        showList(L.t("Усі програми") + ", " + L.count(rows.size()), true);
    }

    private void allMenu(Apps.App a) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> Apps.launch(this, a.component));
        names.add(L.t("Додати на панель знизу"));
        acts.add(() -> dockAdd(a.component));
        if (!Store.onAnyPage(pages, a.component)) {
            names.add(L.t("Винести на робочий стіл"));
            acts.add(() -> choosePage(L.t("На який екран?"), w -> {
                pages.get(w).add(Store.Entry.app(a.component));
                savePages();
                say(L.t("Винесено на") + " " + pageName(w));
            }));
        }
        names.add(L.t("Про програму"));
        acts.add(() -> Apps.info(this, a.component));
        names.add(L.t("Видалити програму з телефона"));
        acts.add(() -> Apps.uninstall(this, a.component));
        menu(a.label, names, acts);
    }

    private TextView timeView, batteryView, missedView, smsView;

    private Button widgetButton(String text, View.OnClickListener l) {
        Button b = button(text, l);
        b.setTextSize(textSize());
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(6), dp(4), dp(6), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private void showWidgets() {
        heading.setText(L.t("Віджети"));
        listView.setVisibility(View.GONE);
        gridView.setVisibility(View.GONE);
        widgetScroll.setVisibility(View.VISIBLE);
        widgetBox.removeAllViews();
        timeView = batteryView = missedView = smsView = null;
        if (Cfg.on(this, Cfg.W_TIME, true)) {
            timeView = widgetButton("", v -> start(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
            widgetBox.addView(timeView);
        }
        if (Cfg.on(this, Cfg.W_BATTERY, true)) {
            batteryView = widgetButton("", v -> start(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
            widgetBox.addView(batteryView);
        }
        if (Cfg.on(this, Cfg.W_MISSED, false)) {
            missedView = widgetButton("", v -> start(new Intent(Intent.ACTION_VIEW, CallLog.Calls.CONTENT_URI)));
            widgetBox.addView(missedView);
        }
        if (Cfg.on(this, Cfg.W_SMS, false)) {
            smsView = widgetButton("", v -> {
                String pkg = Telephony.Sms.getDefaultSmsPackage(this);
                Intent i = pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg);
                if (i != null) start(i);
            });
            widgetBox.addView(smsView);
        }
        updateInfo();
        List<Store.Contact> cs = Store.contacts(this);
        widgetBox.addView(headingView(L.t("Швидкі контакти")));
        if (cs.isEmpty()) {
            widgetBox.addView(widgetButton(L.t("Додати швидкий контакт"), v -> addContact()));
        }
        for (Store.Contact c : cs) {
            widgetBox.addView(widgetButton(Dial.label(this, c), v -> Dial.run(this, c, this::say)));
        }
        List<Integer> ids = Store.widgets(this);
        if (!ids.isEmpty()) widgetBox.addView(headingView(L.t("Віджети Android")));
        for (int id : ids) {
            AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
            if (info == null) continue;
            try {
                AppWidgetHostView hv = host.createView(getApplicationContext(), id, info);
                hv.setAppWidget(id, info);
                int h = Math.max(dp(110), info.minHeight);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, h);
                lp.setMargins(dp(6), dp(4), dp(6), dp(4));
                widgetBox.addView(hv, lp);
            } catch (Exception e) {
                Journal.add(this, "віджет " + id + ": " + e);
            }
        }
    }

    private void start(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            say(L.t("Не вдалося відкрити."));
        }
    }

    /** Час, батарея, пропущені дзвінки, непрочитані SMS. */
    private void updateInfo() {
        if (timeView != null) {
            Date now = new Date();
            Locale loc = new Locale(L.lang());
            timeView.setText(new SimpleDateFormat("HH:mm", loc).format(now) + ". "
                    + new SimpleDateFormat("EEEE, d MMMM", loc).format(now));
        }
        if (batteryView != null) {
            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean ch = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
                batteryView.setText(L.t("Батарея: ") + (level * 100 / Math.max(1, scale)) + "%" + (ch ? L.t(", заряджається") : ""));
            }
        }
        if (missedView != null) {
            if (checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
                missedView.setText(L.t("Пропущені дзвінки: натисніть, щоб дозволити"));
                missedView.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.READ_CALL_LOG}, 41));
            } else {
                int n = 0;
                try (Cursor c = getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls._ID},
                        CallLog.Calls.TYPE + "=" + CallLog.Calls.MISSED_TYPE + " AND " + CallLog.Calls.NEW + "=1", null, null)) {
                    if (c != null) n = c.getCount();
                } catch (Exception ignored) { }
                missedView.setText(L.t("Пропущені дзвінки: ") + n);
            }
        }
        if (smsView != null) {
            if (checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
                smsView.setText(L.t("Непрочитані SMS: натисніть, щоб дозволити"));
                smsView.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.READ_SMS}, 42));
            } else {
                int n = 0;
                try (Cursor c = getContentResolver().query(Telephony.Sms.Inbox.CONTENT_URI, new String[]{Telephony.Sms._ID},
                        Telephony.Sms.READ + "=0", null, null)) {
                    if (c != null) n = c.getCount();
                } catch (Exception ignored) { }
                smsView.setText(L.t("Непрочитані SMS: ") + n);
            }
        }
    }

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (mode == M_WIDGETS) updateInfo();
        }
    };

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            Apps.invalidate();
            if (mode == M_ALL || mode == M_HOME) refresh();
            else syncDesk();
        }
    };

    // ---------- Перший запуск і вибір програм ----------

    private void firstRun() {
        new AlertDialog.Builder(this)
                .setTitle(L.t("Ласкаво просимо до Ніка Лаунчера"))
                .setMessage(L.t("Виберіть програми для робочого столу. Усі програми відкриваються змахом угору (з Нікою — двома пальцями) або ярликом «Усі програми». Налаштування — ярлик «Налаштування Ніка Лаунчера»."))
                .setPositiveButton(L.t("Вибрати програми"), (d, w) -> chooseApps())
                .setNegativeButton(L.t("Пізніше"), (d, w) -> Cfg.put(this, Cfg.SETUP_DONE, true))
                .setCancelable(false)
                .show();
    }

    /** Які програми на поточному екрані: список з позначками (позначені на інших екранах лишаються там). */
    private void chooseApps() {
        if (mode != M_HOME) {
            mode = M_HOME;
            folder = -1;
        }
        List<Apps.App> all = Apps.all(this);
        String[] names = new String[all.size()];
        boolean[] checked = new boolean[all.size()];
        for (int k = 0; k < all.size(); k++) {
            names[k] = all.get(k).label;
            checked[k] = Store.onAnyPage(pages, all.get(k).component);
        }
        new AlertDialog.Builder(this)
                .setTitle(L.t("Які програми мають бути на робочому столі?"))
                .setMultiChoiceItems(names, checked, (d, w, on) -> checked[w] = on)
                .setPositiveButton(L.t("Готово"), (d, w) -> {
                    for (int k = 0; k < all.size(); k++) {
                        String comp = all.get(k).component;
                        boolean on = Store.onAnyPage(pages, comp);
                        if (checked[k] && !on) cur().add(Store.Entry.app(comp));
                        if (!checked[k] && on) removeEverywhere(comp);
                    }
                    savePages();
                    Cfg.put(this, Cfg.SETUP_DONE, true);
                    setMode(M_HOME, false);
                    say(pageName(page) + ": " + L.count(cur().size()));
                    askDefaultHome();
                })
                .setNegativeButton(L.t("Скасувати"), (d, w) -> Cfg.put(this, Cfg.SETUP_DONE, true))
                .show();
    }

    private void removeEverywhere(String comp) {
        for (List<Store.Entry> l : pages) removeIn(l, comp);
    }

    private static void removeIn(List<Store.Entry> l, String comp) {
        for (int k = l.size() - 1; k >= 0; k--) {
            Store.Entry e = l.get(k);
            if (e.folder) removeIn(e.items, comp);
            else if (!e.isContact() && e.comp.equals(comp)) l.remove(k);
        }
    }

    private boolean isDefaultHome() {
        ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private void askDefaultHome() {
        if (isDefaultHome()) return;
        new AlertDialog.Builder(this)
                .setTitle(L.t("Зробити Ніка Лаунчер головним екраном?"))
                .setMessage(L.t("Тоді кнопка «Додому» відкриватиме Ніка Лаунчер."))
                .setPositiveButton(L.t("Так"), (d, w) -> openHomeSettings())
                .setNegativeButton(L.t("Ні"), null)
                .show();
    }

    private void openHomeSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (Exception e) {
            start(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    // ---------- Налаштування ----------

    private final java.util.Set<String> openGroups = new java.util.HashSet<>();

    private void group(String key, String name, List<Row> children) {
        boolean open = openGroups.contains(key);
        Row g = row(name + (open ? L.t(", розгорнуто") : L.t(", згорнуто")) + ", " + L.count(children.size()), null, null);
        g.group = true;
        g.click = () -> {
            int pos = rows.indexOf(g);
            if (!openGroups.remove(key)) openGroups.add(key);
            int first = listView.getFirstVisiblePosition();
            showSettings();
            listView.setSelectionFromTop(first, 0);
            say(openGroups.contains(key) ? L.t("Розгорнуто") : L.t("Згорнуто"));
            if (pos >= 0) main.postDelayed(() -> {
                View v = listView.getChildAt(pos - listView.getFirstVisiblePosition());
                if (v != null) v.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }, 150);
        };
        rows.add(g);
        if (open) for (Row c : children) {
            c.child = true;
            rows.add(c);
        }
    }

    private String yesNo(boolean b) {
        return b ? L.t("так") : L.t("ні");
    }

    private Row opt(String name, String value, Runnable click) {
        return row(name + ": " + value, click, null);
    }

    private static final String[] FONT_NAMES = {"Звичайний", "Великий", "Дуже великий"};
    private static final String[] WHERE_NAMES = {"У меню (змах угору)", "На робочих столах"};

    private void showSettings() {
        rows.clear();
        List<Row> look = new ArrayList<>();
        look.add(row(L.t("Вибрати програми для робочого столу"), this::chooseApps, null));
        look.add(opt(L.t("Де показувати програми"), L.t(WHERE_NAMES[Cfg.desk(this) ? 1 : 0]),
                () -> choose(L.t("Де показувати програми"), L.all(WHERE_NAMES), Cfg.desk(this) ? 1 : 0, w -> {
                    Cfg.put(this, Cfg.APPS_WHERE, w == 1 ? "desk" : "menu");
                    if (w == 1) {
                        syncDesk();
                        say(L.t("Усі програми розкладено по екранах: ") + pages.size());
                    }
                })));
        look.add(opt(L.t("Екранів"), String.valueOf(pages.size()), () -> {
            List<String> n = new ArrayList<>();
            List<Runnable> a = new ArrayList<>();
            n.add(L.t("Додати екран"));
            a.add(() -> {
                pages.add(new ArrayList<>());
                savePages();
                showSettings();
                say(L.t("Додано") + " " + pageName(pages.size() - 1));
            });
            if (pages.size() > 1) {
                n.add(L.t("Видалити останній екран"));
                a.add(() -> {
                    removePage(pages.size() - 1);
                    mode = M_SET;
                    showSettings();
                });
            }
            menu(L.t("Екрани"), n, a);
        }));
        look.add(opt(L.t("Вигляд"), Cfg.grid(this) ? L.t("сітка значків") : L.t("список"), () -> {
            Cfg.put(this, Cfg.VIEW, Cfg.grid(this) ? "list" : "grid");
            showSettings();
        }));
        // Версія 6: скільки значків у ряду сітки (рядків — скільки влізе, далі прокрутка).
        // Версія 7: панель швидкого запуску внизу.
        look.add(opt(L.t("Панель знизу"), yesNo(Cfg.dockOn(this)), () -> {
            Cfg.put(this, Cfg.DOCK_ON, !Cfg.dockOn(this));
            showSettings();
        }));
        look.add(opt(L.t("Скільки ярликів видно на панелі"), String.valueOf(Cfg.dockVisible(this)), () -> {
            String[] n = {"3", "4", "5", "6"};
            choose(L.t("Скільки ярликів видно на панелі"), n, Cfg.dockVisible(this) - 3, w -> Cfg.put(this, Cfg.DOCK_VIS, w + 3));
        }));
        look.add(opt(L.t("Стовпців у сітці"), String.valueOf(Cfg.cols(this)), () -> {
            String[] n = {"3", "4", "5", "6", "7"};
            choose(L.t("Стовпців у сітці"), n, Cfg.cols(this) - 3, w -> Cfg.put(this, Cfg.COLS, w + 3));
        }));
        look.add(opt(L.t("Розмір шрифту"), L.t(FONT_NAMES[Math.max(0, Math.min(2, Cfg.font(this)))]),
                () -> choose(L.t("Розмір шрифту"), L.all(FONT_NAMES), Cfg.font(this), w -> Cfg.put(this, Cfg.FONT, w))));
        look.add(opt(L.t("Фон"), L.t(BG_NAMES[indexOf(BG_KEYS, Cfg.p(this).getString(Cfg.BG, "carpathians"))]),
                () -> choose(L.t("Фон"), L.all(BG_NAMES), indexOf(BG_KEYS, Cfg.p(this).getString(Cfg.BG, "carpathians")), w -> {
                    Cfg.put(this, Cfg.BG, BG_KEYS[w]);
                    applyBackground();
                })));
        look.add(row(L.t("Зробити Ніка Лаунчер головним екраном") + (isDefaultHome() ? L.t(": вже так") : ""), this::openHomeSettings, null));
        look.add(opt(L.t("Блокувати екран повторним «Додому» або скиданням виклику на робочому столі"), yesNo(Cfg.lockHome(this)), () -> {
            boolean on = !Cfg.lockHome(this);
            Cfg.put(this, Cfg.LOCK_HOME, on);
            android.app.admin.DevicePolicyManager dpm =
                    (android.app.admin.DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (on && dpm != null && !dpm.isAdminActive(admin())) askAdmin();
            if (!on && dpm != null && dpm.isAdminActive(admin())) {
                // Без дозволу Лаунчер можна спокійно видалити.
                try {
                    dpm.removeActiveAdmin(admin());
                } catch (Exception ignored) { }
            }
            showSettings();
        }));
        group("look", L.t("Робочий стіл"), look);

        // Версія 8: свої віджети на першому екрані.
        List<Row> own = new ArrayList<>();
        for (int k = 0; k < Widgets.KEYS.length; k++) {
            String key = Widgets.KEYS[k];
            own.add(opt(L.t(Widgets.NAMES[k]), yesNo(Widgets.on(this, key)), () -> {
                boolean now = !Widgets.on(this, key);
                Widgets.set(this, key, now);
                if (now && "weather".equals(key) && Cfg.p(this).getString(Widgets.CITY, "").isEmpty()) askCity();
                if (now && "calendar".equals(key) && !Widgets.calendarAllowed(this)) {
                    requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, REQ_CAL);
                }
                showSettings();
            }));
        }
        own.add(opt(L.t("Місто для погоди"), Cfg.p(this).getString(Widgets.CITY, "").isEmpty() ? L.t("не вибрано")
                : Cfg.p(this).getString(Widgets.CITY, ""), this::cityMenu));
        own.add(opt(L.t("Погода: що показувати"), L.t(Widgets.W_VIEW_NAMES[Widgets.weatherView(this)]), this::chooseWeatherView));
        group("own", L.t("Мої віджети"), own);

        List<Row> w = new ArrayList<>();
        w.add(row(L.t("Показати віджети"), () -> setMode(M_WIDGETS, true), null));
        w.add(toggle(L.t("Час і дата"), Cfg.W_TIME, true));
        w.add(toggle(L.t("Батарея"), Cfg.W_BATTERY, true));
        w.add(toggle(L.t("Пропущені дзвінки"), Cfg.W_MISSED, false));
        w.add(toggle(L.t("Непрочитані SMS"), Cfg.W_SMS, false));
        w.add(row(L.t("Додати віджет Android"), this::pickWidget, null));
        for (int id : Store.widgets(this)) {
            AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
            String name = info == null ? "?" : info.loadLabel(getPackageManager());
            w.add(row(L.t("Прибрати віджет: ") + name, () -> removeWidget(id), null));
        }
        group("widgets", L.t("Віджети"), w);

        List<Row> cs = new ArrayList<>();
        cs.add(row(L.t("Додати швидкий контакт"), this::addContact, null));
        for (Store.Contact c : Store.contacts(this)) {
            cs.add(row(Dial.label(this, c) + (Store.contactOnAnyPage(pages, c.id) ? L.t(", на робочому столі") : ""),
                    () -> contactMenu(c.id), () -> contactMenu(c.id)));
        }
        group("contacts", L.t("Швидкі контакти"), cs);

        List<Row> lang = new ArrayList<>();
        String lc = Cfg.p(this).getString(L.PREF, "");
        lang.add(opt(L.t("Мова програми"), L.t(L.NAMES[Math.max(0, java.util.Arrays.asList(L.CODES).indexOf(lc))]),
                () -> choose(L.t("Мова програми"), L.all(L.NAMES), Math.max(0, java.util.Arrays.asList(L.CODES).indexOf(lc)), x -> {
                    Cfg.put(this, L.PREF, L.CODES[x]);
                    L.init(this);
                    recreate();
                })));
        group("lang", L.t("Мова"), lang);

        List<Row> upd = new ArrayList<>();
        upd.add(opt(L.t("Автооновлення"), yesNo(Updater.autoOn(this)), () -> {
            Cfg.put(this, Updater.PREF_AUTO, !Updater.autoOn(this));
            showSettings();
        }));
        upd.add(row(L.t("Перевірити оновлення зараз. Збірка ") + BuildConfig.VERSION_CODE, () -> Updater.check(this, true, this::say), null));
        upd.add(opt(L.t("Журнал роботи"), Journal.isOn(this) ? L.t("увімкнено") : L.t("вимкнено"), () -> {
            Cfg.put(this, "journal", !Journal.isOn(this));
            showSettings();
        }));
        upd.add(row(L.t("Надіслати журнал розробнику"), this::sendJournal, null));
        upd.add(row(L.t("Очистити журнал"), () -> {
            Journal.clear(this);
            say(L.t("Журнал очищено"));
        }, null));
        group("upd", L.t("Оновлення і журнал"), upd);

        rows.add(row(L.t("Про програму"), this::about, null));
        showList(L.t("Налаштування Ніка Лаунчера"), false);
    }

    private Row toggle(String name, String key, boolean def) {
        return opt(name, yesNo(Cfg.on(this, key, def)), () -> {
            Cfg.put(this, key, !Cfg.on(this, key, def));
            showSettings();
        });
    }

    private Row toggleRow(String name, String key, boolean def, String hint) {
        return opt(name, yesNo(Cfg.on(this, key, def)), () -> {
            boolean on = !Cfg.on(this, key, def);
            Cfg.put(this, key, on);
            showSettings();
            if (on) say(hint);
        });
    }

    private static int indexOf(String[] a, String v) {
        for (int k = 0; k < a.length; k++) if (a[k].equals(v)) return k;
        return 0;
    }

    private interface Pick {
        void pick(int which);
    }

    private interface Text {
        void got(String text);
    }

    private void choose(String title, String[] names, int checked, Pick p) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(names, checked, (d, w) -> {
                    d.dismiss();
                    p.pick(w);
                    refresh();
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    private void askText(String title, String value, Text t) {
        askText(title, value, InputType.TYPE_CLASS_TEXT, t);
    }

    private void askText(String title, String value, int inputType, Text t) {
        EditText e = new EditText(this);
        e.setInputType(inputType);
        e.setText(value);
        e.setSelection(e.getText().length());
        e.setContentDescription(title);
        e.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(e)
                .setPositiveButton(L.t("Готово"), (d, w) -> t.got(e.getText().toString().trim()))
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    private void menu(String title, List<String> names, List<Runnable> acts) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(names.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton(L.t("Закрити"), null)
                .show();
    }

    private void about() {
        new AlertDialog.Builder(this)
                .setTitle(L.t("Ніка Лаунчер") + ", " + L.t("збірка") + " " + BuildConfig.VERSION_CODE)
                .setMessage(L.t("Безкоштовний головний екран для сенсорних і кнопкових телефонів, зручний з Нікою.")
                        + "\n\n" + L.t("Розробник: Володимир Шубинець") + "\n" + L.t("Спонсор проєкту: Анатолій Соломаха"))
                .setPositiveButton(L.t("Закрити"), null)
                .show();
    }

    private void sendJournal() {
        EditText note = new EditText(this);
        note.setHint(L.t("Що сталося (можна не писати)"));
        note.setContentDescription(L.t("Що сталося"));
        new AlertDialog.Builder(this)
                .setTitle(L.t("Надіслати журнал розробнику"))
                .setView(note)
                .setPositiveButton(L.t("Надіслати"), (x, w) -> {
                    String n = note.getText().toString();
                    say(L.t("Надсилаю журнал"));
                    new Thread(() -> {
                        String r = LogSend.send(this, n);
                        main.post(() -> say(r == null ? L.t("Журнал надіслано. Дякуємо!") : L.t("Не вдалося надіслати: ") + r));
                    }).start();
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    // ---------- Швидкі контакти ----------

    /** Версія 3: ввести ім'я й номер самому або вибрати з контактів телефона. */
    private void addContact() {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        // Версія 5: спершу «Вибрати з контактів», а в полі імені — ще й кнопка «З контактів».
        names.add(L.t("Вибрати з контактів телефона"));
        acts.add(this::pickFromContacts);
        names.add(L.t("Ввести ім'я і номер"));
        acts.add(this::typeContact);
        menu(L.t("Додати швидкий контакт"), names, acts);
    }

    private void pickFromContacts() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_PICK_CONTACT);
        } catch (Exception e) {
            say(L.t("Не вдалося відкрити контакти."));
        }
    }

    private void typeContact() {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint(L.t("Ім'я"));
        e.setContentDescription(L.t("Ім'я"));
        new AlertDialog.Builder(this)
                .setTitle(L.t("Ім'я"))
                .setView(e)
                .setPositiveButton(L.t("Далі"), (d, w) -> {
                    String n = e.getText().toString().trim();
                    askText(L.t("Номер телефону"), "", InputType.TYPE_CLASS_PHONE, num -> {
                        if (num.isEmpty()) {
                            say(L.t("Номер не введено."));
                            return;
                        }
                        Store.Contact sc = new Store.Contact();
                        sc.name = n.isEmpty() ? num : n;
                        sc.number = num;
                        saveNewContact(sc);
                    });
                })
                .setNeutralButton(L.t("З контактів"), (d, w) -> pickFromContacts())
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    private void gotContact(Uri uri) {
        String name = "", number = "";
        long cid = -1;
        try (Cursor c = getContentResolver().query(uri, new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.CONTACT_ID}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                name = c.getString(0);
                number = c.getString(1);
                cid = c.getLong(2);
            }
        } catch (Exception e) {
            Journal.add(this, "контакт не прочитано: " + e);
        }
        if (number == null || number.isEmpty()) {
            say(L.t("У контакту немає номера."));
            return;
        }
        Store.Contact sc = new Store.Contact();
        sc.name = name == null ? number : name;
        sc.number = number;
        sc.contactId = cid;
        saveNewContact(sc);
    }

    /** Новий контакт: дзвінок, SIM — спитати при першому дзвінку; потім — чи винести на робочий стіл. */
    private void saveNewContact(Store.Contact sc) {
        sc.id = Store.newId();
        sc.action = "call";
        sc.sim = "ask";
        List<Store.Contact> l = Store.contacts(this);
        l.add(sc);
        Store.saveContacts(this, l);
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE}, 44);
        }
        refresh();
        new AlertDialog.Builder(this)
                .setTitle(L.t("Збережено: ") + sc.name)
                .setMessage(L.t("Винести контакт на робочий стіл? Натискання на нього одразу дзвонитиме."))
                .setPositiveButton(L.t("Так"), (d, w) -> putContactOnDesk(sc))
                .setNegativeButton(L.t("Ні"), null)
                .show();
    }

    private void putContactOnDesk(Store.Contact sc) {
        choosePage(L.t("На який екран?"), w -> {
            pages.get(w).add(Store.Entry.contact(sc.id));
            savePages();
            refresh();
            say(L.t("Винесено на") + " " + pageName(w));
        });
    }

    private static final String[] SIM_NAMES = {"Питати (з галочкою «завжди з цієї»)", "SIM 1", "SIM 2"};

    private void contactMenu(String id) {
        Store.Contact c = Store.contact(this, id);
        if (c == null) return;
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Виконати: ") + Dial.actionName(c.action));
        acts.add(() -> Dial.run(this, c, this::say));
        if (!Store.contactOnAnyPage(pages, c.id)) {
            names.add(L.t("Винести на робочий стіл"));
            acts.add(() -> putContactOnDesk(c));
        }
        names.add(L.t("Що робити: ") + Dial.actionName(c.action));
        acts.add(() -> choose(L.t("Що робити з контактом ") + c.name + "?", L.all(Dial.ACTION_NAMES),
                Math.max(0, indexOf(Dial.ACTIONS, c.action)), w -> {
                    c.action = Dial.ACTIONS[w];
                    if (Dial.needsContacts(c.action) && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 43);
                    }
                    Store.updateContact(this, c);
                }));
        if ("call".equals(c.action)) {
            int curSim = "ask".equals(c.sim) ? 0 : Math.min(2, Integer.parseInt(c.sim) + 1);
            names.add(L.t("SIM-картка: ") + L.t(SIM_NAMES[curSim]));
            acts.add(() -> choose(L.t("З якої SIM-картки дзвонити?"), L.all(SIM_NAMES), curSim, w -> {
                c.sim = w == 0 ? "ask" : String.valueOf(w - 1);
                Store.updateContact(this, c);
            }));
        }
        names.add(L.t("Ім'я: ") + c.name);
        acts.add(() -> askText(L.t("Ім'я"), c.name, n -> {
            if (!n.isEmpty()) c.name = n;
            Store.updateContact(this, c);
            refresh();
        }));
        names.add(L.t("Номер: ") + c.number);
        acts.add(() -> askText(L.t("Номер телефону"), c.number, InputType.TYPE_CLASS_PHONE, n -> {
            if (!n.isEmpty()) c.number = n;
            Store.updateContact(this, c);
            refresh();
        }));
        names.add(L.t("Видалити контакт"));
        acts.add(() -> {
            List<Store.Contact> l = Store.contacts(this);
            for (int k = l.size() - 1; k >= 0; k--) if (l.get(k).id.equals(c.id)) l.remove(k);
            Store.saveContacts(this, l);
            for (List<Store.Entry> p : pages) Store.clean(this, p);
            savePages();
            refresh();
            say(L.t("Контакт видалено"));
        });
        menu(c.name, names, acts);
    }

    // ---------- Віджети Android ----------

    private void pickWidget() {
        pendingWidget = host.allocateAppWidgetId();
        Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidget);
        try {
            startActivityForResult(i, REQ_PICK_WIDGET);
        } catch (Exception e) {
            host.deleteAppWidgetId(pendingWidget);
            pendingWidget = -1;
            say(L.t("На цьому телефоні не можна вибрати віджет."));
        }
    }

    private void widgetReady(int id) {
        List<Integer> l = Store.widgets(this);
        if (!l.contains(id)) l.add(id);
        Store.saveWidgets(this, l);
        say(L.t("Віджет додано. Його видно в налаштуваннях: «Віджети», «Показати віджети»."));
        refresh();
    }

    private void removeWidget(int id) {
        List<Integer> l = Store.widgets(this);
        l.remove(Integer.valueOf(id));
        Store.saveWidgets(this, l);
        try {
            host.deleteAppWidgetId(id);
        } catch (Exception ignored) { }
        say(L.t("Віджет прибрано"));
        refresh();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK_CONTACT && res == RESULT_OK && data != null && data.getData() != null) {
            gotContact(data.getData());
        } else if (req == REQ_PICK_WIDGET) {
            int id = data != null ? data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidget) : pendingWidget;
            if (res != RESULT_OK) {
                if (id >= 0) host.deleteAppWidgetId(id);
                return;
            }
            AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
            if (info != null && info.configure != null) {
                pendingWidget = id;
                try {
                    startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(info.configure)
                            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), REQ_CONF_WIDGET);
                    return;
                } catch (Exception e) {
                    Journal.add(this, "налаштування віджета: " + e);
                }
            }
            widgetReady(id);
        } else if (req == REQ_CONF_WIDGET) {
            if (res == RESULT_OK) widgetReady(pendingWidget);
            else host.deleteAppWidgetId(pendingWidget);
        }
    }

    // ---------- Життя вікна ----------

    /** Версія 3: коли лаунчер востаннє став видимим і коли сховався (щоб знати, чи «Додому» натиснуто вже на ньому). */
    private long startedAt = 0, stoppedAt = 0;

    @Override
    protected void onStart() {
        super.onStart();
        startedAt = SystemClock.elapsedRealtime();
        try {
            host.startListening();
        } catch (Exception ignored) { }
        registerReceiver(tick, new IntentFilter(Intent.ACTION_TIME_TICK));
        IntentFilter pf = new IntentFilter();
        pf.addAction(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(packages, pf);
        Announce.view = listView;
        Updater.resumeIfAllowed(this, this::say);
        if (mode == M_WIDGETS) updateInfo();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stoppedAt = SystemClock.elapsedRealtime();
        try {
            host.stopListening();
        } catch (Exception ignored) { }
        try {
            unregisterReceiver(tick);
            unregisterReceiver(packages);
        } catch (Exception ignored) { }
        Announce.view = null;
    }

    /** Лаунчер був на екрані щонайменше 0,7 с до цього натискання (а не щойно відкрився з іншої програми). */
    private boolean wasVisible() {
        long now = SystemClock.elapsedRealtime();
        return startedAt > stoppedAt && now - startedAt > 700;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra("install_update", false)) {
            Updater.check(this, true, this::say);
            return;
        }
        if (isSettingsShortcut(intent)) {
            setMode(M_SET, true);
            return;
        }
        if (isAllShortcut(intent)) {
            setMode(M_ALL, true);
            return;
        }
        // «Додому» (чи скидання виклику, якщо телефон так його передає): на робочий стіл; якщо вже на ньому — блокування.
        if (intent != null && Intent.ACTION_MAIN.equals(intent.getAction())) {
            boolean vis = wasVisible();
            boolean onDesk = mode == M_HOME && folder < 0;
            Journal.add(this, "Додому: лаунчер на екрані=" + vis + ", робочий стіл=" + onDesk + ", блокування=" + Cfg.lockHome(this));
            if (!onDesk) setMode(M_HOME, vis);
            else if (vis && Cfg.lockHome(this)) lockScreen();
        }
    }

    private boolean isSettingsShortcut(Intent i) {
        return i != null && i.getComponent() != null && i.getComponent().getClassName().endsWith(".SettingsShortcut");
    }

    /** Ярлик «Усі програми» або системна дія «Усі програми» (версія 4: якщо телефон передає її головному лаунчеру). */
    private boolean isAllShortcut(Intent i) {
        if (i == null) return false;
        if (Intent.ACTION_ALL_APPS.equals(i.getAction())) {
            Journal.add(this, "системна дія «Усі програми»");
            return true;
        }
        return i.getComponent() != null && i.getComponent().getClassName().endsWith(".AllAppsShortcut");
    }

    private android.content.ComponentName admin() {
        return new android.content.ComponentName(this, AdminReceiver.class);
    }

    /** Блокування екрана (дозвіл «Адміністратор пристрою» дається один раз). */
    private void lockScreen() {
        android.app.admin.DevicePolicyManager dpm =
                (android.app.admin.DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm != null && dpm.isAdminActive(admin())) {
            Journal.add(this, "блокування екрана повторним «Додому»");
            dpm.lockNow();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(L.t("Блокувати екран?"))
                .setMessage(L.t("Щоб повторне натискання «Додому» чи скидання виклику на головній блокувало екран, Лаунчеру потрібен дозвіл «Адміністратор пристрою». Дати його зараз? Вимкнути можна в налаштуваннях Лаунчера."))
                .setPositiveButton(L.t("Так"), (d, w) -> askAdmin())
                .setNegativeButton(L.t("Ні, не блокувати"), (d, w) -> Cfg.put(this, Cfg.LOCK_HOME, false))
                .show();
    }

    private void askAdmin() {
        try {
            startActivity(new Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin())
                    .putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            L.t("Лише щоб блокувати екран повторним натисканням «Додому» на головній.")));
        } catch (Exception e) {
            say(L.t("Не вдалося відкрити."));
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (mode == M_WIDGETS) showWidgets();
        if (req == REQ_CAL) refresh();
    }

    @Override
    public void onBackPressed() {
        if (mode == M_HOME && folder >= 0) {
            folder = -1;
            refresh();
            say(pageName(page));
            return;
        }
        if (mode == M_WIDGETS) {
            setMode(M_SET, true);
            return;
        }
        if (mode != M_HOME) setMode(M_HOME, true);
        // На робочому столі «Назад» нічого не робить: це головний екран.
    }

    // ---------- Клавіші ----------

    /** Версія 16: червону трубку тримають довго — це не наше, віддаємо системі (вимкнення телефона). */
    private boolean endLong = false;

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // Версія 16: червона трубка. Деякі кнопкові телефони віддають її програмі на екрані, і рідний лаунчер сам
        // скидав дзвінок чи гасив екран. Раніше Ніка Лаунчер «з'їдав» кнопку, і дзвінок не скидався.
        if (e.getKeyCode() == KeyEvent.KEYCODE_ENDCALL) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) endLong = false;
                if (e.getRepeatCount() > 0 || (e.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0) endLong = true;
                if (endLong) return super.dispatchKeyEvent(e);
                // Дзвінок скидаємо одразу при натисканні, як рідний телефон.
                if (inCall()) {
                    boolean ok = endCall();
                    Journal.add(this, "червона трубка: дзвінок, скинуто=" + ok);
                    if (ok) return true;
                    return super.dispatchKeyEvent(e);
                }
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (endLong || (e.getFlags() & KeyEvent.FLAG_CANCELED) != 0) {
                    Journal.add(this, "червона трубка: довге натискання, віддаю системі");
                    endLong = false;
                    return super.dispatchKeyEvent(e);
                }
                if (inCall()) return super.dispatchKeyEvent(e);
                boolean home = mode == M_HOME && folder < 0;
                Journal.add(this, "червона трубка: робочий стіл=" + home);
                if (home) sleepScreen();
                else setMode(M_HOME, true);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Чи йде дзвінок або дзвонять (без дозволів — за режимом звуку; з дозволом — ще й через Telecom). */
    private boolean inCall() {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
            int m = am == null ? 0 : am.getMode();
            if (m == android.media.AudioManager.MODE_IN_CALL || m == android.media.AudioManager.MODE_RINGTONE
                    || m == android.media.AudioManager.MODE_IN_COMMUNICATION) return true;
        } catch (Exception ignored) { }
        try {
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                android.telecom.TelecomManager tm = (android.telecom.TelecomManager) getSystemService(Context.TELECOM_SERVICE);
                return tm != null && tm.isInCall();
            }
        } catch (Exception ignored) { }
        return false;
    }

    /** Скинути дзвінок (Android 9+, дозвіл «Керування дзвінками» дає скрипт встановлення). */
    @SuppressWarnings("deprecation")
    private boolean endCall() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28
                    && checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
                android.telecom.TelecomManager tm = (android.telecom.TelecomManager) getSystemService(Context.TELECOM_SERVICE);
                return tm != null && tm.endCall();
            }
            // Android 7.1: програми не мають для цього звичайного способу, а дозвіл «Телефон» достатній для старого.
            if (android.os.Build.VERSION.SDK_INT < 26
                    && checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                Object telephony = getSystemService(Context.TELEPHONY_SERVICE);
                java.lang.reflect.Method get = telephony.getClass().getDeclaredMethod("getITelephony");
                get.setAccessible(true);
                Object phone = get.invoke(telephony);
                return Boolean.TRUE.equals(phone.getClass().getMethod("endCall").invoke(phone));
            }
        } catch (Exception e) {
            Journal.add(this, "червона трубка: не скинуто: " + e);
        }
        return false;
    }

    /** Погасити екран, як рідний лаунчер. Питання про дозвіл — лише один раз, а не при кожному натисканні. */
    private void sleepScreen() {
        android.app.admin.DevicePolicyManager dpm =
                (android.app.admin.DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm != null && dpm.isAdminActive(admin())) {
            try {
                dpm.lockNow();
                Journal.add(this, "червона трубка: екран вимкнено");
                return;
            } catch (Exception e) {
                Journal.add(this, "червона трубка: не вимкнено: " + e);
            }
        }
        if (!Cfg.lockHome(this)) return;
        android.content.SharedPreferences sp = getSharedPreferences("endcall", MODE_PRIVATE);
        if (sp.getBoolean("asked", false)) {
            Journal.add(this, "червона трубка: немає дозволу «Адміністратор пристрою»");
            return;
        }
        sp.edit().putBoolean("asked", true).apply();
        lockScreen();
    }

    // ---------- Мова ----------

    private boolean screenReader() {
        AccessibilityManager am = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        return am != null && am.isEnabled();
    }

    void say(String text) {
        if (text == null || text.isEmpty()) return;
        if (screenReader()) listView.announceForAccessibility(text);
        else Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
