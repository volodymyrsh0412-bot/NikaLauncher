package ua.nika.launcher;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Збірка 25: той самий AppWidgetHost, але помилка віджета не закриває робочий стіл. */
final class DeskHost extends AppWidgetHost {
    DeskHost(Context c, int id) {
        super(c, id);
    }

    @Override
    protected AppWidgetHostView onCreateView(Context c, int id, AppWidgetProviderInfo info) {
        return new Live(c);
    }

    static final class Live extends AppWidgetHostView {
        private boolean desk;
        Runnable bad;

        Live(Context c) {
            super(c);
        }

        /**
         * На робочому столі назву віджета читає окремий елемент під ним. Якщо назва стоїть і тут, екранний читач читає лише її,
         * а текст і кнопки всередині пропускає.
         */
        void desk(Runnable bad) {
            desk = true;
            this.bad = bad;
            super.setContentDescription(null);
        }

        @Override
        public void setContentDescription(CharSequence s) {
            super.setContentDescription(desk ? null : s);
        }

        @Override
        protected View getErrorView() {
            return desk ? broken(getContext()) : super.getErrorView();
        }

        private void fail(Throwable e) {
            Runnable r = bad;
            bad = null;
            Journal.add(getContext(), "віджет: " + e);
            if (r != null) post(r);
        }

        @Override
        protected void onMeasure(int w, int h) {
            try {
                super.onMeasure(w, h);
            } catch (RuntimeException e) {
                if (!desk) throw e;
                setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
                fail(e);
            }
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            try {
                super.dispatchDraw(c);
            } catch (RuntimeException e) {
                if (!desk) throw e;
                fail(e);
            }
        }
    }

    static TextView broken(Context c) {
        TextView t = new TextView(c);
        t.setText(L.t("Віджет не працює"));
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /** Місце віджета на столі: знизу елемент для екранного читача (назва, розмір, дії), над ним сам віджет. */
    static final class Frame extends FrameLayout {
        final View handle;
        View body;
        private float x, y;
        private boolean held;
        private final int slop;
        private Runnable menu;
        private long opened = 0;
        private final Runnable hold = () -> {
            held = true;
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            open();
        };

        Frame(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            handle = new View(c);
            handle.setId(View.generateViewId());
            handle.setFocusable(true);
            addView(handle, new LayoutParams(-1, -1));
        }

        void menu(Runnable r) {
            menu = r;
            handle.setOnClickListener(v -> open());
            handle.setOnLongClickListener(v -> {
                open();
                return true;
            });
        }

        /** Довгий дотик можуть помітити і рамка, і елемент під віджетом: меню відкриваємо один раз. */
        private void open() {
            long t = android.os.SystemClock.uptimeMillis();
            if (menu == null || t - opened < 700) return;
            opened = t;
            menu.run();
        }

        void body(View v) {
            if (body != null) removeView(body);
            body = v;
            v.setId(View.generateViewId());
            v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            v.setAccessibilityTraversalAfter(handle.getId());
            addView(v, new LayoutParams(-1, -1));
        }

        /** Довге натискання — меню віджета, хоч би на що всередині натиснули. */
        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    held = false;
                    x = e.getX();
                    y = e.getY();
                    postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(e.getX() - x) > slop || Math.abs(e.getY() - y) > slop) removeCallbacks(hold);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(hold);
                    break;
                default:
            }
            return held;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) removeCallbacks(hold);
            return held || super.onTouchEvent(e);
        }

        @Override
        public void requestDisallowInterceptTouchEvent(boolean no) {
            if (no) removeCallbacks(hold);
            super.requestDisallowInterceptTouchEvent(no);
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(hold);
            super.onDetachedFromWindow();
        }
    }
}
