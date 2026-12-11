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
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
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

/** Ніка Лаунчер: головний екран (програми й папки), віджети, усі програми, налаштування. */
public class MainActivity extends Activity {
    interface Say {
        void say(String text);
    }

    static final int BLUE = Color.rgb(0, 87, 183), YELLOW = Color.rgb(255, 215, 0),
            BG = Color.rgb(10, 22, 40), BLUE_DARK = Color.rgb(0, 58, 122);

    private static final int T_HOME = 0, T_WIDGETS = 1, T_ALL = 2, T_SET = 3;
    private static final String[] TABS = {"Головна", "Віджети", "Усі програми", "Налаштування"};
    private static final int[] TAB_ICONS = {R.drawable.ic_tab_home, R.drawable.ic_tab_widgets, R.drawable.ic_tab_apps,
            R.drawable.ic_tab_set};
    private static final int HOST_ID = 1024;
    private static final int REQ_PICK_CONTACT = 31, REQ_PICK_WIDGET = 32, REQ_CONF_WIDGET = 33;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Button[] tabBtn = new Button[TABS.length];
    private ImageView bgView;
    private TextView heading;
    private LinearLayout searchRow;
    private EditText searchEdit;
    private FrameLayout middle;
    private ListView listView;
    private GridView gridView;
    private ScrollView widgetScroll;
    private LinearLayout widgetBox;

    private int tab = T_HOME;
    /** Відкрита папка (індекс на головному) або -1. */
    private int folder = -1;
    private String settingsKey = "settings";

    private List<Store.Entry> home = new ArrayList<>();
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
        home = Store.home(this);
        Updater.autoCheck(this, this::say);
        selectTab(isSettingsShortcut(getIntent()) ? T_SET : T_HOME, false);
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

