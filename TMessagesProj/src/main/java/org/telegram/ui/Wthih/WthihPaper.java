package org.telegram.ui.Wthih;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** The look of a case file: a cardboard folder with sheets of paper in it, in any app theme. */
final class WthihPaper {

    static final int FOLDER = 0xffd6b47c;
    static final int PAPER = 0xfffbf5e6;
    static final int INK = 0xff231b14;
    static final int SOFT = 0xff6e5a44;
    static final int RED = 0xffc1121f;
    static final int BADGE = 0xff2b1d12;
    static final int GOLD = 0xffe0b65a;

    private WthihPaper() {
    }

    static Typeface gothic() {
        return AndroidUtilities.getTypeface("fonts/wthih_gothic.ttf");
    }

    static Typeface stamp() {
        return AndroidUtilities.getTypeface("fonts/wthih_stamp.ttf");
    }

    static Typeface marck() {
        return AndroidUtilities.getTypeface("fonts/wthih_marck.ttf");
    }

    static Typeface hand() {
        return AndroidUtilities.getTypeface("fonts/wthih_hand.ttf");
    }

    static Typeface mono() {
        return AndroidUtilities.getTypeface("fonts/wthih_mono.ttf");
    }

    static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    /**
     * A folder-coloured bottom sheet around the given column; not shown yet. Scrolling never drags it
     * closed: it closes by the cross, the back gesture or a tap outside.
     */
    static BottomSheet sheet(Context context, Theme.ResourcesProvider resources, LinearLayout content) {
        BottomSheet sheet = new BottomSheet(context, true, resources) {
            {
                // Not through the setter: the view it touches does not exist before show().
                allowNestedScroll = false;
            }
        };
        sheet.setCanDismissWithSwipe(false);
        content.setPadding(0, AndroidUtilities.dp(34), 0, AndroidUtilities.dp(18));
        NestedScrollView scroll = new NestedScrollView(context);
        scroll.addView(content);
        // A full-height sheet reaches the top of the screen: keep the text out from under the status bar.
        FrameLayout frame = new FrameLayout(context);
        frame.setPadding(0, AndroidUtilities.statusBarHeight, 0, 0);
        frame.addView(scroll);
        TextView close = new TextView(context);
        close.setText("✕");
        close.setContentDescription("Закрыть");
        close.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        close.setTextColor(SOFT);
        close.setGravity(Gravity.CENTER);
        close.setBackground(Theme.getSelectorDrawable(0x22000000, false));
        close.setOnClickListener(v -> sheet.dismiss());
        frame.addView(close, LayoutHelper.createFrame(44, 40, Gravity.TOP | Gravity.RIGHT, 0, 2, 6, 0));
        sheet.setCustomView(frame);
        sheet.setBackgroundColor(FOLDER);
        sheet.fixNavigationBar(FOLDER);
        return sheet;
    }

    static TextView text(LinearLayout parent, CharSequence value, int size, int color, Typeface face) {
        TextView view = new TextView(parent.getContext());
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTextColor(color);
        if (face != null) {
            view.setTypeface(face);
        }
        view.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(4), AndroidUtilities.dp(18), AndroidUtilities.dp(4));
        parent.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return view;
    }

    static GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(AndroidUtilities.dp(radius));
        return drawable;
    }

    static void clickable(android.view.View view, int color, int radius, Runnable action) {
        view.setBackground(new LayerDrawable(new android.graphics.drawable.Drawable[]{
                round(color, radius), Theme.getSelectorDrawable(0x22000000, false)}));
        view.setOnClickListener(v -> once(action));
    }

    private static long lastClick;

    /** A second tap while the first is still closing a window must not open two of the next one. */
    static void once(Runnable action) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastClick > 400) {
            lastClick = now;
            action.run();
        }
    }

    /** A sheet of paper lying in the folder. */
    static LinearLayout page(LinearLayout parent, int color) {
        LinearLayout page = column(parent.getContext());
        page.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(10));
        page.setBackground(round(color, 6));
        page.setElevation(AndroidUtilities.dp(2));
        parent.addView(page, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 6, 12, 4));
        return page;
    }

    /** A big button: filled with ink or red. */
    static TextView button(LinearLayout parent, CharSequence value, int fill, Runnable action) {
        TextView view = text(parent, value, 16, PAPER, stamp());
        view.setGravity(Gravity.CENTER);
        view.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12), AndroidUtilities.dp(12));
        clickable(view, fill, 10, action);
        ((LinearLayout.LayoutParams) view.getLayoutParams()).setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(6), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
        return view;
    }

    /** A quiet text link. */
    static TextView link(LinearLayout parent, CharSequence value, Runnable action) {
        TextView view = text(parent, value, 14, SOFT, mono());
        view.setGravity(Gravity.CENTER);
        view.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
        view.setBackground(Theme.getSelectorDrawable(0x22000000, false));
        view.setOnClickListener(v -> once(action));
        return view;
    }

    /** A bookmark tab sticking out of the folder above its page. */
    static TextView tab(LinearLayout parent, CharSequence value, int color, Runnable action) {
        TextView view = new TextView(parent.getContext());
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        view.setTextColor(PAPER);
        view.setTypeface(stamp());
        view.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(8), AndroidUtilities.dp(14), AndroidUtilities.dp(8));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        float r = AndroidUtilities.dp(12);
        shape.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        view.setBackground(shape);
        view.setOnClickListener(v -> action.run());
        parent.addView(view, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 20, 10, 20, 0));
        return view;
    }
}
