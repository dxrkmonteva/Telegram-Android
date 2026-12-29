package org.telegram.ui.Wthih;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

/** Round floating button that can be dragged; it sticks to a side edge and remembers its place. */
class WthihButton extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Theme.ResourcesProvider resourcesProvider;
    private final Runnable longPress;
    private Runnable onTap;
    private boolean busy;
    private boolean ready;
    /** 0: fully shown; 1: idle, faded and partly behind the edge. */
    private float peek;
    private ValueAnimator peekAnimator;
    private boolean dragging;
    private boolean longPressed;
    private float downX, downY, startX, startY;
    private int minY, maxY;
    private final Runnable rest = () -> {
        if (!busy && !ready && !dragging) {
            animatePeek(1f);
        }
    };

    WthihButton(Context context, Theme.ResourcesProvider resourcesProvider, Runnable onTap, Runnable onLongTap) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        this.onTap = onTap;
        this.longPress = () -> {
            longPressed = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            onLongTap.run();
        };
        mark.setTextAlign(Paint.Align.CENTER);
        mark.setTextSize(AndroidUtilities.dp(22));
        mark.setTypeface(AndroidUtilities.bold());
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(AndroidUtilities.dp(2.5f));
        arc.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("What the hell is here?");
    }

    void setBusy(boolean value) {
        busy = value;
        ready = false;
        wake();
        invalidate();
    }

    /** A result arrived while nobody was looking. */
    void setReady() {
        busy = false;
        ready = true;
        wake();
        invalidate();
    }

    boolean isReady() {
        return ready;
    }

    private void wake() {
        removeCallbacks(rest);
        animatePeek(0f);
        postDelayed(rest, 3500);
    }

    private void animatePeek(float target) {
        if (peekAnimator != null) {
            peekAnimator.cancel();
        }
        peekAnimator = ValueAnimator.ofFloat(peek, target);
        peekAnimator.addUpdateListener(a -> {
            peek = (float) a.getAnimatedValue();
            setAlpha(1f - 0.4f * peek);
            // Moves on the next pre-draw, in place().
            invalidate();
        });
        peekAnimator.setDuration(220);
        peekAnimator.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        wake();
    }

    /** Vertical range, in parent coordinates relative to the laid out top, where the button may be. */
    void place(int min, int max) {
        View parent = (View) getParent();
        if (parent == null || getWidth() == 0 || dragging) {
            return;
        }
        minY = min;
        maxY = Math.max(min, max);
        boolean right = WthihStore.prefs().getBoolean("button_right", true);
        float fraction = WthihStore.prefs().getFloat("button_y", 0.6f);
        float x = right ? parent.getWidth() - getWidth() - AndroidUtilities.dp(8) : AndroidUtilities.dp(8);
        float y = minY + (maxY - minY) * fraction;
        x += (right ? 1 : -1) * peek * (AndroidUtilities.dp(8) + getWidth() * 0.4f);
        if (getTranslationX() != x - getLeft()) {
            setTranslationX(x - getLeft());
        }
        if (getTranslationY() != y - getTop()) {
            setTranslationY(y - getTop());
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = AndroidUtilities.dp(52);
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float c = getWidth() / 2f;
        fill.setColor(Theme.getColor(Theme.key_chats_actionBackground, resourcesProvider));
        fill.setShadowLayer(AndroidUtilities.dp(3), 0, AndroidUtilities.dp(1), 0x40000000);
        canvas.drawCircle(c, c, c - AndroidUtilities.dp(3), fill);
        mark.setColor(Theme.getColor(Theme.key_chats_actionIcon, resourcesProvider));
        canvas.save();
        if (busy) {
            canvas.rotate((SystemClock.elapsedRealtime() % 1400) * 360f / 1400f, c, c);
        }
        canvas.drawText(ready ? "!" : "?!", c, c - (mark.ascent() + mark.descent()) / 2f, mark);
        canvas.restore();
        if (busy) {
            arc.setColor(mark.getColor());
            float inset = AndroidUtilities.dp(8);
            rect.set(inset, inset, getWidth() - inset, getHeight() - inset);
            canvas.drawArc(rect, (SystemClock.elapsedRealtime() % 1200) * 0.3f, 90, false, arc);
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                removeCallbacks(rest);
                if (peekAnimator != null) {
                    peekAnimator.cancel();
                }
                peek = 0;
                setAlpha(1f);
                startX = getTranslationX();
                startY = getTranslationY();
                dragging = false;
                longPressed = false;
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
                if (!dragging && !longPressed && Math.hypot(dx, dy) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    dragging = true;
                    removeCallbacks(longPress);
                }
                if (dragging) {
                    setTranslationX(startX + dx);
                    setTranslationY(Math.max(minY - getTop(), Math.min(maxY - getTop(), startY + dy)));
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                if (dragging) {
                    dragging = false;
                    View parent = (View) getParent();
                    float y = getTop() + getTranslationY();
                    WthihStore.prefs().edit()
                            .putBoolean("button_right", getX() + getWidth() / 2f > parent.getWidth() / 2f)
                            .putFloat("button_y", maxY > minY ? (y - minY) / (maxY - minY) : 0.5f)
                            .apply();
                    place(minY, maxY);
                } else if (!longPressed) {
                    playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    onTap.run();
                }
                postDelayed(rest, 3500);
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                dragging = false;
                postDelayed(rest, 3500);
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(longPress);
        removeCallbacks(rest);
        super.onDetachedFromWindow();
    }
}