        LinearLayout tabsRow = new LinearLayout(this);
        for (int k = 0; k < TABS.length; k++) {
            final int idx = k;
            Button t = button(L.t(TABS[k]), v -> selectTab(idx, true));
            t.setTextSize(12);
            t.setMaxLines(2);
            t.setPadding(dp(2), dp(4), dp(2), dp(4));
            t.setCompoundDrawablesWithIntrinsicBounds(0, TAB_ICONS[k], 0, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(2), dp(2), dp(2), dp(2));
            tabBtn[k] = t;
            tabsRow.addView(t, lp);
        }
        content.addView(tabsRow);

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
                if (tab == T_ALL) showAll();
            }
        });
        searchRow.addView(searchEdit, new LinearLayout.LayoutParams(-1, -2));
        content.addView(searchRow);

        middle = new FrameLayout(this);
        content.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1));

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
        // Змах угору на головній — усі програми (для зрячих; з Нікою є вкладка «Усі програми»).
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (tab == T_HOME && folder < 0 && e1 != null && e2 != null
                        && e1.getY() - e2.getY() > dp(120) && Math.abs(vy) > Math.abs(vx) * 1.5f) {
                    AbsListView v = Cfg.grid(MainActivity.this) ? gridView : listView;
                    if (!v.canScrollVertically(1)) {
                        selectTab(T_ALL, true);
                        return true;
                    }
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

    // ---------- Вкладки ----------

    private void selectTab(int t, boolean speak) {
        tab = t;
        folder = -1;
        settingsKey = "settings";
        openGroups.clear();
        for (int k = 0; k < tabBtn.length; k++) {
            style(tabBtn[k], k == t);
            tabBtn[k].setContentDescription(L.t(TABS[k]) + (k == t ? L.t(", вибрано") : ""));
        }
        searchRow.setVisibility(t == T_ALL ? View.VISIBLE : View.GONE);
        if (speak) say(L.t(TABS[t]));
        refresh();
    }

    private void refresh() {
        switch (tab) {
            case T_HOME: showHome(); break;
            case T_WIDGETS: showWidgets(); break;
            case T_ALL: showAll(); break;
            default: showSettings(); break;
        }
    }

    private void showList(String title, boolean allowGrid) {
        heading.setText(title);
        boolean grid = allowGrid && Cfg.grid(this);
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

    // ---------- Головна ----------

    private void showHome() {
        if (Store.clean(this, home)) Store.saveHome(this, home);
        rows.clear();
        if (folder >= 0 && folder < home.size() && home.get(folder).folder) {
            Store.Entry f = home.get(folder);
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
            } else {
                Row r = row(Apps.label(this, e.comp), () -> Apps.launch(this, e.comp), () -> appMenu(home, idx, false));
                r.comp = e.comp;
                rows.add(r);
            }
        }
        if (home.isEmpty()) {
            rows.add(row(L.t("Тут поки порожньо. Натисніть, щоб вибрати програми."), this::chooseApps, null));
        }
        showList(L.t("Головна"), true);
    }

    private void openFolder(int idx) {
        folder = idx;
        showHome();
        say(L.t("Папка: ") + home.get(idx).name);
    }

    private void saveHome() {
        Store.saveHome(this, home);
    }

    private void move(List<Store.Entry> list, int idx, int dir) {
        int n = idx + dir;
        if (n < 0 || n >= list.size()) return;
        Store.Entry e = list.remove(idx);
        list.add(n, e);
        saveHome();
        showHome();
        say(dir < 0 ? L.t("Вище") : L.t("Нижче"));
    }

    /** Меню програми на головному або в папці. */
    private void appMenu(List<Store.Entry> list, int idx, boolean inFolder) {
        Store.Entry e = list.get(idx);
        String name = Apps.label(this, e.comp);
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> Apps.launch(this, e.comp));
        if (!inFolder) {
            names.add(L.t("Створити папку"));
            acts.add(() -> askText(L.t("Назва папки"), "", n -> {
                Store.Entry f = Store.Entry.folder(n.isEmpty() ? L.t("Папка") : n);
                f.items.add(e);
                list.set(idx, f);
                saveHome();
                showHome();
                say(L.t("Створено папку ") + f.name);
            }));
            names.add(L.t("Додати в папку"));
            acts.add(() -> chooseFolder(e, () -> {
                list.remove(e);
                saveHome();
                showHome();
            }));
        } else {
            names.add(L.t("Винести з папки"));
            acts.add(() -> {
                list.remove(idx);
                home.add(Store.Entry.app(e.comp));
                saveHome();
                showHome();
                say(L.t("Винесено на головний"));
            });
        }
        names.add(L.t("Перемістити вище"));
        acts.add(() -> move(list, idx, -1));
        names.add(L.t("Перемістити нижче"));
        acts.add(() -> move(list, idx, 1));
        names.add(inFolder ? L.t("Прибрати з папки") : L.t("Прибрати з головного"));
        acts.add(() -> {
            list.remove(idx);
            saveHome();
            showHome();
            say(L.t("Прибрано"));
        });
        names.add(L.t("Про програму"));
        acts.add(() -> Apps.info(this, e.comp));
        names.add(L.t("Видалити програму з телефона"));
        acts.add(() -> Apps.uninstall(this, e.comp));
        menu(name, names, acts);
    }

    private void folderMenu(int idx) {
        Store.Entry f = home.get(idx);
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> openFolder(idx));
        names.add(L.t("Перейменувати"));
        acts.add(() -> askText(L.t("Назва папки"), f.name, n -> {
            if (!n.isEmpty()) f.name = n;
            saveHome();
            showHome();
        }));
        names.add(L.t("Перемістити вище"));
        acts.add(() -> move(home, idx, -1));
        names.add(L.t("Перемістити нижче"));
        acts.add(() -> move(home, idx, 1));
        names.add(L.t("Розібрати папку: програми на головний"));
        acts.add(() -> {
            home.remove(idx);
            home.addAll(idx, f.items);
            saveHome();
            showHome();
            say(L.t("Папку розібрано"));
        });
        names.add(L.t("Видалити папку разом з програмами з головного"));
        acts.add(() -> {
            home.remove(idx);
            saveHome();
            showHome();
            say(L.t("Папку прибрано"));
        });
        menu(L.t("Папка: ") + f.name, names, acts);
    }

    /** Вибрати папку (або створити нову) і покласти туди програму. */
    private void chooseFolder(Store.Entry app, Runnable after) {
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
                        f.items.add(Store.Entry.app(app.comp));
                        if (after != null) after.run();
                        saveHome();
                        refresh();
                        say(L.t("Додано в папку ") + f.name);
                    } else {
                        askText(L.t("Назва папки"), "", n -> {
                            Store.Entry f = Store.Entry.folder(n.isEmpty() ? L.t("Папка") : n);
                            f.items.add(Store.Entry.app(app.comp));
                            home.add(f);
                            if (after != null) after.run();
                            saveHome();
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
        if (!Store.onHome(home, a.component)) {
            names.add(L.t("Додати на головний"));
            acts.add(() -> {
                home.add(Store.Entry.app(a.component));
                saveHome();
                say(L.t("Додано на головний"));
            });
        }
        names.add(L.t("Додати в папку"));
        acts.add(() -> chooseFolder(Store.Entry.app(a.component), null));
        names.add(L.t("Про програму"));
        acts.add(() -> Apps.info(this, a.component));
        names.add(L.t("Видалити програму з телефона"));
        acts.add(() -> Apps.uninstall(this, a.component));
        menu(a.label, names, acts);
    }

    // ---------- Віджети ----------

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
            if (tab == T_WIDGETS) updateInfo();
        }
    };

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            Apps.invalidate();
            if (Store.clean(MainActivity.this, home)) saveHome();
            if (tab == T_ALL || tab == T_HOME) refresh();
        }
    };

    // ---------- Перший запуск і вибір програм ----------

    private void firstRun() {
        new AlertDialog.Builder(this)
                .setTitle(L.t("Ласкаво просимо до Ніка Лаунчера"))
                .setMessage(L.t("Виберіть програми для головного екрана. Потім їх можна змінити в налаштуваннях або з меню «Усі програми»."))
                .setPositiveButton(L.t("Вибрати програми"), (d, w) -> chooseApps())
                .setNegativeButton(L.t("Пізніше"), (d, w) -> Cfg.put(this, Cfg.SETUP_DONE, true))
                .setCancelable(false)
                .show();
    }

    /** Які програми на головному: список з позначками. */
    private void chooseApps() {
        List<Apps.App> all = Apps.all(this);
        String[] names = new String[all.size()];
        boolean[] checked = new boolean[all.size()];
        for (int k = 0; k < all.size(); k++) {
            names[k] = all.get(k).label;
            checked[k] = Store.onHome(home, all.get(k).component);
        }
        new AlertDialog.Builder(this)
                .setTitle(L.t("Які програми додати на головний екран?"))
                .setMultiChoiceItems(names, checked, (d, w, on) -> checked[w] = on)
                .setPositiveButton(L.t("Готово"), (d, w) -> {
                    for (int k = 0; k < all.size(); k++) {
                        String comp = all.get(k).component;
                        boolean on = Store.onHome(home, comp);
                        if (checked[k] && !on) home.add(Store.Entry.app(comp));
                        if (!checked[k] && on) removeEverywhere(home, comp);
                    }
                    saveHome();
                    Cfg.put(this, Cfg.SETUP_DONE, true);
                    selectTab(T_HOME, false);
                    say(L.t("Головний екран: ") + L.count(home.size()));
                    askDefaultHome();
                })
                .setNegativeButton(L.t("Скасувати"), (d, w) -> Cfg.put(this, Cfg.SETUP_DONE, true))
                .show();
    }

    private static void removeEverywhere(List<Store.Entry> l, String comp) {
        for (int k = l.size() - 1; k >= 0; k--) {
            Store.Entry e = l.get(k);
            if (e.folder) removeEverywhere(e.items, comp);
            else if (e.comp.equals(comp)) l.remove(k);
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

    private void showSettings() {
        rows.clear();
        List<Row> look = new ArrayList<>();
        look.add(row(L.t("Вибрати програми для головного екрана"), this::chooseApps, null));
        look.add(opt(L.t("Вигляд"), Cfg.grid(this) ? L.t("сітка значків") : L.t("список"), () -> {
            Cfg.put(this, Cfg.VIEW, Cfg.grid(this) ? "list" : "grid");
            showSettings();
        }));
        look.add(opt(L.t("Розмір шрифту"), L.t(FONT_NAMES[Math.max(0, Math.min(2, Cfg.font(this)))]),
                () -> choose(L.t("Розмір шрифту"), L.all(FONT_NAMES), Cfg.font(this), w -> Cfg.put(this, Cfg.FONT, w))));
        look.add(opt(L.t("Фон"), L.t(BG_NAMES[indexOf(BG_KEYS, Cfg.p(this).getString(Cfg.BG, "carpathians"))]),
                () -> choose(L.t("Фон"), L.all(BG_NAMES), indexOf(BG_KEYS, Cfg.p(this).getString(Cfg.BG, "carpathians")), w -> {
                    Cfg.put(this, Cfg.BG, BG_KEYS[w]);
                    applyBackground();
                })));
        look.add(row(L.t("Зробити Ніка Лаунчер головним екраном") + (isDefaultHome() ? L.t(": вже так") : ""), this::openHomeSettings, null));
        look.add(opt(L.t("Блокувати екран повторним натисканням на головній"), yesNo(Cfg.lockHome(this)), () -> {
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
        group("look", L.t("Головний екран"), look);

        List<Row> w = new ArrayList<>();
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
        List<Store.Contact> list = Store.contacts(this);
        for (int k = 0; k < list.size(); k++) {
            final int idx = k;
            cs.add(row(Dial.label(this, list.get(k)), () -> contactMenu(idx), () -> contactMenu(idx)));
        }
        group("contacts", L.t("Швидкі контакти"), cs);

        List<Row> keys = new ArrayList<>();
        keys.add(toggleRow(L.t("Швидкий набір утриманням цифр"), Cfg.QUICK_KEYS, false,
                L.t("Утримання цифри 1–9 дзвонить швидкому контакту, якому призначено цю цифру.")));
        group("keys", L.t("Клавіші"), keys);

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
        showList(L.t("Налаштування"), false);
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
        EditText e = new EditText(this);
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

    private void addContact() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_PICK_CONTACT);
        } catch (Exception e) {
            say(L.t("Не вдалося відкрити контакти."));
        }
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
        chooseAction(sc, true);
    }

    private void chooseAction(Store.Contact sc, boolean isNew) {
        choose(L.t("Що робити з контактом ") + sc.name + "?", L.all(Dial.ACTION_NAMES), Math.max(0, indexOf(Dial.ACTIONS, sc.action)), w -> {
            sc.action = Dial.ACTIONS[w];
            if (Dial.needsContacts(sc.action) && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 43);
            }
            if ("call".equals(sc.action)) {
                if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE}, 44);
                }
                main.postDelayed(() -> chooseSim(sc, isNew), 300);
            } else {
                saveContact(sc, isNew);
            }
        });
    }

    private void chooseSim(Store.Contact sc, boolean isNew) {
        List<android.telecom.PhoneAccountHandle> sims = Dial.sims(this);
        List<String> names = new ArrayList<>();
        names.add(L.t("Питати щоразу"));
        int n = Math.max(2, sims.size());
        for (int k = 0; k < n; k++) names.add(k < sims.size() ? Dial.simName(this, sims.get(k), k) : "SIM " + (k + 1));
        int cur = "ask".equals(sc.sim) ? 0 : Integer.parseInt(sc.sim) + 1;
        choose(L.t("З якої SIM-картки дзвонити?"), names.toArray(new String[0]), cur, w -> {
            sc.sim = w == 0 ? "ask" : String.valueOf(w - 1);
            saveContact(sc, isNew);
        });
    }

    private void saveContact(Store.Contact sc, boolean isNew) {
        List<Store.Contact> l = Store.contacts(this);
        if (isNew) l.add(sc);
        else {
            for (int k = 0; k < l.size(); k++) {
                if (l.get(k).name.equals(editingName)) {
                    l.set(k, sc);
                    break;
                }
            }
        }
        Store.saveContacts(this, l);
        say(L.t("Збережено: ") + Dial.label(this, sc));
        refresh();
    }

    private String editingName = "";

    private void contactMenu(int idx) {
        List<Store.Contact> l = Store.contacts(this);
        if (idx >= l.size()) return;
        Store.Contact c = l.get(idx);
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Виконати"));
        acts.add(() -> Dial.run(this, c, this::say));
        names.add(L.t("Що робити: ") + Dial.actionName(c.action));
        acts.add(() -> {
            editingName = c.name;
            chooseAction(c, false);
        });
        if ("call".equals(c.action)) {
            names.add(L.t("SIM-картка"));
            acts.add(() -> {
                editingName = c.name;
                chooseSim(c, false);
            });
        }
        names.add(L.t("Клавіша швидкого набору: ") + (c.key > 0 ? String.valueOf(c.key) : L.t("немає")));
        acts.add(() -> {
            String[] keys = {L.t("Немає"), "1", "2", "3", "4", "5", "6", "7", "8", "9"};
            choose(L.t("Клавіша швидкого набору"), keys, c.key, w -> {
                for (Store.Contact o : l) if (o.key == w && w > 0) o.key = 0;
                c.key = w;
                Store.saveContacts(this, l);
                if (w > 0 && !Cfg.on(this, Cfg.QUICK_KEYS, false)) say(L.t("Увімкніть «Швидкий набір утриманням цифр» у розділі «Клавіші»."));
            });
        });
        names.add(L.t("Перейменувати"));
        acts.add(() -> askText(L.t("Ім'я"), c.name, n -> {
            if (!n.isEmpty()) c.name = n;
            Store.saveContacts(this, l);
            refresh();
        }));
        names.add(L.t("Перемістити вище"));
        acts.add(() -> {
            if (idx > 0) {
                l.add(idx - 1, l.remove(idx));
                Store.saveContacts(this, l);
                refresh();
            }
        });
        names.add(L.t("Перемістити нижче"));
        acts.add(() -> {
            if (idx < l.size() - 1) {
                l.add(idx + 1, l.remove(idx));
                Store.saveContacts(this, l);
                refresh();
            }
        });
        names.add(L.t("Прибрати"));
        acts.add(() -> {
            l.remove(idx);
            Store.saveContacts(this, l);
            refresh();
            say(L.t("Прибрано"));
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
        say(L.t("Віджет додано на сторінку «Віджети»"));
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

    @Override
    protected void onStart() {
        super.onStart();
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
        if (tab == T_WIDGETS) updateInfo();
    }

    @Override
    protected void onStop() {
        super.onStop();
        try {
            host.stopListening();
        } catch (Exception ignored) { }
        try {
            unregisterReceiver(tick);
            unregisterReceiver(packages);
        } catch (Exception ignored) { }
        Announce.view = null;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra("install_update", false)) {
            Updater.check(this, true, this::say);
            return;
        }
        if (isSettingsShortcut(intent)) {
            selectTab(T_SET, true);
            return;
        }
        // Кнопка «Додому» (чи скидання виклику) в лаунчері — на головну сторінку; якщо вже на головній — блокування.
        if (intent != null && Intent.ACTION_MAIN.equals(intent.getAction())) {
            if (tab != T_HOME || folder >= 0) selectTab(T_HOME, false);
            else if (resumed && Cfg.lockHome(this)) lockScreen();
        }
    }

    private boolean resumed = false;

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    private boolean isSettingsShortcut(Intent i) {
        return i != null && i.getComponent() != null && i.getComponent().getClassName().endsWith(".SettingsShortcut");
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
        if (tab == T_WIDGETS) showWidgets();
    }

    @Override
    public void onBackPressed() {
        if (tab == T_HOME && folder >= 0) {
            folder = -1;
            showHome();
            say(L.t("Головна"));
            return;
        }
        if (tab != T_HOME) selectTab(T_HOME, true);
        // На головній «Назад» нічого не робить: це головний екран.
    }

    // ---------- Клавіші: швидкий набір ----------

    private boolean quickDone;

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (Cfg.on(this, Cfg.QUICK_KEYS, false) && code >= KeyEvent.KEYCODE_1 && code <= KeyEvent.KEYCODE_9
                && getCurrentFocus() != searchEdit) {
            int digit = code - KeyEvent.KEYCODE_0;
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) quickDone = false;
                else if (!quickDone && e.getEventTime() - e.getDownTime() >= 700) {
                    quickDone = true;
                    for (Store.Contact c : Store.contacts(this)) {
                        if (c.key == digit) {
                            Dial.run(this, c, this::say);
                            return true;
                        }
                    }
                    say(L.t("На цю цифру немає швидкого контакту"));
                }
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_UP) {
                // Коротке натискання цифри — набір номера, як у звичайному лаунчері.
                if (!quickDone) start(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + digit)));
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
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
