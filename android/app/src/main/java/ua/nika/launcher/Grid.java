package ua.nika.launcher;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Збірка 25: сітка робочого столу. Тут лише рахунок, без екрана телефона, тому все можна перевірити окремо.
 * Ярлики лежать списком і займають вільні клітинки рядами, зліва направо; віджет стоїть на своєму місці, ярлики його обходять.
 * Рядів 0 означає «скільки треба, із прокруткою».
 */
final class Grid {
    /** Найменша клітинка, dp. */
    static final int MIN = 48;
    static final int MIN_COLS = 3, MAX_COLS = 8, MIN_ROWS = 4, MAX_ROWS = 12;
    /** Менших рядів, ніж 56 dp, «автоматично» не робить: далі вже краще інший екран. */
    private static final int AUTO_MIN = 56;

    private Grid() { }

    static int maxCols(float wDp) {
        return Math.max(1, Math.min(MAX_COLS, (int) (wDp / MIN)));
    }

    static int maxRows(float hDp) {
        return Math.max(1, Math.min(MAX_ROWS, (int) (hDp / MIN)));
    }

    /** «Автоматично»: скільки рядів зручної висоти cellDp. */
    static int autoRows(float hDp, float cellDp) {
        return Math.max(1, Math.min(maxRows(hDp), (int) (hDp / Math.max(MIN, cellDp))));
    }

    /** «Автоматично»: скільки рядів щонайбільше, коли ярликів багато. */
    static int autoMost(float hDp, float cellDp) {
        return Math.max(autoRows(hDp, cellDp), Math.min(MAX_ROWS, (int) (hDp / AUTO_MIN)));
    }

    /** Висота ряду: усі однакові, разом заповнюють місце; якщо не вміщаються по 48 dp, буде прокрутка. */
    static int rowPx(int height, int rows, int minPx) {
        return Math.max(minPx, height / Math.max(1, rows));
    }

    /** Вигляд клітинки, пікселі. */
    static final class Look {
        int icon, lines;
        float text;
    }

    /**
     * Значок і назва під клітинку w на h. font — звичайна висота літер, small — найменша; want — бажаний значок (0 — автоматично).
     */
    static Look look(int w, int h, float font, float small, int lines, int want, float density) {
        Look l = new Look();
        int pad = Math.round(2 * density), room = h - 2 * pad, least = Math.round(24 * density);
        int most = Math.min(want > 0 ? want : Math.round(64 * density), w - 2 * pad);
        for (int n = lines; n > 0; n--) {
            for (float t = font; ; t = Math.max(small, t - density)) {
                int icon = Math.min(most, room - (int) Math.ceil(n * t * 1.25f) - pad);
                if (icon >= Math.min(least, most)) {
                    l.icon = icon;
                    l.lines = n;
                    l.text = t;
                    return l;
                }
                if (t <= small) break;
            }
        }
        l.icon = Math.max(1, Math.min(most, room));
        l.text = small;
        return l;
    }

    // ---------- Де що стоїть ----------

    static final class Layout {
        final int cols, rows;
        /** Віджет -> стовпець, ряд, ширина, висота. */
        final Map<Store.Entry, int[]> at = new IdentityHashMap<>();
        /** Віджети, яким не вистачило рядів: показані нижче. */
        final List<Store.Entry> out = new ArrayList<>();
        final BitSet busy = new BitSet();
        private final int[] cells;
        private int need = 0;

        Layout(List<Store.Entry> page, int cols, int rows) {
            this.cols = Math.max(1, cols);
            this.rows = rows;
            List<Store.Entry> later = new ArrayList<>();
            for (Store.Entry e : Store.widgets(page)) {
                int w = width(e), h = height(e);
                if (e.x < 0 || e.y < 0 || e.x + w > this.cols || rows > 0 && e.y + h > rows || !clear(e.x, e.y, w, h)) later.add(e);
                else set(e, e.x, e.y, w, h);
            }
            for (Store.Entry e : later) {
                int w = width(e), h = height(e);
                int c = find(w, h, rows);
                if (c < 0) {
                    out.add(e);
                    c = find(w, h, 0);
                }
                set(e, c % this.cols, c / this.cols, w, h);
            }
            cells = new int[page.size()];
            int c = -1;
            for (int k = 0; k < cells.length; k++) {
                c = busy.nextClearBit(c + 1);
                cells[k] = c;
                need = Math.max(need, c / this.cols + 1);
            }
        }

        private int width(Store.Entry e) {
            return Math.max(1, Math.min(cols, e.w));
        }

        private int height(Store.Entry e) {
            return Math.max(1, Math.min(rows > 0 ? rows : MAX_ROWS, e.h));
        }

