package ua.nika.launcher;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

/**
 * Збірка 25: робочий стіл з вибраною кількістю рядів і з віджетами. GridView не вміє елементів на кілька клітинок, тому тут
 * кожен елемент сам каже, які клітинки займає. Елементи додаються рядами, зліва направо, у цьому ж порядку їх читає екранний читач.
 */
final class Board extends ViewGroup {
    static final class At extends LayoutParams {
        int x, y, w = 1, h = 1;
        /** Висота в простому списку, пікселі; 0 — за вмістом. */
        int px;

        At() {
            super(MATCH_PARENT, WRAP_CONTENT);
        }
    }

    int cols = 1, rows = 1, rowPx = 1;
    /** Простий список: одне під одним, кожен своєї висоти. */
    boolean list;

    Board(Context c) {
        super(c);
    }

    private int left(int width, int col) {
        return width * col / cols;
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), all = 0;
        for (int k = 0; k < getChildCount(); k++) {
            View v = getChildAt(k);
            At a = (At) v.getLayoutParams();
            if (list) {
                v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), a.px > 0 ? MeasureSpec.makeMeasureSpec(a.px, MeasureSpec.EXACTLY)
                        : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                all += v.getMeasuredHeight();
            } else {
                v.measure(MeasureSpec.makeMeasureSpec(left(w, a.x + a.w) - left(w, a.x), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(rowPx * a.h, MeasureSpec.EXACTLY));
            }
        }
        setMeasuredDimension(w, list ? all : rowPx * rows);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int y = 0, w = r - l;
        for (int k = 0; k < getChildCount(); k++) {
            View v = getChildAt(k);
            At a = (At) v.getLayoutParams();
            int x = list ? 0 : left(w, a.x), top = list ? y : a.y * rowPx;
            v.layout(x, top, x + v.getMeasuredWidth(), top + v.getMeasuredHeight());
            y += v.getMeasuredHeight();
        }
    }

    /** Елемент у цій точці або null. */
    View at(float x, float y) {
        for (int k = 0; k < getChildCount(); k++) {
            View v = getChildAt(k);
            if (x >= v.getLeft() && x < v.getRight() && y >= v.getTop() && y < v.getBottom()) return v;
        }
        return null;
    }

    int cell(float x, float y) {
        if (list || getWidth() == 0) return -1;
        int row = (int) (y / rowPx), col = Math.min(cols - 1, (int) (x * cols / getWidth()));
        return row < 0 || row >= rows || col < 0 ? -1 : row * cols + col;
    }

    interface Size {
        void size(int w, int h);
    }

    /** Тут стоїть сітка: дає їй справжнє вільне місце і ловить змахи поверх ярликів та віджетів. */
    static final class Scroll extends ScrollView {
        final Board board;
        Size size;
        GestureDetector gestures;

        Scroll(Context c) {
            super(c);
            board = new Board(c);
            setFillViewport(false);
            addView(board, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            if (size != null) size.size(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs));
            super.onMeasure(ws, hs);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            if (gestures != null && gestures.onTouchEvent(e) && e.getActionMasked() == MotionEvent.ACTION_UP) {
                // Це був змах, а не натискання на ярлик під пальцем.
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(c);
                c.recycle();
                return true;
            }
            super.dispatchTouchEvent(e);
            return true;
        }
    }
}
