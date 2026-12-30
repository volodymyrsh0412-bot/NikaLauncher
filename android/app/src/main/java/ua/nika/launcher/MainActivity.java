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
import android.content.pm.LauncherApps;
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
    static final int HOST_ID = 1024;
    private static final int REQ_SHORTCUT = 51, REQ_ICON = 52, REQ_SAVE = 53, REQ_LOAD = 54;
    private static final int REQ_PICK_CONTACT = 31, REQ_PICK_WIDGET = 32, REQ_CONF_WIDGET = 33, REQ_BIND_DESK = 34, REQ_CONF_DESK = 35;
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
    /** Збірка 25: робочий стіл з вибраними рядами або з віджетами. */
    private Board.Scroll desk;
    private Board board;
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
        /** Що читати замість тексту; порожнє місце; місце, куди ставимо; сам ярлик і де він лежить. */
        String desc;
        boolean gap, target;
        Store.Entry entry;
        List<Store.Entry> list;
        int place;
        /** Клітинка і розмір на новому столі; -1 — ще не розставлено. */
        int cell = -1, w = 1, h = 1;
    }

    // ---------- Створення ----------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        L.init(this);
        awm = AppWidgetManager.getInstance(this);
        host = new DeskHost(this, HOST_ID);
        buildUi();
        pages = Store.pages(this);
        last = state();
        emptyTrash();
        watchShortcuts();
        if (!Cfg.p(this).getString(IconPack.PREF, "").isEmpty()) loadPack();
        final java.util.Set<String> icons = Store.icons(pages);
        icons.addAll(Store.icons(java.util.Collections.singletonList(Cfg.dock(this))));
        if (undo.isEmpty()) new Thread(() -> Shorts.cleanIcons(this, icons)).start();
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

    private FrameLayout root;

    private void buildUi() {
        root = new FrameLayout(this);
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
        middle.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> measured(r - l, b - t));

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
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                return position < rows.size() && !rows.get(position).gap;
            }

            @Override
            public View getView(int position, View convert, ViewGroup parent) {
                TextView t = convert instanceof TextView ? (TextView) convert : new TextView(MainActivity.this);
                bind(t, getItem(position), parent instanceof GridView, null, parent.getWidth());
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
                    if (!scrolled().canScrollVertically(1) && mv == null) {
                        String a = Extra.gesture(MainActivity.this, Extra.G_UP);
                        Journal.add(MainActivity.this, "змах угору: " + a);
                        act(a);
                        return true;
                    }
                } else if (dy > dp(100) && Math.abs(vy) > Math.abs(vx) * 1.5f) {
                    String a = Extra.gesture(MainActivity.this, Extra.G_DOWN);
                    if (!scrolled().canScrollVertically(-1) && mv == null && !"none".equals(a)) {
                        act(a);
                        return true;
                    }
                } else if (Math.abs(dx) > dp(100) && Math.abs(vx) > Math.abs(vy) * 1.5f) {
                    goPage(page + (dx < 0 ? 1 : -1), true);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                String a = Extra.gesture(MainActivity.this, Extra.G_DOUBLE);
                if ("none".equals(a) || !emptyAt(e)) return false;
                act(a);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (emptyAt(e)) pageMenu(page, desk.getVisibility() == View.VISIBLE ? board.cell(e.getX(), e.getY() + desk.getScrollY()) : -1);
            }
        });
        View.OnTouchListener touch = (v, e) -> {
            gd.onTouchEvent(e);
            return false;
        };
        listView.setOnTouchListener(touch);
        gridView.setOnTouchListener(touch);

        desk = new Board.Scroll(this);
        board = desk.board;
        desk.gestures = gd;
        desk.size = this::deskSize;
        desk.setVisibility(View.GONE);

        widgetScroll = new ScrollView(this);
        widgetBox = new LinearLayout(this);
        widgetBox.setOrientation(LinearLayout.VERTICAL);
        widgetScroll.addView(widgetBox);

        middle.addView(listView, new FrameLayout.LayoutParams(-1, -1));
        middle.addView(gridView, new FrameLayout.LayoutParams(-1, -1));
        middle.addView(desk, new FrameLayout.LayoutParams(-1, -1));
        middle.addView(widgetScroll, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        Announce.view = listView;
    }

    /** Рядок списку або клітинка: look — вигляд клітинки нового столу, null — як раніше. */
    private void bind(TextView t, Row r, boolean grid, Grid.Look look, int width) {
        int lines = grid ? Cfg.lines(this) : 2;
        boolean small = grid && Cfg.on(this, Cfg.COMPACT, false) || look != null;
        if (look != null) lines = look.lines;
        Drawable icon = null;
        if (r != null && r.entry != null) icon = iconOf(r.entry);
        else if (r != null && !r.comp.isEmpty()) icon = Apps.icon(this, r.comp);
        else if (r != null && r.folder) icon = getDrawable(R.drawable.ic_folder);
        else if (r != null && r.contact) icon = getDrawable(R.drawable.ic_contact);
        // Назву, якої не видно, екранний читач однаково читає.
        boolean bare = grid && lines == 0 && icon != null;
        t.setText(r == null || bare ? "" : r.text);
        t.setContentDescription(r == null ? null : bare && r.desc == null ? r.text : r.desc);
        t.setImportantForAccessibility(r != null && r.gap ? View.IMPORTANT_FOR_ACCESSIBILITY_NO : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        t.setAccessibilityDelegate(r != null && r.list != null && mv == null ? new RowActions(r) : null);
        t.setMaxLines(look != null && icon == null ? 3 : grid && icon != null && lines == 1 ? 1 : small ? 2 : 100);
        t.setEllipsize(small || grid && lines == 1 ? android.text.TextUtils.TruncateAt.END : null);
        t.setShadowLayer(small ? 4 : 0, 0, 1, Color.BLACK);
        t.setTextColor(r != null && r.group ? YELLOW : Color.WHITE);
        if (look != null) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, look.text);
        else t.setTextSize(r != null && r.group ? textSize() + 1 : small ? textSize() - 5 : textSize());
        t.setTypeface(null, r != null && r.group ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        int s = look != null ? look.icon : grid ? iconSize(small, width) : dp(36);
        // У «звичайному» вигляді ряди однаково високі: значок і рядки назви.
        t.setMinHeight(look != null ? 0 : small && mode == M_HOME ? s + dp(80) - dp(52) + (int) (1.2f * lines * t.getTextSize()) : dp(52));
        t.setGravity(grid ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        if (look != null) t.setPadding(dp(2), dp(2), dp(2), dp(2));
        else t.setPadding(dp(r != null && r.child ? 28 : small ? 3 : 12), dp(8), dp(small ? 3 : 12), dp(8));
        if (icon != null) {
            icon = icon.getConstantState() != null ? icon.getConstantState().newDrawable().mutate() : icon;
            icon.setBounds(0, 0, s, s);
            if (grid) t.setCompoundDrawables(null, icon, null, null);
            else t.setCompoundDrawables(icon, null, null, null);
            t.setCompoundDrawablePadding(look != null ? dp(lines == 0 ? 0 : 2) : dp(small ? 4 : 10));
        } else {
            t.setCompoundDrawables(null, null, null, null);
        }
    }

    private static final int[] ICON_DP = {0, 36, 48, 60};

    private int iconSize(boolean small, int width) {
        int k = Cfg.icons(this), s = dp(k == 0 ? small ? 52 : 48 : ICON_DP[k]);
        return k == 0 || width <= 0 ? s : Math.min(s, Math.max(dp(24), width / Math.max(1, gridView.getNumColumns()) - dp(6)));
    }

    private StateListDrawable selector() {
        StateListDrawable sel = new StateListDrawable();
        sel.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(BLUE_DARK));
        sel.addState(new int[]{android.R.attr.state_focused}, new android.graphics.drawable.ColorDrawable(BLUE));
        return sel;
    }

    /** Дії ярлика для читача екрана: перемістити, друга дія, прибрати — без відкривання меню. */
    private final class RowActions extends View.AccessibilityDelegate {
        private final Row r;

        RowActions(Row r) {
            this.r = r;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(host, i);
            if (r.entry.second != null && !label(r.entry.second).isEmpty()) {
                i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.act_second, label(r.entry.second)));
            }
            if (!locked()) i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.act_move, L.t("Перемістити")));
        }

        @Override
        public boolean performAccessibilityAction(View host, int action, Bundle args) {
            if (action == R.id.act_second && r.entry.second != null) {
                open(r.entry.second);
                return true;
            }
            if (action == R.id.act_move && !locked()) {
                startMove(r.entry, r.list, false);
                return true;
            }
            return super.performAccessibilityAction(host, action, args);
        }
    }

    private static final String[] BG_KEYS = {"none", "wheat", "carpathians", "flag", "wallpaper"};
    private static final String[] BG_NAMES = {"Без фону", "Пшеничне поле", "Карпати", "Прапор з тризубом", "Шпалери телефона"};

    private void applyBackground() {
        String b = Cfg.p(this).getString(Cfg.BG, "carpathians");
        boolean wall = "wallpaper".equals(b);
        if (wall) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(wall ? Color.TRANSPARENT : BG));
        root.setBackgroundColor(wall ? Color.argb(90, 0, 0, 0) : BG);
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
        mv = null;
        allGroup = null;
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
    /** Ярлики, які зараз на панелі: ті самі об'єкти, що в кнопках. */
    private List<Store.Entry> dockNow;
    static final int DOCK_MAX = 10;

    private void buildDock() {
        boolean on = mode == M_HOME && Cfg.dockOn(this);
        dockScroll.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) return;
        dockRow.removeAllViews();
        List<Store.Entry> dock = Cfg.dock(this);
        int w = getResources().getDisplayMetrics().widthPixels / Cfg.dockVisible(this);
        dockNow = dock;
        boolean target = mv != null && !mv.e.folder && !mv.e.widget;
        for (int k = 0; k < dock.size(); k++) {
            final Store.Entry e = dock.get(k);
            final int idx = k;
            String label = label(e);
            if (label.isEmpty()) continue;
            Button b = button(badge(e, label, false), v -> {
                if (target) dropDock(idx);
                else if (mv == null) open(e);
            });
            b.setTag(e);
            b.setTextSize(11);
            b.setMaxLines(2);
            b.setPadding(dp(2), dp(4), dp(2), dp(4));
            Drawable ic = copy(iconOf(e));
            if (ic != null) {
                ic.setBounds(0, 0, dp(36), dp(36));
                b.setCompoundDrawables(null, ic, null, null);
                b.setCompoundDrawableTintList(null);
            }
            b.setContentDescription(target ? L.t("На панель, перед ") + label : badge(e, label, true));
            b.setOnLongClickListener(v -> {
                if (mv == null) entryMenu(dock, e, W_DOCK);
                return true;
            });
            dockRow.addView(b, new LinearLayout.LayoutParams(w, -2));
        }
        if (dock.size() < DOCK_MAX || target) {
            Button add = button(target ? L.t("На панель, у кінець") : L.t("Додати на панель"), v -> {
                if (target) dropDock(Integer.MAX_VALUE);
                else if (mv == null) dockPick();
            });
            add.setTextSize(11);
            add.setMaxLines(2);
            if (target || !locked()) dockRow.addView(add, new LinearLayout.LayoutParams(w, -2));
        }
    }

    private static Drawable copy(Drawable d) {
        return d == null ? null : d.getConstantState() != null ? d.getConstantState().newDrawable().mutate() : d;
    }

    private static boolean dockHas(List<Store.Entry> dock, String comp) {
        for (Store.Entry e : dock) if (e.isApp() && e.comp.equals(comp)) return true;
        return false;
    }

    private void saveDock(List<Store.Entry> l) {
        Cfg.setDock(this, l);
        changed();
        buildDock();
    }

    /** Вибрати програму і додати на панель. */
    private void dockPick() {
        List<Store.Entry> dock = Cfg.dock(this);
        List<Apps.App> list = new ArrayList<>();
        for (Apps.App a : Apps.all(this)) if (!dockHas(dock, a.component)) list.add(a);
        pickApp(L.t("Додати на панель"), list, a -> {
            List<Store.Entry> l = Cfg.dock(this);
            if (l.size() < DOCK_MAX) l.add(Store.Entry.app(a.component));
            saveDock(l);
            say(L.t("На панелі: ") + a.label);
        });
    }

    private interface GotApp {
        void got(Apps.App a);
    }

    private void pickApp(String title, List<Apps.App> list, GotApp g) {
        String[] names = new String[list.size()];
        for (int k = 0; k < names.length; k++) names[k] = list.get(k).label;
        new AlertDialog.Builder(this).setTitle(title).setItems(names, (d, w) -> g.got(list.get(w)))
                .setNegativeButton(L.t("Скасувати"), null).show();
    }

    /** Додати на панель з меню ярлика. */
    private void dockAdd(Store.Entry e) {
        List<Store.Entry> l = Cfg.dock(this);
        if (e.isApp() && dockHas(l, e.comp)) {
            say(L.t("Вже на панелі"));
            return;
        }
        if (l.size() >= DOCK_MAX) {
            say(L.t("На панелі вже 10 ярликів"));
            return;
        }
        l.add(e.copy());
        Cfg.put(this, Cfg.DOCK_ON, true);
        saveDock(l);
        say(L.t("Додано на панель знизу"));
    }

    private void dockMove(Store.Entry e, int d) {
        List<Store.Entry> l = Cfg.dock(this);
        int idx = dockIndex(l, e), to = idx + d;
        if (idx < 0 || to < 0 || to >= l.size()) return;
        java.util.Collections.swap(l, idx, to);
        saveDock(l);
        say(L.t("Позиція ") + (to + 1) + L.t(" з ") + l.size());
        focusDock(to);
    }

    private void focusDock(int k) {
        main.postDelayed(() -> {
            if (k >= 0 && k < dockRow.getChildCount()) {
                dockScroll.smoothScrollTo(dockRow.getChildAt(k).getLeft(), 0);
                dockRow.getChildAt(k).performAccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }
        }, 250);
    }

    /** Той самий ярлик у щойно прочитаній панелі. */
    private static int dockIndex(List<Store.Entry> l, Store.Entry e) {
        for (int k = 0; k < l.size(); k++) if (l.get(k).same(e)) return k;
        return -1;
    }

    private void showList(String title, boolean allowGrid) {
        heading.setText(title);
        boolean grid = allowGrid && Cfg.grid(this);
        if (grid) gridView.setNumColumns(cols());
        listView.setVisibility(grid ? View.GONE : View.VISIBLE);
        gridView.setVisibility(grid ? View.VISIBLE : View.GONE);
        widgetScroll.setVisibility(View.GONE);
        desk.setVisibility(View.GONE);
        board.removeAllViews();
        adapter.notifyDataSetChanged();
    }

    private Row row(String text, Runnable click, Runnable longClick) {
        Row r = new Row();
        r.text = text;
        r.click = click;
        r.longClick = longClick;
        return r;
    }

    // ---------- Ярлик: назва, значок, відкрити ----------

    /** Назва; порожньо — програми на телефоні ще (або вже) немає. */
    private String label(Store.Entry e) {
        if (e.gap) return "";
        if (e.folder || e.widget) return e.name;
        if (e.isContact()) {
            Store.Contact c = Store.contact(this, e.contact);
            return c == null ? "" : e.label.isEmpty() ? c.name : e.label;
        }
        if (e.shortcut) return e.label.isEmpty() ? e.name : e.label;
        String n = Apps.label(this, e.comp);
        return n.isEmpty() || e.label.isEmpty() ? n : e.label;
    }

    private Drawable iconOf(Store.Entry e) {
        Drawable own = Shorts.icon(this, e.icon);
        if (own != null) return own;
        if (e.folder) return getDrawable(R.drawable.ic_folder);
        if (e.isContact()) return getDrawable(R.drawable.ic_contact);
        if (e.isApp()) return Apps.icon(this, e.comp);
        return e.shortcut ? getDrawable(R.drawable.ic_launcher_apps) : null;
    }

    private int badgeOf(Store.Entry e) {
        if (e.isApp()) return Badges.of(this, Apps.pkg(e.comp));
        int n = 0;
        if (e.folder) for (Store.Entry x : e.items) n += badgeOf(x);
        return n;
    }

    /** Назва з лічильником: для читання «Viber, нових 3», на екрані «Viber (3)». */
    private String badge(Store.Entry e, String label, boolean speak) {
        int n = badgeOf(e);
        return n <= 0 ? label : speak ? label + L.t(", нових ") + n : label + " (" + n + ")";
    }

    private void open(Store.Entry e) {
        if (e.folder) {
            int k = cur().indexOf(e);
            if (k >= 0) openFolder(k);
        } else if (e.isContact()) {
            Store.Contact c = Store.contact(this, e.contact);
            if (c != null) Dial.run(this, c, this::say);
        } else if (e.shortcut) {
            String why = Shorts.off(this, e);
            if (why != null) say(why);
            else if (!Shorts.launch(this, e)) say(L.t("Ярлик не відкрився. Можливо, програму видалено або Ніка Лаунчер не головний екран."));
        } else {
            Apps.launch(this, e.comp);
        }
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

    private boolean locked() {
        return Cfg.on(this, Cfg.LOCK_DESK, false);
    }

    /** Порожні місця можливі лише в сітці. */
    private boolean free() {
        return Cfg.grid(this) && Cfg.on(this, Cfg.FREE, false);
    }

    /** Скільки справжніх ярликів (без порожніх місць). */
    private static int real(List<Store.Entry> l) {
        int n = 0;
        for (Store.Entry e : l) if (!e.gap) n++;
        return n + Store.widgets(l).size();
    }

    // ---------- «Повернути»: останні десять змін розкладки ----------

    private static final java.util.ArrayDeque<String[]> undo = new java.util.ArrayDeque<>();
    private static String[] last;
    private static long pushedAt = 0;

    private String[] state() {
        return new String[]{Store.toJson(pages), Cfg.p(this).getString(Cfg.DOCK, ""), String.valueOf(Cfg.cols(this)), String.valueOf(Cfg.rows(this))};
    }

    /** Запам'ятати, як було до цієї зміни. */
    private void changed() {
        String[] now = state();
        if (last != null && !java.util.Arrays.equals(last, now)) {
            long t = SystemClock.elapsedRealtime();
            // Одна дія може записати і екрани, і панель: це одна зміна.
            if (t - pushedAt > 500 || undo.isEmpty()) undo.push(last);
            pushedAt = t;
            while (undo.size() > 10) undo.removeLast();
        }
        last = now;
    }

    private void undoLast() {
        if (undo.isEmpty()) {
            say(L.t("Немає чого повертати"));
            return;
        }
        String[] s = undo.pop();
        pages = Store.fromJson(s[0]);
        Cfg.put(this, Cfg.DOCK, s[1]);
        Cfg.put(this, Cfg.COLS, Integer.parseInt(s[2]));
        Cfg.put(this, Cfg.ROWS, Integer.parseInt(s[3]));
        Store.savePages(this, pages);
        last = state();
        syncShorts(null);
        folder = -1;
        if (page >= pages.size()) page = pages.size() - 1;
        refresh();
        say(L.t("Повернуто, як було"));
    }

    private void savePages() {
        for (List<Store.Entry> l : pages) Store.trim(l);
        Store.savePages(this, pages);
        changed();
    }

    /** Кнопки екранів унизу; поточний — жовтий і «вибрано». */
    private void buildPageButtons() {
        pagesRow.removeAllViews();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        if (mv != null) pagesRow.addView(button(L.t("Скасувати переміщення"), v -> cancelMove()), lp);
        for (int k = 0; k < pages.size(); k++) {
            final int idx = k;
            Button b = button(pageName(k), v -> goPage(idx, true));
            b.setTextSize(13);
            style(b, k == page);
            b.setContentDescription(pageName(k) + (k == page ? L.t(", вибрано") : ""));
            b.setOnLongClickListener(v -> {
                if (mv == null) pageMenu(idx);
                return true;
            });
            pagesRow.addView(b, lp);
        }
        if (mv != null) pagesRow.addView(button(L.t("Новий екран"), v -> {
            pages.add(new Store.Page());
            page = pages.size() - 1;
            refresh();
            say(pageName(page));
        }), lp);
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
        if (speak) say(pageName(k) + " " + L.t("з") + " " + pages.size() + ", " + L.count(real(cur())));
    }

    private void addPage() {
        pages.add(new Store.Page());
        savePages();
        goPage(pages.size() - 1, false);
        say(L.t("Додано") + " " + pageName(pages.size() - 1));
    }

    private void removePage(int k) {
        if (pages.size() <= 1) {
            say(L.t("Це єдиний екран, його не можна видалити"));
            return;
        }
        int before = pages.size();
        List<Store.Entry> gone = pages.remove(k);
        int to = Math.max(0, k - 1);
        for (Store.Entry e : gone) if (!e.gap) put(pages.get(to), e);
        for (Store.Entry e : Store.widgets(gone)) {
            // Своє місце на іншому екрані віджет знайде сам.
            List<Integer> s = Grid.spots(pages.get(to), null, e.w, e.h, cols(), limit(to), free());
            if (!s.isEmpty()) Grid.put(pages.get(to), e, s.get(0), e.w, e.h, cols(), limit(to), free());
            else {
                e.x = -1;
                Store.widgets(pages.get(to)).add(e);
            }
        }
        commit(() -> {
            Widgets.pageRemoved(this, k, before);
            page = to;
            refresh();
            say(L.t("Екран видалено") + (real(gone) == 0 ? "" : ", " + L.t("ярлики перенесено на") + " " + pageName(to)));
        });
    }

    /** Меню кнопки екрана (і довгого дотику до порожнього місця). */
    private void pageMenu(int k) {
        pageMenu(k, -1);
    }

    /** cell — клітинка, на якій довго тримали палець, або -1. */
    private void pageMenu(int k, int cell) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> goPage(k, true));
        if (!undo.isEmpty()) {
            names.add(L.t("Повернути останню зміну"));
            acts.add(this::undoLast);
        }
        if (!locked()) {
            names.add(L.t("Додати на цей екран"));
            acts.add(() -> {
                if (page != k) goPage(k, false);
                addMenu();
            });
            names.add(L.t("Додати віджет сюди"));
            acts.add(() -> {
                if (page != k || mode != M_HOME || folder >= 0) goPage(k, false);
                addWidget(cell);
            });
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
        }
        names.add(locked() ? L.t("Відімкнути розкладку") : L.t("Замкнути розкладку, щоб нічого не зсунути"));
        acts.add(this::flipLock);
        names.add(L.t("Шторка сповіщень"));
        acts.add(() -> act("shade"));
        names.add(L.t("Заблокувати екран"));
        acts.add(() -> act("lock"));
        names.add(L.t("Голосовий помічник"));
        acts.add(() -> act("assist"));
        names.add(L.t("Налаштування Ніка Лаунчера"));
        acts.add(() -> setMode(M_SET, true));
        menu(pageName(k), names, acts);
    }

    private void flipLock() {
        Cfg.put(this, Cfg.LOCK_DESK, !locked());
        refresh();
        say(locked() ? L.t("Розкладку замкнено: ярлики не можна перемістити чи прибрати") : L.t("Розкладку відімкнено"));
    }

    private void addMenu() {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Програми"));
        acts.add(this::chooseApps);
        names.add(L.t("Ярлик іншої програми: Tasker, чати, сайти"));
        acts.add(() -> pickShortcut(e -> addShortcut(e)));
        names.add(L.t("Швидкий контакт"));
        acts.add(this::addContact);
        names.add(L.t("Порожню папку"));
        acts.add(() -> askText(L.t("Назва папки"), "", n -> {
            Store.Entry f = Store.Entry.folder(n.isEmpty() ? L.t("Папка") : n);
            put(cur(), f);
            commit(() -> {
                refresh();
                show(f);
                say(L.t("Створено папку ") + f.name);
            });
        }));
        menu(L.t("Додати на цей екран"), names, acts);
    }

    private void addShortcut(Store.Entry e) {
        if (mode != M_HOME) mode = M_HOME;
        folder = -1;
        put(cur(), e);
        commit(() -> {
            refresh();
            show(e);
            say(L.t("Ярлик додано: ") + label(e) + ". " + where(e));
        });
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
        for (int k = 0; k < pages.size(); k++) names[k] = pageName(k) + ", " + L.count(real(pages.get(k)));
        names[pages.size()] = L.t("Новий екран");
        if (pages.size() == 1 && !Cfg.desk(this)) {
            p.pick(0);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(names, (d, w) -> {
                    if (w == pages.size()) {
                        pages.add(new Store.Page());
                        savePages();
                    }
                    p.pick(w);
                })
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    /** Версія 3: «Усі програми на робочих столах» — програми, яких ще немає на жодному екрані, додаються самі. */
    private void syncDesk() {
        boolean was = false, rowed = Cfg.grid(this) && Cfg.rows(this) != 0;
        List<String> news = new ArrayList<>();
        for (List<Store.Entry> l : pages) if (Store.clean(this, l, free())) was = true;
        if (Cfg.desk(this)) {
            java.util.Set<String> hid = Extra.hidden(this);
            for (Apps.App a : Apps.all(this)) {
                if (hid.contains(a.component) || Store.onAnyPage(pages, a.component)) continue;
                List<Store.Entry> end = pages.get(pages.size() - 1);
                if (rowed) {
                    // Збірка 25: на перший екран, де є місце.
                    int to = 0;
                    while (to < pages.size() && !Grid.hasRoom(pages.get(to), cols(), limit(to), free())) to++;
                    if (to == pages.size()) pages.add(new Store.Page());
                    end = pages.get(to);
                    news.add(a.label + ": " + pageName(to));
                } else if (end.size() >= PAGE_FILL) {
                    end = new Store.Page();
                    pages.add(end);
                }
                put(end, Store.Entry.app(a.component));
                was = true;
            }
        }
        if (was) {
            // Це зробив телефон (програму видалено чи встановлено), а не людина: у «Повернути» не пишемо.
            Store.savePages(this, pages);
            last = state();
        }
        if (!news.isEmpty() && news.size() <= 3) say(android.text.TextUtils.join(", ", news));
    }

    // ---------- Робочий стіл ----------

    private static final int W_PAGE = 0, W_FOLDER = 1, W_DOCK = 2;

    /** Поставити на перше вільне місце екрана або в кінець. */
    private void put(List<Store.Entry> l, Store.Entry e) {
        if (free()) {
            for (int k = 0; k < l.size(); k++) {
                if (l.get(k).gap) {
                    l.set(k, e);
                    return;
                }
            }
        }
        l.add(e);
    }

    /** Забрати ярлик; у вигляді з вільними місцями інші лишаються там, де були. */
    private void take(List<Store.Entry> l, Store.Entry e) {
        int k = l.indexOf(e);
        if (k < 0) return;
        if (free() && isPage(l)) l.set(k, Store.Entry.gap());
        else l.remove(k);
    }

    private boolean isPage(List<Store.Entry> l) {
        for (List<Store.Entry> p : pages) if (p == l) return true;
        return false;
    }

    private Row entryRow(List<Store.Entry> list, Store.Entry e, int place) {
        String n = label(e);
        String t = e.folder ? L.t("Папка: ") + n + ", " + L.count(e.items.size()) : n;
        Row r = row(badge(e, t, false), () -> open(e), () -> entryMenu(list, e, place));
        r.desc = badge(e, t, true);
        r.entry = e;
        r.list = list;
        r.place = place;
        return r;
    }

    private void showHome() {
        syncDesk();
        rows.clear();
        List<Store.Entry> home = cur();
        if (mv != null) {
            showTargets(home);
            return;
        }
        if (folder >= 0 && folder < home.size() && home.get(folder).folder) {
            Store.Entry f = home.get(folder);
            // Версія 6: прямо в папці — додати програму і перейменувати папку.
            if (!locked()) {
                rows.add(row(L.t("Додати застосунок"), () -> addToFolder(f), null));
                rows.add(row(L.t("Перейменувати папку"), () -> askText(L.t("Назва папки"), f.name, n -> {
                    if (!n.isEmpty()) f.name = n;
                    savePages();
                    refresh();
                    say(L.t("Папка: ") + f.name);
                }), null));
            }
            for (Store.Entry e : f.items) if (!label(e).isEmpty()) rows.add(entryRow(f.items, e, W_FOLDER));
            if (f.items.isEmpty()) rows.add(row(L.t("Папка порожня"), null, null));
            showList(L.t("Папка: ") + f.name, true);
            return;
        }
        folder = -1;
        if (onBoard()) {
            showBoard(home);
            return;
        }
        boolean fr = free();
        for (Store.Entry e : home) {
            if (label(e).isEmpty()) {
                if (fr) {
                    Row r = row("", null, null);
                    r.gap = true;
                    rows.add(r);
                }
            } else rows.add(entryRow(home, e, W_PAGE));
        }
        if (real(home) == 0) {
            rows.clear();
            rows.add(row(page == 0 && pages.size() == 1
                    ? L.t("Тут поки порожньо. Натисніть, щоб вибрати програми.")
                    : L.t("Екран порожній. Натисніть, щоб вибрати програми."), this::chooseApps, null));
        }
        buildPageButtons();
        showList(pageName(page) + " " + L.t("з") + " " + pages.size(), true);
    }

    // ---------- Збірка 25: сітка з вибраною кількістю рядів ----------

    private static final String[] ICON_NAMES = {"автоматично", "менші", "звичайні", "більші"};
    private static final String[] LINE_NAMES = {"дві стрічки", "одна стрічка", "не показувати"};

    /** Чи малює цей екран нова розкладка. Без вибраних рядів і без віджетів усе працює, як раніше. */
    private boolean onBoard() {
        return mode == M_HOME && folder < 0 && (mv != null && mv.e.widget || Cfg.grid(this) && Cfg.rows(this) != 0 || !Store.widgets(cur()).isEmpty());
    }

    private View scrolled() {
        return desk.getVisibility() == View.VISIBLE ? desk : view();
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    /** Справжнє вільне місце на кожному екрані, коли телефон тримають прямо. */
    private final java.util.Map<Integer, Integer> heights = new java.util.HashMap<>();

    private boolean upright() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        return m.heightPixels >= m.widthPixels;
    }

    private void measured(int w, int h) {
        if (w <= 0 || h <= 0 || mode != M_HOME || folder >= 0 || !upright()) return;
        Integer was = heights.put(page, h);
        if (was != null && was == h && w == Cfg.p(this).getInt("last_grid_w", 0)) return;
        Cfg.p(this).edit().putInt("last_grid_w", w).putInt("last_grid_h", java.util.Collections.min(heights.values())).apply();
    }

    private float gridWidth() {
        int w = Cfg.p(this).getInt("last_grid_w", 0);
        return (w > 0 ? w : getResources().getDisplayMetrics().widthPixels) / density();
    }

    /** Висота для екрана k; якщо його ще не відкривали — найменша з відомих. */
    private float gridHeight(int k) {
        Integer h = heights.get(k);
        int x = h != null ? h : Cfg.p(this).getInt("last_grid_h", 0);
        return (x > 0 ? x : getResources().getDisplayMetrics().heightPixels * 0.65f) / density();
    }

    /** Стовпців. З вибраними рядами клітинка ніколи не вужча за 48 dp, навіть коли в Android збільшили все на екрані. */
    private int cols() {
        int c = Cfg.cols(this);
        return Cfg.grid(this) && Cfg.rows(this) != 0 ? Math.min(c, Grid.maxCols(gridWidth())) : c;
    }

    private float fontPx() {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSize() - 5, getResources().getDisplayMetrics());
    }

    /** Зручна висота ряду для «автоматично»: значок 40 dp і стрічки назви. */
    private float comfy() {
        return 40 + 14 + Cfg.lines(this) * fontPx() * 1.25f / density();
    }

    /** Скільки рядів щонайбільше на екрані k; 0 — без межі. */
    private int limit(int k) {
        return Cfg.grid(this) ? limit(k, Cfg.rows(this)) : 0;
    }

    private int limit(int k, int rows) {
        return rows >= 0 ? rows : Grid.autoMost(gridHeight(k), comfy());
    }

    private int[] limits(int rows) {
        int[] r = new int[pages.size()];
        for (int k = 0; k < r.length; k++) r[k] = limit(k, rows);
        return r;
    }

    private Grid.Layout layout(List<Store.Entry> l) {
        int k = 0;
        while (k < pages.size() && pages.get(k) != l) k++;
        return new Grid.Layout(l, cols(), limit(k));
    }

    private int pageOf(Store.Entry e, int def) {
        for (int k = 0; k < pages.size(); k++) if (pages.get(k).contains(e) || Store.widgets(pages.get(k)).contains(e)) return k;
        return def;
    }

    /** Відкрити екран, де тепер ярлик, і стати на нього. */
    private void show(Store.Entry e) {
        int k = pageOf(e, page);
        if (k != page && mode == M_HOME) {
            page = k;
            refresh();
        }
        focusEntry(e);
    }

    /**
     * Зберегти після того, як на стіл щось додали. Якщо на екрані вже немає місця — спитати й перенести останні ярлики далі;
     * «Ні» повертає все, як було до цього.
     */
    private void commit(Runnable after) {
        int rows = Cfg.grid(this) ? Cfg.rows(this) : 0;
        Grid.Fit f = Grid.fit(pages, cols(), limits(rows), limit(pages.size(), rows), free(), false);
        if (f.moved == 0) {
            savePages();
            after.run();
            return;
        }
        List<List<Store.Entry>> next = pages;
        pages = Store.fromJson(last[0]);
        if (page >= pages.size()) page = pages.size() - 1;
        askRoom(f, () -> {
            pages = next;
            savePages();
            after.run();
        });
    }

    private void askRoom(Grid.Fit f, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(L.noRoom(f.moved, f.to))
                .setPositiveButton(L.t("Так"), (d, w) -> yes.run())
                .setNegativeButton(L.t("Ні"), (d, w) -> stay())
                .setOnCancelListener(d -> stay())
                .show();
    }

    private void stay() {
        folder = -1;
        refresh();
        say(L.t("Лишилося, як було"));
    }

    private String rowsName(int r) {
        return r == 0 ? L.t("як зараз, із прокруткою") : r < 0 ? L.t("рядів автоматично") : L.rows(r);
    }

    private void gridMenu() {
        if (!Cfg.grid(this)) {
            say(L.t("Сітка працює у вигляді «сітка значків» або «звичайний»."));
            return;
        }
        List<String> n = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        n.add(L.t("Стовпців") + ": " + Cfg.cols(this));
        a.add(this::pickCols);
        n.add(L.t("Рядів") + ": " + (Cfg.rows(this) > 0 ? String.valueOf(Cfg.rows(this)) : Cfg.rows(this) == 0 ? rowsName(0) : L.t("автоматично")));
        a.add(() -> pickRows(null));
        menu(L.t("Сітка робочого столу"), n, a);
    }

    /** Найменше місце з усіх екранів: вибрані ряди мають уміститися на кожному. */
    private float least() {
        float h = Float.MAX_VALUE;
        for (int k = 0; k < pages.size(); k++) h = Math.min(h, gridHeight(k));
        return h;
    }

    private void pickCols() {
        int most = Math.max(Grid.MIN_COLS, Grid.maxCols(gridWidth())), r = Cfg.rows(this), cur = Cfg.cols(this), at = -1;
        String[] n = new String[most - Grid.MIN_COLS + 1];
        for (int k = 0; k < n.length; k++) {
            int c = k + Grid.MIN_COLS;
            if (c == cur) at = k;
            int rows = r < 0 ? Grid.autoRows(least(), comfy()) : r;
            n[k] = L.cols(c) + (rows > 0 ? ", " + L.icons(c * rows) : "");
        }
        pick(L.t("Стовпців"), n, at, w -> applyGrid(w + Grid.MIN_COLS, r, null));
    }

    /** then — що зробити, коли ряди вибрано. */
    private void pickRows(Runnable then) {
        int c = Math.min(Cfg.cols(this), Grid.maxCols(gridWidth())), most = Grid.maxRows(least()), auto = Grid.autoRows(least(), comfy()), cur = Cfg.rows(this);
        List<String> n = new ArrayList<>();
        List<Integer> v = new ArrayList<>();
        if (then == null) {
            n.add(rowsName(0));
            v.add(0);
        }
        n.add(L.t("автоматично") + ", " + L.t("зараз") + " " + L.rows(auto) + ", " + L.icons(auto * c));
        v.add(-1);
        for (int r = Grid.MIN_ROWS; r <= most; r++) {
            n.add(L.rows(r) + ", " + L.icons(r * c));
            v.add(r);
        }
        pick(L.t("Рядів"), n.toArray(new String[0]), then == null ? v.indexOf(cur) : -1, w -> applyGrid(Cfg.cols(this), v.get(w), then));
    }

    /** Як choose, але екран оновлює той, хто питав: спершу може бути ще одне запитання. */
    private void pick(String title, String[] names, int checked, Pick p) {
        new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(names, checked, (d, w) -> {
            d.dismiss();
            p.pick(w);
        }).setNegativeButton(L.t("Скасувати"), null).show();
    }

    private void applyGrid(int c, int r, Runnable then) {
        List<List<Store.Entry>> next = Store.fromJson(Store.toJson(pages));
        int eff = r != 0 ? Math.min(c, Grid.maxCols(gridWidth())) : c;
        Grid.Fit f = Grid.fit(next, eff, limits(r), limit(pages.size(), r), free(), true);
        Runnable go = () -> {
            Cfg.put(this, Cfg.COLS, c);
            Cfg.put(this, Cfg.ROWS, r);
            pages = next;
            savePages();
            refresh();
            say(L.t("Сітка робочого столу") + ": " + L.cols(c) + ", " + rowsName(r));
            if (then != null) then.run();
        };
        if (f.moved == 0) go.run();
        else askRoom(f, go);
    }

    // ---------- Збірка 25: малювання нового столу ----------

    private void showBoard(List<Store.Entry> home) {
        boolean grid = Cfg.grid(this);
        if (grid && !free()) home.removeIf(e -> e.gap);
        Grid.Layout l = layout(home);
        int shown = 0;
        for (int k = 0; k < home.size(); k++) {
            Store.Entry e = home.get(k);
            Row r;
            if (label(e).isEmpty()) {
                if (!grid) continue;
                r = row("", null, null);
                r.gap = true;
            } else {
                r = entryRow(home, e, W_PAGE);
                shown++;
            }
            r.cell = l.cell(k);
            rows.add(r);
        }
        for (Store.Entry e : Store.widgets(home)) widgetRow(l, e, false);
        if (shown == 0 && Store.widgets(home).isEmpty()) {
            rows.clear();
            Row r = row(page == 0 && pages.size() == 1
                    ? L.t("Тут поки порожньо. Натисніть, щоб вибрати програми.")
                    : L.t("Екран порожній. Натисніть, щоб вибрати програми."), this::chooseApps, null);
            r.cell = 0;
            r.w = l.cols;
            rows.add(r);
        }
        buildPageButtons();
        showDesk(pageName(page) + " " + L.t("з") + " " + pages.size(), true);
    }

    /** Рядок віджета; dead — під час переміщення ярлика він лише займає місце. */
    private void widgetRow(Grid.Layout l, Store.Entry e, boolean dead) {
        int[] at = l.at.get(e);
        Row r = row(e.name, null, null);
        r.entry = e;
        r.gap = dead;
        r.w = at[2];
        r.h = at[3];
        r.cell = at[1] * l.cols + at[0];
        if (Cfg.grid(this)) rows.add(r);
        else rows.add(Math.min(rows.size(), listAt(e, l)), r);
    }

    /** Місце віджета в простому списку: скільки ярликів перед ним. */
    private int listAt(Store.Entry e, Grid.Layout l) {
        int n = 0, icons = e.at;
        if (icons < 0) {
            int[] a = l.at.get(e);
            icons = 0;
            while (icons < cur().size() && l.cell(icons) < a[1] * l.cols + a[0]) icons++;
        }
        for (int k = 0; k < rows.size(); k++) {
            Row r = rows.get(k);
            if (r.entry != null && r.entry.widget) continue;
            if (n++ >= icons) return k;
        }
        return rows.size();
    }

    /** Показати рядки: у новій розкладці або, як раніше, списком чи GridView. */
    private void showDesk(String title, boolean allowGrid) {
        if (!onBoard()) {
            showList(title, allowGrid);
            return;
        }
        heading.setText(title);
        listView.setVisibility(View.GONE);
        gridView.setVisibility(View.GONE);
        widgetScroll.setVisibility(View.GONE);
        desk.setVisibility(View.VISIBLE);
        board.list = !Cfg.grid(this);
        if (!board.list) rows.sort((a, b) -> Integer.compare(a.cell, b.cell));
        List<View> want = new ArrayList<>();
        java.util.ArrayDeque<TextView> spare = new java.util.ArrayDeque<>();
        for (int k = 0; k < board.getChildCount(); k++) if (board.getChildAt(k) instanceof TextView) spare.add((TextView) board.getChildAt(k));
        for (Row r : rows) {
            View v;
            if (r.entry != null && r.entry.widget && !r.gap) v = frame(r.entry);
            else {
                v = spare.isEmpty() ? new TextView(this) : spare.poll();
                if (v.getId() == View.NO_ID) {
                    v.setId(View.generateViewId());
                    ((TextView) v).setIncludeFontPadding(false);
                    v.setBackground(selector());
                }
                v.setOnClickListener(r.click == null ? null : x -> r.click.run());
                v.setOnLongClickListener(r.longClick == null ? null : x -> {
                    r.longClick.run();
                    return true;
                });
                v.setClickable(r.click != null);
                v.setLongClickable(r.longClick != null);
                v.setFocusable(r.click != null);
            }
            v.setTag(r);
            Board.At a = new Board.At();
            int c = cols();
            a.x = Math.max(0, r.cell) % c;
            a.y = Math.max(0, r.cell) / c;
            a.w = r.w;
            a.h = r.h;
            if (board.list && v instanceof DeskHost.Frame) a.px = listHeight(r.entry);
            v.setLayoutParams(a);
            want.add(v);
        }
        boolean same = want.size() == board.getChildCount();
        for (int k = 0; same && k < want.size(); k++) same = want.get(k) == board.getChildAt(k);
        if (!same) {
            board.removeAllViews();
            for (View v : want) board.addView(v);
        }
        // Порядок читання: рядами, зліва направо, разом з усім, що всередині віджета.
        int prev = View.NO_ID;
        for (View v : want) {
            Row r = (Row) v.getTag();
            if (r.gap) continue;
            View first = v instanceof DeskHost.Frame ? ((DeskHost.Frame) v).handle : v;
            first.setAccessibilityTraversalAfter(prev);
            prev = v instanceof DeskHost.Frame && ((DeskHost.Frame) v).body != null ? ((DeskHost.Frame) v).body.getId() : first.getId();
        }
        redrawBoard();
        desk.requestLayout();
    }

    private int deskW = 0, deskH = 0;

    /** Стало відомо справжнє місце (або воно змінилося: віджети зверху, панель, поворот). Елементи лишаються ті самі, тож фокус не губиться. */
    private void deskSize(int w, int h) {
        measured(w, h);
        if (w == deskW && h == deskH || w <= 0 || h <= 0) return;
        deskW = w;
        deskH = h;
        redrawBoard();
    }

    /** Порахувати ряди й вигляд клітинок і оновити написи та значки. */
    private void redrawBoard() {
        if (desk.getVisibility() != View.VISIBLE) return;
        int w = deskW > 0 ? deskW : getResources().getDisplayMetrics().widthPixels, h = deskH > 0 ? deskH : dp(400), set = Cfg.rows(this), c = cols(), need = 1;
        for (int k = 0; k < board.getChildCount(); k++) {
            Board.At a = (Board.At) board.getChildAt(k).getLayoutParams();
            need = Math.max(need, a.y + a.h);
        }
        board.cols = c;
        int fit = set > 0 ? set : Grid.autoRows(h / density(), comfy());
        board.rows = Math.max(fit, need);
        // Вибрані ряди заповнюють місце; якщо зайнято більше, ніж вибрано, решту видно прокруткою.
        board.rowPx = set == 0 ? dp(80) - dp(52) + iconSize(true, 0) + (int) (1.2f * Cfg.lines(this) * fontPx())
                : Grid.rowPx(h, set > 0 ? set : board.rows, (int) Math.ceil(Grid.MIN * density()));
        int icon = Cfg.icons(this) == 0 ? 0 : dp(ICON_DP[Cfg.icons(this)]);
        Grid.Look look = Grid.look(w / c, board.rowPx, fontPx(), Math.min(fontPx(), 10 * density()), Cfg.lines(this), icon, density());
        for (int k = 0; k < board.getChildCount(); k++) {
            View v = board.getChildAt(k);
            Row r = (Row) v.getTag();
            if (v instanceof TextView) {
                bind((TextView) v, r, !board.list, board.list ? null : look, w);
                if (r.entry != null && r.entry.widget) ((TextView) v).setCompoundDrawables(null, null, null, null);
            } else if (v instanceof DeskHost.Frame) sizeWidget((DeskHost.Frame) v, r, w, c);
        }
    }

    /** Написи чи значки змінилися: оновити на місці. */
    private void redraw() {
        if (desk.getVisibility() == View.VISIBLE) redrawBoard();
        else adapter.notifyDataSetChanged();
    }

    private View boardView(Row r) {
        for (int k = 0; k < board.getChildCount(); k++) if (board.getChildAt(k).getTag() == r) return board.getChildAt(k);
        return null;
    }

    // ---------- Збірка 25: віджети на робочому столі ----------

    private final java.util.Map<Integer, DeskHost.Frame> frames = new java.util.HashMap<>();
    private final java.util.Set<Integer> broken = new java.util.HashSet<>();

    private String size(int w, int h) {
        return w + " " + L.t("на") + " " + h;
    }

    private DeskHost.Frame frame(Store.Entry e) {
        AppWidgetProviderInfo info = e.wid == 0 ? null : awm.getAppWidgetInfo(e.wid);
        DeskHost.Frame f = e.wid == 0 ? null : frames.get(e.wid);
        boolean live = info != null && !broken.contains(e.wid);
        if (f == null || live != f.body instanceof AppWidgetHostView) {
            if (f == null) f = new DeskHost.Frame(this);
            TextView no = DeskHost.broken(this);
            View body = no;
            if (e.wid == 0) no.setText(e.name + ". " + L.t("Натисніть, щоб додати знову"));
            else if (live) {
                try {
                    DeskHost.Live v = (DeskHost.Live) host.createView(getApplicationContext(), e.wid, info);
                    v.desk(() -> {
                        broken.add(e.wid);
                        refresh();
                    });
                    body = v;
                } catch (RuntimeException x) {
                    Journal.add(this, "віджет " + e.name + ": " + x);
                    broken.add(e.wid);
                }
            }
            f.body(body);
            if (e.wid != 0) frames.put(e.wid, f);
        }
        f.handle.setContentDescription(L.t("Віджет ") + e.name + (Cfg.grid(this) ? ", " + size(e.w, e.h) : ""));
        f.handle.setAccessibilityDelegate(new WidgetActions(e));
        f.menu(() -> {
            if (e.wid == 0) replaceWidget(e);
            else widgetMenu(e);
        });
        return f;
    }

    private int listHeight(Store.Entry e) {
        AppWidgetProviderInfo i = e.wid == 0 ? null : awm.getAppWidgetInfo(e.wid);
        return Math.max(dp(80), Math.min(dp(400), Math.max(i == null ? 0 : i.minHeight, e.h * dp(72))));
    }

    /** Сказати віджету його розмір: багато віджетів від цього міняють вигляд. */
    private void sizeWidget(DeskHost.Frame f, Row r, int w, int c) {
        if (!(f.body instanceof AppWidgetHostView)) return;
        int pw = board.list ? w : w * r.w / c, ph = board.list ? listHeight(r.entry) : board.rowPx * r.h;
        int dw = (int) (pw / density()), dh = (int) (ph / density());
        String key = dw + "x" + dh;
        if (key.equals(f.body.getTag())) return;
        f.body.setTag(key);
        try {
            ((AppWidgetHostView) f.body).updateAppWidgetSize(null, dw, dh, dw, dh);
        } catch (RuntimeException e) {
            Journal.add(this, "розмір віджета: " + e);
        }
    }

    /** Дії віджета для екранного читача. */
    private final class WidgetActions extends View.AccessibilityDelegate {
        private final Store.Entry e;

        WidgetActions(Store.Entry e) {
            this.e = e;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(host, i);
            if (locked()) return;
            int[] ids = {R.id.act_move, R.id.act_resize, R.id.act_page, R.id.act_remove};
            String[] names = {"Перемістити", "Змінити розмір", "Перенести на інший екран", "Прибрати"};
            for (int k = 0; k < ids.length; k++) {
                if (ids[k] == R.id.act_resize && !Cfg.grid(MainActivity.this)) continue;
                i.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(ids[k], L.t(names[k])));
            }
        }

        @Override
        public boolean performAccessibilityAction(View host, int action, Bundle args) {
            if (locked()) return super.performAccessibilityAction(host, action, args);
            if (action == R.id.act_move) startMove(e, cur(), false);
            else if (action == R.id.act_resize) resizeWidget(e);
            else if (action == R.id.act_page) widgetToPage(e);
            else if (action == R.id.act_remove) removeDeskWidget(e);
            else return super.performAccessibilityAction(host, action, args);
            return true;
        }
    }

    private void widgetMenu(Store.Entry e) {
        List<String> n = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        if (locked()) {
            n.add(L.t("Відімкнути розкладку"));
            a.add(this::flipLock);
        } else {
            n.add(L.t("Перемістити"));
            a.add(() -> startMove(e, cur(), false));
            if (Cfg.grid(this)) {
                n.add(L.t("Змінити розмір"));
                a.add(() -> resizeWidget(e));
            }
            n.add(L.t("Перенести на інший екран"));
            a.add(() -> widgetToPage(e));
            n.add(L.t("Прибрати"));
            a.add(() -> removeDeskWidget(e));
        }
        menu(L.t("Віджет ") + e.name, n, a);
    }

    private void removeDeskWidget(Store.Entry e) {
        Grid.remove(cur(), e, cols(), limit(page), free());
        if (e.wid != 0) Backup.trash(this, e.wid);
        savePages();
        refresh();
        say(L.t("Прибрано. Повернути: довге натискання на кнопці екрана, «Повернути останню зміну»."));
    }

    /** Під час запуску: стерти прибрані віджети, які вже ніхто не поверне. */
    private void emptyTrash() {
        String s = Cfg.p(this).getString("last_trash", "");
        if (s.isEmpty() || !undo.isEmpty()) return;
        java.util.Set<Integer> live = Store.deskIds(pages);
        live.addAll(Store.widgets(this));
        for (String x : s.split(" ")) {
            int id = Integer.parseInt(x);
            if (!live.contains(id)) host.deleteAppWidgetId(id);
        }
        Cfg.put(this, "last_trash", "");
    }

    private void resizeWidget(Store.Entry e) {
        int[] r = layout(cur()).at.get(e);
        if (r == null) return;
        int c = cols(), most = limit(page) > 0 ? limit(page) : Grid.MAX_ROWS, at = -1;
        List<String> n = new ArrayList<>();
        List<int[]> v = new ArrayList<>();
        for (int h = 1; h <= most; h++) for (int w = 1; w <= c; w++) {
            int cell = near(e, r[1] * c + r[0], w, h);
            if (cell < 0) continue;
            if (w == r[2] && h == r[3]) at = n.size();
            n.add(size(w, h));
            v.add(new int[]{cell, w, h});
        }
        pick(L.t("Розмір: стовпців на рядів"), n.toArray(new String[0]), at, k -> {
            int[] x = v.get(k);
            Grid.put(cur(), e, x[0], x[1], x[2], c, limit(page), free());
            savePages();
            refresh();
            focusEntry(e);
            say(L.t("Віджет ") + e.name + ", " + size(x[1], x[2]) + ". " + where(e));
        });
    }

    /** Те саме місце або, якщо край екрана заважає, трохи лівіше чи вище — але так, щоб своя клітинка лишилася під віджетом. */
    private int near(Store.Entry e, int cell, int w, int h) {
        int c = cols(), best = -1;
        for (int s : Grid.spots(cur(), e, w, h, c, limit(page), free())) {
            int x = s % c, y = s / c, cx = cell % c, cy = cell / c;
            if (cx < x || cx >= x + w || cy < y || cy >= y + h) continue;
            if (s == cell) return s;
            best = s;
        }
        return best;
    }

    private void widgetToPage(Store.Entry e) {
        List<String> n = new ArrayList<>();
        List<Integer> v = new ArrayList<>();
        for (int k = 0; k <= pages.size(); k++) {
            if (k == page || k < pages.size() && Grid.spots(pages.get(k), null, e.w, e.h, cols(), limit(k), free()).isEmpty()) continue;
            n.add(k == pages.size() ? L.t("Новий екран") : pageName(k));
            v.add(k);
        }
        new AlertDialog.Builder(this).setTitle(L.t("На який екран?")).setItems(n.toArray(new String[0]), (d, w) -> {
            Grid.remove(cur(), e, cols(), limit(page), free());
            e.at = -1;
            placeWidget(e, v.get(w), -1);
        }).setNegativeButton(L.t("Скасувати"), null).show();
    }

    /** Поставити віджет на екран k (може бути новий). Місце для нього вже перевірено. */
    private void placeWidget(Store.Entry e, int k, int cell) {
        if (k >= pages.size()) {
            pages.add(new Store.Page());
            k = pages.size() - 1;
        }
        List<Integer> s = Grid.spots(pages.get(k), null, e.w, e.h, cols(), limit(k), free());
        if (s.isEmpty()) {
            // Поки віджет налаштовували, місце зайняли.
            placeWidget(e, roomFor(e.w, e.h, k + 1), -1);
            return;
        }
        Grid.put(pages.get(k), e, s.contains(cell) ? cell : first(s, pages.get(k)), e.w, e.h, cols(), limit(k), free());
        savePages();
        mode = M_HOME;
        folder = -1;
        page = k;
        refresh();
        focusEntry(e);
        say(L.t("Віджет ") + e.name + ": " + (Cfg.grid(this) ? where(e) : pageName(k)));
    }

    /** У сітці — перше вільне місце; у простому списку віджет стає після всіх ярликів. */
    private int first(List<Integer> s, List<Store.Entry> page) {
        int end = Cfg.grid(this) ? 0 : layout(page).need() * cols();
        for (int c : s) if (c >= end) return c;
        return s.get(0);
    }

    /** Перший екран, де вміститься віджет, починаючи з from; якщо такого немає — новий. */
    private int roomFor(int w, int h, int from) {
        for (int k = from; k < pages.size(); k++) if (!Grid.spots(pages.get(k), null, w, h, cols(), limit(k), free()).isEmpty()) return k;
        return pages.size();
    }

    /** Місця, куди можна поставити віджет, який переміщують. */
    private void showWidgetTargets(List<Store.Entry> home) {
        Store.Entry e = mv.e;
        Grid.Layout l = layout(home);
        int c = cols();
        if (Cfg.grid(this)) {
            java.util.Set<Integer> can = new java.util.HashSet<>(Grid.spots(home, e, e.w, e.h, c, limit(page), free()));
            java.util.Map<Integer, String> what = new java.util.HashMap<>();
            for (int k = 0; k < home.size(); k++) if (!home.get(k).gap) what.put(l.cell(k), label(home.get(k)));
            for (Store.Entry w : Store.widgets(home)) what.put(l.at.get(w)[1] * c + l.at.get(w)[0], w.name);
            int end = Math.max(limit(page), l.need() + (limit(page) > 0 ? 0 : 1)) * c;
            for (int k = 0; k < end; k++) {
                final int cell = k;
                boolean ok = can.contains(k);
                String t = what.containsKey(k) ? what.get(k) : "·";
                Row r = row(t, ok ? () -> dropWidget(cell) : null, null);
                r.gap = !ok;
                r.cell = k;
                r.desc = L.t("Поставити сюди") + ", " + place(k, c);
                rows.add(r);
            }
            if (can.isEmpty()) say(L.t("На цьому екрані немає місця для віджета ") + size(e.w, e.h) + ". " + L.t("Відкрийте інший екран."));
        } else {
            for (int k = 0; k <= home.size(); k++) {
                final int at = k;
                if (k < home.size() && label(home.get(k)).isEmpty()) continue;
                Row r = row(k == home.size() ? L.t("У кінець екрана") : L.t("Перед ") + label(home.get(k)), () -> dropWidget(at), null);
                rows.add(r);
            }
        }
        buildPageButtons();
        showDesk(L.t("Переміщую ") + e.name + ". " + pageName(page) + ". " + L.t("Виберіть місце"), true);
    }

    private void dropWidget(int cell) {
        if (mv == null) return;
        Moving m = mv;
        mv = null;
        Store.Entry e = m.e;
        boolean grid = Cfg.grid(this), here = m.from == cur();
        if (!grid) e.at = cell;
        if (!here) {
            if (m.from != null) Grid.remove(m.from, e, cols(), 0, free());
            List<Integer> s = Grid.spots(cur(), null, e.w, e.h, cols(), limit(page), free());
            if (s.isEmpty()) {
                e.x = -1;
                Store.widgets(cur()).add(e);
            } else Grid.put(cur(), e, grid && s.contains(cell) ? cell : first(s, cur()), e.w, e.h, cols(), limit(page), free());
        } else if (grid) Grid.put(cur(), e, cell, e.w, e.h, cols(), limit(page), free());
        savePages();
        refresh();
        focusEntry(e);
        say(L.t("Віджет ") + e.name + ": " + (grid ? where(e) : pageName(page)));
    }

    // ---------- Збірка 25: додати віджет ----------

    /** Віджет, який зараз додають: стоїть у пам'яті, поки людина дає дозвіл і налаштовує його. */
    private Store.Entry fresh;
    private int freshPage, freshCell;
    private boolean freshNew;

    private void addWidget(int cell) {
        if (Cfg.grid(this) && Cfg.rows(this) == 0) {
            new AlertDialog.Builder(this).setMessage(L.t("Щоб поставити віджет на робочий стіл, спершу виберіть, скільки рядів у сітці."))
                    .setPositiveButton(L.t("Вибрати ряди"), (d, w) -> pickRows(() -> addWidget(-1)))
                    .setNegativeButton(L.t("Скасувати"), null).show();
            return;
        }
        PackageManager pm = getPackageManager();
        java.util.TreeMap<String, List<AppWidgetProviderInfo>> apps = new java.util.TreeMap<>(java.text.Collator.getInstance(new Locale("uk", "UA")));
        for (AppWidgetProviderInfo i : awm.getInstalledProviders()) {
            if ((i.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0) continue;
            String app = i.provider.getPackageName();
            try {
                app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(app, 0)));
            } catch (Exception ignored) { }
            if (!apps.containsKey(app)) apps.put(app, new ArrayList<>());
            apps.get(app).add(i);
        }
        if (apps.isEmpty()) {
            say(L.t("На цьому телефоні немає програм з віджетами"));
            return;
        }
        List<String> n = new ArrayList<>(apps.keySet());
        List<Runnable> a = new ArrayList<>();
        for (String app : n) a.add(() -> {
            List<String> n2 = new ArrayList<>();
            List<Runnable> a2 = new ArrayList<>();
            for (AppWidgetProviderInfo i : apps.get(app)) {
                int[] s = usual(i);
                n2.add(i.loadLabel(pm) + (Cfg.grid(this) ? ", " + size(s[0], s[1]) : ""));
                a2.add(() -> startWidget(i, s, cell));
            }
            menu(app, n2, a2);
        });
        menu(L.t("Віджет якої програми?"), n, a);
    }

    /** Скільки клітинок потрібно віджету на цьому столі. */
    private int[] usual(AppWidgetProviderInfo i) {
        int c = cols(), r = limit(page) > 0 ? limit(page) : Grid.MAX_ROWS;
        float w = gridWidth() * density() / c;
        float h = !Cfg.grid(this) ? dp(72) : Cfg.rows(this) > 0 ? gridHeight(page) * density() / r : Math.max(dp(56), comfy() * density());
        return new int[]{Math.max(1, Math.min(c, (int) Math.ceil(i.minWidth / w - 0.05f))), Math.max(1, Math.min(r, (int) Math.ceil(i.minHeight / h - 0.05f)))};
    }

    private void startWidget(AppWidgetProviderInfo i, int[] s, int cell) {
        Store.Entry e = new Store.Entry();
        e.widget = true;
        e.comp = i.provider.flattenToString();
        e.name = i.loadLabel(getPackageManager());
        e.w = s[0];
        e.h = s[1];
        int k = roomFor(e.w, e.h, page);
        if (k == page) {
            bindWidget(e, i, k, cell, true);
            return;
        }
        new AlertDialog.Builder(this).setMessage(L.t("На цьому екрані немає місця для віджета ") + size(e.w, e.h) + ". "
                        + (k == pages.size() ? L.t("Поставити на новий екран?") : L.t("Поставити на") + " " + pageName(k) + "?"))
                .setPositiveButton(L.t("Так"), (d, w) -> bindWidget(e, i, k, -1, true))
                .setNegativeButton(L.t("Ні"), null).show();
    }

    private void bindWidget(Store.Entry e, AppWidgetProviderInfo i, int k, int cell, boolean isNew) {
        fresh = e;
        freshPage = k;
        freshCell = cell;
        freshNew = isNew;
        pendingWidget = host.allocateAppWidgetId();
        // Якщо лаунчер закриють посеред налаштування, номер зітреться під час наступного запуску.
        Backup.trash(this, pendingWidget);
        try {
            if (awm.bindAppWidgetIdIfAllowed(pendingWidget, i.provider)) {
                configWidget();
                return;
            }
            startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidget)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, i.provider), REQ_BIND_DESK);
        } catch (Exception x) {
            Journal.add(this, "додати віджет: " + x);
            failWidget();
        }
    }

    private void failWidget() {
        fresh = null;
        host.deleteAppWidgetId(pendingWidget);
        say(L.t("Не вдалося додати віджет"));
    }

    private void configWidget() {
        AppWidgetProviderInfo i = awm.getAppWidgetInfo(pendingWidget);
        if (i == null) {
            failWidget();
            return;
        }
        boolean must = i.configure != null;
        if (must && android.os.Build.VERSION.SDK_INT >= 28) must = (i.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) == 0
                || (i.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) == 0;
        if (must) {
            try {
                host.startAppWidgetConfigureActivityForResult(this, pendingWidget, 0, REQ_CONF_DESK, null);
                return;
            } catch (Exception x) {
                Journal.add(this, "налаштування віджета: " + x);
            }
        }
        readyWidget();
    }

    private void deskResult(int req, int res) {
        if (fresh == null) return;
        if (res != RESULT_OK) {
            fresh = null;
            host.deleteAppWidgetId(pendingWidget);
            say(L.t("Віджет не додано"));
        } else if (req == REQ_BIND_DESK) configWidget();
        else readyWidget();
    }

    private void readyWidget() {
        Store.Entry e = fresh;
        fresh = null;
        if (!freshNew) {
            // Віджет із резервної копії: місце й розмір ті самі. Список екранів за цей час могли прочитати наново.
            for (List<Store.Entry> l : pages) for (Store.Entry x : Store.widgets(l)) if (x.wid == 0 && x.comp.equals(e.comp) && x.x == e.x && x.y == e.y) {
                x.wid = pendingWidget;
                savePages();
                refresh();
                focusEntry(x);
                say(L.t("Віджет додано: ") + x.name);
                return;
            }
        }
        e.wid = pendingWidget;
        placeWidget(e, freshPage, freshCell);
    }

    /** Місце віджета з резервної копії. */
    private void replaceWidget(Store.Entry e) {
        List<String> n = new ArrayList<>();
        List<Runnable> a = new ArrayList<>();
        n.add(L.t("Додати знову"));
        a.add(() -> {
            for (AppWidgetProviderInfo i : awm.getInstalledProviders()) if (i.provider.flattenToString().equals(e.comp)) {
                bindWidget(e, i, page, -1, false);
                return;
            }
            say(L.t("Програми цього віджета немає на телефоні"));
        });
        n.add(L.t("Прибрати"));
        a.add(() -> removeDeskWidget(e));
        menu(L.t("Віджет ") + e.name, n, a);
    }

    /** Віджет, який програма попросила закріпити, а людина вибрала робочий стіл. */
    private void incomingWidget(int id) {
        AppWidgetProviderInfo i = awm.getAppWidgetInfo(id);
        if (i == null) return;
        if (Cfg.grid(this) && Cfg.rows(this) == 0) {
            Runnable old = () -> widgetReady(id);
            new AlertDialog.Builder(this).setMessage(L.t("Щоб поставити віджет на робочий стіл, спершу виберіть, скільки рядів у сітці."))
                    .setPositiveButton(L.t("Вибрати ряди"), (d, w) -> {
                        // Поки ряди не вибрано, віджет чекає; якщо їх так і не виберуть, запитаємо знову.
                        Shorts.incomingWidget(this, id);
                        pickRows(() -> {
                            for (int x : Shorts.takeWidgets(this)) incomingWidget(x);
                        });
                    })
                    .setNegativeButton(L.t("На окремий екран віджетів"), (d, w) -> old.run())
                    .setOnCancelListener(d -> old.run()).show();
            return;
        }
        int[] s = usual(i);
        Store.Entry e = new Store.Entry();
        e.widget = true;
        e.wid = id;
        e.comp = i.provider.flattenToString();
        e.name = i.loadLabel(getPackageManager());
        e.w = s[0];
        e.h = s[1];
        placeWidget(e, roomFor(e.w, e.h, page), -1);
    }

    // ---------- Збірка 25: програма змінила назву чи значок свого ярлика ----------

    private LauncherApps.Callback shortsWatch;
    /** Разом з Нікою Телефон 17: програми змінилися, поки лаунчер був не на екрані. */
    private boolean appsChanged = false;

    private void watchShortcuts() {
        shortsWatch = new LauncherApps.Callback() {
            // Разом з Нікою Телефон 17: програма показала або сховала свій значок (наприклад, «Журнал дзвінків» Ніки Телефон),
            // поки лаунчер був не на екрані. Список програм оновиться, щойно лаунчер повернеться.
            @Override
            public void onPackageRemoved(String p, android.os.UserHandle u) { appsChanged = true; }

            @Override
            public void onPackageAdded(String p, android.os.UserHandle u) { appsChanged = true; }

            @Override
            public void onPackageChanged(String p, android.os.UserHandle u) { appsChanged = true; }

            @Override
            public void onPackagesAvailable(String[] p, android.os.UserHandle u, boolean r) { }

            @Override
            public void onPackagesUnavailable(String[] p, android.os.UserHandle u, boolean r) { }

            @Override
            public void onShortcutsChanged(String p, List<android.content.pm.ShortcutInfo> l, android.os.UserHandle u) {
                syncShorts(p);
            }
        };
        try {
            ((LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE)).registerCallback(shortsWatch, main);
        } catch (Exception e) {
            shortsWatch = null;
        }
    }

    /** Узяти нові назви й значки. Рядки лишаються на місці; нову назву каже лише ярлик під фокусом, один раз. */
    private void syncShorts(String pkg) {
        if (isDestroyed() || !Shorts.host(this)) return;
        java.util.Map<String, java.util.Map<String, android.content.pm.ShortcutInfo>> seen = new java.util.HashMap<>();
        boolean desk = false;
        for (List<Store.Entry> l : pages) if (Shorts.sync(this, l, pkg, seen)) desk = true;
        List<Store.Entry> d = dockNow != null && dockScroll.getVisibility() == View.VISIBLE ? dockNow : Cfg.dock(this);
        boolean panel = Shorts.sync(this, d, pkg, seen);
        if (!desk && !panel) return;
        if (desk) Store.savePages(this, pages);
        if (panel) Cfg.setDock(this, d);
        // Це зробила програма, а не людина: у «Повернути» не пишемо.
        last = state();
        if (mv != null) return;
        String news = null;
        if (desk && mode == M_HOME) {
            for (int k = 0; k < rows.size(); k++) {
                Row r = rows.get(k);
                if (r.entry == null || !r.entry.shortcut) continue;
                String n = label(r.entry);
                if (n.equals(r.text)) continue;
                r.text = r.desc = n;
                View v = this.desk.getVisibility() == View.VISIBLE ? boardView(r) : view().getChildAt(k - view().getFirstVisiblePosition());
                if (v != null && v.isAccessibilityFocused()) news = n;
            }
            redraw();
        }
        if (panel && dockScroll.getVisibility() == View.VISIBLE) for (int k = 0; k < dockRow.getChildCount(); k++) {
            View v = dockRow.getChildAt(k);
            if (!(v.getTag() instanceof Store.Entry) || !((Store.Entry) v.getTag()).shortcut) continue;
            Store.Entry e = (Store.Entry) v.getTag();
            Button b = (Button) v;
            boolean renamed = !label(e).contentEquals(b.getText());
            b.setText(label(e));
            b.setContentDescription(label(e));
            Drawable ic = copy(iconOf(e));
            if (ic != null) {
                ic.setBounds(0, 0, dp(36), dp(36));
                b.setCompoundDrawables(null, ic, null, null);
            }
            if (renamed && v.isAccessibilityFocused()) news = label(e);
        }
        if (news != null) say(news);
    }

    // ---------- «Перемістити»: вибрати ярлик, потім вказати місце ----------

    private static final class Moving {
        Store.Entry e;
        /** Звідки: екран або папка; null — з панелі знизу чи новий. */
        List<Store.Entry> from;
        boolean dock;
    }

    private Moving mv;

    private void startMove(Store.Entry e, List<Store.Entry> from, boolean dock) {
        mv = new Moving();
        mv.e = e;
        mv.from = from;
        mv.dock = dock;
        folder = -1;
        mode = M_HOME;
        searchRow.setVisibility(View.GONE);
        refresh();
        say(L.t("Переміщую ") + label(e) + ". " + L.t("Відкрийте потрібний екран і натисніть місце. «Назад» — скасувати."));
        focusRow(0);
    }

    private void cancelMove() {
        if (mv == null) return;
        Store.Entry e = mv.e;
        mv = null;
        refresh();
        focusEntry(e);
        say(L.t("Переміщення скасовано"));
    }

    private String cell(int k) {
        int c = cols();
        if (onBoard()) k = layout(cur()).cell(k);
        return place(k, c);
    }

    private String place(int k, int c) {
        return L.t("ряд ") + (k / c + 1) + L.t(", стовпець ") + (k % c + 1);
    }

    /** Де тепер стоїть ярлик — для озвучення. */
    private String where(Store.Entry e) {
        List<Store.Entry> l = cur();
        if (e.widget && Cfg.grid(this)) {
            int[] r = layout(l).at.get(e);
            return r == null ? "" : pageName(page) + ", " + place(r[1] * cols() + r[0], cols());
        }
        int k = l.indexOf(e);
        if (k < 0) return pageName(page);
        if (Cfg.grid(this)) return pageName(page) + ", " + cell(k);
        int n = 0, all = real(l);
        String before = "";
        for (int j = 0; j <= k; j++) {
            if (l.get(j).gap) continue;
            n++;
            if (j < k) before = label(l.get(j));
        }
        return pageName(page) + ", " + n + L.t(" з ") + all + (before.isEmpty() ? "" : L.t(", після ") + before);
    }

    /** Замість ярликів — місця, куди можна поставити. */
    private void showTargets(List<Store.Entry> home) {
        boolean grid = Cfg.grid(this), fr = free(), bd = onBoard();
        if (mv.e.widget) {
            showWidgetTargets(home);
            return;
        }
        int c = cols();
        int n = fr ? Math.max(5 * c, (home.size() / c + 2) * c) : home.size();
        Grid.Layout lay = bd ? layout(home) : null;
        int rowsNow = limit(page);
        if (bd && fr && rowsNow > 0) n = Math.max(lay.room(rowsNow), home.size());
        for (int k = 0; k < n; k++) {
            final int at = k;
            Store.Entry x = k < home.size() ? home.get(k) : null;
            String place = grid ? ", " + cell(k) : "";
            if (x == null || x.gap) {
                if (!fr) continue;
                Row r = row("·", () -> drop(at, D_BEFORE), null);
                r.desc = L.t("Порожнє місце") + place;
                r.cell = bd ? lay.cell(k) : -1;
                rows.add(r);
            } else if (x == mv.e) {
                Row r = row(label(x), this::cancelMove, null);
                r.desc = L.t("Зараз тут: ") + label(x) + place;
                r.entry = x;
                r.cell = bd ? lay.cell(k) : -1;
                rows.add(r);
            } else {
                String l = label(x).isEmpty() ? L.t("ще не встановлена програма") : label(x);
                Row r = row(l, () -> {
                    if (x.folder && !mv.e.folder) targetMenu(at, x);
                    else drop(at, D_BEFORE);
                }, () -> targetMenu(at, x));
                r.desc = (x.folder && !mv.e.folder ? L.t("Папка: ") + l + L.t(", покласти в неї або поставити поруч") : L.t("Перед ") + l) + place;
                r.entry = x;
                r.target = true;
                r.cell = bd ? lay.cell(k) : -1;
                rows.add(r);
            }
        }
        if (!fr) {
            Row r = row(L.t("У кінець екрана"), () -> drop(Integer.MAX_VALUE, D_BEFORE), null);
            r.cell = bd ? lay.cell(home.size()) : -1;
            rows.add(r);
        }
        buildPageButtons();
        if (bd) for (Store.Entry w : Store.widgets(home)) widgetRow(lay, w, true);
        showDesk(L.t("Переміщую ") + label(mv.e) + ". " + pageName(page) + ". " + L.t("Виберіть місце"), true);
    }

    private static final int D_BEFORE = 0, D_AFTER = 1, D_SWAP = 2, D_INTO = 3, D_FOLDER = 4;

    private void targetMenu(int at, Store.Entry x) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (x.folder && !mv.e.folder) {
            names.add(L.t("Покласти в папку ") + label(x));
            acts.add(() -> drop(at, D_INTO));
        }
        names.add(L.t("Поставити перед"));
        acts.add(() -> drop(at, D_BEFORE));
        names.add(L.t("Поставити після"));
        acts.add(() -> drop(at, D_AFTER));
        if (mv.from != null && isPage(mv.from)) {
            names.add(L.t("Поміняти місцями"));
            acts.add(() -> drop(at, D_SWAP));
        }
        if (!x.folder && !mv.e.folder) {
            names.add(L.t("Скласти обидва в нову папку"));
            acts.add(() -> drop(at, D_FOLDER));
        }
        menu(label(x), names, acts);
    }

    private void drop(int at, int how) {
        if (mv == null) return;
        if (how == D_FOLDER) {
            askText(L.t("Назва папки"), "", n -> drop(at, how, n.isEmpty() ? L.t("Папка") : n));
            return;
        }
        drop(at, how, "");
    }

    private void drop(int at, int how, String folderName) {
        if (mv == null) return;
        Moving m = mv;
        mv = null;
        Store.Entry e = m.e;
        List<Store.Entry> l = cur();
        if (Cfg.desk(this) && m.from == null && e.isApp()) {
            // Та сама програма вже десь на столі: забираємо її звідти, а місце шукаємо наново.
            Store.Entry x = at < l.size() ? l.get(at) : null;
            removeEverywhere(e.comp);
            if (x != null && l.contains(x)) at = l.indexOf(x);
        }
        Store.Entry shown = Store.place(l, m.from, m.from != null && free() && isPage(m.from), e, at, how, folderName, free());
        commit(() -> {
            if (m.dock) {
                List<Store.Entry> d = Cfg.dock(this);
                int k = dockIndex(d, e);
                if (k >= 0) d.remove(k);
                Cfg.setDock(this, d);
                changed();
            }
            refresh();
            show(shown);
            say(shown != e ? label(e) + ": " + L.t("у папці ") + label(shown) : label(e) + ": " + where(e));
        });
    }

    private void dropDock(int at) {
        if (mv == null) return;
        List<Store.Entry> d = Cfg.dock(this);
        Store.Entry e = mv.e, target = at < d.size() ? d.get(at) : null;
        int was = mv.dock ? dockIndex(d, e) : -1;
        if (was < 0 && d.size() >= DOCK_MAX) {
            say(L.t("На панелі вже 10 ярликів"));
            return;
        }
        if (was >= 0) {
            if (target != null && target.same(e)) {
                cancelMove();
                return;
            }
            d.remove(was);
        }
        int to = target == null ? d.size() : d.indexOf(target);
        d.add(to, e.copy());
        // Коли всі програми на столах, ярлик з екрана лишається і там.
        if (mv.from != null && !Cfg.desk(this)) take(mv.from, e);
        mv = null;
        Cfg.setDock(this, d);
        savePages();
        refresh();
        say(label(e) + ": " + L.t("на панелі, ") + (to + 1) + L.t(" з ") + d.size());
        focusDock(to);
    }

    private AbsListView view() {
        return gridView.getVisibility() == View.VISIBLE ? gridView : listView;
    }

    private void focusEntry(Store.Entry e) {
        for (int k = 0; k < rows.size(); k++) if (rows.get(k).entry == e) {
            focusRow(k);
            return;
        }
    }

    private void focusRow(int k) {
        if (desk.getVisibility() == View.VISIBLE) {
            main.postDelayed(() -> {
                View c = k < rows.size() ? boardView(rows.get(k)) : null;
                if (c == null) return;
                if (c.getBottom() > desk.getScrollY() + desk.getHeight() || c.getTop() < desk.getScrollY()) desk.scrollTo(0, c.getTop());
                if (c instanceof DeskHost.Frame) c = ((DeskHost.Frame) c).handle;
                c.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
            }, 300);
            return;
        }
        AbsListView v = view();
        if (k < v.getFirstVisiblePosition() || k > v.getLastVisiblePosition()) v.setSelection(k);
        main.postDelayed(() -> {
            View c = v.getChildAt(k - v.getFirstVisiblePosition());
            if (c != null) c.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
        }, 300);
    }

    private void openFolder(int idx) {
        folder = idx;
        refresh();
        say(L.t("Папка: ") + cur().get(idx).name);
    }

    private void move(List<Store.Entry> list, Store.Entry e, int dir) {
        int idx = list.indexOf(e), n = idx + dir;
        if (idx < 0 || n < 0 || n >= list.size()) return;
        java.util.Collections.swap(list, idx, n);
        savePages();
        refresh();
        focusEntry(e);
        say(dir < 0 ? L.t("Вище") : L.t("Нижче"));
    }

    /** Перенести пункт поточного екрана на інший екран. */
    private void moveToPage(Store.Entry e) {
        choosePage(L.t("На який екран?"), w -> {
            if (w == page) return;
            take(cur(), e);
            put(pages.get(w), e);
            commit(() -> {
                refresh();
                say(L.t("Перенесено на") + " " + pageName(pageOf(e, w)));
            });
        });
    }

    /** Меню ярлика: на екрані, в папці або на панелі. */
    private void entryMenu(List<Store.Entry> list, Store.Entry e, int place) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        boolean can = !locked();
        Store.Contact c = e.isContact() ? Store.contact(this, e.contact) : null;
        names.add(c == null ? L.t("Відкрити") : Dial.actionName(c.action));
        acts.add(() -> open(e));
        if (e.second != null && !label(e.second).isEmpty()) {
            names.add(label(e.second));
            acts.add(() -> open(e.second));
        }
        if (e.isApp()) addQuick(e.comp, names, acts);
        if (can) {
            names.add(L.t("Перемістити"));
            acts.add(() -> startMove(e, place == W_DOCK ? null : list, place == W_DOCK));
            if (place == W_DOCK) {
                names.add(L.t("Перемістити вліво"));
                acts.add(() -> dockMove(e, -1));
                names.add(L.t("Перемістити вправо"));
                acts.add(() -> dockMove(e, 1));
            } else {
                names.add(L.t("Перемістити вище"));
                acts.add(() -> move(list, e, -1));
                names.add(L.t("Перемістити нижче"));
                acts.add(() -> move(list, e, 1));
            }
            if (place == W_PAGE) {
                names.add(L.t("Перенести на інший екран"));
                acts.add(() -> moveToPage(e));
            }
            if (place != W_DOCK && !e.folder) {
                names.add(L.t("Додати на панель знизу"));
                acts.add(() -> dockAdd(e));
            }
            if (place == W_PAGE && !e.folder) {
                names.add(L.t("Створити папку"));
                acts.add(() -> askText(L.t("Назва папки"), "", n -> {
                    Store.Entry f = Store.Entry.folder(n.isEmpty() ? L.t("Папка") : n);
                    f.items.add(e);
                    int k = list.indexOf(e);
                    if (k < 0) return;
                    list.set(k, f);
                    savePages();
                    refresh();
                    focusEntry(f);
                    say(L.t("Створено папку ") + f.name);
                }));
                names.add(L.t("Додати в папку"));
                acts.add(() -> chooseFolder(e));
            }
            if (place == W_FOLDER) {
                names.add(L.t("Винести з папки"));
                acts.add(() -> {
                    list.remove(e);
                    put(cur(), e);
                    commit(() -> {
                        refresh();
                        say(L.t("Винесено на") + " " + pageName(pageOf(e, page)));
                    });
                });
            }
            names.add(L.t("Налаштувати ярлик: назва, значок, друга дія"));
            acts.add(() -> tuneMenu(list, e, place));
            if (e.folder) {
                names.add(L.t("Розібрати папку: програми на цей екран"));
                acts.add(() -> {
                    int k = list.indexOf(e);
                    if (k < 0) return;
                    list.remove(k);
                    list.addAll(k, e.items);
                    commit(() -> {
                        refresh();
                        say(L.t("Папку розібрано"));
                    });
                });
            }
            // Коли всі програми на столах, прибрати програму з екрана не можна — лише сховати.
            if (place != W_PAGE || !Cfg.desk(this) || e.shortcut || e.isContact()) {
                names.add(place == W_DOCK ? L.t("Прибрати з панелі") : place == W_FOLDER ? L.t("Прибрати з папки")
                        : e.folder ? L.t("Видалити папку разом з програмами з робочого столу") : L.t("Прибрати з робочого столу"));
                acts.add(() -> removeEntry(list, e, place));
            }
        } else {
            names.add(L.t("Відімкнути розкладку"));
            acts.add(this::flipLock);
        }
        if (c != null) {
            names.add(L.t("Налаштувати контакт"));
            acts.add(() -> contactMenu(c.id));
        }
        if (e.isApp()) {
            names.add(L.t("Про програму"));
            acts.add(() -> Apps.info(this, e.comp));
            names.add(L.t("Видалити програму з телефона"));
            acts.add(() -> Apps.uninstall(this, e.comp));
        }
        menu((e.folder ? L.t("Папка: ") : "") + label(e), names, acts);
    }

    private void removeEntry(List<Store.Entry> list, Store.Entry e, int place) {
        if (place == W_DOCK) {
            List<Store.Entry> l = Cfg.dock(this);
            int k = dockIndex(l, e);
            if (k >= 0) l.remove(k);
            saveDock(l);
        } else {
            take(list, e);
            savePages();
            refresh();
        }
        say(L.t("Прибрано. Повернути: довге натискання на кнопці екрана, «Повернути останню зміну»."));
    }

    /** Зберегти змінений ярлик: на панелі він щоразу читається наново. */
    private void saveEntry(List<Store.Entry> list, Store.Entry e, int place) {
        if (place == W_DOCK) saveDock(list);
        else {
            savePages();
            refresh();
            focusEntry(e);
        }
    }

    private void tuneMenu(List<Store.Entry> list, Store.Entry e, int place) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Змінити назву"));
        acts.add(() -> askText(L.t("Назва ярлика (порожньо — як було)"), label(e), n -> {
            if (e.folder) {
                if (!n.isEmpty()) e.name = n;
            } else e.label = n.equals(e.shortcut ? e.name : e.isApp() ? Apps.label(this, e.comp) : "") ? "" : n;
            saveEntry(list, e, place);
            say(L.t("Назва: ") + label(e));
        }));
        names.add(L.t("Змінити значок"));
        acts.add(() -> {
            List<String> n2 = new ArrayList<>();
            List<Runnable> a2 = new ArrayList<>();
            n2.add(L.t("Картинка з телефона"));
            a2.add(() -> {
                iconFor = d -> {
                    e.icon = Shorts.saveIcon(this, d);
                    saveEntry(list, e, place);
                    say(L.t("Значок змінено"));
                };
                try {
                    startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_ICON);
                } catch (Exception x) {
                    say(L.t("Не вдалося відкрити."));
                }
            });
            n2.add(L.t("Значок іншої програми"));
            a2.add(() -> pickApp(L.t("Значок іншої програми"), Apps.all(this), a -> {
                e.icon = Shorts.saveIcon(this, copy(Apps.icon(this, a.component)));
                saveEntry(list, e, place);
                say(L.t("Значок змінено"));
            }));
            if (!e.icon.isEmpty() && !e.shortcut) {
                n2.add(L.t("Повернути звичайний значок"));
                a2.add(() -> {
                    e.icon = "";
                    saveEntry(list, e, place);
                    say(L.t("Значок як був"));
                });
            }
            menu(L.t("Змінити значок"), n2, a2);
        });
        if (!e.folder) {
            names.add(L.t("Друга дія: ") + (e.second == null ? L.t("немає") : label(e.second)));
            acts.add(() -> secondMenu(list, e, place));
        }
        menu(label(e), names, acts);
    }

    /** Друга дія ярлика: у його меню другим пунктом і в діях читача екрана. */
    private void secondMenu(List<Store.Entry> list, Store.Entry e, int place) {
        GotEntry g = x -> {
            e.second = x;
            saveEntry(list, e, place);
            say(x == null ? L.t("Другої дії немає") : L.t("Друга дія: ") + label(x));
        };
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити іншу програму"));
        acts.add(() -> pickApp(L.t("Друга дія"), Apps.all(this), a -> g.got(Store.Entry.app(a.component))));
        names.add(L.t("Швидка дія програми"));
        acts.add(() -> {
            if (!Shorts.host(this)) {
                say(L.t("Швидкі дії працюють, коли Ніка Лаунчер — головний екран."));
                return;
            }
            if (e.isApp() && !Shorts.quick(this, Apps.pkg(e.comp)).isEmpty()) pickQuick(e.comp, g);
            else pickApp(L.t("Якої програми?"), Apps.all(this), a -> pickQuick(a.component, g));
        });
        List<Store.Contact> cs = Store.contacts(this);
        if (!cs.isEmpty()) {
            names.add(L.t("Швидкий контакт"));
            acts.add(() -> {
                List<String> n2 = new ArrayList<>();
                List<Runnable> a2 = new ArrayList<>();
                for (Store.Contact c : cs) {
                    n2.add(Dial.label(this, c));
                    a2.add(() -> g.got(Store.Entry.contact(c.id)));
                }
                menu(L.t("Швидкий контакт"), n2, a2);
            });
        }
        names.add(L.t("Ярлик іншої програми: Tasker, чати, сайти"));
        acts.add(() -> pickShortcut(g));
        if (e.second != null) {
            names.add(L.t("Без другої дії"));
            acts.add(() -> g.got(null));
        }
        menu(L.t("Друга дія"), names, acts);
    }

    // ---------- Швидкі дії програм ----------

    private interface GotEntry {
        void got(Store.Entry e);
    }

    private void addQuick(String comp, List<String> names, List<Runnable> acts) {
        List<android.content.pm.ShortcutInfo> q = Shorts.quick(this, Apps.pkg(comp));
        if (q.isEmpty()) return;
        names.add(L.t("Швидкі дії, ") + q.size());
        acts.add(() -> {
            List<String> n2 = new ArrayList<>();
            List<Runnable> a2 = new ArrayList<>();
            for (android.content.pm.ShortcutInfo s : q) {
                n2.add(Shorts.name(s));
                a2.add(() -> Shorts.start(this, s));
            }
            if (!locked()) {
                n2.add(L.t("Винести швидку дію на робочий стіл"));
                a2.add(() -> pickQuick(comp, this::addShortcut));
            }
            menu(Apps.label(this, comp), n2, a2);
        });
    }

    private void pickQuick(String comp, GotEntry g) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (android.content.pm.ShortcutInfo s : Shorts.quick(this, Apps.pkg(comp))) {
            names.add(Shorts.name(s));
            acts.add(() -> {
                Store.Entry e = Shorts.pin(this, s);
                if (e != null) g.got(e);
            });
        }
        if (names.isEmpty()) say(L.t("У цієї програми немає швидких дій"));
        else menu(Apps.label(this, comp), names, acts);
    }

    // ---------- Ярлики інших програм ----------

    private GotEntry shortFor;
    private String shortPkg = "";

    private interface GotIcon {
        void got(Drawable d);
    }

    private GotIcon iconFor;

    private void pickShortcut(GotEntry g) {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> l = new ArrayList<>(pm.queryIntentActivities(new Intent(Intent.ACTION_CREATE_SHORTCUT), 0));
        List<String[]> x = new ArrayList<>();
        for (ResolveInfo r : l) {
            if (r.activityInfo == null || !r.activityInfo.exported) continue;
            String app = String.valueOf(r.activityInfo.applicationInfo.loadLabel(pm)), n = String.valueOf(r.loadLabel(pm));
            x.add(new String[]{app.equals(n) ? app : app + ": " + n, r.activityInfo.packageName, r.activityInfo.name});
        }
        if (x.isEmpty()) {
            say(L.t("На цьому телефоні немає програм, які дають ярлики"));
            return;
        }
        java.text.Collator col = java.text.Collator.getInstance(new Locale("uk", "UA"));
        x.sort((a, b) -> col.compare(a[0], b[0]));
        String[] names = new String[x.size()];
        for (int k = 0; k < names.length; k++) names[k] = x.get(k)[0];
        new AlertDialog.Builder(this).setTitle(L.t("Ярлик якої програми?")).setItems(names, (d, w) -> {
            shortFor = g;
            shortPkg = x.get(w)[1];
            try {
                startActivityForResult(new Intent(Intent.ACTION_CREATE_SHORTCUT).setClassName(x.get(w)[1], x.get(w)[2]), REQ_SHORTCUT);
            } catch (Exception e) {
                Journal.add(this, "ярлик програми: " + e);
                say(L.t("Не вдалося відкрити."));
            }
        }).setNegativeButton(L.t("Скасувати"), null).show();
    }

    /** Ярлики, які програми попросили додати, поки стіл був не на екрані. */
    private void absorb() {
        for (int id : Shorts.takeWidgets(this)) incomingWidget(id);
        List<Store.Entry> l = Shorts.takeIncoming(this);
        if (l.isEmpty()) return;
        List<Store.Entry> ask = new ArrayList<>();
        boolean was = false;
        for (Store.Entry e : l) {
            if (e.ask) ask.add(e);
            else {
                put(cur(), e);
                was = true;
            }
        }
        if (was) commit(() -> {
            if (mode == M_HOME && mv == null) refresh();
        });
        for (Store.Entry e : ask) {
            e.ask = false;
            new AlertDialog.Builder(this).setTitle(L.t("Додати ярлик на робочий стіл?")).setMessage(e.name)
                    .setPositiveButton(L.t("Додати"), (d, w) -> addShortcut(e)).setNegativeButton(L.t("Ні"), null).show();
        }
    }

    /** Версія 6: вибрати програму зі списку і додати її у відкриту папку. */
    private void addToFolder(Store.Entry f) {
        java.util.Set<String> inside = new java.util.HashSet<>();
        for (Store.Entry e : f.items) if (e.isApp()) inside.add(e.comp);
        List<Apps.App> list = new ArrayList<>();
        for (Apps.App a : Apps.all(this)) if (!inside.contains(a.component)) list.add(a);
        if (list.isEmpty()) {
            say(L.t("Усі програми вже в цій папці"));
            return;
        }
        pickApp(L.t("Додати в папку ") + f.name, list, a -> {
            if (Cfg.desk(this)) removeEverywhere(a.component);
            f.items.add(Store.Entry.app(a.component));
            savePages();
            int k = cur().indexOf(f);
            if (folder >= 0) folder = k;
            refresh();
            say(L.t("Додано в папку ") + f.name + ": " + a.label);
        });
    }

    /** Вибрати папку на поточному екрані (або створити нову) і покласти туди ярлик. */
    private void chooseFolder(Store.Entry e) {
        List<Store.Entry> home = cur();
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        for (Store.Entry f : home) {
            if (!f.folder) continue;
            names.add(f.name);
            acts.add(() -> {
                take(home, e);
                f.items.add(e);
                savePages();
                refresh();
                say(L.t("Додано в папку ") + f.name);
            });
        }
        names.add(L.t("Нова папка…"));
        acts.add(() -> askText(L.t("Назва папки"), "", n -> {
            Store.Entry f = Store.Entry.folder(n.isEmpty() ? L.t("Папка") : n);
            take(home, e);
            f.items.add(e);
            put(home, f);
            savePages();
            refresh();
            say(L.t("Створено папку ") + f.name);
        }));
        menu(L.t("В яку папку?"), names, acts);
    }

    // ---------- Жести і дії ----------

    private void act(String a) {
        if (a.startsWith("app:")) {
            Apps.launch(this, a.substring(4));
            return;
        }
        switch (a) {
            case "all": setMode(M_ALL, true); break;
            case "shade": if (!Extra.shade(this)) say(L.t("Телефон не дозволяє відкрити шторку")); break;
            case "lock": lockScreen(); break;
            case "assist": {
                Intent i = new Intent(Intent.ACTION_VOICE_COMMAND);
                if (i.resolveActivity(getPackageManager()) == null) i = new Intent(Intent.ACTION_ASSIST);
                start(i);
                break;
            }
            case "menu": pageMenu(page); break;
            case "settings": setMode(M_SET, true); break;
            case "widgets": setMode(M_WIDGETS, true); break;
            default: break;
        }
    }

    /** Довгий чи подвійний дотик саме до порожнього місця столу. */
    private boolean emptyAt(MotionEvent e) {
        if (mode != M_HOME || folder >= 0 || mv != null) return false;
        if (desk.getVisibility() == View.VISIBLE) {
            View v = board.at(e.getX(), e.getY() + desk.getScrollY());
            return v == null || v.getTag() instanceof Row && ((Row) v.getTag()).gap;
        }
        AbsListView v = view();
        int k = v.pointToPosition((int) e.getX(), (int) e.getY());
        return k < 0 || k >= rows.size() || rows.get(k).gap;
    }

    // ---------- Усі програми ----------

    /** Відкрита група в «Усіх програмах» або null. */
    private String allGroup;

    private Row appRow(Apps.App a) {
        Store.Entry e = Store.Entry.app(a.component);
        Row r = row(badge(e, a.label, false), () -> Apps.launch(this, a.component), () -> allMenu(a));
        r.desc = badge(e, a.label, true);
        r.entry = e;
        return r;
    }

    private Extra.Group openedGroup() {
        if (allGroup != null) for (Extra.Group g : Extra.groups(this)) if (g.id.equals(allGroup)) return g;
        allGroup = null;
        return null;
    }

    private void showAll() {
        rows.clear();
        String q = searchEdit.getText().toString().trim().toLowerCase(Locale.ROOT);
        java.util.Set<String> hid = Extra.hidden(this);
        Extra.Group g = openedGroup();
        int n = 0;
        if (g != null) {
            for (Apps.App a : Apps.all(this)) {
                if (!g.apps.contains(a.component) || hid.contains(a.component)) continue;
                if (!q.isEmpty() && !a.label.toLowerCase(Locale.ROOT).contains(q)) continue;
                rows.add(appRow(a));
                n++;
            }
            if (q.isEmpty()) rows.add(row(L.t("Змінити програми групи"), () -> groupApps(g), null));
            showList(L.t("Група: ") + g.name + ", " + L.count(n), true);
            return;
        }
        if (q.isEmpty()) {
            for (Extra.Group x : Extra.groups(this)) {
                int k = 0;
                for (String c : x.apps) if (!hid.contains(c) && Apps.find(this, c) != null) k++;
                Row r = row(L.t("Група: ") + x.name + ", " + L.count(k), () -> {
                    allGroup = x.id;
                    refresh();
                    say(heading.getText().toString());
                    focusRow(0);
                }, () -> groupMenu(x));
                r.folder = true;
                rows.add(r);
            }
            if (Cfg.on(this, Extra.FREQ, false)) {
                List<String> f = Extra.frequent(this, 6);
                if (!f.isEmpty()) {
                    Row h = row(L.t("Часто вживані"), null, null);
                    h.group = true;
                    rows.add(h);
                    for (String c : f) rows.add(appRow(Apps.find(this, c)));
                    Row h2 = row(L.t("Усі за алфавітом"), null, null);
                    h2.group = true;
                    rows.add(h2);
                }
            }
        }
        for (Apps.App a : Apps.all(this)) {
            if (hid.contains(a.component)) continue;
            if (!q.isEmpty() && !a.label.toLowerCase(Locale.ROOT).contains(q)) continue;
            rows.add(appRow(a));
            n++;
        }
        if (rows.isEmpty()) rows.add(row(L.t("Нічого не знайдено"), null, null));
        showList(L.t("Усі програми") + ", " + L.count(n), true);
    }

    private void allMenu(Apps.App a) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> Apps.launch(this, a.component));
        addQuick(a.component, names, acts);
        if (!locked()) {
            if (!Store.onAnyPage(pages, a.component)) {
                names.add(L.t("Винести на робочий стіл"));
                acts.add(() -> choosePage(L.t("На який екран?"), w -> {
                    Store.Entry e = Store.Entry.app(a.component);
                    put(pages.get(w), e);
                    commit(() -> say(L.t("Винесено на") + " " + pageName(pageOf(e, w))));
                }));
            }
            names.add(L.t("Винести й вибрати місце"));
            acts.add(() -> startMove(Store.Entry.app(a.component), null, false));
            names.add(L.t("Додати на панель знизу"));
            acts.add(() -> dockAdd(Store.Entry.app(a.component)));
        }
        names.add(L.t("Групи цієї програми"));
        acts.add(() -> appGroups(a));
        names.add(L.t("Сховати програму"));
        acts.add(() -> {
            java.util.Set<String> h = Extra.hidden(this);
            h.add(a.component);
            Extra.saveHidden(this, h);
            if (Cfg.desk(this)) {
                removeEverywhere(a.component);
                savePages();
            }
            refresh();
            say(L.t("Сховано. Повернути: Налаштування Лаунчера, «Список програм», «Приховані програми»."));
        });
        names.add(L.t("Про програму"));
        acts.add(() -> Apps.info(this, a.component));
        names.add(L.t("Видалити програму з телефона"));
        acts.add(() -> Apps.uninstall(this, a.component));
        menu(a.label, names, acts);
    }

    // ---------- Групи програм ----------

    private interface EditGroup {
        void edit(Extra.Group g);
    }

    private void editGroup(String id, EditGroup e) {
        List<Extra.Group> l = Extra.groups(this);
        for (Extra.Group g : l) if (g.id.equals(id)) e.edit(g);
        Extra.saveGroups(this, l);
        refresh();
    }

    private void groupMenu(Extra.Group g) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add(L.t("Відкрити"));
        acts.add(() -> {
            allGroup = g.id;
            if (mode != M_ALL) {
                String id = allGroup;
                setMode(M_ALL, false);
                allGroup = id;
            }
            refresh();
            say(heading.getText().toString());
        });
        names.add(L.t("Змінити програми групи"));
        acts.add(() -> groupApps(g));
        names.add(L.t("Перейменувати"));
        acts.add(() -> askText(L.t("Назва групи"), g.name, n -> {
            if (!n.isEmpty()) editGroup(g.id, x -> x.name = n);
        }));
        names.add(L.t("Видалити групу"));
        acts.add(() -> {
            List<Extra.Group> l = Extra.groups(this);
            for (java.util.Iterator<Extra.Group> i = l.iterator(); i.hasNext(); ) if (i.next().id.equals(g.id)) i.remove();
            Extra.saveGroups(this, l);
            refresh();
            say(L.t("Групу видалено, програми лишилися"));
        });
        menu(g.name, names, acts);
    }

    private void groupApps(Extra.Group g) {
        List<Apps.App> all = Apps.all(this);
        String[] n = new String[all.size()];
        boolean[] on = new boolean[n.length];
        for (int k = 0; k < n.length; k++) {
            n[k] = all.get(k).label;
            on[k] = g.apps.contains(all.get(k).component);
        }
        new AlertDialog.Builder(this).setTitle(g.name).setMultiChoiceItems(n, on, (d, w, v) -> on[w] = v)
                .setPositiveButton(L.t("Готово"), (d, w) -> editGroup(g.id, x -> {
                    x.apps.clear();
                    for (int k = 0; k < on.length; k++) if (on[k]) x.apps.add(all.get(k).component);
                    say(x.name + ", " + L.count(x.apps.size()));
                }))
                .setNegativeButton(L.t("Скасувати"), null).show();
    }

    private void newGroup(String comp) {
        askText(L.t("Назва групи"), "", n -> {
            if (n.isEmpty()) return;
            List<Extra.Group> l = Extra.groups(this);
            Extra.Group g = Extra.group(n);
            if (comp != null) g.apps.add(comp);
            l.add(g);
            Extra.saveGroups(this, l);
            refresh();
            if (comp == null) groupApps(g);
            else say(L.t("Групу створено: ") + n);
        });
    }

    private void appGroups(Apps.App a) {
        List<Extra.Group> l = Extra.groups(this);
        if (l.isEmpty()) {
            newGroup(a.component);
            return;
        }
        String[] n = new String[l.size()];
        boolean[] on = new boolean[n.length];
        for (int k = 0; k < n.length; k++) {
            n[k] = l.get(k).name;
            on[k] = l.get(k).apps.contains(a.component);
        }
        new AlertDialog.Builder(this).setTitle(L.t("Групи цієї програми")).setMultiChoiceItems(n, on, (d, w, v) -> on[w] = v)
                .setPositiveButton(L.t("Готово"), (d, w) -> {
                    for (int k = 0; k < on.length; k++) {
                        if (on[k]) l.get(k).apps.add(a.component);
                        else l.get(k).apps.remove(a.component);
                    }
                    Extra.saveGroups(this, l);
                    refresh();
                    say(L.t("Збережено"));
                })
                .setNeutralButton(L.t("Нова група"), (d, w) -> newGroup(a.component))
                .setNegativeButton(L.t("Скасувати"), null).show();
    }

    private void hiddenApps() {
        List<Apps.App> all = Apps.all(this);
        java.util.Set<String> h = Extra.hidden(this);
        String[] n = new String[all.size()];
        boolean[] on = new boolean[n.length];
        for (int k = 0; k < n.length; k++) {
            n[k] = all.get(k).label;
            on[k] = h.contains(all.get(k).component);
        }
        new AlertDialog.Builder(this).setTitle(L.t("Які програми сховати зі списку")).setMultiChoiceItems(n, on, (d, w, v) -> on[w] = v)
                .setPositiveButton(L.t("Готово"), (d, w) -> {
                    java.util.Set<String> s = new java.util.LinkedHashSet<>();
                    for (int k = 0; k < on.length; k++) if (on[k]) s.add(all.get(k).component);
                    Extra.saveHidden(this, s);
                    if (Cfg.desk(this)) {
                        for (String c : s) removeEverywhere(c);
                        savePages();
                    }
                    refresh();
                    say(L.t("Приховано програм: ") + s.size());
                })
                .setNegativeButton(L.t("Скасувати"), null).show();
    }

    // ---------- Лічильник, вигляд, значки, копія ----------

    private void flipBadges() {
        boolean on = !Badges.on(this);
        if (on && !Badges.allowed(this)) {
            new AlertDialog.Builder(this).setTitle(L.t("Лічильник сповіщень"))
                    .setMessage(L.t("Лаунчеру потрібен доступ до сповіщень. Він лише рахує їх: текст не читає і нікуди не надсилає. У списку, що відкриється, увімкніть «Ніка Лаунчер».")
                            + (android.os.Build.VERSION.SDK_INT >= 33 ? "\n\n" + L.t("Якщо телефон пише, що це обмежено: відкрийте «Про програму» Ніка Лаунчера, меню з трьома крапками, «Дозволити обмежені налаштування», і повторіть.") : ""))
                    .setPositiveButton(L.t("Відкрити"), (d, w) -> {
                        Cfg.put(this, Badges.ON, true);
                        start(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                    })
                    .setNeutralButton(L.t("Про програму"), (d, w) -> Apps.info(this, getPackageName() + "/x"))
                    .setNegativeButton(L.t("Скасувати"), null).show();
            return;
        }
        Cfg.put(this, Badges.ON, on);
        showSettings();
    }

    private static final String[] LOOK_NAMES = {"список", "сітка значків", "звичайний, як у більшості телефонів"};

    private int look() {
        return !Cfg.grid(this) ? 0 : Cfg.on(this, Cfg.COMPACT, false) ? 2 : 1;
    }

    private void setLook(int w) {
        Cfg.put(this, Cfg.VIEW, w == 0 ? "list" : "grid");
        Cfg.put(this, Cfg.COMPACT, w == 2);
        if (w == 2) {
            if (Cfg.rows(this) == 0) Cfg.put(this, Cfg.COLS, 4);
            Cfg.put(this, Cfg.FREE, true);
            Cfg.put(this, Cfg.DOCK_ON, true);
            Cfg.put(this, Cfg.BG, "wallpaper");
            if ("none".equals(Extra.gesture(this, Extra.G_DOWN))) Cfg.put(this, Extra.G_DOWN, "shade");
            if (Cfg.dock(this).isEmpty()) {
                List<Store.Entry> d = new ArrayList<>();
                for (String c : Extra.usualDock(this)) d.add(Store.Entry.app(c));
                Cfg.setDock(this, d);
            }
        } else if ("wallpaper".equals(Cfg.p(this).getString(Cfg.BG, ""))) {
            Cfg.put(this, Cfg.BG, "carpathians");
        }
        applyBackground();
        last = state();
    }

    private void pickPack() {
        java.util.Map<String, String> m = IconPack.installed(this);
        if (m.isEmpty()) {
            say(L.t("Наборів значків на телефоні немає. Їх можна встановити з Google Play: шукайте «icon pack»."));
            return;
        }
        List<String> keys = new ArrayList<>(m.keySet());
        String[] n = new String[keys.size() + 1];
        n[0] = L.t("Звичайні значки");
        for (int k = 0; k < keys.size(); k++) n[k + 1] = m.get(keys.get(k));
        choose(L.t("Набір значків"), n, keys.indexOf(Cfg.p(this).getString(IconPack.PREF, "")) + 1, w -> {
            Cfg.put(this, IconPack.PREF, w == 0 ? "" : keys.get(w - 1));
            loadPack();
        });
    }

    private void loadPack() {
        new Thread(() -> {
            IconPack.load(this);
            main.post(() -> {
                Apps.invalidate();
                refresh();
            });
        }).start();
    }

    private String packName() {
        String p = Cfg.p(this).getString(IconPack.PREF, "");
        String n = p.isEmpty() ? null : IconPack.installed(this).get(p);
        return n == null ? L.t("звичайні") : n;
    }

    private void gestureMenu(String g) {
        choose(L.t(Extra.G_NAMES[java.util.Arrays.asList(Extra.G_KEYS).indexOf(g)]), L.all(Extra.A_NAMES),
                Math.max(0, java.util.Arrays.asList(Extra.A_KEYS).indexOf(Extra.gesture(this, g).startsWith("app:") ? "app" : Extra.gesture(this, g))), w -> {
                    if ("app".equals(Extra.A_KEYS[w])) pickApp(L.t("Відкрити програму…"), Apps.all(this), a -> {
                        Cfg.put(this, g, "app:" + a.component);
                        refresh();
                    });
                    else Cfg.put(this, g, Extra.A_KEYS[w]);
                });
    }

    private void saveCopy() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, Backup.fileName()), REQ_SAVE);
        } catch (Exception e) {
            say(L.t("Не вдалося відкрити."));
        }
    }

    private void openCopy() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_LOAD);
            say(L.t("Виберіть файл, назва починається з NikaLauncher-copy"));
        } catch (Exception e) {
            say(L.t("Не вдалося відкрити."));
        }
    }

    private void restoreCopy(Uri u) {
        new AlertDialog.Builder(this).setMessage(L.t("Замінити теперішній робочий стіл і налаштування тими, що в копії?"))
                .setPositiveButton(L.t("Так"), (d, w) -> {
                    try {
                        Cfg.put(this, "restored_at", System.currentTimeMillis());
                        Backup.restore(this, u);
                        Cfg.put(this, "restored_at", System.currentTimeMillis());
                        undo.clear();
                        last = null;
                        L.init(this);
                        boolean again = false;
                        for (List<Store.Entry> l : Store.pages(this)) for (Store.Entry e : Store.widgets(l)) again |= e.wid == 0;
                        Toast.makeText(getApplicationContext(), L.t("Відновлено") + (again ? ". " + L.t("Віджети робочого столу додайте знову: натисніть на місце віджета.") : ""),
                                Toast.LENGTH_LONG).show();
                        recreate();
                    } catch (Throwable e) {
                        Journal.add(this, "відновлення: " + e);
                        say(L.t("Це не копія Ніка Лаунчера або файл пошкоджено"));
                    }
                })
                .setNegativeButton(L.t("Ні"), null).show();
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
        desk.setVisibility(View.GONE);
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
            appsChanged = false;
            Apps.invalidate();
            broken.clear();
            if (mode == M_ALL || mode == M_HOME) refresh();
            else syncDesk();
        }
    };

    // ---------- Перший запуск і вибір програм ----------

    private void firstRun() {
        boolean keypad = getResources().getConfiguration().keyboard == android.content.res.Configuration.KEYBOARD_12KEY;
        if (keypad) {
            welcome();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(L.t("Який робочий стіл вам зручніший?"))
                .setItems(new String[]{L.t("Звичайний: сітка значків і панель знизу"), L.t("Простий список великими рядками")}, (d, w) -> {
                    setLook(w == 0 ? 2 : 0);
                    if (w == 0) Cfg.put(this, Cfg.ROWS, -1);
                    last = state();
                    refresh();
                    welcome();
                })
                .setCancelable(false)
                .show();
    }

    private void welcome() {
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
                        if (checked[k] && !on) put(cur(), Store.Entry.app(comp));
                        if (!checked[k] && on) removeEverywhere(comp);
                    }
                    Cfg.put(this, Cfg.SETUP_DONE, true);
                    commit(() -> {
                        setMode(M_HOME, false);
                        say(pageName(page) + ": " + L.count(real(cur())));
                        askDefaultHome();
                    });
                })
                .setNegativeButton(L.t("Скасувати"), (d, w) -> Cfg.put(this, Cfg.SETUP_DONE, true))
                .show();
    }

    private void removeEverywhere(String comp) {
        for (List<Store.Entry> l : pages) removeIn(l, comp, free());
    }

    private static void removeIn(List<Store.Entry> l, String comp, boolean keep) {
        for (int k = l.size() - 1; k >= 0; k--) {
            Store.Entry e = l.get(k);
            if (e.folder) removeIn(e.items, comp, false);
            else if (e.isApp() && e.comp.equals(comp)) {
                if (keep) l.set(k, Store.Entry.gap());
                else l.remove(k);
            }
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
                pages.add(new Store.Page());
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
        look.add(opt(L.t("Вигляд"), L.t(LOOK_NAMES[look()]), () -> choose(L.t("Вигляд"), L.all(LOOK_NAMES), look(), this::setLook)));
        if (Cfg.grid(this)) look.add(opt(L.t("Порожні місця між ярликами"), yesNo(Cfg.on(this, Cfg.FREE, false)), () -> {
            Cfg.put(this, Cfg.FREE, !Cfg.on(this, Cfg.FREE, false));
            showSettings();
        }));
        look.add(row(L.t("Додати ярлик іншої програми: Tasker, чати, сайти"), () -> pickShortcut(this::addShortcut), null));
        look.add(opt(L.t("Розкладку замкнено"), yesNo(locked()), this::flipLock));
        if (!undo.isEmpty()) look.add(row(L.t("Повернути останню зміну"), this::undoLast, null));
        look.add(opt(L.t("Лічильник сповіщень на ярликах"), Badges.on(this) && !Badges.allowed(this) ? L.t("немає доступу") : yesNo(Badges.on(this)), this::flipBadges));
        look.add(opt(L.t("Набір значків"), packName(), this::pickPack));
        // Версія 7: панель швидкого запуску внизу.
        look.add(opt(L.t("Панель знизу"), yesNo(Cfg.dockOn(this)), () -> {
            Cfg.put(this, Cfg.DOCK_ON, !Cfg.dockOn(this));
            // Панель забирає або звільняє місце: щоб сітка одразу рахувала правильно, не чекаючи робочого столу.
            int d = (dockScroll.getHeight() > 0 ? dockScroll.getHeight() : dp(76)) * (Cfg.dockOn(this) ? -1 : 1);
            heights.replaceAll((k, h) -> h + d);
            Cfg.put(this, "last_grid_h", Cfg.p(this).getInt("last_grid_h", 0) + d);
            showSettings();
        }));
        look.add(opt(L.t("Скільки ярликів видно на панелі"), String.valueOf(Cfg.dockVisible(this)), () -> {
            String[] n = {"3", "4", "5", "6"};
            choose(L.t("Скільки ярликів видно на панелі"), n, Cfg.dockVisible(this) - 3, w -> Cfg.put(this, Cfg.DOCK_VIS, w + 3));
        }));
        look.add(opt(L.t("Сітка робочого столу"), L.cols(Cfg.cols(this)) + ", " + rowsName(Cfg.rows(this)), this::gridMenu));
        if (Cfg.grid(this)) {
            look.add(opt(L.t("Розмір значків"), L.t(ICON_NAMES[Cfg.icons(this)]),
                    () -> choose(L.t("Розмір значків"), L.all(ICON_NAMES), Cfg.icons(this), w -> Cfg.put(this, Cfg.ICONS, w))));
            look.add(opt(L.t("Назви під значками"), L.t(LINE_NAMES[2 - Cfg.lines(this)]),
                    () -> choose(L.t("Назви під значками"), L.all(LINE_NAMES), 2 - Cfg.lines(this), w -> Cfg.put(this, Cfg.LINES, 2 - w))));
        }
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

        List<Row> al = new ArrayList<>();
        al.add(opt(L.t("Часто вживані зверху"), yesNo(Cfg.on(this, Extra.FREQ, false)), () -> {
            Cfg.put(this, Extra.FREQ, !Cfg.on(this, Extra.FREQ, false));
            showSettings();
        }));
        al.add(opt(L.t("Приховані програми"), String.valueOf(Extra.hidden(this).size()), this::hiddenApps));
        al.add(row(L.t("Створити групу програм"), () -> newGroup(null), null));
        if (android.os.Build.VERSION.SDK_INT >= 26) al.add(row(L.t("Розкласти програми по групах автоматично"), () -> {
            int n = Extra.autoGroups(this);
            showSettings();
            say(n == 0 ? L.t("Нових груп не вийшло: програми не вказали свого виду") : L.t("Створено груп: ") + n);
        }, null));
        for (Extra.Group g : Extra.groups(this)) al.add(row(L.t("Група: ") + g.name + ", " + L.count(g.apps.size()), () -> groupMenu(g), null));
        group("apps", L.t("Список програм"), al);

        List<Row> ge = new ArrayList<>();
        for (String g : Extra.G_KEYS) {
            ge.add(opt(L.t(Extra.G_NAMES[java.util.Arrays.asList(Extra.G_KEYS).indexOf(g)]), Extra.gestureName(this, g), () -> gestureMenu(g)));
        }
        group("gest", L.t("Жести на робочому столі"), ge);

        List<Row> bk = new ArrayList<>();
        bk.add(row(L.t("Зберегти копію робочого столу"), this::saveCopy, null));
        bk.add(row(L.t("Відновити з копії"), this::openCopy, null));
        group("copy", L.t("Резервна копія"), bk);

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
            Store.Entry e = Store.Entry.contact(sc.id);
            put(pages.get(w), e);
            commit(() -> {
                refresh();
                say(L.t("Винесено на") + " " + pageName(pageOf(e, w)));
            });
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
            for (List<Store.Entry> p : pages) Store.clean(this, p, free());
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
        } else if (req == REQ_BIND_DESK || req == REQ_CONF_DESK) {
            deskResult(req, res);
        } else if (req == REQ_CONF_WIDGET) {
            if (res == RESULT_OK) widgetReady(pendingWidget);
            else host.deleteAppWidgetId(pendingWidget);
        } else if (req == REQ_SHORTCUT) {
            GotEntry g = shortFor;
            shortFor = null;
            boolean tasker = shortPkg.startsWith("net.dinglisch.android.tasker");
            Store.Entry e = res == RESULT_OK ? Shorts.fromResult(this, data) : null;
            if (e == null) Journal.add(this, "ярлик від " + shortPkg + ": немає, відповідь " + res);
            if (e == null && tasker) info("Tasker", L.t("Цей ярлик додайте з самої програми Tasker: відкрийте завдання, потім «Додати на головний екран»."), null, null);
            else if (e == null && res != RESULT_OK) return;
            else if (e == null) say(L.t("Програма не дала ярлика"));
            else if (g != null) g.got(e);
            else addShortcut(e);
        } else if (req == REQ_ICON) {
            GotIcon g = iconFor;
            iconFor = null;
            if (res != RESULT_OK || data == null || data.getData() == null || g == null) return;
            try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                Drawable d = Drawable.createFromStream(in, "icon");
                if (d == null) throw new java.io.IOException("not an image");
                g.got(d);
            } catch (Throwable e) {
                Journal.add(this, "картинка для значка: " + e);
                say(L.t("Цю картинку не вдалося прочитати"));
            }
        } else if (req == REQ_SAVE && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                Backup.write(this, data.getData());
                say(L.t("Копію збережено. У ній є номери швидких контактів, тож не публікуйте її."));
            } catch (Throwable e) {
                Journal.add(this, "копія: " + e);
                say(L.t("Не вдалося зберегти копію"));
            }
        } else if (req == REQ_LOAD && res == RESULT_OK && data != null && data.getData() != null) {
            restoreCopy(data.getData());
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
        // Разом з Нікою Телефон 17: значок програми з'явився або зник, поки лаунчер був не на екрані.
        if (appsChanged) packages.onReceive(this, new Intent(Intent.ACTION_PACKAGE_CHANGED));
        Announce.view = listView;
        Updater.resumeIfAllowed(this, this::say);
        if (mode == M_WIDGETS) updateInfo();
        absorb();
        Badges.changed = this::updateBadges;
        updateBadges();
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
        Badges.changed = null;
    }

    /** Кількість сповіщень змінилася: міняємо лише написи, місце в списку й фокус лишаються. */
    private void updateBadges() {
        if (!Badges.on(this) || mv != null) return;
        boolean was = false;
        for (Row r : rows) {
            Store.Entry e = r.entry;
            if (e == null || r.target || !(e.isApp() || e.folder)) continue;
            String t = e.folder ? L.t("Папка: ") + label(e) + ", " + L.count(e.items.size()) : label(e);
            String d = badge(e, t, true);
            if (d.equals(r.desc)) continue;
            r.desc = d;
            r.text = badge(e, t, false);
            was = true;
        }
        if (was) redraw();
        if (dockScroll.getVisibility() != View.VISIBLE) return;
        for (int k = 0; k < dockRow.getChildCount(); k++) {
            View v = dockRow.getChildAt(k);
            if (!(v.getTag() instanceof Store.Entry)) continue;
            Store.Entry e = (Store.Entry) v.getTag();
            ((Button) v).setText(badge(e, label(e), false));
            v.setContentDescription(badge(e, label(e), true));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncShorts(null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            if (shortsWatch != null) ((LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE)).unregisterCallback(shortsWatch);
        } catch (Exception ignored) { }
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
            if (mv != null) {
                cancelMove();
                return;
            }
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
        if (mv != null) {
            cancelMove();
            return;
        }
        if (mode == M_ALL && allGroup != null) {
            allGroup = null;
            refresh();
            say(heading.getText().toString());
            return;
        }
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