        private boolean clear(int x, int y, int w, int h) {
            for (int j = y; j < y + h; j++) for (int i = x; i < x + w; i++) if (busy.get(j * cols + i)) return false;
            return true;
        }

        private int find(int w, int h, int limit) {
            for (int y = 0; limit <= 0 || y + h <= limit; y++) for (int x = 0; x + w <= cols; x++) if (clear(x, y, w, h)) return y * cols + x;
            return -1;
        }

        private void set(Store.Entry e, int x, int y, int w, int h) {
            at.put(e, new int[]{x, y, w, h});
            for (int j = y; j < y + h; j++) busy.set(j * cols + x, j * cols + x + w);
            need = Math.max(need, y + h);
        }

        /** Клітинка ярлика з номером k у списку; за кінцем списку — наступні вільні. */
        int cell(int k) {
            if (k < cells.length) return cells[k];
            int c = cells.length == 0 ? -1 : cells[cells.length - 1];
            for (int j = cells.length; j <= k; j++) c = busy.nextClearBit(c + 1);
            return c;
        }

        /** Номер у списку для клітинки; -1 — там віджет. */
        int index(int cell) {
            return busy.get(cell) ? -1 : cell - busy.get(0, cell).cardinality();
        }

        /** Скільки рядів зайнято. */
        int need() {
            return need;
        }

        int area() {
            return busy.cardinality();
        }

        /** Клітинок для ярликів, коли рядів n. */
        int room(int n) {
            return n * cols - busy.get(0, n * cols).cardinality();
        }

        /** Записати справжні місця віджетів. */
        void keep() {
            for (Map.Entry<Store.Entry, int[]> m : at.entrySet()) {
                Store.Entry e = m.getKey();
                int[] r = m.getValue();
                e.x = r[0];
                e.y = r[1];
                e.w = r[2];
                e.h = r[3];
            }
        }
    }

    /** Скільки клітинок зайнято разом із порожніми місцями між ярликами. */
    static int used(List<Store.Entry> page) {
        int n = page.size();
        while (n > 0 && page.get(n - 1).gap) n--;
        for (Store.Entry e : Store.widgets(page)) n += Math.max(1, e.w) * Math.max(1, e.h);
        return n;
    }

    // ---------- Віджети ----------

    /** Клітинки, де може стояти лівий верхній кут віджета e розміром w на h. free — ярлики не зсуваються, потрібне порожнє місце. */
    static List<Integer> spots(List<Store.Entry> page, Store.Entry e, int w, int h, int cols, int rows, boolean free) {
        List<Integer> out = new ArrayList<>();
        w = Math.max(1, Math.min(cols, w));
        h = Math.max(1, Math.min(rows > 0 ? rows : MAX_ROWS, h));
        Layout l = new Layout(page, cols, rows);
        BitSet no = new BitSet();
        no.or(l.busy);
        int[] own = e == null ? null : l.at.get(e);
        if (own != null) for (int j = own[1]; j < own[1] + own[3]; j++) no.clear(j * cols + own[0], j * cols + own[0] + own[2]);
        int others = no.cardinality(), icons = 0;
        for (int k = 0; k < page.size(); k++) {
            if (page.get(k).gap) continue;
            icons++;
            if (free) no.set(l.cell(k));
        }
        if (!free && rows > 0 && cols * rows - others - icons < w * h) return out;
        int last = rows > 0 ? rows : l.need() + h;
        for (int y = 0; y + h <= last; y++) for (int x = 0; x + w <= cols; x++) {
            boolean ok = true;
            for (int j = y; j < y + h && ok; j++) {
                int busy = no.nextSetBit(j * cols + x);
                ok = busy < 0 || busy >= j * cols + x + w;
            }
            if (ok) out.add(y * cols + x);
        }
        return out;
    }

    /** Поставити віджет (новий або той, що вже тут) у клітинку cell. Місце має бути зі spots. */
    static void put(List<Store.Entry> page, Store.Entry e, int cell, int w, int h, int cols, int rows, boolean free) {
        Map<Integer, Store.Entry> icons = icons(page, cols, rows);
        List<Store.Entry> ws = Store.widgets(page);
        boolean has = false;
        for (Store.Entry x : ws) has |= x == e;
        if (!has) ws.add(e);
        e.x = cell % cols;
        e.y = cell / cols;
        e.w = Math.max(1, Math.min(cols, w));
        e.h = Math.max(1, Math.min(rows > 0 ? rows : MAX_ROWS, h));
        if (free) back(page, icons, cols, rows);
    }

    /** Забрати віджет; ярлики лишаються на своїх місцях. */
    static void remove(List<Store.Entry> page, Store.Entry e, int cols, int rows, boolean free) {
        Map<Integer, Store.Entry> icons = icons(page, cols, rows);
        List<Store.Entry> ws = Store.widgets(page);
        for (int k = ws.size() - 1; k >= 0; k--) if (ws.get(k) == e) ws.remove(k);
        if (free) back(page, icons, cols, rows);
    }

    private static Map<Integer, Store.Entry> icons(List<Store.Entry> page, int cols, int rows) {
        Layout l = new Layout(page, cols, rows);
        l.keep();
        Map<Integer, Store.Entry> m = new java.util.TreeMap<>();
        for (int k = 0; k < page.size(); k++) if (!page.get(k).gap) m.put(l.cell(k), page.get(k));
        return m;
    }

    /** Знову скласти список так, щоб кожен ярлик лишився у своїй клітинці. */
    private static void back(List<Store.Entry> page, Map<Integer, Store.Entry> icons, int cols, int rows) {
        page.clear();
        Layout l = new Layout(page, cols, rows);
        for (Map.Entry<Integer, Store.Entry> m : icons.entrySet()) {
            int k = l.index(m.getKey());
            while (page.size() < k) page.add(Store.Entry.gap());
            page.add(m.getValue());
        }
    }

    // ---------- Що не вмістилося ----------

    static final class Fit {
        int moved = 0;
        /** Номери екранів (від нуля), куди перенесено. */
        final TreeSet<Integer> to = new TreeSet<>();
    }

    /**
     * Зробити так, щоб на кожному екрані вміщалося: спершу прибрати порожні місця (з кінця), потім останні ярлики перенести
     * на наступні екрани, де є місце, зберігаючи порядок; якщо такого екрана немає — створити. rows — рядів на кожному екрані
     * (0 — без межі), fresh — на новому. all — перевірити всі екрани, інакше лише ті, де щойно щось додали.
     */
    static Fit fit(List<List<Store.Entry>> pages, int cols, int[] rows, int fresh, boolean free, boolean all) {
        Fit f = new Fit();
        List<List<Store.Entry>> icons = new ArrayList<>(), widgets = new ArrayList<>();
        for (int p = 0; p < pages.size(); p++) {
            List<Store.Entry> page = pages.get(p), more = new ArrayList<>(), big = new ArrayList<>();
            icons.add(more);
            widgets.add(big);
            Store.trim(page);
            int r = p < rows.length ? rows[p] : fresh;
            if (r <= 0 || !all && used(page) <= Store.was(page)) {
                if (all) new Layout(page, cols, r).keep();
                continue;
            }
            Layout l = new Layout(page, cols, r);
            big.addAll(l.out);
            if (!big.isEmpty()) {
                Store.widgets(page).removeAll(big);
                l = new Layout(page, cols, r);
            }
            l.keep();
            int room = l.room(r);
            for (int k = page.size() - 1; k >= 0 && page.size() > room; k--) if (page.get(k).gap) page.remove(k);
            while (page.size() > room) more.add(0, page.remove(page.size() - 1));
        }
        int n = pages.size();
        for (int p = 0; p < n; p++) {
            for (Store.Entry e : widgets.get(p)) {
                for (int q = p + 1; ; q++) {
                    if (q == pages.size()) pages.add(new Store.Page());
                    int r = q < rows.length ? rows[q] : fresh;
                    List<Integer> s = spots(pages.get(q), null, e.w, e.h, cols, r, free);
                    if (s.isEmpty() && !(q >= n && used(pages.get(q)) == 0)) continue;
                    put(pages.get(q), e, s.isEmpty() ? 0 : s.get(0), e.w, e.h, cols, r, free);
                    f.moved++;
                    f.to.add(q);
                    break;
                }
            }
            int q = p + 1;
            for (Store.Entry e : icons.get(p)) {
                for (; ; q++) {
                    if (q == pages.size()) pages.add(new Store.Page());
                    if (add(pages.get(q), e, cols, q < rows.length ? rows[q] : fresh, free)) break;
                }
                f.moved++;
                f.to.add(q);
            }
        }
        return f;
    }

    /** Є місце ще для одного ярлика. */
    static boolean hasRoom(List<Store.Entry> page, int cols, int rows, boolean free) {
        if (rows <= 0) return true;
        if (free) for (Store.Entry e : page) if (e.gap) return true;
        return page.size() < new Layout(page, cols, rows).room(rows);
    }

    private static boolean add(List<Store.Entry> page, Store.Entry e, int cols, int rows, boolean free) {
        if (!hasRoom(page, cols, rows, free)) return false;
        if (free) for (int k = 0; k < page.size(); k++) if (page.get(k).gap) {
            page.set(k, e);
            return true;
        }
        page.add(e);
        return true;
    }
}
